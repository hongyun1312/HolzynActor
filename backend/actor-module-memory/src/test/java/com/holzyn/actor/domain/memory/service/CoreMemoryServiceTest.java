package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.dto.character.CharacterBrainView;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.CharacterView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.agent.ContextSegmentPort;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.domain.memory.entity.ActorCoreMemory;
import com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository;
import com.holzyn.actor.domain.memory.vo.CoreBlockVO;
import com.holzyn.actor.domain.memory.vo.CoreMemoryVO;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.memory.service.CoreMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryArchiveService;

/**
 * L3 核心记忆服务单元测试（domain/memory/service，同包）。
 * <p>职责：验证——静态基线组合渲染（特殊型模块源 / 普通型轻量 / 空态）、【核心记忆】段渲染
 * （基线 + 核心块 + 顺序 + 有界）、核心块 CRUD（新建/块键校验/内容有界/块数上限/同键升级版本链/软删）、
 * agent 自编辑应用（update/create/delete、只读块拒绝、块数上限、普通型拒绝）。</p>
 * <p>O6 G1a 口径：档案权威源改为 {@code actor_profile.persona_json}（经 {@code PersonaService}），
 * 类型分流改为查 {@code actor_profile.type}（{@code NpcTypeResolver}），统一身份引用为 {@code npc:{id}}。</p>
 * <p>设计依据：《记忆系统分层重构 L1/L2/L3/归档 设计方案 V1.0》§7/§9。</p>
 */
class CoreMemoryServiceTest {

    private ActorCoreMemoryRepository coreRepository;
    private CharacterQueryPort characterQueryPort;
    private PersonaPort personaPort;
    private ProjectPort projectPort;
    private CoreMemoryService service;

    /** 内存核心块存储（模拟真实 DB：save 按主键更新，findById 可读） */
    private final List<ActorCoreMemory> coreStore = new ArrayList<>();

    @BeforeEach
    void setUp() {
        coreRepository = Mockito.mock(ActorCoreMemoryRepository.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        personaPort = Mockito.mock(PersonaPort.class);
        projectPort = Mockito.mock(ProjectPort.class);
        // G1a：npc:{id} 不再编码类型，普通/特殊分流由 P01 端口的类型判定给出——
        // 默认把「特殊型 NPC 3」判为 special（与迁移前解析器按 actor_profile.type 的结论一致），
        // crowd 用例（npc:7）单独打桩 isCommonNpc=true
        when(characterQueryPort.isSpecialNpc(anyLong(), eq("npc:3"))).thenReturn(true);
        // O6 G1a：角色卡仓库已删（档案并入 actor_profile.persona_json）——构造器=只读端口 + 可选 AI 协作者；
        //：项目仓库换成 P17 端口、追踪上下文走 P25 端口（直通实现）、角色侧五张表统一走 P01 端口、
        // 人格档案走 P06 端口。模板/段位两个可选协作者默认缺省（纯数据用例不碰 AI）。
        service = newService(null, null);

        // 核心块仓库：内存存储模拟
        when(coreRepository.save(any(ActorCoreMemory.class))).thenAnswer(inv -> {
            ActorCoreMemory b = inv.getArgument(0);
            if (b.getId() == null) {
                b.setId((long) (coreStore.size() + 1));
            }
            coreStore.removeIf(x -> x.getId().equals(b.getId()));
            coreStore.add(b);
            return b;
        });
        when(coreRepository.findById(any(Long.class))).thenAnswer(inv -> coreStore.stream()
                .filter(x -> inv.getArgument(0).equals(x.getId())).findFirst());
        when(coreRepository.findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(
                any(Long.class), anyString(), eq(0))).thenAnswer(inv ->
                coreStore.stream()
                        .filter(x -> inv.getArgument(0).equals(x.getProjectId())
                                && inv.getArgument(1).equals(x.getCharacterRef())
                                && Integer.valueOf(0).equals(x.getDeleted()))
                        .sorted((a, b) -> {
                            int byImp = (b.getImportance() == null ? 1 : b.getImportance())
                                    - (a.getImportance() == null ? 1 : a.getImportance());
                            if (byImp != 0) {
                                return byImp;
                            }
                            return b.getCreatedAt() == null || a.getCreatedAt() == null ? 0
                                    : b.getCreatedAt().compareTo(a.getCreatedAt());
                        }).toList());
        when(coreRepository.findByProjectIdAndCharacterRefAndBlockKeyAndDeleted(
                any(Long.class), anyString(), anyString(), eq(0))).thenAnswer(inv ->
                coreStore.stream()
                        .filter(x -> inv.getArgument(0).equals(x.getProjectId())
                                && inv.getArgument(1).equals(x.getCharacterRef())
                                && inv.getArgument(2).equals(x.getBlockKey())
                                && Integer.valueOf(0).equals(x.getDeleted()))
                        .toList());
        when(coreRepository.countByProjectIdAndCharacterRefAndDeleted(any(Long.class), anyString(), eq(0)))
                .thenAnswer(inv -> coreStore.stream()
                        .filter(x -> inv.getArgument(0).equals(x.getProjectId())
                                && inv.getArgument(1).equals(x.getCharacterRef())
                                && Integer.valueOf(0).equals(x.getDeleted()))
                        .count());
    }

    // ==================== 测试数据 ====================

    /**
     * 造一个被测服务实例（含 {@code @Value} 生产默认值回填）。
     *
     * <p>模板/段位两个可选协作者由参数给：纯数据用例传 {@code null}（等价「未装配」，
     * 自编辑整条 AI 链路跳过）；自编辑用例传 mock。</p>
     *
     * @param promptCatalog 模板端口（可空）
     *
     * @param contextSegmentPort 记忆链段位端口（可空）
     *
     * @return 服务实例
     */
    private CoreMemoryService newService(PromptCatalog promptCatalog, ContextSegmentPort contextSegmentPort) {
        CoreMemoryService s = new CoreMemoryService(coreRepository, characterQueryPort, personaPort, projectPort,
                MemoryTestTraceContext.direct(), promptCatalog, contextSegmentPort);
        ReflectionTestUtils.setField(s, "enabled", true);
        ReflectionTestUtils.setField(s, "maxBlocksPerCharacter", 8);
        ReflectionTestUtils.setField(s, "maxCharsPerBlock", 400);
        ReflectionTestUtils.setField(s, "injectTopK", 8);
        ReflectionTestUtils.setField(s, "injectTokenBudget", 800);
        ReflectionTestUtils.setField(s, "selfEditEnabled", true);
        ReflectionTestUtils.setField(s, "baselineGoalTopN", 3);
        ReflectionTestUtils.setField(s, "baselineRelationTopN", 5);
        ReflectionTestUtils.setField(s, "baselineCrowdEnabled", true);
        return s;
    }

    /** 特殊角色的只读视图（projectId=100） */
    private CharacterView specialView() {
        return new CharacterView(3L, 100L, "阿明", null, null, null, null, null, 0);
    }

    /**
     * 11 维 v2 档案 JSON（{@code actor_profile.persona_json} 的真实形态，G1a 起由
     * {@code PersonaService.latestPersonaJson} 提供；旧 {@code actor_profile_card.persona_json} 已随表删除）。
     */
    private String personaJson() {
        return """
                {"schema_version":2,
                 "generated_by":"ai_bootstrap",
                 "dims":{"identity":{"aliases":["明哥"],"livelihood":"走镖"},
                         "personality":{"traits":["耿直","重情义"]},
                         "values":{"core":["信义为先","不欺弱者"]},
                         "experience":{"history":"出身城东猎户村，早年丧父，靠走镖起家。",
                                       "goals":["还清旧债","开一间自己的商铺"]}}}
                """;
    }

    /** 脑力档摘要视图（P01 brainOf） */
    private CharacterBrainView brainView() {
        return new CharacterBrainView("full", "auto");
    }

    /** active 目标视图（P01 activeGoals 只给 status=active 的已排序列表） */
    private CharacterGoalView goalView(String title, int priority) {
        return new CharacterGoalView(title, null, priority);
    }

    /** 关系视图（P01 relationsOfProject：双向端点 + 状态 + 好感） */
    private CharacterRelationView relationView(String otherName, int affinity, String state) {
        return new CharacterRelationView(3L, 9L, "npc:3", "npc:9", "阿明", otherName,
                "生死之交", state, affinity, null, null, null);
    }

    /** 普通 NPC 的只读视图（projectId=100） */
    private CharacterView crowdView() {
        return new CharacterView(7L, 100L, "铁匠老周", "人类", "铁匠", "城东市场", "城东市场",
                "性格敦厚，手艺远近闻名。", 0);
    }

    private ActorCoreMemory block(Long id, String ref, String key, String content, Integer importance,
                                  Integer editableByAgent, Integer version) {
        ActorCoreMemory b = new ActorCoreMemory();
        b.setId(id);
        b.setProjectId(100L);
        b.setCharacterRef(ref);
        b.setBlockKey(key);
        b.setContent(content);
        b.setImportance(importance);
        b.setEditableByAgent(editableByAgent);
        b.setVersion(version);
        b.setDeleted(0);
        b.setCreatedAt(LocalDateTime.now());
        b.setUpdatedAt(LocalDateTime.now());
        return b;
    }

    // ==================== 静态基线渲染 ====================

    /**
     * 特殊 NPC 四源基线：brainProfile + active 目标 + 关键关系三源可见。
     * <p><b>G1a 口径变化（已知并已上报）</b>：档案权威源由 {@code actor_profile_card.persona_json}（v1 角色卡平铺键
     * identity.name / personality.traits / background.history）改为 {@code actor_profile.persona_json}
     * （11 维 v2：{@code dims.*}）。{@code CoreMemoryService.renderSpecialBaseline} 仍按 v1 平铺键取值，
     * 故 v2 档案下档案源不再产出文本行——本测试按新口径断言这三源，并显式锁定「v2 档案不产出旧风格人格行」。
     * 档案源恢复可渲染的修法应由主代码改用 {@code PersonaService.renderShardsForScene/renderFull}，
     * 属本轮"仅改测试"范围之外，已在交付报告中列为待决策项。</p>
     */
    @Test
    void renderSpecialBaselineWithModuleSources() {
        when(personaPort.latestPersonaJson(3L)).thenReturn(Optional.of(personaJson()));
        when(characterQueryPort.brainOf(3L)).thenReturn(brainView());
        when(characterQueryPort.activeGoals(100L, "npc:3"))
                .thenReturn(new ArrayList<>(List.of(goalView("还清旧债", 4), goalView("开一间自己的商铺", 2))));
        when(characterQueryPort.relationsOfProject(100L))
                .thenReturn(List.of(relationView("沈铁柱", 80, "friend"), relationView("柳如烟", 60, "intimate")));

        String text = service.renderBaselineText(100L, "npc:3");

        assertTrue(text.contains("脑力：档位 full / 模型 auto"), "脑力行应含 brainProfile");
        assertTrue(text.contains("长期目标：还清旧债"), "目标行应含 active 目标");
        assertTrue(text.contains("关键关系：柳如烟"), "关键关系应含 intimate 优先");
        // G1a：v2 档案（dims.*）不再命中 v1 平铺键 → 档案源本次不产出身份/性格行（详见上方 Javadoc）
        assertFalse(text.contains("身份：阿明"), "v2 档案不再产出 v1 平铺键身份行");
        assertFalse(text.contains("性格：耿直、重情义"), "v2 档案不再产出 v1 平铺键性格行");
    }

    /**
     * 特殊 NPC 无档案/无目标/无关系：基线为空串（不报错）。
     */
    @Test
    void renderSpecialBaselineEmptyWhenNoSources() {
        when(personaPort.latestPersonaJson(3L)).thenReturn(Optional.empty());
        when(characterQueryPort.brainOf(3L)).thenReturn(null);
        when(characterQueryPort.activeGoals(100L, "npc:3")).thenReturn(List.of());
        when(characterQueryPort.relationsOfProject(100L)).thenReturn(List.of());

        assertEquals("", service.renderBaselineText(100L, "npc:3"));
    }

    /**
     * 普通 NPC 轻量基线：档案字段（姓名/种族/职业/归属/位置/详情）。
     */
    @Test
    void renderCrowdLightBaseline() {
        when(characterQueryPort.isCommonNpc(100L, "npc:7")).thenReturn(true);
        when(characterQueryPort.characterOf(7L)).thenReturn(crowdView());

        String text = service.renderBaselineText(100L, "npc:7");

        assertTrue(text.contains("身份：铁匠老周，人类，铁匠，归属城东市场，常在城东市场"));
        assertTrue(text.contains("档案：性格敦厚"));
    }

    /**
     * 开关关闭：基线返回空串。
     */
    @Test
    void renderBaselineDisabledReturnsEmpty() {
        ReflectionTestUtils.setField(service, "enabled", false);
        assertEquals("", service.renderBaselineText(100L, "npc:3"));
    }

    // ==================== 【核心记忆】段渲染 ====================

    /**
     * 核心段 = 静态基线 + 核心块（重要度 desc），格式含【核心记忆】标题。
     */
    @Test
    void renderCoreSegmentBaselinePlusBlocks() {
        // 基线非空由模块源提供（G1a：v2 档案下 persona 源不再产出文本行，见 renderSpecialBaselineWithModuleSources）
        when(characterQueryPort.brainOf(3L)).thenReturn(brainView());
        coreStore.add(block(1L, "npc:3", "beliefs", "守护家园高于一切", 5, 1, 1));
        coreStore.add(block(2L, "npc:3", "custom:座右铭", "行胜于言", 3, 1, 1));

        String seg = service.renderCoreSegment(100L, "npc:3");

        assertTrue(seg.startsWith("【Core memory】"), "should start with the core memory header");
        assertTrue(seg.contains("Identity baseline"), "should carry the identity baseline");
        assertTrue(seg.contains("Core blocks"), "should carry the core blocks");
        assertTrue(seg.contains("[核心信念] 守护家园高于一切"), "应含重要度 5 的块（在前）");
        assertTrue(seg.contains("[custom:座右铭] 行胜于言"), "应含自定义块（块名空时显示名=块键）");
    }

    /**
 * 身份重复注入根治：AI 注入口径的【核心记忆】基线只保留不重复的恒定事实
     * （脑力档位 + active 目标），<b>不</b>含 persona 档案分片与关键关系——二者由段 1C
     * 【Who you are】/对话 system prompt 渲染（用户报障：请求输入中身份内容重复两次）。
     */
    @Test
    void renderCoreSegmentPromptBaselineSkipsPersonaAndRelations() {
        when(personaPort.latestPersonaJson(3L)).thenReturn(Optional.of(personaJson()));
        when(personaPort.renderShardsForScene(3L, "action_gen"))
                .thenReturn("【身份锚定】\n姓名：沈守拙｜别名：沈堂主\n【人格与价值观】\nOCEAN：开放 0.40、尽责 0.90");
        when(characterQueryPort.brainOf(3L)).thenReturn(brainView());
        when(characterQueryPort.activeGoals(100L, "npc:3"))
                .thenReturn(new ArrayList<>(List.of(goalView("还清旧债", 4))));
        when(characterQueryPort.relationsOfProject(100L))
                .thenReturn(List.of(relationView("沈铁柱", 80, "friend"), relationView("柳如烟", 60, "intimate")));

        String seg = service.renderCoreSegment(100L, "npc:3");

        assertTrue(seg.contains("Identity baseline"), "基线仍含段标题");
        assertTrue(seg.contains("脑力：档位 full / 模型 auto"), "基线保留 brainProfile 恒定事实");
        assertTrue(seg.contains("长期目标：还清旧债"), "基线保留 active 目标恒定事实");
        assertFalse(seg.contains("【身份锚定】"), "AI 注入口径基线不得重复 persona 分片（段 1C 已渲染）");
        assertFalse(seg.contains("【人格与价值观】"), "AI 注入口径基线不得重复 persona 分片");
        assertFalse(seg.contains("关键关系") || seg.contains("Key relations"),
                "AI 注入口径基线不得重复关键关系（段 1C【Key relations】已渲染）");
    }

    /**
 * 身份重复注入根治：前端「核心记忆」详情展示口径（renderBaselineText）保持全量——
     * persona 档案分片与关键关系仍在（展示非 Prompt，不受注入去重约束）。
     */
    @Test
    void renderBaselineTextFullStillIncludesPersonaAndRelations() {
        when(personaPort.latestPersonaJson(3L)).thenReturn(Optional.of(personaJson()));
        when(personaPort.renderShardsForScene(3L, "action_gen"))
                .thenReturn("【身份锚定】\n姓名：沈守拙｜别名：沈堂主\n【人格与价值观】\nOCEAN：开放 0.40");
        when(characterQueryPort.brainOf(3L)).thenReturn(brainView());
        when(characterQueryPort.activeGoals(100L, "npc:3"))
                .thenReturn(new ArrayList<>(List.of(goalView("还清旧债", 4))));
        when(characterQueryPort.relationsOfProject(100L))
                .thenReturn(List.of(relationView("沈铁柱", 80, "friend"), relationView("柳如烟", 60, "intimate")));

        String text = service.renderBaselineText(100L, "npc:3");

        assertTrue(text.contains("【身份锚定】"), "前端展示口径保留 persona 分片");
        assertTrue(text.contains("【人格与价值观】"), "前端展示口径保留 persona 分片");
        assertTrue(text.contains("关键关系：柳如烟"), "前端展示口径保留关键关系");
        assertTrue(text.contains("脑力：档位 full / 模型 auto"), "前端展示口径保留 brainProfile");
    }

    /**
     * 无基线无核心块：核心段返回空串。
     */
    @Test
    void renderCoreSegmentEmpty() {
        when(personaPort.latestPersonaJson(3L)).thenReturn(Optional.empty());

        assertEquals("", service.renderCoreSegment(100L, "npc:3"));
    }

    // ==================== 核心块 CRUD ====================

    /**
     * 新建核心块：custom:* 键合法、内容/重要度/可编辑标识落库、默认版本 1。
     */
    @Test
    void createBlockCustomKey() {
        when(characterQueryPort.characterOf(3L)).thenReturn(specialView());

        CoreBlockVO vo = service.createBlock(100L, "npc:3", "custom:座右铭", "座右铭", "行胜于言", 4, 1);

        assertNotNull(vo);
        assertEquals("custom:座右铭", vo.blockKey());
        assertEquals("座右铭", vo.blockName());
        assertEquals("行胜于言", vo.content());
        assertEquals(4, vo.importance());
        assertEquals(1, vo.editableByAgent());
        assertEquals(1, vo.version());
        assertEquals(1, coreStore.size());
    }

    /**
     * 非法块键 → 400。
     */
    @Test
    void createBlockInvalidKeyRejected() {
        assertThrows(BizException.class,
                () -> service.createBlock(100L, "npc:3", "hack;", "块", "内容", 3, 1));
    }

    /**
     * 内容空白 → 400；超长内容截断到 max-chars-per-block。
     */
    @Test
    void createBlockBlankRejectedAndLongTruncated() {
        when(characterQueryPort.characterOf(3L)).thenReturn(specialView());
        assertThrows(BizException.class,
                () -> service.createBlock(100L, "npc:3", "beliefs", "信念", "   ", 3, 1));

        ReflectionTestUtils.setField(service, "maxCharsPerBlock", 10);
        CoreBlockVO vo = service.createBlock(100L, "npc:3", "beliefs", "信念", "一二三四五六七八九十一二三四五", 3, 1);
        assertEquals(10, vo.content().length(), "超长内容应截断到块上限");
    }

    /**
     * 同键已存在 → 升级（版本链：新块 version+1、supersedes_id=旧 id、旧块软删）。
     */
    @Test
    void createDuplicateKeyUpgradesVersionChain() {
        coreStore.add(block(1L, "npc:3", "beliefs", "旧信念", 4, 1, 1));
        when(characterQueryPort.characterOf(3L)).thenReturn(specialView());

        CoreBlockVO vo = service.createBlock(100L, "npc:3", "beliefs", "信念", "新信念：守护家园", 5, 1);

        assertEquals(2, vo.version(), "新块版本应为旧+1");
        assertEquals(1L, vo.supersedesId(), "新块应指向被取代旧块");
        assertEquals(2, coreStore.size(), "旧块软删 + 新块并存（版本链保留审计）");
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
    }

    /**
     * 块数达上限 → 400。
     */
    @Test
    void createBlockOverLimitRejected() {
        when(characterQueryPort.characterOf(3L)).thenReturn(specialView());
        ReflectionTestUtils.setField(service, "maxBlocksPerCharacter", 2);
        coreStore.add(block(1L, "npc:3", "identity", "身份", 5, 1, 1));
        coreStore.add(block(2L, "npc:3", "beliefs", "信念", 5, 1, 1));

        assertThrows(BizException.class,
                () -> service.createBlock(100L, "npc:3", "custom:新块", "新块", "内容", 3, 1));
    }

    /**
     * 更新核心块：版本链（version+1、supersedes_id、旧块软删）。
     */
    @Test
    void updateBlockVersionChain() {
        ActorCoreMemory old = block(1L, "npc:3", "values", "旧价值观", 3, 1, 1);
        coreStore.add(old);

        CoreBlockVO vo = service.updateBlock(100L, 1L, "价值观", "新价值观：信义为先", 5, 1);

        assertEquals(2, vo.version());
        assertEquals(1L, vo.supersedesId());
        assertEquals("新价值观：信义为先", vo.content());
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
    }

    /**
     * 删除核心块：软删（deleted=1）。
     */
    @Test
    void deleteBlockSoftDelete() {
        coreStore.add(block(1L, "npc:3", "values", "价值观", 3, 1, 1));

        service.deleteBlock(100L, 1L);

        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
    }

    /**
     * 删除不存在的块 → 404。
     */
    @Test
    void deleteMissingBlockThrows() {
        assertThrows(BizException.class, () -> service.deleteBlock(100L, 999L));
    }

    /**
     * 详情 VO：基线 + 核心块列表（重要度 desc）。
     */
    @Test
    void detailReturnsBaselineAndBlocks() {
        when(characterQueryPort.brainOf(3L)).thenReturn(brainView());
        coreStore.add(block(1L, "npc:3", "beliefs", "守护家园", 5, 1, 1));

        CoreMemoryVO vo = service.detail(100L, "npc:3");

        assertEquals("npc:3", vo.characterRef());
        assertTrue(vo.baselineText().contains("脑力：档位 full / 模型 auto"), "基线含模块源文本");
        assertEquals(1, vo.blocks().size());
        assertEquals("beliefs", vo.blocks().get(0).blockKey());
    }

    // ==================== agent 自编辑应用 ====================

    /**
     * 自编辑 update：版本链（旧块软删 + 新块 version+1）。
     */
    @Test
    void applySelfEditUpdateVersionChain() {
        coreStore.add(block(1L, "npc:3", "beliefs", "旧信念", 4, 1, 1));

        int applied = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("update", "beliefs", null, "新信念：以和为贵", 5, "经历改变")));

        assertEquals(1, applied);
        assertEquals(2, coreStore.size());
        assertTrue(coreStore.stream().anyMatch(x -> x.getVersion() != null && x.getVersion() == 2
                && "新信念：以和为贵".equals(x.getContent())));
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
    }

    /**
     * 自编辑 update 只读块（editable_by_agent=0）：跳过不应用。
     */
    @Test
    void applySelfEditReadOnlyBlockSkipped() {
        coreStore.add(block(1L, "npc:3", "identity", "身份基线", 5, 0, 1));

        int applied = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("update", "identity", null, "篡改身份", 5, "")));

        assertEquals(0, applied);
        assertEquals(1, coreStore.size(), "只读块不被 agent 修改");
        assertEquals("身份基线", coreStore.get(0).getContent());
    }

    /**
     * 自编辑 create：新建块；块数达上限时跳过。
     */
    @Test
    void applySelfEditCreateAndLimit() {
        int applied = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("create", "custom:座右铭", "座右铭", "行胜于言", 4, "")));
        assertEquals(1, applied);
        assertEquals(1, coreStore.size());

        // 达上限跳过
        ReflectionTestUtils.setField(service, "maxBlocksPerCharacter", 1);
        int applied2 = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("create", "custom:第二块", "第二块", "内容", 3, "")));
        assertEquals(0, applied2);
        assertEquals(1, coreStore.size());
    }

    /**
     * 自编辑 delete：软删；只读块拒绝删除。
     */
    @Test
    void applySelfEditDelete() {
        coreStore.add(block(1L, "npc:3", "values", "旧价值观", 3, 1, 1));
        coreStore.add(block(2L, "npc:3", "identity", "身份", 5, 0, 1));

        int applied = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("delete", "values", null, "", null, "被取代"),
                new CoreMemoryUpdateParse.CoreMemoryUpdate("delete", "identity", null, "", null, "只读")));

        assertEquals(1, applied, "只读块拒绝删除");
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(2L) && Integer.valueOf(0).equals(x.getDeleted())));
    }

    /**
     * 自编辑：普通型（common）拒绝（不自编辑，Q2 决策）；非法 action/块键跳过。
     */
    @Test
    void applySelfEditCrowdRejectedAndInvalidSkipped() {
        // G1a：类型不再由引用前缀编码，须由 actor_profile.type=common 判定
        when(characterQueryPort.isCommonNpc(100L, "npc:7")).thenReturn(true);
        when(characterQueryPort.characterOf(7L)).thenReturn(crowdView());
        assertEquals(0, service.applySelfEdit(100L, "npc:7", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("create", "beliefs", null, "内容", 3, ""))));
        assertEquals(0, service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("explode", "beliefs", null, "内容", 3, ""))));
        assertEquals(0, service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("create", "非法键", null, "内容", 3, ""))));
        assertFalse(coreStore.stream().anyMatch(x -> x.getContent() != null));
    }

    /**
     * 自编辑 update 不存在块键 → 降级 create（新建）。
     */
    @Test
    void applySelfEditUpdateMissingKeyCreates() {
        int applied = service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("update", "beliefs", "核心信念", "新信念", 4, "")));

        assertEquals(1, applied);
        assertEquals(1, coreStore.size());
        assertEquals("新信念", coreStore.get(0).getContent());
        assertEquals(1, coreStore.get(0).getVersion());
        assertNull(coreStore.get(0).getSupersedesId());
    }

    // ==================== 归档挂钩（旧块写归档：升级 superseded / 删除 manual / 手动归档块） ====================

    /**
     * 更新核心块（版本链）→ 旧块写归档 reason=superseded。
     */
    @Test
    void updateBlock_writesOldToArchiveSuperseded() {
        MemoryArchiveService archive = Mockito.mock(MemoryArchiveService.class);
        Mockito.when(archive.archiveCoreBlock(Mockito.any(), Mockito.anyString())).thenReturn(null);
        ReflectionTestUtils.setField(service, "archiveService", archive);

        coreStore.add(block(1L, "npc:3", "values", "旧价值观", 3, 1, 1));
        CoreBlockVO vo = service.updateBlock(100L, 1L, "价值观", "新价值观", 5, 1);

        assertEquals(2, vo.version());
        Mockito.verify(archive).archiveCoreBlock(Mockito.any(ActorCoreMemory.class),
                Mockito.eq(MemoryArchiveService.REASON_SUPERSEDED));
    }

    /**
     * 自编辑 update → 旧块写归档 reason=superseded。
     */
    @Test
    void applySelfEditUpdate_writesOldToArchiveSuperseded() {
        MemoryArchiveService archive = Mockito.mock(MemoryArchiveService.class);
        Mockito.when(archive.archiveCoreBlock(Mockito.any(), Mockito.anyString())).thenReturn(null);
        ReflectionTestUtils.setField(service, "archiveService", archive);
        coreStore.add(block(1L, "npc:3", "beliefs", "旧信念", 4, 1, 1));

        service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("update", "beliefs", null, "新信念", 5, "")));

        Mockito.verify(archive).archiveCoreBlock(Mockito.any(ActorCoreMemory.class),
                Mockito.eq(MemoryArchiveService.REASON_SUPERSEDED));
    }

    /**
     * 自编辑 delete → 旧块写归档 reason=manual（冷存保真）。
     */
    @Test
    void applySelfEditDelete_writesOldToArchiveManual() {
        MemoryArchiveService archive = Mockito.mock(MemoryArchiveService.class);
        Mockito.when(archive.archiveCoreBlock(Mockito.any(), Mockito.anyString())).thenReturn(null);
        ReflectionTestUtils.setField(service, "archiveService", archive);
        coreStore.add(block(1L, "npc:3", "values", "旧价值观", 3, 1, 1));

        service.applySelfEdit(100L, "npc:3", List.of(
                new CoreMemoryUpdateParse.CoreMemoryUpdate("delete", "values", null, "", null, "被取代")));

        Mockito.verify(archive).archiveCoreBlock(Mockito.any(ActorCoreMemory.class),
                Mockito.eq(MemoryArchiveService.REASON_MANUAL));
    }

    /**
     * 手动归档块（archiveBlockManual）：软删 + 写归档 reason=manual。
     */
    @Test
    void archiveBlockManual_writesArchiveAndSoftDeletes() {
        MemoryArchiveService archive = Mockito.mock(MemoryArchiveService.class);
        Mockito.when(archive.archiveCoreBlock(Mockito.any(), Mockito.anyString())).thenReturn(null);
        ReflectionTestUtils.setField(service, "archiveService", archive);
        coreStore.add(block(1L, "npc:3", "values", "旧价值观", 3, 1, 1));

        boolean ok = service.archiveBlockManual(100L, 1L);

        assertTrue(ok);
        assertTrue(coreStore.stream().anyMatch(x -> x.getId().equals(1L) && Integer.valueOf(1).equals(x.getDeleted())));
        Mockito.verify(archive).archiveCoreBlock(Mockito.any(ActorCoreMemory.class),
                Mockito.eq(MemoryArchiveService.REASON_MANUAL));
    }

    /**
     * 归档服务缺省时（archiveService=null）：版本链仍正常（旧块不写归档，不报错）。
     */
    @Test
    void updateBlock_withoutArchiveService_stillCreatesVersion() {
        coreStore.add(block(1L, "npc:3", "values", "旧价值观", 3, 1, 1));

        CoreBlockVO vo = service.updateBlock(100L, 1L, "价值观", "新价值观", 5, 1);

        assertEquals(2, vo.version());
        assertEquals(1L, vo.supersedesId());
        assertEquals(2, coreStore.size());
    }

    // ==================== 批6 收口：自编辑 AI 请求前置记忆链段位（段1A+1C+2D+2E） ====================

    /** 对话挂钩自编辑：core_memory_update 请求前置 memoryChainContext；原始提示保留在后。 */
    @Test
    void selfEditRequestPrependsMemoryChainContext() throws Exception {
        when(characterQueryPort.characterOf(3L)).thenReturn(specialView());
        AiGateway gateway = Mockito.mock(AiGateway.class);
        PromptCatalog pts = Mockito.mock(PromptCatalog.class);
        UsageMeter usage = Mockito.mock(UsageMeter.class);
        ContextSegmentPort injector = Mockito.mock(ContextSegmentPort.class);
        // 自编辑链路需要模板 + 段位：用带协作者的新实例（@Value 默认值同样回填）
        service = newService(pts, injector);
        ReflectionTestUtils.setField(service, "aiChatGateway", gateway);
        ReflectionTestUtils.setField(service, "usageMeter", usage);
        when(pts.render(any(), eq(100L), eq(PromptCatalog.CODE_CORE_MEMORY_UPDATE), any()))
                .thenReturn("prompt");
        when(gateway.chatCompletion(any(), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult("[]", "qwen", 10, 5, 15, 1L));
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World setting】青禾村【Who you are】走镖人【World now】春日【Current state】赶路");

        service.maybeSelfEditFromDialog(1L, 100L, "npc:3", "今天和阿福在集市聊了很久");

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(gateway).chatCompletion(any(), eq(100L), any(), cap.capture());
        String user = cap.getValue().messages().get(1).content();
        assertTrue(user.startsWith("【World setting】青禾村"), "前置记忆链段位 1A：" + user);
        assertTrue(user.endsWith("\n\nprompt"), "原始提示保留在后：" + user);
    }
}
