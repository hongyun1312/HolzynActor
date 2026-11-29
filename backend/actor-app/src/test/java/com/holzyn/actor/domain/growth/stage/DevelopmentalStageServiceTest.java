package com.holzyn.actor.domain.growth.stage;

import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.evolution.PersonalityShiftService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.space.GrowthSpaceRepository;
import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.NpcStatePort;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 全生命周期阶段机核心单元测试（O6 轨道 G2）。
 * <p>职责：年龄派生（birth_game_second 权威）、出生反推（年龄列优先 → 档案提取 → 类型默认、
 * 幂等跳过）、死亡概率（阶段基线 × 健康修正 × 季节修正 × 机能修正，钳制 0-0.5）。</p>
 *
 * <p><b>（growth 段）改法</b>：脚本化夹具换成 {@code shared.dto} 投影，
 * 「反推后写了什么」改为断言 {@link CharacterCommandPort#applyStage} 的入参——
 * 三列（stage/age/birth）同一次写是本轮刻意收窄的语义，测试就该盯住这一次调用。</p>
 */
@ExtendWith(MockitoExtension.class)
class DevelopmentalStageServiceTest {

    private static final long YEAR = 31_536_000L;

    @Mock
    private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock
    private NpcStatePort npcStatePort;
    @Mock
    private CharacterCommandPort characterCommandPort;
    @Mock
    private CharacterQueryPort characterQueryPort;
    @Mock
    private CharacterEdgePort characterEdgePort;
    @Mock
    private GrowthMilestoneRepository milestoneRepository;
    @Mock
    private GrowthSpaceRepository spaceRepository;
    @Mock
    private GrowthGateService growthGateService;
    @Mock
    private GrowthSpaceService growthSpaceService;
    @Mock
    private PromptCatalog promptTemplateService;
    @Mock
    private AiSpringChatGateway aiChatGateway;
    @Mock
    private IdentityPort currentUserProvider;
    @Mock
    private UsageMeter usageLogService;
    @Mock
    private WorldEventPublishPort worldEventBus;
    @Mock
    private AgentMemoryService agentMemoryService;
    @Mock
    private PersonalityShiftService personalityShiftService;
    @Mock
    private com.holzyn.actor.domain.growth.legacy.LegacyService legacyService;
    @Mock
    private com.holzyn.actor.domain.growth.infant.InfantRevealService infantRevealService;
    @Mock
    private com.holzyn.actor.shared.port.SandboxSsePort sandboxSseHub;

    private GrowthProperties properties;
    private DevelopmentalStageService service;

    @BeforeEach
    void setUp() {
        properties = new GrowthProperties();
        properties.getAging().setGameSecondsPerYear(YEAR);
        service = new DevelopmentalStageService(npcDiagnosticsPort, npcStatePort, characterCommandPort,
                characterQueryPort, characterEdgePort, milestoneRepository, spaceRepository, growthGateService,
                growthSpaceService, properties, promptTemplateService, aiChatGateway, currentUserProvider,
                usageLogService, worldEventBus, ViewFixtures.memoryPort(agentMemoryService), personalityShiftService, legacyService,
                infantRevealService, sandboxSseHub, ViewFixtures.fixedRandomSource());
    }

    private NpcDiagnosticView ch(Long id, String name, String type, String detail, Integer age, String stage) {
        return ch(id, name, type, detail, age, stage, null);
    }

    private NpcDiagnosticView ch(Long id, String name, String type, String detail, Integer age, String stage,
                                 Long birthGameSecond) {
        return new NpcDiagnosticView(id, 1L, name, type, null, detail, null, null, null, null, null, null,
                age, birthGameSecond, stage, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** 状态投影（39 列；只填引用与 health）。 */
    private NpcStateDiagnosticView state(String ref, Integer health) {
        return new NpcStateDiagnosticView(ref, "special", "idle", null,
                null, null, null, null, null, null, null, null, null, health,
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    // ==================== 年龄派生 ====================

    @Test
    @DisplayName("ageOf：由 birth_game_second 权威派生（向下取整）；缺失回退 age 列")
    void ageOfDerivation() {
        NpcDiagnosticView c = ch(1L, "测试", "special", null, null, null, 0L);
        // 0 岁基准 + 31,536,000 秒 = 1 游戏年
        assertEquals(1, service.ageOf(c, YEAR));
        assertEquals(0, service.ageOf(c, 30_000_000L));
        assertEquals(30, service.ageOf(c, 30L * YEAR));
        // birth 缺失 → 回退 age 列
        assertEquals(42, service.ageOf(ch(2L, "无出生时刻", "special", null, 42, null, null), 1000L));
        assertNull(service.ageOf(ch(3L, "无年龄", "special", null, null, null, null), 1000L));
    }

    @Test
    @DisplayName("ageOf：出生时刻按世界 0 时刻反推（大负值）时派生不出上千岁，回落 age 列（D22）")
    void ageOfClampsEpochAnchoredBirth() {
        // 实测：birth = 0 − 19×YEAR，世界已到 day 377719 → 派生 ≈1092 岁 → 全员被判耄耋期
        long now = 377_719L * 86_400L;
        NpcDiagnosticView young = ch(9L, "周小翠", "common", null, 19, "ANCIENT", -19L * YEAR);
        assertEquals(19, service.ageOf(young, now), "派生上千岁时应回落到年龄列");
        // 出生时刻正常（= now − age×年）仍以 birth 为权威
        NpcDiagnosticView normal = ch(10L, "正常", "common", null, 19, "YOUTH", now - 19L * YEAR);
        assertEquals(19, service.ageOf(normal, now));
    }

    // ==================== 出生反推 ====================

    @Test
    @DisplayName("出生反推：年龄列优先 + 阶段赋值；已反推幂等跳过")
    void backfillUsesAgeColumn() {
        NpcDiagnosticView withAge = ch(10L, "有年龄", "common", null, 40, null);
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(withAge));
        int done = service.backfillBirthSeconds(1L, 10L * YEAR);
        assertEquals(1, done);
        verify(characterCommandPort).applyStage(10L, "PRIME", 40, 10L * YEAR - 40L * YEAR);
    }

    @Test
    @DisplayName("出生反推：档案文本提取年龄（特殊 NPC 无 age 列）")
    void backfillExtractsFromDetail() {
        NpcDiagnosticView c = ch(11L, "沈砚秋", "special", "青禾村村长，今年 62 岁", null, null);
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(c));
        int done = service.backfillBirthSeconds(1L, 100L * YEAR);
        assertEquals(1, done);
        verify(characterCommandPort).applyStage(11L, "ELDER", 62, 100L * YEAR - 62L * YEAR);
    }

    @Test
    @DisplayName("出生反推：无任何来源 → 类型默认（special 30 / common 25）；已反推跳过")
    void backfillDefaultByType() {
        NpcDiagnosticView special = ch(12L, "无档案", "special", null, null, null);
        NpcDiagnosticView common = ch(13L, "无档案民", "common", null, null, null);
        NpcDiagnosticView already = ch(14L, "已反推", "special", null, null, null, 1000L);
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(special, common, already));
        int done = service.backfillBirthSeconds(1L, 100L * YEAR);
        assertEquals(2, done, "已反推的跳过");
        verify(characterCommandPort).applyStage(eq(12L), eq("PRIME"), eq(30), any());
        verify(characterCommandPort).applyStage(eq(13L), eq("YOUTH"), eq(25), any());
        verify(characterCommandPort, never()).applyStage(eq(14L), any(), any(), any());
    }

    @Test
    @DisplayName("出生反推：已故跳过（出生信息由谱系承载，G4 补全）")
    void backfillSkipsDeceased() {
        NpcDiagnosticView deceased = ch(15L, "故人", "special", null, null, GrowthStage.DECEASED.name());
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(deceased));
        int done = service.backfillBirthSeconds(1L, 100L * YEAR);
        assertEquals(0, done);
        verify(characterCommandPort, never()).applyStage(anyLong(), any(), any(), any());
    }

    // ==================== 死亡概率 ====================

    @Test
    @DisplayName("死亡概率：耄耋基线最高，健康/季节/机能修正生效且钳制 0.5")
    void deathProbabilityCurve() {
        NpcDiagnosticView old = ch(20L, "老人", "special", null, 80, GrowthStage.ANCIENT.name());
        when(npcDiagnosticsPort.stateOf(1L, "npc:20")).thenReturn(state("npc:20", 100));
        when(growthGateService.capacityOf(80)).thenReturn(0.42);
        when(growthGateService.ageModifiers(0.42)).thenReturn(java.util.Map.of("diseaseRisk", 1.7));
        double p = service.deathProbability(old, 0L);
        // 基线 0.08 × 健康 1.0 × 季节 1.3（月份 0=一月）× 机能 1.7 = 0.1768
        assertEquals(0.1768, p, 1e-9);
        assertTrue(p <= 0.5, "钳制上限 0.5");

        NpcDiagnosticView young = ch(21L, "青年", "special", null, 25, GrowthStage.YOUTH.name());
        when(npcDiagnosticsPort.stateOf(1L, "npc:21")).thenReturn(state("npc:21", 100));
        when(growthGateService.capacityOf(25)).thenReturn(0.96);
        when(growthGateService.ageModifiers(0.96)).thenReturn(java.util.Map.of("diseaseRisk", 1.05));
        double py = service.deathProbability(young, 0L);
        // 基线 0.001 × 1.0 × 1.3 × 1.05 ≈ 0.001365
        assertEquals(0.001365, py, 1e-9);
        assertTrue(py < p, "青年死亡风险远低于耄耋");
    }

    @Test
    @DisplayName("死亡概率：健康告急放大风险（×1.5 权重）")
    void deathProbabilityHealthModifier() {
        NpcDiagnosticView old = ch(22L, "病危老人", "special", null, 80, GrowthStage.ANCIENT.name());
        when(npcDiagnosticsPort.stateOf(1L, "npc:22"))
                .thenReturn(state("npc:22", 100), state("npc:22", 20));
        when(growthGateService.capacityOf(80)).thenReturn(0.42);
        when(growthGateService.ageModifiers(0.42)).thenReturn(java.util.Map.of("diseaseRisk", 1.7));
        double healthy = service.deathProbability(old, 100_000L);
        double sick = service.deathProbability(old, 100_000L);
        assertTrue(sick > healthy, "健康 20 风险高于健康 100");
        // 健康 100 → ×1.0；健康 20 → ×1.4（(100-20)/100×0.5+1）
        assertEquals(0.1768, healthy, 1e-9);
        assertEquals(0.1768 * 1.4, sick, 1e-9);
    }

    // ==================== 批5 世界与叙事：段1A+1C+2D+2E 前缀（2026-10-10） ====================

    /**
     * 阶段跨越叙事（growth_stage_transition_narrative）前置 V2.0 memoryChainContext 前缀
     * （段1A 世界观 + 段1C 角色卡 + 段2D 当前世界动态 + 段2E 当前状态）——
     * 叙事者知道此刻时节天气与该角色当下状态。
     */
    @Test
    @DisplayName("阶段跨越叙事前置 V2.0 memoryChainContext 前缀（段1A+1C+2D+2E）")
    void stageTransitionNarrative_prependsMemoryChainContextPrefix() throws Exception {
        NpcDiagnosticView c = ch(1L, "沈砚秋", "special", null, 62, GrowthStage.PRIME.name());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(any(), eq(1L), eq("growth_stage_transition_narrative"), any()))
                .thenReturn("叙事 Prompt");
        when(promptTemplateService.systemMessage(any(), eq(1L), eq("growth_stage_transition_narrative"), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(any(), any(), org.mockito.ArgumentMatchers.isNull(), any()))
                .thenReturn(new com.holzyn.actor.shared.dto.AiChatResult("他迈过了那道门槛。", "test-model", 10, 5, 15, 1L));
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                org.mockito.Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(1L, "npc:1", null))
                .thenReturn("【世界观】青禾村志\n【我的身份与处境】沈砚秋（62 岁）\n"
                        + "【当前世界动态】青禾村历 0420年 秋 · 天气晴\n【当前状态】\n- 需求：安闲");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "agentContext",
                com.holzyn.actor.testsupport.ViewFixtures.contextPort(inj));

        String narrative = invokeStageTransitionNarrative(1L, c, "壮年", GrowthStage.ELDER);
        assertEquals("他迈过了那道门槛。", narrative);
        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(any(), any(), org.mockito.ArgumentMatchers.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【世界观】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【我的身份与处境】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【当前世界动态】"), "应含段2D: " + user);
        assertTrue(user.contains("【当前状态】"), "应含段2E: " + user);
        assertTrue(user.contains("叙事 Prompt"), "模板 prompt 保留: " + user);
    }

    /**
     * 死亡叙事（growth_death_chronicle）前置 V2.0 memoryChainContext 前缀（段1A+1C+2D+2E）。
     */
    @Test
    @DisplayName("死亡叙事前置 V2.0 memoryChainContext 前缀（段1A+1C+2D+2E）")
    void deathChronicle_prependsMemoryChainContextPrefix() throws Exception {
        NpcDiagnosticView c = ch(1L, "沈砚秋", "special", null, 88, GrowthStage.ANCIENT.name());
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(any(), eq(1L), eq("growth_death_chronicle"), any()))
                .thenReturn("丧事 Prompt");
        when(promptTemplateService.systemMessage(any(), eq(1L), eq("growth_death_chronicle"), any()))
                .thenReturn("");
        when(aiChatGateway.chatCompletion(any(), any(), org.mockito.ArgumentMatchers.isNull(), any()))
                .thenReturn(new com.holzyn.actor.shared.dto.AiChatResult("他安详地睡去了。", "test-model", 10, 5, 15, 1L));
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                org.mockito.Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(1L, "npc:1", null))
                .thenReturn("【世界观】青禾村志\n【我的身份与处境】沈砚秋（88 岁）\n"
                        + "【当前世界动态】青禾村历 0420年 冬 · 天气阴\n【当前状态】\n- 健康：垂危");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "agentContext",
                com.holzyn.actor.testsupport.ViewFixtures.contextPort(inj));

        String narrative = invokeDeathChronicle(1L, c, "寿终正寝");
        assertEquals("他安详地睡去了。", narrative);
        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(any(), any(), org.mockito.ArgumentMatchers.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【世界观】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【当前世界动态】"), "应含段2D: " + user);
        assertTrue(user.contains("【当前状态】"), "应含段2E: " + user);
        assertTrue(user.contains("丧事 Prompt"), "模板 prompt 保留: " + user);
    }

    private String invokeStageTransitionNarrative(Long projectId, NpcDiagnosticView ch, String fromStage,
                                                  GrowthStage toStage) throws Exception {
        java.lang.reflect.Method m = DevelopmentalStageService.class.getDeclaredMethod(
                "stageTransitionNarrative", Long.class, NpcDiagnosticView.class, String.class, GrowthStage.class);
        m.setAccessible(true);
        return (String) m.invoke(service, projectId, ch, fromStage, toStage);
    }

    private String invokeDeathChronicle(Long projectId, NpcDiagnosticView ch, String reason) throws Exception {
        java.lang.reflect.Method m = DevelopmentalStageService.class.getDeclaredMethod(
                "deathChronicle", Long.class, NpcDiagnosticView.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, projectId, ch, reason);
    }
}
