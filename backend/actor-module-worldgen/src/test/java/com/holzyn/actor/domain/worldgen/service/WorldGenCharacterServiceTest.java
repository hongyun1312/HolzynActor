package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterSeedCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.CharacterSeedPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenNodeAttempt;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenWorkflow;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenNodeAttemptRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenWorkflowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.worldgen.service.WorldGenCharacterService;

/**
 * WorldGenCharacterService（character 工作流，_05 适配轮）单元测试。
 * <p>职责：验证——世界设定注入（分节拼装/空项目降级）、阵容检查点、角色落库
 * （depth+roster 合并建行、幂等跳过、结构列/重要度/建档锚定文本组装）。</p>
 */
class WorldGenCharacterServiceTest {

    /** character 定义简化版（2 agent 节点 + 输出变量，镜像 worldgen_character_v1.json 契约） */
    private static final String NODES_JSON = """
            [ {"id":"agent_roster","label":"角色阵容设计","nodeType":"agent","agentType":"holzyn-character-roster",
               "firstMessage":"{{worldSetting}}","outputVariable":"agent_roster_output"},
              {"id":"agent_character_depth","label":"逐角色深度生成","nodeType":"agent","agentType":"holzyn-character-depth",
               "firstMessage":"{{agent_roster_output}}","outputVariable":"agent_character_depth_output",
               "nodeParams":{"batch":true,"batchInputVariable":"agent_roster_output"}} ]
            """;

    private static final String EDGES_JSON = """
            [ {"source":"__start__","target":"agent_roster"},
              {"source":"agent_roster","target":"agent_character_depth"},
              {"source":"agent_character_depth","target":"__end__"} ]
            """;

    private ActorWorldgenTaskRepository taskRepository;
    private ActorWorldgenWorkflowRepository workflowRepository;
    private ActorWorldgenNodeAttemptRepository attemptRepository;
    private WorldSeedPort worldSeedPort;
    private CharacterQueryPort characterQueryPort;
    private CharacterSeedPort characterSeedPort;
    private WorldGenCharacterService service;

    private final List<ActorWorldgenNodeAttempt> attempts = new ArrayList<>();
    /** 已存在的角色名（幂等索引来源） */
    private final List<String> existingNames = new ArrayList<>();
    /** 本次创建的角色命令（落库断言） */
    private final List<CharacterSeedCommand> created = new ArrayList<>();

    @BeforeEach
    void setUp() {
        taskRepository = Mockito.mock(ActorWorldgenTaskRepository.class);
        workflowRepository = Mockito.mock(ActorWorldgenWorkflowRepository.class);
        attemptRepository = Mockito.mock(ActorWorldgenNodeAttemptRepository.class);
        worldSeedPort = Mockito.mock(WorldSeedPort.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        characterSeedPort = Mockito.mock(CharacterSeedPort.class);

        ActorWorldgenWorkflow workflow = new ActorWorldgenWorkflow();
        workflow.setId(1L);
        workflow.setCode(WorldGenCharacterService.CODE_CHARACTER_V1);
        workflow.setName("角色阵容生成");
        workflow.setVersion(1);
        workflow.setNodesJson(NODES_JSON);
        workflow.setEdgesJson(EDGES_JSON);
        workflow.setVariablesJson("[]");
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(workflow));

        ActorWorldgenTask task = new ActorWorldgenTask();
        task.setId(10L);
        task.setWorkflowId(1L);
        task.setProjectId(5L);
        task.setStatus(WorldGenStatus.SUCCEEDED);
        when(taskRepository.findById(10L)).thenReturn(Optional.of(task));

        when(attemptRepository.findByTaskIdAndNodeIdOrderByIdAsc(anyLong(), anyString()))
                .thenAnswer(inv -> attempts.stream()
                        .filter(a -> a.getNodeId().equals(inv.getArgument(1))).toList());
        when(characterQueryPort.refsOfProject(anyLong())).thenAnswer(inv -> {
            List<CharacterRefView> refs = new ArrayList<>();
            for (int i = 0; i < existingNames.size(); i++) {
                refs.add(new CharacterRefView(100L + i, existingNames.get(i)));
            }
            return refs;
        });
        when(characterSeedPort.create(any(CharacterSeedCommand.class))).thenAnswer(inv -> {
            created.add(inv.getArgument(0));
            return (long) created.size();
        });

        service = new WorldGenCharacterService(taskRepository, workflowRepository, attemptRepository,
                new WorldGenDefinitionParser(), new WorldGenSchemaValidator(),
                worldSeedPort, characterQueryPort, characterSeedPort);
    }

    /** 追加一次成功尝试。 */
    private void succeed(String nodeId, String outputJson) {
        ActorWorldgenNodeAttempt a = new ActorWorldgenNodeAttempt();
        a.setId((long) (attempts.size() + 1));
        a.setTaskId(10L);
        a.setNodeId(nodeId);
        a.setStatus(WorldGenStatus.SUCCEEDED);
        a.setOutputJson(outputJson);
        attempts.add(a);
    }

    private static final String ROSTER_JSON = """
            {"characters":[
              {"name":"沈砚秋","role":"村长·族长","importance":"主角","gender":"男","race":"人族","age":"56","affiliation":"沈氏宗族","occupation":"村长","tagline":"守旧而刚正"},
              {"name":"孙二娘","role":"茶馆老板娘","importance":"重要","gender":"女","race":"人族","age":"38","affiliation":"云来茶馆","occupation":"掌柜","tagline":"泼辣热心"}
            ]}
            """;

    private static final String DEPTH_JSON = """
            {"characters":[
              {"name":"沈砚秋","depth":{"character_depth":{
                "skeleton":{"name":"沈砚秋","title":"青禾村村长","gender":"男","race":"人族","age":"56","origin":"青禾村","background":"沈氏宗族族长","appearance":"花白胡须"},
                "beliefs":{"core_values":["守规矩"],"desires":["村落安宁"],"fears":["家业败落"],"beliefs":["规矩立村"]},
                "deep":{"secret":"曾放过一个逃犯","trauma":"年轻时丧父","moral_boundary":"不害无辜","growth_arc":"学会放手"},
                "voice":{"speech_style":"沉稳官腔","catchphrases":["这个嘛"],"tone":"庄重","language_habits":"自称老朽"}
              }}},
              {"name":"孙二娘","depth":{"character_depth":{
                "skeleton":{"name":"孙二娘","title":"茶馆老板娘","gender":"女","race":"人族","age":"38","origin":"青禾村","background":"夫家祖传茶馆","appearance":"利落短发"},
                "beliefs":{"core_values":["待客诚"],"desires":["茶馆兴旺"],"fears":["无人光顾"],"beliefs":["和气生财"]},
                "deep":{"secret":"藏着一坛女儿红","trauma":"丧夫","moral_boundary":"不欺客","growth_arc":"放下执念"},
                "voice":{"speech_style":"爽利","catchphrases":["客官您坐"],"tone":"热络","language_habits":"满口客套话"}
              }}}
            ]}
            """;

    /** English-world fixtures: same schema, English values, so any CJK left in the archive is a label. */
    private static final String ROSTER_EN_JSON = """
            {"characters":[
              {"name":"Maren Gristle","role":"Oil-renderer's apprentice","importance":"主角","gender":"female",
               "race":"Saltborn","age":"23","affiliation":"The Guild","occupation":"oil renderer",
               "tagline":"steady hands, short temper"}
            ]}
            """;

    private static final String DEPTH_EN_JSON = """
            {"characters":[
              {"name":"Maren Gristle","depth":{"character_depth":{
                "skeleton":{"name":"Maren Gristle","title":"Oil-renderer's apprentice","gender":"female",
                  "race":"Saltborn","age":"23","origin":"The rendering quarter","background":"Six years scraping blubber",
                  "appearance":"Tallow-stained hands"},
                "beliefs":{"core_values":["keep the oil clean"],"desires":["her own stall"],"fears":["the Guild ledger"],
                  "beliefs":["a fair measure buys a quiet night"]},
                "deep":{"secret":"she skims a cup per vat","trauma":"her mother sold the kettle","moral_boundary":"never short a customer",
                  "growth_arc":"learns to keep two ledgers"},
                "voice":{"speech_style":"blunt","catchphrases":["watch the flame"],"tone":"dry","language_habits":"drops her g's"}
              }}}
            ]}
            """;

    @Test
    @DisplayName("世界设定注入：统一渲染器输出身份行与分节")
    void buildCharacterInputsAssemblesWorldSetting() {
        when(worldSeedPort.latestSetting(5L)).thenReturn(new WorldSettingView(
                null, 5L, 1, "青禾村", "仙侠", null, null, "群山环抱的村落", "沈氏宗族、云来茶馆",
                null, null, null, null, null, null, null, null, null, null));

        Map<String, String> inputs = service.buildCharacterInputs(5L);
        assertTrue(inputs.get("worldSetting").startsWith("[World setting]\nname: 青禾村"),
                "身份行与段标记必须就位：" + inputs.get("worldSetting"));
        assertTrue(inputs.get("worldSetting").contains("【Geography】") && inputs.get("worldSetting").contains("群山环抱的村落"));
        assertEquals("仙侠", inputs.get("genre"));
        // Language is derived from the world setting, so a setting without an explicit language
        // yields the default label rather than a hard-coded "中文".
        assertEquals(com.holzyn.actor.shared.view.ContentLanguage.DEFAULT.promptLabel(),
                inputs.get("language"));
    }

    @Test
    @DisplayName("世界设定注入：英文世界的 genre 输入是英文标签，不是契约里的编码")
    void buildCharacterInputsLocalizesGenre() {
        when(worldSeedPort.latestSetting(5L)).thenReturn(new WorldSettingView(
                null, 5L, 1, "Saltmere", "qihuan", null, "en-US", null, null, null, null, null,
                null, null, null, null, null, null, null, null));

        Map<String, String> inputs = service.buildCharacterInputs(5L);
        assertEquals("Fantasy", inputs.get("genre"), "英文世界的题材不得把编码或中文标签送进提示词");
        assertEquals("English", inputs.get("language"));
    }

    @Test
    @DisplayName("世界设定注入：项目无设定 → 空 worldSetting 降级不抛错")
    void buildCharacterInputsDegradesWithoutSetting() {
        when(worldSeedPort.latestSetting(5L)).thenReturn(null);
        Map<String, String> inputs = service.buildCharacterInputs(5L);
        assertEquals("", inputs.getOrDefault("worldSetting", ""));
        assertEquals(com.holzyn.actor.shared.view.ContentLanguage.DEFAULT.promptLabel(),
                inputs.get("language"));
    }

    @Test
    @DisplayName("阵容检查点：重放产物 + 校验通过返回角色数")
    void persistRosterChecksAndReturnsCount() {
        succeed("agent_roster", ROSTER_JSON);
        Map<String, Object> out = service.persistRoster(10L);
        assertEquals(2, out.get("rosterChecked"));
    }

    @Test
    @DisplayName("角色落库：depth+roster 合并建行（结构列/重要度/建档锚定文本）")
    void persistCharactersCreatesProfileRows() {
        succeed("agent_roster", ROSTER_JSON);
        succeed("agent_character_depth", DEPTH_JSON);

        Map<String, Object> out = service.persistCharacters(10L);
        assertEquals(2, out.get("created"));
        assertEquals(0, out.get("skipped"));

        ArgumentCaptor<CharacterSeedCommand> captor = ArgumentCaptor.forClass(CharacterSeedCommand.class);
        Mockito.verify(characterSeedPort, Mockito.times(2)).create(captor.capture());
        CharacterSeedCommand c1 = captor.getAllValues().get(0);
        assertEquals(5L, c1.projectId());
        assertEquals("沈砚秋", c1.name());
        assertEquals("村长·族长", c1.title());
        assertEquals("男", c1.gender());
        assertEquals("人族", c1.race());
        assertEquals("沈氏宗族", c1.affiliation());
        assertEquals("村长", c1.occupation());
        assertEquals(56, c1.age());
        assertEquals(4, c1.importance(), "主角→重要度 4");
        assertTrue(c1.protagonist());
        assertEquals(1, c1.status());
        // 建档锚定文本：4 维深度逐段渲染
        assertTrue(c1.detail().contains("【角色档案锚定】沈砚秋"));
        assertTrue(c1.detail().contains("核心价值：守规矩"));
        assertTrue(c1.detail().contains("秘密：曾放过一个逃犯"));
        assertTrue(c1.detail().contains("口头禅：这个嘛"));
        CharacterSeedCommand c2 = captor.getAllValues().get(1);
        assertEquals(3, c2.importance(), "重要→重要度 3");
        assertFalse(c2.protagonist());
    }

    @Test
    @DisplayName("角色落库：英文世界档案按语言渲染，标签不再残留中文")
    void persistCharactersRendersArchiveInWorldLanguage() {
        ActorWorldgenTask english = new ActorWorldgenTask();
        english.setId(10L);
        english.setWorkflowId(1L);
        english.setProjectId(5L);
        english.setStatus(WorldGenStatus.SUCCEEDED);
        english.setInputJson("{\"language\":\"en-US\"}");
        when(taskRepository.findById(10L)).thenReturn(Optional.of(english));

        succeed("agent_roster", ROSTER_EN_JSON);
        succeed("agent_character_depth", DEPTH_EN_JSON);

        service.persistCharacters(10L);

        ArgumentCaptor<CharacterSeedCommand> captor = ArgumentCaptor.forClass(CharacterSeedCommand.class);
        Mockito.verify(characterSeedPort).create(captor.capture());
        String detail = captor.getValue().detail();
        assertTrue(detail.startsWith("[Character archive] Maren Gristle"), "英文档案标题：" + detail);
        assertTrue(detail.contains("Secret: "), "标签随语言切换：" + detail);
        assertFalse(detail.chars().anyMatch(ch -> ch >= 0x2E80), "英文档案不得含 CJK：" + detail);
    }

    /**
     * The gender column holds the stored vocabulary (男/女), never the English enum the prompt asks for:
     * marriage, pregnancy and the family graph compare against those literals, so a stored "female"
     * makes every one of those branches silently skip an English world.
     */
    @Test
    @DisplayName("角色落库：英文世界 roster 的 gender 归一为存储词表")
    void persistCharactersNormalizesRosterGender() {
        ActorWorldgenTask english = new ActorWorldgenTask();
        english.setId(10L);
        english.setWorkflowId(1L);
        english.setProjectId(5L);
        english.setStatus(WorldGenStatus.SUCCEEDED);
        english.setInputJson("{\"language\":\"en-US\"}");
        when(taskRepository.findById(10L)).thenReturn(Optional.of(english));

        succeed("agent_roster", ROSTER_EN_JSON);
        succeed("agent_character_depth", DEPTH_EN_JSON);

        service.persistCharacters(10L);

        ArgumentCaptor<CharacterSeedCommand> captor = ArgumentCaptor.forClass(CharacterSeedCommand.class);
        Mockito.verify(characterSeedPort).create(captor.capture());
        assertEquals("女", captor.getValue().gender(), "roster 里的 female 不得原样落库");
    }

    @Test
    @DisplayName("角色落库幂等：同项目同名已存在 → 跳过不建行")
    void persistCharactersSkipsExistingNames() {
        existingNames.add("沈砚秋");

        succeed("agent_roster", ROSTER_JSON);
        succeed("agent_character_depth", DEPTH_JSON);

        Map<String, Object> out = service.persistCharacters(10L);
        assertEquals(1, out.get("created"));
        assertEquals(1, out.get("skipped"));
        // 只保存 1 个新角色（孙二娘）
        Mockito.verify(characterSeedPort, Mockito.times(1)).create(any(CharacterSeedCommand.class));
    }

    @Test
    @DisplayName("角色落库：depth 产物缺失 → 400 拒绝（防残缺落库）")
    void persistCharactersRejectsWithoutDepth() {
        succeed("agent_roster", ROSTER_JSON);
        try {
            service.persistCharacters(10L);
            assertTrue(false, "应抛 BizException");
        } catch (com.holzyn.actor.shared.error.BizException e) {
            assertTrue(e.getMessage().contains("深度档案尚未成功生成"));
        }
    }

    @Test
    @DisplayName("worldSettingText：统一渲染器输出、分节存在与超长截断")
    void worldSettingTextTruncatesLongSections() {
        WorldSettingView ws = new WorldSettingView(
                null, 0L, null, "青禾村", null, null, null, "山".repeat(3000), null, null, null,
                null, null, null, null, null, null, null, null);
        String text = WorldGenCharacterService.worldSettingText(ws);
        assertTrue(text.startsWith("[World setting]\nname: 青禾村"), "身份行与段标记必须就位：" + text);
        assertTrue(text.contains("【Geography】"));
        assertTrue(text.length() < 2200, "地理设定应被截断（NARRATIVE 档单节上限 2000），实际长度=" + text.length());
        assertEquals("", WorldGenCharacterService.worldSettingText(null), "null 世界设定返回空串（非 null）");
        assertNotNull(WorldGenCharacterService.worldSettingText(
                new WorldSettingView(null, 0L, null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null)));
    }
}
