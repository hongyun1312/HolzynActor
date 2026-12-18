package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.dto.world.WorldLocationCommand;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingCommand;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.project.WorldLifecyclePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenNodeAttempt;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenWorkflow;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenNodeAttemptRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenWorkflowRepository;
import com.holzyn.actor.domain.worldgen.vo.WorldGenPreviewVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.worldgen.service.WorldGenPersistService;

/**
 * WorldGenPersistService（3：6 维产物 → 分节/地点映射预览 + 确认落库）单元测试。
 * <p>职责：验证——预览映射（core_laws→magicSystem、space_time→geography+地点、society→factions、
 * history_culture→culture+history、existence/information→freeText）、确认落库（世界观分节 +
 * 地点按名去重合并）、维度缺失时预览/确认 400。</p>
 */
class WorldGenPersistServiceTest {

    private ActorWorldgenTaskRepository taskRepository;
    private ActorWorldgenWorkflowRepository workflowRepository;
    private ActorWorldgenNodeAttemptRepository attemptRepository;
    private WorldSeedPort worldSeedPort;
    private ProjectPort projectPort;
    private TraceContextPort traceContextPort;
    private WorldLifecyclePort worldLifecyclePort;
    private WorldGenPersistService service;

    private ActorWorldgenTask task;
    private final List<ActorWorldgenNodeAttempt> attempts = new ArrayList<>();

    /** 6 维 agent 节点（链式顺序），输出变量/agentType 对齐 build_v1 */
    private static final String NODES_JSON = """
            [ {"id":"agent_corelaws","label":"维度一","nodeType":"agent","agentType":"novel-worldbuilder-corelaws","outputVariable":"agent_corelaws_output"},
              {"id":"agent_spacetime","label":"维度二","nodeType":"agent","agentType":"novel-worldbuilder-spacetime","outputVariable":"agent_spacetime_output"},
              {"id":"agent_society","label":"维度三","nodeType":"agent","agentType":"novel-worldbuilder-society","outputVariable":"agent_society_output"},
              {"id":"agent_historyculture","label":"维度四","nodeType":"agent","agentType":"novel-worldbuilder-historyculture","outputVariable":"agent_historyculture_output"},
              {"id":"agent_existence","label":"维度五","nodeType":"agent","agentType":"novel-worldbuilder-existence","outputVariable":"agent_existence_output"},
              {"id":"agent_information","label":"维度六","nodeType":"agent","agentType":"novel-worldbuilder-information","outputVariable":"agent_information_output"} ]
            """;

    private static final String EDGES_JSON = """
            [ {"source":"__start__","target":"agent_corelaws"},
              {"source":"agent_corelaws","target":"agent_spacetime"},
              {"source":"agent_spacetime","target":"agent_society"},
              {"source":"agent_society","target":"agent_historyculture"},
              {"source":"agent_historyculture","target":"agent_existence"},
              {"source":"agent_existence","target":"agent_information"},
              {"source":"agent_information","target":"__end__"} ]
            """;

    @BeforeEach
    void setUp() {
        taskRepository = Mockito.mock(ActorWorldgenTaskRepository.class);
        workflowRepository = Mockito.mock(ActorWorldgenWorkflowRepository.class);
        attemptRepository = Mockito.mock(ActorWorldgenNodeAttemptRepository.class);
        worldSeedPort = Mockito.mock(WorldSeedPort.class);
        projectPort = Mockito.mock(ProjectPort.class);
        traceContextPort = Mockito.mock(TraceContextPort.class);
        worldLifecyclePort = Mockito.mock(WorldLifecyclePort.class);
        service = new WorldGenPersistService(taskRepository, workflowRepository, attemptRepository,
                new WorldGenDefinitionParser(), worldSeedPort, projectPort, traceContextPort,
                worldLifecyclePort);
        attempts.clear();

        task = new ActorWorldgenTask();
        task.setId(10L);
        task.setWorkflowId(1L);
        task.setProjectId(5L);
        task.setStatus(WorldGenStatus.SUCCEEDED);
        task.setInputJson("{\"premise\":\"废土之上\",\"genre\":\"科幻末世\",\"language\":\"中文\"}");
        when(taskRepository.findById(10L)).thenReturn(Optional.of(task));

        ActorWorldgenWorkflow workflow = new ActorWorldgenWorkflow();
        workflow.setId(1L);
        workflow.setCode("worldgen_build_v1");
        workflow.setName("世界观生成（6 维链式）");
        workflow.setVersion(1);
        workflow.setNodesJson(NODES_JSON);
        workflow.setEdgesJson(EDGES_JSON);
        workflow.setVariablesJson("[]");
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(workflow));

        when(projectPort.nameOf(5L)).thenReturn("废土纪元");
        when(worldSeedPort.latestSetting(5L)).thenReturn(null);
        when(worldSeedPort.locationsOf(5L)).thenReturn(List.of());
        Mockito.doAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        }).when(traceContextPort).inTrace(any(), any());

        // 6 个维度成功尝试（含完整字段）
        for (String nodeId : List.of("agent_corelaws", "agent_spacetime", "agent_society",
                "agent_historyculture", "agent_existence", "agent_information")) {
            attempts.add(attempt(nodeId, outputFor(nodeId)));
        }
        // thenAnswer：调用时取 attempts 当前状态（供「移除某维度 → 校验 400」用例）
        when(attemptRepository.findByTaskIdOrderByIdAsc(10L)).thenAnswer(inv -> new ArrayList<>(attempts));
    }

    private static ActorWorldgenNodeAttempt attempt(String nodeId, String output) {
        ActorWorldgenNodeAttempt a = new ActorWorldgenNodeAttempt();
        a.setId((long) nodeId.hashCode());
        a.setTaskId(10L);
        a.setNodeId(nodeId);
        a.setNodeOrder(1);
        a.setStepType("agent");
        a.setStatus(WorldGenStatus.SUCCEEDED);
        a.setOutputJson(output);
        return a;
    }

    private static String outputFor(String nodeId) {
        return switch (nodeId) {
            case "agent_corelaws" -> """
                    {"core_laws":{"essence":"灵气循雾脉流转","power_system":"四阶修炼体系","axioms":[{"name":"雾脉守恒","statement":"总量守恒","cost":"施法耗灵","boundary":"禁区无效","enforcement":"雾脉自行纠正"}],"taboos":["弑杀雾脉之灵"],"power_manifestation":"雾光环绕"}}
                    """;
            case "agent_spacetime" -> """
                    {"space_time":{"essence":"山海分层","world_layout":"九洲分立","key_locations":[{"name":"雾都","terrain":"盆地","feature":"灵气最浓","risk":"雾兽出没","controlling_force":"雾脉宗"},{"name":"枯脉岭","terrain":"山脉","feature":"灵气枯竭","risk":"无","controlling_force":"无人"}],"ecology":"灵兽栖息","era":"玄黄纪","environment_texture":"晨雾弥漫"}}
                    """;
            case "agent_society" -> """
                    {"society":{"essence":"宗门控权","races":[{"name":"人族","traits":"习气","population":"众多","social_status":"平民"}],"class_structure":"宗门为尊","political_system":"宗派自治","forces":[{"name":"雾脉宗","type":"宗门","base_of_power":"灵气垄断","goals":"护脉","methods":"巡查"}],"force_relations":[{"source":"雾脉宗","target":"散修","relation":"收编","tension_point":"控制权"}],"power_visibility":"高"}}
                    """;
            case "agent_historyculture" -> """
                    {"history_culture":{"essence":"雾脉兴衰","major_events":[{"event":"雾脉开辟","era":"上古","lasting_impact":"灵气秩序建立"}],"religions":[{"name":"雾神教","core_belief":"雾脉即神","follower_scope":"下层"}],"customs":"采雾节","economy":"以灵易物","daily_slice":"晨起纳气"}}
                    """;
            case "agent_existence" -> """
                    {"existence":{"essence":"万物有寿","calendar":"一年十二月","lifespan":"人族百年","death":"魂魄归雾","disease_and_birth":"医馆行针"}}
                    """;
            case "agent_information" -> """
                    {"information":{"essence":"消息沿脉走","info_speed":"顺潮三日","knowledge_medium":"玉简藏书阁","info_barriers":"宗门垄断典籍","rumor_and_truth":"谣言随潮失真"}}
                    """;
            default -> "{}";
        };
    }

    // ==================== 预览 ====================

    @Test
    void previewBuildsSectionsAndLocations() {
        WorldGenPreviewVO vo = service.preview(10L);
        assertEquals(6, vo.getDimensions().size());
        Map<String, String> sections = vo.getSections();
        assertEquals("废土纪元", sections.get("name"));
        assertEquals("科幻末世", sections.get("genre"));
        assertEquals("玄黄纪", sections.get("era"));
        // core_laws → magicSystem
        assertTrue(sections.get("magicSystem").contains("四阶修炼体系"));
        assertTrue(sections.get("magicSystem").contains("公理铁律"));
        assertTrue(sections.get("magicSystem").contains("雾脉守恒"));
        assertTrue(sections.get("magicSystem").contains("弑杀雾脉之灵"));
        // space_time → geography + 地点
        assertTrue(sections.get("geography").contains("九洲分立"));
        assertTrue(sections.get("geography").contains("雾都"));
        assertEquals(2, vo.getLocations().size());
        assertEquals("雾都", vo.getLocations().get(0).getName());
        assertEquals("盆地", vo.getLocations().get(0).getType());
        assertTrue(vo.getLocations().get(0).getIntro().contains("雾脉宗"));
        // society → factions
        assertTrue(sections.get("factions").contains("人族"));
        assertTrue(sections.get("factions").contains("宗派自治"));
        // history_culture → culture + history
        assertTrue(sections.get("culture").contains("雾神教"));
        assertTrue(sections.get("history").contains("雾脉开辟"));
        // existence/information → freeText
        assertTrue(sections.get("freeText").contains("五、存在基础"));
        assertTrue(sections.get("freeText").contains("六、信息传播"));
        assertTrue(sections.get("freeText").contains("消息沿脉走"));
    }

    /**
     * An English world used to come out as English prose under Chinese scaffolding: the assembler
     * hard-coded every heading, table column and separator. That text is read back by every later
     * prompt, so the scaffolding has to follow the language the dimensions were generated in.
     */
    @Test
    void englishTaskRendersEnglishScaffolding() {
        task.setInputJson("{\"premise\":\"a cold northern fishing village\","
                + "\"genre\":\"slice of life\",\"language\":\"English\"}");

        WorldGenPreviewVO vo = service.preview(10L);
        Map<String, String> sections = vo.getSections();

        assertTrue(sections.get("magicSystem").startsWith("### Power system"), sections.get("magicSystem"));
        assertTrue(sections.get("geography").startsWith("### World layout"), sections.get("geography"));
        assertTrue(sections.get("factions").startsWith("### Peoples"), sections.get("factions"));
        assertFalse(sections.get("magicSystem").contains("力量体系"), "不得残留中文段头");
        assertFalse(sections.get("geography").contains("世界格局"), "不得残留中文段头");
        assertFalse(sections.get("factions").contains("势力关系"), "不得残留中文段头");
        // Table headers come from the same bundle.
        assertTrue(sections.get("geography").contains("| Name | Terrain | Feature | Risk | Held by |"),
                sections.get("geography"));
        // Location intro pairs use the language's own separators.
        String intro = vo.getLocations().get(0).getIntro();
        assertTrue(intro.startsWith("Terrain: "), intro);
        assertTrue(intro.contains("; Held by: "), intro);
        // freeText keeps the dimension ordinals readable in English.
        assertTrue(sections.get("freeText").startsWith("## Core premise"), sections.get("freeText"));
        assertTrue(sections.get("freeText").contains("## 5. Material basis"));
        assertTrue(sections.get("freeText").contains("## 6. Information"));
        assertTrue(sections.get("freeText").contains("- Core laws: "), sections.get("freeText"));
    }

    @Test
    void previewMissingDimensionRejected() {
        attempts.removeIf(a -> a.getNodeId().equals("agent_information"));
        BizException e = assertThrows(BizException.class, () -> service.preview(10L));
        assertTrue(e.getMessage().contains("信息传播"));
    }

    /**
     * 历史任务（或关掉校验的旧产物）里 era 可能是长段落：预览出口必须按落库口径截断，
     * 否则前端回填后保存会 400「时代背景最长 50 字符」，用户卡在第 2 步进不去第 3 步。
     */
    @Test
    void previewClampsOverlongEraToColumnLimit() {
        String longEra = "潮汐历纪元，技术处于蒸汽朋克前夜的齿轮与蒸汽时代。交通依赖帆船与运河，"
                + "铁矿与雾晶是两种核心资源，城镇沿矿脉与航道分布，内陆仍有大片未测绘的雾林。";
        attempts.removeIf(a -> a.getNodeId().equals("agent_spacetime"));
        attempts.add(attempt("agent_spacetime", """
                {"space_time":{"essence":"山海分层","world_layout":"九洲分立","key_locations":[],
                 "ecology":"灵兽栖息","era":"%s","environment_texture":"晨雾弥漫"}}
                """.formatted(longEra)));

        WorldGenPreviewVO vo = service.preview(10L);
        String era = vo.getSections().get("era");
        assertTrue(era.length() <= WorldGenSchemaValidator.ERA_MAX_CHARS,
                "预览里的 era 必须 ≤50 字符，实际 " + era.length());
        assertTrue(longEra.startsWith(era), "应保留原文前缀");
    }

    // ==================== 确认落库 ====================

    @Test
    void confirmPersistsWorldSettingAndMergesLocations() {
        Map<String, Object> out = service.confirm(10L);

        // 世界观分节落库（命令字段断言；：携带 worldgen 来源任务 ID）
        ArgumentCaptor<WorldSettingCommand> cmdCaptor = ArgumentCaptor.forClass(WorldSettingCommand.class);
        verify(worldSeedPort).saveSetting(cmdCaptor.capture());
        WorldSettingCommand cmd = cmdCaptor.getValue();
        assertEquals(5L, cmd.projectId());
        assertEquals("废土纪元", cmd.name());
        // 本层按 AI 原文透传题材；收敛到固定八类由 world 侧适配器负责（"科幻末世"→"末世"）
        assertEquals("科幻末世", cmd.genre());
        assertEquals("玄黄纪", cmd.era());
        assertTrue(cmd.magicSystem().contains("四阶修炼体系"));
        assertTrue(cmd.geography().contains("九洲分立"));
        assertTrue(cmd.factions().contains("人族"));
        assertTrue(cmd.culture().contains("雾神教"));
        assertTrue(cmd.history().contains("雾脉开辟"));
        assertTrue(cmd.freeText().contains("五、存在基础"));
        assertEquals(10L, cmd.worldgenTaskId());
        // 地点合并：2 个新地点入库
        ArgumentCaptor<WorldLocationCommand> locCaptor = ArgumentCaptor.forClass(WorldLocationCommand.class);
        verify(worldSeedPort, Mockito.times(2)).appendLocation(locCaptor.capture());
        assertEquals("雾都", locCaptor.getAllValues().get(0).name());
        assertEquals(2, out.get("locationAdded"));
        assertEquals(2, out.get("locationCandidates"));
    }

    /**
     * Gallery classification snapshot: the confirm hands the narrowed genre to the registry, because
     * the world-side save cannot reach it and a wizard world would otherwise stay genre-less.
     */
    @Test
    void confirmRecordsGalleryClassification() {
        when(worldSeedPort.saveSetting(any())).thenReturn(new com.holzyn.actor.shared.dto.world.WorldSettingView(
                null, 5L, 1, "废土纪元", "moshi", "normal", "zh-CN", "玄黄纪", null, null, null,
                null, null, null, null, null, null, null, null, null));

        service.confirm(10L);

        verify(worldLifecyclePort).recordClassification(5L, "moshi", "normal");
    }

    @Test
    void confirmSkipsDuplicateLocationNames() {
        when(worldSeedPort.locationsOf(5L)).thenReturn(List.of(
                new WorldLocationView(1L, "雾都", null, null, null, 0, null, null, null, null)));

        Map<String, Object> out = service.confirm(10L);
        // 仅枯脉岭新增
        ArgumentCaptor<WorldLocationCommand> locCaptor = ArgumentCaptor.forClass(WorldLocationCommand.class);
        verify(worldSeedPort).appendLocation(locCaptor.capture());
        assertEquals("枯脉岭", locCaptor.getValue().name());
        assertEquals(1, out.get("locationAdded"));
    }

    /**
     * 生成期的新地名原样入库，不得过「自由文本位置归一」：那一档带包含/同类匹配，
     * 会把互不相同的地点折成同一个名字（实测「粮行前街」「集市空地」都被折成「盐铺街」、
     * 「码头石阶」被折成「河神祠」，六个地点只剩三个名字）。
     */
    @Test
    void confirmKeepsDistinctGeneratedLocationNames() {
        when(worldSeedPort.locationsOf(5L)).thenReturn(List.of(
                new WorldLocationView(1L, "雾都", null, null, null, 0, null, null, null, null)));
        // 旧口径会把这个名字归一成已存在的「雾都」，于是新增一个同名地点
        when(worldSeedPort.normalizeLocationName(anyLong(), any())).thenReturn("雾都");

        service.confirm(10L);

        ArgumentCaptor<WorldLocationCommand> locCaptor = ArgumentCaptor.forClass(WorldLocationCommand.class);
        verify(worldSeedPort).appendLocation(locCaptor.capture());
        assertEquals("枯脉岭", locCaptor.getValue().name(), "新地点保留生成时的名字，不被归一折叠");
        verify(worldSeedPort, never()).normalizeLocationName(anyLong(), any());
    }

    @Test
    void confirmMissingDimensionRejectedAndNoPersist() {
        attempts.removeIf(a -> a.getNodeId().equals("agent_corelaws"));
        assertThrows(BizException.class, () -> service.confirm(10L));
        verify(worldSeedPort, never()).saveSetting(any());
        verify(worldSeedPort, never()).appendLocation(any());
    }

    // ==================== 日常模式 ====================

    /** 日常版 build 工作流的 agent 节点（第三维是 dailylife，没有 society）。 */
    private static final String DAILY_NODES_JSON = """
            [ {"id":"agent_corelaws","label":"维度一","nodeType":"agent","agentType":"novel-worldbuilder-corelaws","outputVariable":"agent_corelaws_output"},
              {"id":"agent_spacetime","label":"维度二","nodeType":"agent","agentType":"novel-worldbuilder-spacetime","outputVariable":"agent_spacetime_output"},
              {"id":"agent_dailylife","label":"维度三","nodeType":"agent","agentType":"novel-worldbuilder-dailylife","outputVariable":"agent_dailylife_output"},
              {"id":"agent_historyculture","label":"维度四","nodeType":"agent","agentType":"novel-worldbuilder-historyculture","outputVariable":"agent_historyculture_output"},
              {"id":"agent_existence","label":"维度五","nodeType":"agent","agentType":"novel-worldbuilder-existence","outputVariable":"agent_existence_output"},
              {"id":"agent_information","label":"维度六","nodeType":"agent","agentType":"novel-worldbuilder-information","outputVariable":"agent_information_output"} ]
            """;

    private static final String DAILY_EDGES_JSON = """
            [ {"source":"__start__","target":"agent_corelaws"},
              {"source":"agent_corelaws","target":"agent_spacetime"},
              {"source":"agent_spacetime","target":"agent_dailylife"},
              {"source":"agent_dailylife","target":"agent_historyculture"},
              {"source":"agent_historyculture","target":"agent_existence"},
              {"source":"agent_existence","target":"agent_information"},
              {"source":"agent_information","target":"__end__"} ]
            """;

    /** 把夹具切到「日常世界 + 日常版工作流 + 日常版产物」。 */
    private void switchToDailyWorld() {
        ActorWorldgenWorkflow daily = new ActorWorldgenWorkflow();
        daily.setId(2L);
        daily.setCode("worldgen_build_daily_v1");
        daily.setName("世界观生成（日常版六维链式）");
        daily.setVersion(1);
        daily.setNodesJson(DAILY_NODES_JSON);
        daily.setEdgesJson(DAILY_EDGES_JSON);
        daily.setVariablesJson("[]");
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(daily));
        task.setWorkflowId(2L);
        when(projectPort.worldIndexOf(5L)).thenReturn(
                new com.holzyn.actor.shared.dto.project.WorldIndexView("日常", "daily"));

        attempts.clear();
        for (String nodeId : List.of("agent_corelaws", "agent_spacetime", "agent_dailylife",
                "agent_historyculture", "agent_existence", "agent_information")) {
            attempts.add(attempt(nodeId, dailyOutputFor(nodeId)));
        }
    }

    private static String dailyOutputFor(String nodeId) {
        return switch (nodeId) {
            case "agent_corelaws" -> """
                    {"core_laws":{"essence":"日子有日子的规矩","common_sense":"水要挑、柴要劈","rules":[{"name":"赶集日","statement":"五日一集","reason":"货郎只在这天来"}],"taboos":["夜里不敲邻居家门"],"rhythm":"天亮即起，日落收摊"}}
                    """;
            case "agent_spacetime" -> """
                    {"space_time":{"essence":"一条河、半条街","world_layout":"河从镇中过","key_locations":[{"name":"老井台","terrain":"街心空地","feature":"全镇挑水处","risk":"雨天打滑","controlling_force":"无"},{"name":"河埠头","terrain":"石阶码头","feature":"装卸货","risk":"涨水漫阶","controlling_force":"无"}],"ecology":"河里有鱼","era":"无年号记年","environment_texture":"潮气重"}}
                    """;
            case "agent_dailylife" -> """
                    {"daily_life":{"essence":"两家共一井水","household":"三代同住，长兄管账","neighbors":"前街卖豆腐，后巷打铁","trades":"镇上多半靠水吃饭","crafts":[{"name":"竹编","who":"李家阿婆","where":"巷口","when":"晴天的下午"}],"daily_route":"井台—市集—河边","manners":"进门先问吃过了没"}}
                    """;
            case "agent_historyculture" -> """
                    {"history_culture":{"essence":"因渡口成镇","major_events":[{"event":"设埠开镇","era":"百年前","lasting_impact":"从此有了集市"}],"customs":"端午包粽","festivals":[{"name":"河灯节","when":"七月十五","what":"放灯祈安"}],"food_and_talk":"口味偏咸，说话爱带「话说」","economy":"米三文一升"}}
                    """;
            case "agent_existence" -> """
                    {"existence":{"essence":"人不经老","calendar":"按节气记日","lifespan":"六七十岁算高寿","death":"停灵三日","disease_and_birth":"请接生婆","daily_supplies":"柴米油盐靠集市"}}
                    """;
            case "agent_information" -> """
                    {"information":{"essence":"消息跟着货郎走","info_speed":"隔日传遍全镇","knowledge_medium":"茶棚闲话","info_barriers":"各家有各家的私事","rumor_and_truth":"一句闲话传三遍就变样"}}
                    """;
            default -> "{}";
        };
    }

    @Test
    void dailyPreviewMapsThirdDimensionToCultureWithoutFactions() {
        switchToDailyWorld();

        WorldGenPreviewVO vo = service.preview(10L);
        assertEquals(6, vo.getDimensions().size());
        assertEquals("人际与营生", vo.getDimensions().get(2).getLabel(), "日常版第三维标签");
        Map<String, String> sections = vo.getSections();
        assertEquals("", sections.get("factions"), "日常世界没有势力分节（留空而不是写「无」）");
        assertTrue(sections.get("culture").contains("家庭结构"));
        assertTrue(sections.get("culture").contains("竹编"));
        assertTrue(sections.get("culture").contains("河灯节"));
        assertTrue(sections.get("magicSystem").contains("生活常识"), "核心法则换成生活向小节");
        assertTrue(sections.get("freeText").contains("日常物资"));
        assertTrue(sections.get("freeText").contains("人际与营生"), "核心定调里应有日常版维度标签");
        assertEquals(2, vo.getLocations().size(), "地点候选与正常版同口径");
    }

    @Test
    void dailyConfirmPersistsEmptyFactionsAndDailyCulture() {
        switchToDailyWorld();

        service.confirm(10L);
        ArgumentCaptor<WorldSettingCommand> cmdCaptor = ArgumentCaptor.forClass(WorldSettingCommand.class);
        verify(worldSeedPort).saveSetting(cmdCaptor.capture());
        WorldSettingCommand cmd = cmdCaptor.getValue();
        assertEquals("daily", cmd.worldMode(), "模式取自项目目录快照");
        assertTrue(cmd.factions() == null || cmd.factions().isBlank(), "势力分节必须为空");
        assertTrue(cmd.culture().contains("街坊构成"));
        assertTrue(cmd.history().contains("设埠开镇"));
        assertTrue(cmd.magicSystem().contains("这地方认的规矩"));
        verify(worldSeedPort, Mockito.times(2)).appendLocation(any());
    }
}
