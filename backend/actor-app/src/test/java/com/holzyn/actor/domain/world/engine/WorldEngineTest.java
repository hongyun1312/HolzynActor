package com.holzyn.actor.domain.world.engine;

import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.runtime.ActorDecisionRetryRepository;
import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngine;
import com.holzyn.actor.domain.agent.runtime.AgentResult;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.agent.runtime.AgentTrigger;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.domain.agent.runtime.DecisionContext;
import com.holzyn.actor.support.tick.TickBarrier;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.dialogue.AutonomousChatPort;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.world.WorldEngineEventPort;
import com.holzyn.actor.shared.port.world.WorldEngineMindPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionRetry;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.runtime.service.DecisionRetryService;

/**
 * WorldEngine（F3 世界推进引擎）单元测试（与实现同包，domain/agent/runtime）。
 * <p>职责：验证纯逻辑（持续运行开关判定/回补换算/步长封顶/程序化活动/机制事件草稿/标题提取）
 * 与推进编排（暂停全停/未运行不推进/逐时人群/封顶回补/预算耗尽降级程序化/事件仅跨日生成/
 * 跨日事件双通道发布+预算内注入/首次基准 idle/旧库 lastSimTime 兼容回补/感知用引擎游戏时刻）。</p>
 * <p>测试要点对齐闭环评估 §7.3：running=0 不推进、paused 不推进、逐时推进普通 NPC 中间时刻状态
 * 正确、封顶回补、预算耗尽降级程序化、事件仅跨日生成。</p>
 */
class WorldEngineTest {

    private com.holzyn.actor.shared.port.world.WorldRuntimePort clockRepository;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private ActorCharacterRepository characterRepository;
    private ActorWorldEngineRepository engineRepository;
    private com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository;
    private WorldClockService worldClockService;
    private OrdinaryNpcService ordinaryNpcService;
    private WorldEngineEventPort worldEventService;
    private AgentRuntime agentRuntime;
    private PerceptionService perceptionService;
    /** P2a-1：WorldEngine 已改依赖端口；测试用真适配器包住原 mock，存量 verify/打桩零改动。 */
    private com.holzyn.actor.shared.port.agent.AgentDecisionPort agentDecisionPort;
    private com.holzyn.actor.shared.port.agent.PerceptionTextPort perceptionTextPort;
    private WorldEventPublishPort worldEventBus;
    private BudgetGuard budgetGuard;
    /** P2a-2：WorldEngine 的预算调用已改走 AgentRuntimePort；适配到真 BudgetGuard，存量状态断言零改动。 */
    private com.holzyn.actor.shared.port.agent.AgentRuntimePort agentRuntimePort;
    private AutonomousChatPort autonomousChatService;
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStateService;
    private com.holzyn.actor.shared.port.world.WorldTickPort worldTickPort;
    /** 治理批次 0 · 卡4-A：作息运行态访问器（actor_state 同步断言；mock 在 setUp 创建，
     *  注入在 G-ENGINE-ACT-01 测试内做——修复前 WorldEngine 无此字段，避免破坏其他测试） */
    private com.holzyn.actor.shared.port.character.NpcActivityPort npcActivityStateService;
    /**
     * Language source for the persisted summary. A bare mock answers null, so the engine renders the
     * default language and every pre-existing Chinese assertion keeps its exact wording.
     */
    private com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;
    private WorldEngine engine;

    @BeforeEach
    void setUp() {
        clockRepository = Mockito.mock(com.holzyn.actor.shared.port.world.WorldRuntimePort.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        conversationPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.ConversationPort.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        engineRepository = Mockito.mock(ActorWorldEngineRepository.class);
        locationRepository = Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        ordinaryNpcService = Mockito.mock(OrdinaryNpcService.class);
        worldEventService = Mockito.mock(WorldEngineEventPort.class);
        agentRuntime = Mockito.mock(AgentRuntime.class);
        perceptionService = Mockito.mock(PerceptionService.class);
        agentDecisionPort = new com.holzyn.actor.domain.agent.plugin.AgentDecisionPortAdapter(agentRuntime);
        perceptionTextPort = new com.holzyn.actor.domain.agent.plugin.PerceptionTextPortAdapter(perceptionService);
        worldEventBus = Mockito.mock(WorldEventPublishPort.class);
        budgetGuard = new BudgetGuard();
        agentRuntimePort = Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRuntimePort.class);
        doAnswer(inv -> {
            budgetGuard.beginTick(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(agentRuntimePort).beginAiBudgetWindow(anyLong(), anyInt());
        doAnswer(inv -> {
            budgetGuard.endTick(inv.getArgument(0));
            return null;
        }).when(agentRuntimePort).endAiBudgetWindow(anyLong());
        when(agentRuntimePort.usedAiBudget(anyLong()))
                .thenAnswer(inv -> budgetGuard.used(inv.getArgument(0)));
        doAnswer(inv -> {
            budgetGuard.beginBatch(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(agentRuntimePort).beginAiBatchWindow(anyLong(), anyInt());
        doAnswer(inv -> {
            budgetGuard.endBatch(inv.getArgument(0));
            return null;
        }).when(agentRuntimePort).endAiBatchWindow(anyLong());
        when(agentRuntimePort.tryConsumeAiBudget(anyLong()))
                .thenAnswer(inv -> budgetGuard.tryConsume(inv.getArgument(0)));
        // P5：批次预算的消费入口（跨日事件异步任务内先扣批次、后扣 tick）
        when(agentRuntimePort.tryConsumeAiBatchBudget(anyLong()))
                .thenAnswer(inv -> budgetGuard.tryConsumeBatch(inv.getArgument(0)));
        // 引擎的「普通 NPC 调度」经 CrowdRuntimePort —— 真适配器把调用转回 mock 服务，
        // 存量 verify(ordinaryNpcService.…) 零改动
        worldSettingPort = Mockito.mock(com.holzyn.actor.shared.port.world.WorldSettingPort.class);
        engine = new WorldEngine(projectPort, conversationPort,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                engineRepository, locationRepository, clockRepository,
                new com.holzyn.actor.domain.npc.plugin.CrowdRuntimePortAdapter(
                        Mockito.mock(com.holzyn.actor.domain.crowd.repository.ActorCrowdRuntimeRepository.class),
                        com.holzyn.actor.testsupport.ViewFixtures.provider(ordinaryNpcService)),
                worldEventService, agentDecisionPort, perceptionTextPort, worldEventBus, agentRuntimePort,
                worldSettingPort);
        // @Value 字段在单元测试中不注入，统一回填生产默认值
        ReflectionTestUtils.setField(engine, "simEnabled", true);
        ReflectionTestUtils.setField(engine, "aiPolishEnabled", true);
        ReflectionTestUtils.setField(engine, "maxAiCalls", 5);
        ReflectionTestUtils.setField(engine, "maxCatchUpSeconds", 86400);
        // 感知周期 tick 粒度（默认 5 游戏分钟=300 游戏秒）
        ReflectionTestUtils.setField(engine, "tickGameMinutes", 5);
        // 前瞻预热默认值（生产默认 true/15 游戏分钟）
        ReflectionTestUtils.setField(engine, "lookaheadEnabled", true);
        ReflectionTestUtils.setField(engine, "lookaheadGameMinutes", 15);
        // D4 F12 无玩家群聊（字段注入）：默认注入 mock + 开关开，由各测试按需断言
        autonomousChatService = Mockito.mock(AutonomousChatPort.class);
        ReflectionTestUtils.setField(engine, "autonomousChatPort", autonomousChatService);
        ReflectionTestUtils.setField(engine, "autonomousChatEnabled", true);
        // 感知周期挂钩（字段注入）：默认注入 mock，由各测试按需断言（advance 每 tick 调用）
        npcStateService = Mockito.mock(com.holzyn.actor.shared.port.character.NpcStatePort.class);
        ReflectionTestUtils.setField(engine, "npcStateService", npcStateService);
        // 信息包扩散挂钩（字段注入）：默认注入 mock，由各测试按需断言（每游戏小时边界调用）
        worldTickPort = Mockito.mock(com.holzyn.actor.shared.port.world.WorldTickPort.class);
        ReflectionTestUtils.setField(engine, "worldTickPort", worldTickPort);
        // 治理批次 0 · 卡4-A：作息运行态访问器 mock（字段注入在 G-ENGINE-ACT-01 测试内做）
        npcActivityStateService = Mockito.mock(com.holzyn.actor.shared.port.character.NpcActivityPort.class);
    }

    // ==================== 静态纯逻辑 ====================

    /**
     * world_running 常驻开关判定：1=开；0=关；NULL（存量行）=关（存量默认关，用户决策）；无时钟行=关。
     */
    @Test
    void isWorldRunningByField() {
        assertTrue(WorldEngine.isWorldRunning(clockView(1)), "1=持续运行");
        assertFalse(WorldEngine.isWorldRunning(clockView(0)), "0=不运行");
        assertFalse(WorldEngine.isWorldRunning(clockView(null)), "存量 NULL=默认关");
        assertFalse(WorldEngine.isWorldRunning(null), "无时钟行=不运行");
    }

    /** 只填 worldRunning 的时钟视图（其余列按「缺省即 unknown」留 null）。 */
    private static com.holzyn.actor.shared.dto.world.ClockView clockView(Integer worldRunning) {
        return new com.holzyn.actor.shared.dto.world.ClockView(null, null, worldRunning, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
 * 回补换算（秒级）：自 lastEngineRunAt 的真实流逝 × 速率 → 游戏秒（秒级精度，无小时截断）。
 * <p>⚠️ 关键验证：12.5 真实秒 × rate=24 = 300 游戏秒 = 5 游戏分钟——原「游戏小时」换算
     * （300/3600 floor=0）在 12.5s 扫描下恒为 0 导致引擎永远 idle，秒级换算后引擎能推进。</p>
     */
    @Test
    void engineElapsedGameSecondsConvertsByRate() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        LocalDateTime base = now.minusHours(1);
        assertEquals(86400L, WorldEngine.engineElapsedGameSeconds(base, now, 24), "1 真实小时×24=86400 游戏秒");
        assertEquals(7200L, WorldEngine.engineElapsedGameSeconds(base, now, 2), "rate=2：1 真实小时→7200 游戏秒");
        assertEquals(0L, WorldEngine.engineElapsedGameSeconds(base, base.minusMinutes(1), 24), "now 早于基准=0");
        assertEquals(0L, WorldEngine.engineElapsedGameSeconds(null, now, 24), "无基准=0");
        assertEquals(0L, WorldEngine.engineElapsedGameSeconds(base, now, 0), "rate<=0=0");
        // 核心：12.5s 扫描 × rate=24 = 300 游戏秒（5 游戏分钟），引擎不再 idle
        assertEquals(300L, WorldEngine.engineElapsedGameSeconds(now.minusSeconds(12).minusNanos(500_000_000L), now, 24),
                "12.5 真实秒×24=300 游戏秒（floor 后非 0，引擎可推进）");
        assertEquals(30L, WorldEngine.engineElapsedGameSeconds(now.minusSeconds(30), now, 1),
                "rate=1：30 秒=30 游戏秒（秒级精度，无分钟截断）");
    }

    /**
 * 单次步长封顶（单位=游戏秒）：超上限截断、未超原样、无流逝 0、封顶<=0 不封顶。
     */
    @Test
    void stepOfCapsCatchUp() {
        assertEquals(86400L, WorldEngine.stepOf(86400L * 2, 86400), "超上限截断（86400 游戏秒=24 游戏小时）");
        assertEquals(300L, WorldEngine.stepOf(300, 86400), "未超上限原样");
        assertEquals(0L, WorldEngine.stepOf(0, 86400), "无流逝 0");
        assertEquals(50L, WorldEngine.stepOf(50, 0), "不封顶");
    }

    /**
 * 程序化角色状态（从 WorldSimulationJob 收编迁入）：深夜歇息、白天按位置忙日常、无位置回退驻地。
     */
    @Test
    void programmaticActivityByPeriod() {
        assertTrue(WorldEngine.programmaticActivity("城东市场", 2).contains("歇息就寝"), "深夜应歇息就寝");
        assertTrue(WorldEngine.programmaticActivity("城东市场", 10).contains("城东市场"), "白天应引用位置");
        assertTrue(WorldEngine.programmaticActivity(null, 14).contains("驻地"), "无位置回退驻地");
        assertTrue(WorldEngine.programmaticActivity(null, 23).contains("歇息就寝"), "深夜无位置也应歇息");
    }

    /**
     * 机制生成跨日事件草稿（T-4 第一通道，零 AI 成本）：引用世界观地点名；无地点回退「城中」；按日轮换模板。
     */
    @Test
    void mechanismWorldEventDraftUsesLocations() {
        String draft = WorldEngine.mechanismWorldEventDraft(1, 10, List.of("城东市场", "王都酒馆"));
        assertTrue(draft.contains("城东市场"), "应引用地点名");
        assertTrue(draft.contains("第1日"), "应含游戏日序号");
        String draft2 = WorldEngine.mechanismWorldEventDraft(2, 10, List.of("城东市场", "王都酒馆"));
        assertTrue(draft2.contains("王都酒馆"), "第 2 日应轮换到下一个地点");
        String fallback = WorldEngine.mechanismWorldEventDraft(1, 22, List.of());
        assertTrue(fallback.contains("城中"), "无地点回退城中");
        assertTrue(WorldEngine.mechanismWorldEventDraft(1, 22, null).contains("城中"), "null 地点列表回退城中");
    }

    /**
     * D3 F10：机制事件选点（与草稿一致的确定性轮换）——事件携带 location_id 供按地点路由/感知过滤。
     */
    @Test
    void mechanismLocationPicksDeterministically() {
        var east = new com.holzyn.actor.shared.dto.world.WorldLocationView(1L, "城东市场", null, null, null,
                null, null, null, null, null);
        var tavern = new com.holzyn.actor.shared.dto.world.WorldLocationView(2L, "王都酒馆", null, null, null,
                null, null, null, null, null);
        List<com.holzyn.actor.shared.dto.world.WorldLocationView> locations = List.of(east, tavern);

        assertEquals(1L, WorldEngine.mechanismLocation(1, locations).id(), "第 1 日选中首个地点");
        assertEquals(2L, WorldEngine.mechanismLocation(2, locations).id(), "第 2 日轮换到下一个地点");
        assertEquals(1L, WorldEngine.mechanismLocation(3, locations).id(), "第 3 日回到首个地点");
        assertNull(WorldEngine.mechanismLocation(1, List.of()), "空地点列表返回 null（事件不携带地点）");
        assertNull(WorldEngine.mechanismLocation(1, null), "null 地点列表返回 null");
    }

    /**
     * 事件正文 → 标题：取首行；空回退「世界事件」。
     */
    @Test
    void titleOfExtractsFirstLine() {
        assertEquals("标题", WorldEngine.titleOf("标题\n内容"));
        assertEquals("世界事件", WorldEngine.titleOf(""));
        assertEquals("世界事件", WorldEngine.titleOf(null));
    }

    // ==================== 推进编排 ====================

    /** 构造未删除项目视图（id=1，owner=1； 起引擎只吃 id + owner） */
    private com.holzyn.actor.shared.dto.project.ProjectView project() {
        return new com.holzyn.actor.shared.dto.project.ProjectView(1L, 1L, null, null);
    }

    /** 构造世界时钟行（last_game_second 同步初始化 = last_game_hour×3600，模拟 requireClock 惰性迁移后状态） */
    private ActorWorldClock clock(long lastGameHour, int paused, Integer worldRunning, LocalDateTime lastEngineRunAt) {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setWorldStartAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        c.setWorldStartGameHour(0L);
        c.setLastGameHour(lastGameHour);
        c.setLastGameSecond(lastGameHour * 3600L);
        c.setPaused(paused);
        c.setWorldRunning(worldRunning);
        c.setLastEngineRunAt(lastEngineRunAt);
        return c;
    }

    /** 构造带 tick 队列状态的时钟行（P0-01 根治：已消费位置 / 授权前沿 / 显式丢弃累计 / 生产者锚点）。 */
    private ActorWorldClock clockWithQueue(long committed, long frontier, long dropped, LocalDateTime anchor) {
        ActorWorldClock c = clock(committed / 3600L, 0, 1, anchor);
        c.setLastGameSecond(committed);
        c.setLastGameHour(committed / 3600L);
        c.setAuthorizedTargetSecond(frontier);
        c.setDroppedGameSeconds(dropped);
        return c;
    }

    /** 时钟实体 → 契约视图（收口：引擎只读 ClockView，写走窄列端口）。 */
    private static com.holzyn.actor.shared.dto.world.ClockView view(ActorWorldClock c) {
        return new com.holzyn.actor.shared.dto.world.ClockView(
                c.getRate(), c.getPaused(), c.getWorldRunning(), c.getLastGameSecond(),
                null, null, c.getLastGameHour(), null, null, null, null,
                null, null, c.getLastGameHour(), null,
                c.getLastSimTime(), c.getLastEngineRunAt(), c.getLastSummary(),
                c.getWorldStartAt(), c.getWorldStartGameHour(), c.getAuthorizedTargetSecond(),
                c.getDroppedGameSeconds());
    }

    /** 构造引擎配置行 */
    private ActorWorldEngine engineConfig(int budget, int maxStep) {
        ActorWorldEngine e = new ActorWorldEngine();
        e.setProjectId(1L);
        e.setBudgetPerTick(budget);
        e.setMaxStepHours(maxStep);
        return e;
    }

    /** 构造特殊角色 */
    private ActorCharacter character(long id, int importance) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName("角色" + id);
        ch.setImportance(importance);
        return ch;
    }

    /** 通用推进前置 mock（项目/时钟/引擎配置/空角色列表） */
    private void stubBase(LocalDateTime now, ActorWorldClock c) {
        when(projectPort.projectOf(1L)).thenReturn(project());
        when(clockRepository.requireClockView(1L)).thenReturn(view(c));
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(engineConfig(5, 24)));
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of());
    }

    /**
     * paused=1 → 跳过推进（统一暂停语义，修 C-1）；角色/人群/事件都不动。
     */
    @Test
    void pausedProjectIsSkipped() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 1, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("paused", r.get("status"));
        verify(ordinaryNpcService, never()).scheduleProgrammaticByGameHour(anyLong(), anyInt(), any());
        verify(agentRuntime, never()).trigger(any(), any(), any());
        // P0-6 配套：跳过的路径也不得写窄列更新（时钟一行都不动）
        verify(clockRepository, never()).updateEnginePosition(anyLong(), anyLong(), anyLong(), any(), anyLong(), anyLong(), any());
        verify(clockRepository, never()).updateEngineBase(anyLong(), any());
    }

    /**
     * world_running=0 → 完全不推进（修 L-02/C-6）；存量 NULL 视为关由 isWorldRunning 覆盖。
     */
    @Test
    void stoppedProjectIsNotAdvanced() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 0, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("stopped", r.get("status"));
        verify(ordinaryNpcService, never()).scheduleProgrammaticByGameHour(anyLong(), anyInt(), any());
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    /**
     * 运行模式闸门（第七条件）：聊天模式下即使 paused=0、world_running=1，时间也不许走。
     * <p>force=true（手动补推）同样不放行——冻结是<b>模式约束</b>而不是开关约束，
     * 页面重新激活或手动推进都不是绕过它的理由。</p>
     */
    @Test
    void chatModeBlocksAdvanceEvenWhenUnfrozen() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        com.holzyn.actor.domain.world.mode.OperatingModeGate gate =
                Mockito.mock(com.holzyn.actor.domain.world.mode.OperatingModeGate.class);
        when(gate.blockingModeOf(1L)).thenReturn(Optional.of(com.holzyn.actor.shared.util.OperatingMode.CHAT));
        engine.setOperatingModeGate(gate);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("mode_blocked", r.get("status"));
        verify(agentRuntime, never()).trigger(any(), any(), any());
        verify(clockRepository, never())
                .updateEnginePosition(anyLong(), anyLong(), anyLong(), any(), anyLong(), anyLong(), any());

        Map<String, Object> forced = engine.advanceProjectForce(1L, true);
        assertEquals("mode_blocked", forced.get("status"), "手动补推也不得绕过模式闸门");
        verify(clockRepository, never())
                .updateEnginePosition(anyLong(), anyLong(), anyLong(), any(), anyLong(), anyLong(), any());
    }

    /**
     * 无流逝（lastEngineRunAt=now）→ idle 且刷新回补基准（避免下次仍从空基准计算）。
     */
    @Test
    void noElapsedReturnsIdleAndSavesBaseline() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now);
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("idle", r.get("status"));
        ArgumentCaptor<LocalDateTime> baseCap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(clockRepository).updateEngineBase(eq(1L), baseCap.capture());
        assertEquals(now, baseCap.getValue(), "无流逝也刷新回补基准");
    }

    /**
     * 首次运行（lastEngineRunAt/lastSimTime 皆空）→ 以当前为基准，idle 不补推。
     */
    @Test
    void firstRunWithoutBaselineIsIdle() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, null);
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("idle", r.get("status"));
    }

    /**
 * 旧库兼容（前活跃窗口时代只有 lastSimTime）→ 以 lastSimTime 为回补基准补推。
     */
    @Test
    void legacyClockUsesLastSimTimeAsBaseline() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, null);
        c.setLastSimTime(now.minusMinutes(30));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(12L, r.get("advancedHours"), "30 分钟×24/60=12 游戏小时");
    }

    /**
     * 逐游戏小时推进普通 NPC（修 C-9/V2-2）：60 分钟真实×24=24 游戏小时，逐时调用 24 次，
     * 游戏时刻从 1 递进到 24（引擎传入统一游戏时刻，非真实钟）。
     */
    @Test
    void advancesCrowdPerGameHour() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(24L, r.get("advancedHours"));
        assertEquals(24L, r.get("gameHour"));

        ArgumentCaptor<Long> ghCaptor = ArgumentCaptor.forClass(Long.class);
        verify(ordinaryNpcService, times(24)).scheduleProgrammaticByGameHour(eq(1L), anyInt(), ghCaptor.capture());
        List<Long> ghs = ghCaptor.getAllValues();
        assertEquals(24, ghs.size(), "逐时 24 次");
        assertEquals(24L, ghs.get(23), "最后一次推进到游戏小时 24");
        assertTrue(ghs.contains(1L) && ghs.contains(12L) && ghs.contains(24L), "逐时覆盖中间时刻");

        // 跨日边界（hour=24）恰好生成 1 条 world 事件（事件仅跨日生成）
        // P5：跨日事件改屏障外异步 → 先等异步任务落地再断言
        engine.awaitDailyIdle(3000);
        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), any(WorldEventCommand.class));
    }

    /**
 * 实跑抓修（D-01）：tick 网格必须按<b>绝对游戏时间</b>对齐。
     * <p>实测故障：批次停在 00:00 之后几十秒，但最后一个 tick 仍在 23:59:xx；下一轮把
     * {@code last_game_second} 所在小时当成「已处理」，00:00 这一小时的钩子（世界事件 / 叙事节拍 /
     * 世界帧 / 编年史槽）从此永久静默——A 段 16 游戏小时 0 条 world 事件、叙事导演零调用即此故障。</p>
     */
    @Test
    void dayCrossingSurvivesBatchThatStopsJustPastMidnight() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        // 已消费 85700（23:48:20）、授权前沿 86450（00:00:50）：旧网格 tick=86000/86300 全在 23 点内
        ActorWorldClock c = clockWithQueue(85700, 86450, 0L, now);
        stubBase(now, c);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        engine.awaitDailyIdle(3000);

        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), any(WorldEventCommand.class));
        verify(ordinaryNpcService, times(1)).scheduleProgrammaticByGameHour(eq(1L), anyInt(), any());
    }

    /**
     * tick 网格对齐与补正（D-01 配套纯函数）：网格取绝对倍数，tick 长度必须整除 3600——
     * 否则小时边界可能落在两个 tick 之间，跨日钩子仍会丢。
     */
    @Test
    void tickGridAlignsToAbsoluteGameTimeAndHourDivisors() {
        assertEquals(300L, WorldEngine.firstAlignedTick(0L, 300), "0 的下一个网格点是 300");
        assertEquals(900L, WorldEngine.firstAlignedTick(870L, 300), "网格不随批次起点漂移");
        assertEquals(86400L, WorldEngine.firstAlignedTick(86390L, 300), "跨日边界点必在网格上");

        assertEquals(300, WorldEngine.alignedTickSeconds(300));
        assertEquals(720, WorldEngine.alignedTickSeconds(780), "13 游戏分钟非 3600 约数 → 落到 720");
        assertEquals(300, WorldEngine.alignedTickSeconds(310), "非整分钟先归整，再回落 300");
        assertEquals(300, WorldEngine.alignedTickSeconds(0), "非法配置回落 5 游戏分钟");
        assertEquals(0, Math.floorMod(3600, WorldEngine.alignedTickSeconds(780)), "补正后必整除 1 游戏小时");
    }

    /**
     * 未跨游戏日不生成世界事件（事件仅跨日生成，T-4）。
     */
    @Test
    void worldEventOnlyOnDayCrossing() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusMinutes(30)); // 12 游戏小时，未跨日
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals(12L, r.get("advancedHours"));
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any(WorldEventCommand.class));
        verify(ordinaryNpcService, times(12)).scheduleProgrammaticByGameHour(anyLong(), anyInt(), any());
    }

    /**
 * 封顶回补（秒级）：长时间离线后单次推进封顶 max_step（DB 列 max_step_hours=24 → ×3600
     * = 86400 游戏秒），防雪崩；last_game_second 落 86400、last_game_hour 派生 24。
     */
    @Test
    void catchUpIsCappedByMaxStepHours() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(48)); // 48 真实小时×24=1152 游戏小时
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(24L, r.get("advancedHours"), "封顶 24，不补 1152");
        // P0-6：推进位置改走窄列更新 updateEnginePosition（不再整实体 save）
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> hourCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), hourCap.capture(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(86400L), posCap.getValue(), "秒级推进位置=24h×3600");
        assertEquals(Long.valueOf(24L), hourCap.getValue(), "last_game_hour 兼容派生");
    }

    // ==================== 感知周期 tick 步进（世界演化与游戏时间系统） ====================

    /**
 * 核心：12.5 真实秒扫描（rate=24）→ 流逝 300 游戏秒（5 游戏分钟）→ 引擎能推进（不再 idle）。
     * 状态惰性衰减每 tick 调用（NpcStateService.advance(projectId, 游戏秒)）；<1 游戏小时不触发
     * 小时级钩子（人群/特殊 NPC 都不动）。
     */
    @Test
    void engineAdvancesAtPerceptionTickGranularity() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(12).minusNanos(500_000_000L)); // 12.5 真实秒
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "12.5s 扫描下引擎能推进（不再 idle）");
        assertEquals(0L, r.get("advancedHours"), "300 游戏秒 < 1 游戏小时");
        // 秒级推进位置落库（窄列更新）：last_game_second=300（300/3600=0 小时）
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> hourCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), hourCap.capture(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(300L), posCap.getValue(), "last_game_second=5 游戏分钟");
        assertEquals(Long.valueOf(0L), hourCap.getValue(), "last_game_hour 派生 0");
        // 感知周期：每 tick 状态惰性衰减追平到游戏秒（s=300）
        verify(npcStateService, times(1)).advance(eq(1L), eq(300L));
        // <1 游戏小时：不触发小时级钩子（人群调度/世界事件都不动）
        verify(ordinaryNpcService, never()).scheduleProgrammaticByGameHour(anyLong(), anyInt(), any());
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any(WorldEventCommand.class));
    }

    /**
     * 1 游戏小时回补（1 真实小时×24）：288 个 5 分钟 tick 内跨 24 个游戏小时边界——
 * 小时级钩子仍按小时触发 24 次（保持原小时语义）；秒级位置与小时派生一致落库。
     */
    @Test
    void hourlyHooksStillFireOnHourBoundariesAtFineGranularity() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1)); // 86400 游戏秒 = 24 游戏小时
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(24L, r.get("advancedHours"));
        // 288 个 5 分钟 tick：状态惰性追平每 tick 一次
        verify(npcStateService, times(288)).advance(eq(1L), anyLong());
        // 小时级钩子 24 次（游戏小时 1..24）
        ArgumentCaptor<Long> ghCaptor = ArgumentCaptor.forClass(Long.class);
        verify(ordinaryNpcService, times(24)).scheduleProgrammaticByGameHour(eq(1L), anyInt(), ghCaptor.capture());
        List<Long> ghs = ghCaptor.getAllValues();
        assertEquals(24L, ghs.get(23), "最后一次推进到游戏小时 24");
        assertTrue(ghs.contains(1L) && ghs.contains(12L), "逐时覆盖中间时刻");
        // 秒级位置与小时派生（窄列更新）
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> hourCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), hourCap.capture(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(86400L), posCap.getValue());
        assertEquals(Long.valueOf(24L), hourCap.getValue());
    }

    /**
 * 长跑第 3 轮抓修（吞吐，验收项⑨）：可发生空间定期兜底**不得跑在引擎线程上**。
     * <p>长跑实测：该调用原为引擎线程串行执行，`growth_space_generate` 103 次/34 分钟、均值 31.5 s
     * ⇒ 每引擎小时约 10.5 真实分钟（rate=24 下 1 游戏小时仅 2.5 真实分钟）⇒ 世界只能推进到标称速率
     * 的 ~22%，流动历法时钟与引擎位置持续发散（jstack 实证 scheduling-1 阻塞在 okhttp HTTPS 读）。
     * 移入异步虚拟线程通道后：调用仍会发生（不牺牲空间新鲜度），但执行线程不是引擎线程。</p>
     */
    @Test
    void spacePeriodicRecomputeRunsOffEngineThread() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        GrowthProperties gp = new GrowthProperties();
        gp.setEnabled(true);
        ReflectionTestUtils.setField(engine, "growthProperties",
                com.holzyn.actor.testsupport.ViewFixtures.growthRuntimePort(gp));
        com.holzyn.actor.shared.port.growth.GrowthSpacePort space =
                Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthSpacePort.class);
        ReflectionTestUtils.setField(engine, "growthSpacePort", space);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> workerThread = new AtomicReference<>();
        doAnswer(inv -> {
            workerThread.set(Thread.currentThread().getName());
            done.countDown();
            return null;
        }).when(space).periodicRecompute(anyLong(), anyLong());

        Map<String, Object> r = engine.advanceProject(1L, now);

        assertEquals("advanced", r.get("status"));
        assertTrue(done.await(3, TimeUnit.SECONDS), "空间定期兜底应被触发（异步）");
        assertNotEquals(Thread.currentThread().getName(), workerThread.get(),
                "空间定期兜底不得在调用线程（引擎线程）上执行");
    }

    /**
 * 长跑第 3 轮抓修：上一轮空间兜底未跑完时不得重复堆叠触发（单飞标记）——
     * 慢生成（均值 31.5 s）若按小时边界堆叠，会同时占满虚拟线程与网关。
     */
    @Test
    void spacePeriodicRecomputeIsSingleFlight() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        GrowthProperties gp = new GrowthProperties();
        gp.setEnabled(true);
        ReflectionTestUtils.setField(engine, "growthProperties",
                com.holzyn.actor.testsupport.ViewFixtures.growthRuntimePort(gp));
        com.holzyn.actor.shared.port.growth.GrowthSpacePort space =
                Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthSpacePort.class);
        ReflectionTestUtils.setField(engine, "growthSpacePort", space);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(inv -> {
            calls.incrementAndGet();
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return null;
        }).when(space).periodicRecompute(anyLong(), anyLong());

        try {
            // 24 个游戏小时边界：首轮触发后仍阻塞，其余边界必须被单飞标记拦下
            Map<String, Object> r = engine.advanceProject(1L, now);
            assertEquals("advanced", r.get("status"));
            assertTrue(started.await(3, TimeUnit.SECONDS), "首轮空间兜底应已开始");
            assertEquals(1, calls.get(), "上一轮未完成时不得重复触发（单飞标记）");
        } finally {
            release.countDown();
        }
    }

    /**
     * 亚 tick 余数不丢失：流逝 370 游戏秒（>1 tick 300s）→ 先推进 1 个 tick（状态追平到 300），
     * 剩余 70 游戏秒由 last_game_second 保留（下次扫描惰性补偿，不丢弃——引擎位置与流动时钟几乎同步）。
     */
    @Test
    void subTickRemainderPreservedInLastGameSecond() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        // 15.417 真实秒 → 15417ms×24/1000=370 游戏秒（>1 tick 300s）
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(15).minusNanos(417_000_000L));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(0L, r.get("advancedHours"), "370 游戏秒 < 1 游戏小时");
        // 1 个整 tick（300s）被步进，状态追平到 300
        verify(npcStateService, times(1)).advance(eq(1L), eq(300L));
        // 余数 70 游戏秒保留在 last_game_second（不取整丢弃；窄列更新提交）
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(370L), posCap.getValue(), "余数保留，下次惰性补偿");
    }

    /**
 * 三周期分层（世界演化与游戏时间系统）：特殊 NPC 决策机会从「仅跨日边界 +
     * 重要度≥3」提升为「<b>每游戏小时全部角色</b>」——24 游戏小时回补 × 2 角色 = 48 次
     * AgentRuntime 决策循环（预算在门面内部门控——AI 预算用尽走程序化兜底不冻结，世界不因预算
     * 耗尽而冻结）；重要度仅决定预算内优先级（降序：高重要度角色先进入决策循环）。
     */
    @Test
    void hourlyDecisionOpportunityForAllSpecialNpcs() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(engineConfig(1, 24)));
        ActorCharacter a = character(1, 4);
        ActorCharacter b = character(2, 3);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a, b));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        // 24 游戏小时 × 2 角色 = 48 次决策机会（全部特殊 NPC 每游戏小时，不再限跨日/重要度门槛）
        ArgumentCaptor<String> refCap = ArgumentCaptor.forClass(String.class);
        verify(agentRuntime, times(48)).trigger(eq(AgentTrigger.ENGINE_TICK), refCap.capture(), any(DecisionContext.class));
        List<String> refs = refCap.getAllValues();
        // 重要度降序：每轮首个决策机会是高重要度角色 special:1（预算内优先）
        assertEquals("npc:1", refs.get(0), "每轮首个决策机会为高重要度角色");
        assertEquals("npc:2", refs.get(1), "其次低重要度角色");
        assertEquals("npc:1", refs.get(24), "下一小时又从高重要度开始");
        // 决策上下文 reason 标识「每游戏小时决策机会」
        ArgumentCaptor<DecisionContext> ctxCap = ArgumentCaptor.forClass(DecisionContext.class);
        verify(agentRuntime, atLeastOnce()).trigger(eq(AgentTrigger.ENGINE_TICK), eq("npc:1"), ctxCap.capture());
        assertEquals("世界引擎每游戏小时决策机会", ctxCap.getValue().reason());
    }

    /**
 * （世界演化与游戏时间系统）：信息包扩散挂钩——每游戏小时边界调用
     * InfoDiffusionService.diffuseProject（含长离线回补逐小时物化，Q1 用户决策）——
     * 24 游戏小时回补 → 24 次扩散调用，游戏时刻从 1×3600 递进到 24×3600。
     */
    @Test
    void hourlyDiffusionHookFiresOnHourBoundaries() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        // 24 游戏小时 × 每小时 1 次扩散 = 24 次（含跨日回补逐小时）
        ArgumentCaptor<Long> gsCap = ArgumentCaptor.forClass(Long.class);
        verify(worldTickPort, times(24)).diffuseProject(eq(1L), gsCap.capture());
        List<Long> gss = gsCap.getAllValues();
        assertEquals(24, gss.size(), "逐时 24 次扩散调用");
        assertEquals(Long.valueOf(1L * 3600L), gss.get(0), "首个游戏小时边界");
        assertEquals(Long.valueOf(24L * 3600L), gss.get(23), "最后一次推进到游戏小时 24");
    }

    /**
     * P0-02 诚实化止血 (a)：决策机会失败 → <b>决策缺失</b>（不伪造新活动文本；current_activity
     * 保持上一小时值不变），落台账 + 编年史显式「该时段无决策」，推进不阻断。
     * <p>旧行为：catch 里 programmaticUpdate 写「在驻地歇息就寝」式伪造活动 + return 1 计成功——
     * 伪造经历被下游感知/记忆/反思当真实经历吸收（审计 P0-02）。止血后：不伪造、显式留痕。</p>
     */
    @Test
    void hourlyDecisionFailureRecordsMissingWithoutFabricating() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        ActorCharacter a = character(1, 4);
        a.setLocation("城东市场");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        when(agentRuntime.trigger(any(), any(), any())).thenThrow(new RuntimeException("AI 不可用"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "决策失败不阻断推进");
        // 24 游戏小时 × 1 角色：24 次决策机会全部决策缺失
        verify(agentRuntime, times(24)).trigger(eq(AgentTrigger.ENGINE_TICK), eq("npc:1"), any(DecisionContext.class));
        verify(ledger, times(24)).recordMissing(eq(1L), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class),
                anyLong(), anyString());
        // 不可污染性：不伪造新活动文本（不写 current_activity / actor_state / 角色实体）
        verify(characterRepository, never()).save(any(ActorCharacter.class));
        assertNull(a.getCurrentActivity(), "current_activity 保持上一小时值（初始为空）不变，不伪造");
        // 显式缺失留痕：台账来源为 DECISION_MISSING（编年史由 DecisionLedgerService 内部写）
        verify(ledger, times(24)).recordMissing(eq(1L), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class),
                anyLong(), contains("AI 不可用"));
    }

    /**
     * P0-02 止血 (a) 普通 NPC 侧：决策失败不再写 actor_state（旧卡4-A 路径只在伪造兜底时触发）；
     * 决策缺失 → setActivity 零调用，current_activity 不变（读方取旧值，不出现「呆呆待着」的假活动）。
     */
    @Test
    void hourlyDecisionFailureCommonNpcNoActorStateFabrication() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        ActorCharacter a = character(10, 0);
        a.setType("common");
        a.setLocation("村口");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        when(agentRuntime.trigger(any(), any(), any())).thenThrow(new RuntimeException("AI 不可用"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);
        ReflectionTestUtils.setField(engine, "npcActivityStateService", npcActivityStateService);

        engine.advanceProject(1L, now);

        // 决策缺失 → 不伪造 → actor_state 零写入（读方保留旧值，不出现假活动）
        verify(npcActivityStateService, never()).setActivity(anyLong(), anyString(), anyString(), anyString());
        verify(ledger, times(24)).recordMissing(eq(1L), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class),
                anyLong(), anyString());
        assertNull(a.getCurrentActivity(), "common NPC 决策失败同样不伪造活动文本");
    }

    /**
     * P0-03 度量基座：每轮推进持久化预算统计（BudgetGuard 消耗不随 endTick 消失）。
     * <p>推进成功（无决策失败）后 DecisionLedgerService.persistTickStat 被调用——预算总量
     * （5）与实际消耗（0，无 trigger 消费）落 actor_world_engine_tick_stat（修「预算耗尽只在
     * 内存、endTick 即 remove」，审计 P0-03 修法 2）。</p>
     */
    @Test
    void advancePersistsTickBudgetStat() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of());
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        // 本轮 0→86400 游戏秒，预算总量 5（engineConfig(5,24)）；实际消耗不固定（跨日事件润色可能消费）
        verify(ledger, times(1)).persistTickStat(eq(1L), eq(0L), eq(86400L), eq(5), anyInt());
    }


    /**
     * 跨日事件双通道（T-4）：机制草稿 → AI 润色（预算内）→ publish(kind=world/source=engine/幂等键按日) →
     * 预算内注入最近活跃会话触发在场角色回应。
     */
    @Test
    void crossDayEventPublishesPolishesAndInjects() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(worldEventService.polishEventByAi(anyLong(), eq(1L), anyString(), anyString()))
                .thenReturn("润色标题\n润色内容");
        com.holzyn.actor.shared.dto.dialogue.ConversationView conv =
                new com.holzyn.actor.shared.dto.dialogue.ConversationView(9L, 1L, 1L, "group", null, null, null, null, 0,
                        null, "active", null, null, null, null);
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of(conv));
        when(worldEventService.findEventTarget(1L, 1L, 1L, "城东市场")).thenReturn(9L);
        when(locationRepository.locationsOf(1L))
                .thenReturn(List.of(location("城东市场"), location("王都酒馆")));

        engine.advanceProject(1L, now);

        // P5：跨日事件（含 AI 润色与路由注入）改屏障外异步 → 等异步任务落地
        engine.awaitDailyIdle(3000);

        // AI 润色以机制草稿为基础被调用
        verify(worldEventService, times(1)).polishEventByAi(eq(1L), eq(1L), contains("第1日"), anyString());
        // publish kind=world source=engine，幂等键按游戏日唯一，重要度 4（F18 进【世界大事记】）
        ArgumentCaptor<WorldEventCommand> specCap = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), specCap.capture());
        assertEquals("world", specCap.getValue().kind());
        assertEquals("engine", specCap.getValue().source());
        assertEquals("engine:1:1", specCap.getValue().sourceKey());
        assertEquals(Long.valueOf(24L), specCap.getValue().gameHour());
        assertEquals(Integer.valueOf(4), specCap.getValue().importance(), "世界事件重要度 4 以进项目级大事记");
        // 注入最近活跃会话触发在场角色回应（内容为润色结果）
        verify(worldEventService, times(1)).injectExternal(9L, 1L, "润色标题\n润色内容");
    }

    /**
     * AI 润色失败（AI 异常）→ 回退机制草稿发布（可选增强不阻断世界推进）。
     */
    @Test
    void polishFailureFallsBackToMechanismDraft() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(worldEventService.polishEventByAi(anyLong(), eq(1L), anyString(), anyString()))
                .thenThrow(new RuntimeException("AI 不可用"));
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "润色失败不阻断推进");
        // P5：跨日事件改异步 → 等异步任务落地（失败回退机制草稿仍在任务内完成）
        engine.awaitDailyIdle(3000);

        ArgumentCaptor<WorldEventCommand> specCap = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), specCap.capture());
        assertTrue(specCap.getValue().content().contains("第1日"), "回退机制草稿内容");
    }

    /**
     * 无会话项目跨日事件仅广播（publish）不注入（无对话项目也自转，L-02）。
     */
    @Test
    void crossDayEventBroadcastsWithoutConversation() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(conversationPort.conversationsOfProjectAndUser(1L, 1L)).thenReturn(List.of());
        when(worldEventService.findEventTarget(anyLong(), anyLong(), any(), any())).thenReturn(null);

        engine.advanceProject(1L, now);
        // P5：跨日事件改异步 → 等异步任务落地再断言「只广播、不注入」
        engine.awaitDailyIdle(3000);
        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), any(WorldEventCommand.class));
        verify(worldEventService, never()).injectExternal(anyLong(), anyLong(), anyString());
    }

    /**
 * 冒烟抓修守护：跨日边界的目标/日计划生成（advanceDayPlanning）与跨日事件已改
     * {@code runDailyTaskAsync} 异步——planningService.ensurePlanDay 阻塞时引擎仍立即返回推进
     * （修复前同步执行：plan_day 每角色 40~120s 串行，网关慢时实测引擎冻结 10+ 分钟，
 * 反思/世界帧等日级任务全部延后；「引擎线程同步 AI 钩子清理」同族补漏）。
     */
    @Test
    void dayCrossingPlanningRunsAsyncNotBlockingEngine() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1)); // 24 游戏小时（跨日）
        stubBase(now, c);
        // 两个特殊角色（planning_enabled=1 且非 programmatic → advanceDayPlanning 会生成日计划）
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 4)));
        com.holzyn.actor.shared.dto.character.AgentProfileView prof = com.holzyn.actor.testsupport.ViewFixtures.agent()
                .profileId(10L).agentType("special").agentRefId(1L)
                .planningEnabled(1).brainLevel("full").build();
        // planningPort.ensurePlanDay 阻塞（模拟网关慢：40~120s/次）——同步执行会卡死引擎
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        WorldEngineMindPort planning = Mockito.mock(WorldEngineMindPort.class);
        Mockito.doAnswer(inv -> {
            started.countDown();
            release.await(10, java.util.concurrent.TimeUnit.SECONDS);
            return null;
        }).when(planning).ensurePlanDay(anyLong(), anyString(), anyLong());
        ReflectionTestUtils.setField(engine, "worldEngineMindPort", planning);
        // 日计划遍历改走 CharacterQueryPort（原 findByProjectIdAndDeletedOrderByIdAsc 已不再是数据源），
        // 不桩这条端口 → profilesOfProject 返回 null → 日计划整体降级为空（测试断言不到 ensurePlanDay）
        com.holzyn.actor.shared.port.CharacterQueryPort cqp =
                Mockito.mock(com.holzyn.actor.shared.port.CharacterQueryPort.class);
        when(cqp.profilesOfProject(1L)).thenReturn(List.of(
                com.holzyn.actor.testsupport.ViewFixtures.npc(1L, "甲"),
                com.holzyn.actor.testsupport.ViewFixtures.npc(2L, "乙")));
        // 规划开关的权威读面也已换到端口（brainOf），不再经 brainProfileService.resolveByRef
        com.holzyn.actor.shared.dto.character.CharacterBrainView brain =
                new com.holzyn.actor.shared.dto.character.CharacterBrainView("full", "default", true, null, false);
        when(cqp.brainOf(1L)).thenReturn(brain);
        when(cqp.brainOf(2L)).thenReturn(brain);
        ReflectionTestUtils.setField(engine, "characterQueryPort", cqp);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        long t0 = System.currentTimeMillis();
        Map<String, Object> r = engine.advanceProject(1L, now);
        long elapsed = System.currentTimeMillis() - t0;
        assertEquals("advanced", r.get("status"));
        assertTrue(started.await(2, java.util.concurrent.TimeUnit.SECONDS), "异步日计划任务已启动");
        assertTrue(elapsed < 5_000, "引擎立即返回（异步派发，不等待阻塞的 plan_day），实际 " + elapsed + "ms");
        release.countDown();
        engine.awaitDailyIdle(3000);
        // 异步任务落地：两个角色各生成一次日计划
        verify(planning, times(2)).ensurePlanDay(eq(1L), anyString(), anyLong());
    }

    /**
     * P5 完成判据的守护：<b>AI 挂在半路时，世界 tick 不等待</b>。
     *
     * <p><b>为什么要这条用例</b>：路线图 P5 的判据是「模拟 15s 延迟下 1 游戏日时间精确」。
     * 跨日世界事件是 tick 线程上<b>最后一处</b>同步 AI（润色 + 注入在场会话）——把它的润色桩
     * 阻塞住，如果引擎还在等它，`advanceProject` 就会卡住；改异步之后引擎必须立刻返回，
     * 事件在润色完成后由异步线程发布。</p>
     *
     * <p><b>为什么先断言「还没发布」</b>：如果实现悄悄退回同步（或有人在事件里加了 flush），
     * 「引擎立即返回」这条仍可能通过（异步恰好很快跑完），但「发布时刻晚于 advance」不会。
     * 三个断言合起来才能区分「真异步」与「假异步」。</p>
     */
    @Test
    void crossDayEventDoesNotBlockEngineWhileAiInFlight() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1)); // 24 游戏小时（跨日）
        stubBase(now, c);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Mockito.doAnswer(inv -> {
            started.countDown();
            release.await(10, java.util.concurrent.TimeUnit.SECONDS);
            return "润色标题\n润色内容";
        }).when(worldEventService).polishEventByAi(anyLong(), eq(1L), anyString(), anyString());

        long t0 = System.currentTimeMillis();
        Map<String, Object> r = engine.advanceProject(1L, now);
        long elapsed = System.currentTimeMillis() - t0;

        assertEquals("advanced", r.get("status"));
        assertTrue(started.await(2, java.util.concurrent.TimeUnit.SECONDS), "AI 润色已在异步线程启动");
        assertTrue(elapsed < 5_000, "引擎不等待 AI 润色（实际 " + elapsed + "ms）");
        // 润色仍被阻塞 → 事件尚未发布（真异步：发布发生在 advance 返回之后）
        verify(worldEventBus, never()).publish(anyLong(), eq(1L), any(WorldEventCommand.class));
        release.countDown();
        engine.awaitDailyIdle(3000);
        verify(worldEventBus, times(1)).publish(anyLong(), eq(1L), any(WorldEventCommand.class));
    }

    /**
     * 特殊角色 AI 行动的感知用引擎推进到的游戏时刻（统一时间口径，修 L-07/C-2）。
 * <p>：每游戏小时一次决策机会——24 游戏小时回补 → 24 次 ENGINE_TICK。
 * <p>预热口径：每小时的决策在「下一小时边界 − 提前量 15 游戏分钟」的
     * tick 触发预热（感知=预热触发 tick 时刻）——hour 24 档的决策在 23:45（=85500 游戏秒）预热，
     * 感知/决策上下文 gameSecond = 85500（而非旧口径的 24×3600=86400 整点）。</p>
     */
    @Test
    void aiActionPerceptionUsesEngineGameHour() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        ActorCharacter a = character(1, 4);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");

        engine.advanceProject(1L, now);

        // 每游戏小时一次决策机会（24 小时 → 24 次 ENGINE_TICK，预热去重后每角色每小时恰好 1 次）
        ArgumentCaptor<DecisionContext> ctxCap = ArgumentCaptor.forClass(DecisionContext.class);
        verify(agentRuntime, times(24)).trigger(eq(AgentTrigger.ENGINE_TICK), eq("npc:1"), ctxCap.capture());
        List<DecisionContext> ctxs = ctxCap.getAllValues();
        // 预热口径：hour 24 档决策在 23:45（=85500 游戏秒）预热触发 → gameSecond=85500
        assertEquals(Long.valueOf(85500L), ctxs.get(23).gameSecond(),
                "R1 预热口径：hour 24 档决策的感知时刻 = 预热触发 tick（23:45=85500），非整点 86400");
        assertEquals("【当前所见】测试感知", ctxs.get(23).situation());
        // 感知构建 24 次，最后一次 gameSecond=85500（统一时间口径 + 预热口径）
        ArgumentCaptor<Long> gs = ArgumentCaptor.forClass(Long.class);
        verify(perceptionService, times(24)).buildPerceptionText(eq(1L), eq("npc:1"), gs.capture());
        assertEquals(Long.valueOf(85500L), gs.getAllValues().get(23));
    }

    /** 构造地点实体 */
    private com.holzyn.actor.shared.dto.world.WorldLocationView location(String name) {
        return new com.holzyn.actor.shared.dto.world.WorldLocationView(1L, name, null, null, null, null,
                null, null, null, null);
    }

    /**
     * 引擎配置懒创建：无 actor_world_engine 行时按缺省预算/步长建行（每项目唯一）。
     */
    @Test
    void engineConfigLazilyCreated() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusMinutes(30));
        stubBase(now, c);
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.empty());
        when(engineRepository.save(any(ActorWorldEngine.class))).thenAnswer(inv -> inv.getArgument(0));

        engine.advanceProject(1L, now);

        ArgumentCaptor<ActorWorldEngine> cap = ArgumentCaptor.forClass(ActorWorldEngine.class);
        verify(engineRepository).save(cap.capture());
        assertEquals(1L, cap.getValue().getProjectId());
        assertEquals(Integer.valueOf(5), cap.getValue().getBudgetPerTick());
        assertEquals(Integer.valueOf(24), cap.getValue().getMaxStepHours());
        assertNotNull(cap.getValue().getLastAiBudgetResetAt());
    }

    /**
     * 推进结果 Map 字段完整（status/advancedHours/gameHour/actions/crowds/events/aiCalls/summary）。
     */
    @Test
    void advanceResultFields() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusMinutes(30));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertNotNull(r.get("status"));
        assertNotNull(r.get("advancedHours"));
        assertNotNull(r.get("gameHour"));
        assertNotNull(r.get("summary"));
        assertTrue(r.containsKey("actions") && r.containsKey("crowds") && r.containsKey("events")
                && r.containsKey("aiCalls"));
    }

    /**
     * The advance summary is persisted in the clock row and shown to the user, so it follows the
     * world's content language. Chinese worlds keep the historical wording untouched.
     */
    @Test
    void advanceSummaryFollowsWorldLanguage() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        stubBase(now, clock(0, 0, 1, now.minusMinutes(30)));

        when(worldSettingPort.contentLanguage(anyLong()))
                .thenReturn(com.holzyn.actor.shared.view.ContentLanguage.EN_US);
        String english = String.valueOf(engine.advanceProject(1L, now).get("summary"));

        when(worldSettingPort.contentLanguage(anyLong()))
                .thenReturn(com.holzyn.actor.shared.view.ContentLanguage.ZH_CN);
        String chinese = String.valueOf(engine.advanceProject(1L, now).get("summary"));

        assertTrue(english.startsWith("World advanced to "), "英文世界的推进摘要用英文：" + english);
        assertFalse(english.contains("角色行动"), "英文摘要不得混入中文：" + english);
        assertTrue(chinese.startsWith("游戏推进至"), "中文世界的推进摘要保持原样：" + chinese);
        assertFalse(chinese.contains("World advanced"), "中文摘要不得混入英文：" + chinese);
    }

    // ==================== D4 F12 无玩家群聊接线 ====================

    /**
     * F12 概率闲聊：standard 模式每游戏小时触发概率检查（预算门控在服务内部）；
 * 跨日世界事件照常发布——事件回应轮自 B 层起由 AutonomousChatEventSubscriber
     * 订阅事件总线统一触发，引擎不再直挂（防同事件双触发），故此处只锁定「事件已进总线」。
     */
    @Test
    void standardModeTriggersProbabilityChatPerHour() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1)); // 24 游戏小时（跨日）
        stubBase(now, c);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        engine.advanceProject(1L, now);

        // 逐游戏小时概率检查（24 小时 → 24 次调用，mock 至少验证调用过； 改异步入口）
        verify(autonomousChatService, atLeastOnce()).triggerProbabilityAsync(
                any(com.holzyn.actor.shared.dto.project.ProjectView.class), anyLong());
        // P5：跨日事件改屏障外异步 → 等异步任务落地
        engine.awaitDailyIdle(3000);
        // 跨日世界事件已发布（kind=world）——供 AutonomousChatEventSubscriber 触发所在地点回应轮
        ArgumentCaptor<WorldEventCommand> specCap = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), specCap.capture());
        assertTrue(specCap.getAllValues().stream().anyMatch(s -> "world".equals(s.kind())),
                "跨日世界事件已进事件总线（回应轮由订阅者接线）");
    }

    /**
     * F12 minimal 模式：不触发概率闲聊（省钱优先）；跨日世界事件照常发布
     * （事件回应轮链路与 minimal 无关——B 层起由订阅者统一接线，minimal 亦保留）。
     */
    @Test
    void minimalModeSkipsProbabilityChatButKeepsWorldEventPublish() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(minimalEngineConfig(24)));
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        engine.advanceProject(1L, now);

        verify(autonomousChatService, never()).triggerProbabilityAsync(
                any(com.holzyn.actor.shared.dto.project.ProjectView.class), anyLong());
        // P5：跨日事件改屏障外异步 → 等异步任务落地
        engine.awaitDailyIdle(3000);
        // 跨日事件照常发布（minimal 不拦事件；回应轮由订阅者按自身配置处理）
        ArgumentCaptor<WorldEventCommand> specCap = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(worldEventBus, atLeastOnce()).publish(anyLong(), eq(1L), specCap.capture());
        assertTrue(specCap.getAllValues().stream().anyMatch(s -> "world".equals(s.kind())),
                "minimal 下跨日世界事件仍发布");
    }

    /**
     * F12 总开关关闭：引擎不触发概率闲聊（事件回应轮的触发权已移交订阅者，
     * 其总开关口径由 AutonomousChatEventSubscriberTest 覆盖）。
     */
    @Test
    void autonomousChatDisabledWhenSwitchOff() {
        ReflectionTestUtils.setField(engine, "autonomousChatEnabled", false);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(location("城东市场")));

        engine.advanceProject(1L, now);

        verify(autonomousChatService, never()).triggerProbabilityAsync(any(), anyLong());
    }

    /** 构造 minimal 引擎配置（run_mode=minimal） */
    private ActorWorldEngine minimalEngineConfig(int maxStep) {
        ActorWorldEngine e = engineConfig(5, maxStep);
        e.setRunMode("minimal");
        return e;
    }

    // ==================== 实时决策激活闸门（默认关；未激活世界暂停） ====================

    /**
     * 实时决策未激活（默认关）→ 引擎跳过推进（等同 world_running=0 语义，不耗 AI）；
     * 手动推进 force=true 绕过闸门仍可推进（用户显式操作）。
     */
    @Test
    void realtimeDecisionInactiveSkipsAdvance() {
        DecisionActivationPort activationService = Mockito.mock(DecisionActivationPort.class);
        ReflectionTestUtils.setField(engine, "decisionActivationPort", activationService);
        when(activationService.isActive(1L)).thenReturn(false);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("stopped", r.get("status"), "未激活 → 世界暂停（等同 world_running=0）");
        assertTrue(String.valueOf(r.get("summary")).contains("实时决策未激活"), "摘要说明未激活原因");
        verify(agentRuntime, never()).trigger(any(), any(), any());
        // P0-6 配套：跳过的路径也不得写窄列更新（时钟一行都不动）
        verify(clockRepository, never()).updateEnginePosition(anyLong(), anyLong(), anyLong(), any(), anyLong(), anyLong(), any());
        verify(clockRepository, never()).updateEngineBase(anyLong(), any());
    }

    /**
     * 实时决策已激活 → 正常推进（打开沙盘/演化页或手动常开后的行为）。
     */
    @Test
    void realtimeDecisionActiveAdvances() {
        DecisionActivationPort activationService = Mockito.mock(DecisionActivationPort.class);
        ReflectionTestUtils.setField(engine, "decisionActivationPort", activationService);
        when(activationService.isActive(1L)).thenReturn(true);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "已激活 → 正常推进");
    }

    /**
     * 手动推进（force=true）绕过激活闸门：未激活项目仍可手动推进（用户显式操作，非后台自动输出）。
     */
    @Test
    void realtimeDecisionInactiveButForceAdvances() {
        DecisionActivationPort activationService = Mockito.mock(DecisionActivationPort.class);
        ReflectionTestUtils.setField(engine, "decisionActivationPort", activationService);
        when(activationService.isActive(1L)).thenReturn(false);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProjectForce(1L, true);
        assertEquals("advanced", r.get("status"), "手动强制推进绕过激活闸门");
    }

    // ====================.5 微层接线：AI 强度档位预算折算（静态纯逻辑） ====================

    /** 构造档位闸门（mock 引擎行）。 */
    private com.holzyn.actor.shared.port.ai.AiIntensityPort gateOf(String level) {
        com.holzyn.actor.shared.port.ai.AiIntensityPort port =
                Mockito.mock(com.holzyn.actor.shared.port.ai.AiIntensityPort.class);
        when(port.intensityOf(1L)).thenReturn(AiIntensityPort.normalize(level));
        when(port.isMax(1L)).thenAnswer(inv -> AiIntensityPort.MAX.equals(port.intensityOf(1L)));
        when(port.isLight(1L)).thenAnswer(inv -> AiIntensityPort.LIGHT.equals(port.intensityOf(1L)));
        when(port.allowsAi(1L)).thenAnswer(inv -> !AiIntensityPort.PROGRAMMATIC.equals(port.intensityOf(1L)));
        return port;
    }

    @Test
    void intensityBudgetByLevel() {
        // programmatic → 0（全程序化）
        assertEquals(0, WorldEngine.intensityBudget(5, gateOf("programmatic"), 1L));
        // light → ceil(5×0.5)=3；奇数原值 3 → ceil(1.5)=2；原值 1 → 至少 1
        assertEquals(3, WorldEngine.intensityBudget(5, gateOf("light"), 1L));
        assertEquals(2, WorldEngine.intensityBudget(3, gateOf("light"), 1L));
        assertEquals(1, WorldEngine.intensityBudget(1, gateOf("light"), 1L));
        // max → Int.MAX（全 AI 必调无预算）
        assertEquals(Integer.MAX_VALUE, WorldEngine.intensityBudget(5, gateOf("max"), 1L));
        // full / 未知档 → 原值
        assertEquals(5, WorldEngine.intensityBudget(5, gateOf("full"), 1L));
        assertEquals(5, WorldEngine.intensityBudget(5, gateOf("unknown"), 1L));
        // 未装配 / 无项目 → 原值
        assertEquals(7, WorldEngine.intensityBudget(7, null, 1L));
        assertEquals(7, WorldEngine.intensityBudget(7, gateOf("max"), null));
    }

    /**
 * 冒烟抓修（真实生产缺陷）：推进结束后预算窗口必须关闭（endTick）——
     * 原实现窗口泄漏导致暂停期手动/干预行动恒程序化兜底；修复后推进结束 budgetTotal=-1（无窗口）。
     */
    @Test
    void budgetWindowClosedAfterAdvance() {
        DecisionActivationPort activationService = Mockito.mock(DecisionActivationPort.class);
        ReflectionTestUtils.setField(engine, "decisionActivationPort", activationService);
        when(activationService.isActive(1L)).thenReturn(true);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "应正常推进");
        assertEquals(-1, budgetGuard.budgetTotal(1L), "推进结束后预算窗口应关闭（无泄漏）");
        // idle 路径（无流逝）同样关闭窗口
        LocalDateTime now2 = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c2 = clock(0, 0, 1, now2);
        stubBase(now2, c2);
        engine.advanceProject(1L, now2);
        assertEquals(-1, budgetGuard.budgetTotal(1L), "idle 路径同样关闭窗口");
    }

    // ==================== tick 屏障接线（O6 G1a 阶段⑤） ====================

    /**
     * 屏障必须完整包住每个感知 tick：beginTick →（派发排队刺激）→ awaitQuiescence → endTick，
     * <b>包括没有小时级钩子的 tick</b>。
     *
     * <p>为什么这是关键回归点：② 主决策周期里有 `hour == lastHour` 的 `continue`——若屏障收尾写在
     * tick 体末尾而不是 finally，这些 tick 会漏掉 endTick，屏障 epoch 残留（epoch&gt;0 且
     * barrierPassed=true）→ 之后所有刺激永久排队、NPC 再也不反应（世界看着在跑，人却死了）。</p>
     */
    @Test
    void barrierWrapsEveryTickIncludingContinueTicks() {
        RecordingBarrier barrier = new RecordingBarrier();
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        // 150 真实秒 × rate=24 = 3600 游戏秒 = 1 游戏小时 = 12 个 5 游戏分钟 tick
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(12, barrier.count("begin"), "12 个 tick 各开一次屏障");
        assertEquals(12, barrier.count("drain"), "每个 tick 的派发相都尝试取出排队刺激");
        assertEquals(12, barrier.count("await"), "12 个 tick 各等一次（含 11 个无小时钩子的 continue tick）");
        assertEquals(12, barrier.count("end"), "12 个 tick 各收尾一次（continue 路径也必须收尾）");
        // 首个 tick（s=300，未跨小时 → continue）的完整序列
        assertEquals(List.of("begin", "drain", "await", "end"), barrier.calls.subList(0, 4),
                "无小时钩子的 tick 也必须 begin→drain→await→end 全序闭合");
    }

    /**
     * 刺激排队相的派发：上一 tick「屏障已过」之后入队的刺激，在下一 tick 的派发相执行（恰好一次）。
     */
    @Test
    void deferredStimulusIsRedispatchedOnNextTick() {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        // 模拟「屏障已过之后到达的刺激」：先有活动 tick 让队列存在，入队后 tick 结束（引擎停）
        barrier.beginTick(1L);
        java.util.concurrent.atomic.AtomicInteger fired = new java.util.concurrent.atomic.AtomicInteger();
        barrier.defer(1L, fired::incrementAndGet);
        barrier.endTick(1L);

        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        assertEquals(1, fired.get(), "排队刺激在下一 tick 的派发相执行（恰好一次）");
    }

    /**
     * 屏障模式下的回补封顶：单轮推进最多 maxCatchUpTicks 个 tick（时钟宁可走慢，也不快进雪崩）——
     * 10 真实小时的回补（rate=24 → 240 游戏小时）本轮只推进 2 tick=600 游戏秒，
     * 剩余量留给下一轮扫描（last_engine_run_at 已推进，不会重复补）。
     */
    @Test
    void backlogClampLimitsTicksPerRound() {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "maxCatchUpTicks", 2);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(10));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(600L), posCap.getValue(),
                "单轮推进收敛到 2 tick=600 游戏秒（不快进补完整 240 游戏小时）");
        verify(npcStateService, times(2)).advance(eq(1L), anyLong());
        verify(agentRuntime, never()).trigger(any(), any(), any());
    }

    // ==================== P0-01 根治：tick 任务队列（世界时间不得静默丢弃） ====================

    /**
     * P0-01 根治核心：被封顶截掉的游戏秒<b>显式留在授权前沿（tick 队列）里</b>，而非无条件推进基准到 now、
     * 也不靠「基准+已消费量」的隐式累加器。
     * 10 真实小时回补（rate=24 → 864000 游戏秒），屏障封顶 2 tick=600 游戏秒：
     * 推进位置=600，授权前沿=864000（未消费的 863400 游戏秒全部在队列里，下一轮起逐轮消费）；
     * 生产者锚点=now（墙钟时刻被本次授权消费干净，不再把余量藏在基准差值里）。
     * 若按 P0-01 缺陷现场（基准=now、余量丢弃），863400 游戏秒将永久丢失。
     */
    @Test
    void advanceKeepsUnconsumedTimeInQueueFrontier() {
        ReflectionTestUtils.setField(engine, "tickQueueCapacityGameSeconds", 1_000_000L); // 容量放大，聚焦「不丢时间」
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "maxCatchUpTicks", 2);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(10));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> frontCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> dropCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<LocalDateTime> baseCap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), baseCap.capture(),
                frontCap.capture(), dropCap.capture(), any());
        assertEquals(Long.valueOf(600L), posCap.getValue(), "本轮消费 2 tick=600 游戏秒");
        assertEquals(Long.valueOf(864000L), frontCap.getValue(),
                "授权前沿=全部流逝（未消费的 863400 游戏秒显式留在队列，不静默丢弃）");
        assertEquals(Long.valueOf(0L), dropCap.getValue(), "容量内：零丢弃");
        assertEquals(now, baseCap.getValue(), "生产者锚点=now（墙钟时刻被本次授权消费干净，无截断残差）");
        // 可观测：当前积压被显式记录（非静默丢弃）
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertNotNull(m, "时间回补统计应可查询");
        assertEquals(Long.valueOf(863400L), m.get("currentBacklogGameSeconds"),
                "当前积压 = 864000 − 600 = 863400 游戏秒（= 授权前沿 − 已消费位置）");
        assertEquals(Long.valueOf(863400L), m.get("peakBacklogGameSeconds"), "峰值积压=首轮积压");
        assertEquals(Long.valueOf(0L), m.get("droppedGameSeconds"), "容量内：显式丢弃累计为 0");
    }

    /**
     * P0-01 验收标准 1：多轮收敛——单轮被屏障封顶（24 tick=7200 游戏秒）后，
     * 未消费的 tick 显式留在授权前沿，后续轮次从队列逐轮消费，最终 last_game_second 收敛到
     * 起始 + elapsed（无丢失）。elapsed=21600（rate=24，锚点=now−900 真实秒），三轮后恰追到 21600。
     */
    @Test
    void backlogCarriedToNextRoundUntilConverged() {
        TickBarrier barrier = new TickBarrier(); // 默认 maxCatchUpTicks=24 → 7200 游戏秒/轮
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        long totalElapsed = 21600L;

        // 第 1 轮：生产 21600 → 队列；消费 7200；已消费位置=7200、授权前沿=21600、锚点=now
        ActorWorldClock c1 = clock(0, 0, 1, now.minusSeconds(900));
        stubBase(now, c1);
        Map<String, Object> r1 = engine.advanceProject(1L, now);
        assertEquals("advanced", r1.get("status"));
        ArgumentCaptor<Long> posCap1 = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> frontCap1 = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<LocalDateTime> baseCap1 = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap1.capture(), anyLong(), baseCap1.capture(),
                frontCap1.capture(), anyLong(), any());
        assertEquals(Long.valueOf(7200L), posCap1.getValue(), "第 1 轮消费 24 tick=7200 游戏秒");
        assertEquals(Long.valueOf(21600L), frontCap1.getValue(), "授权前沿=全部流逝（余量 14400 留在队列）");
        assertEquals(now, baseCap1.getValue(), "生产者锚点=now");
        Mockito.clearInvocations(clockRepository);

        // 第 2 轮：无新流逝（锚点=now 且 now 不变）→ 队列 14400，消费 7200 → 已消费位置=14400
        ActorWorldClock c2 = clockWithQueue(7200, 21600, 0L, now);
        stubBase(now, c2);
        Map<String, Object> r2 = engine.advanceProject(1L, now);
        assertEquals("advanced", r2.get("status"));
        ArgumentCaptor<Long> posCap2 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap2.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(14400L), posCap2.getValue(), "第 2 轮消费 7200 → 14400");
        Mockito.clearInvocations(clockRepository);

        // 第 3 轮：队列 7200，消费 7200 → 21600（追平），本轮积压=0
        ActorWorldClock c3 = clockWithQueue(14400, 21600, 0L, now);
        stubBase(now, c3);
        Map<String, Object> r3 = engine.advanceProject(1L, now);
        assertEquals("advanced", r3.get("status"));
        ArgumentCaptor<Long> posCap3 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap3.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(totalElapsed), posCap3.getValue(),
                "三轮后引擎位置收敛到 起始+elapsed（世界时间不再被静默丢弃）");

        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertNotNull(m);
        assertEquals(Long.valueOf(0L), m.get("currentBacklogGameSeconds"), "追平后积压为 0");
        assertEquals(Long.valueOf(14400L), m.get("peakBacklogGameSeconds"), "峰值积压=第 1 轮 14400");
        assertEquals(Long.valueOf(2L), m.get("deferredRounds"), "第 1、2 轮有积压，第 3 轮追平");
        assertEquals(Long.valueOf(0L), m.get("droppedGameSeconds"), "容量内：零丢弃");
    }

    /**
     * P0-01 验收标准 2：长循环追平——1 真实小时（rate=24 → 86400 游戏秒）回补，
     * 每轮仅消费 2 tick=600 游戏秒（maxCatchUpTicks=2），连续多轮从队列消费直到追平，
     * 断言最终引擎位置收敛到 起始 + elapsed 且无任何显式丢弃（100+ 轮后无时间丢失）。
     */
    @Test
    void backlogDrainsOverManyRoundsWithoutDroppingTime() {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "maxCatchUpTicks", 2);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        long totalElapsed = 86400L; // 1 真实小时 × rate=24

        long pos = 0L;
        long frontier = 0L; // 第 1 轮起：生产 86400 后固定为 86400（后续轮次无新流逝）
        LocalDateTime anchor = now.minusSeconds(3600);
        long currentBacklog = -1L;
        long lastDropped = -1L;
        int round = 0;
        for (; round < 300; round++) {
            ActorWorldClock c = clockWithQueue(pos, frontier, 0L, anchor);
            stubBase(now, c);
            Map<String, Object> r = engine.advanceProject(1L, now);
            assertEquals("advanced", r.get("status"), "第 " + (round + 1) + " 轮应推进");
            ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
            ArgumentCaptor<Long> frontCap = ArgumentCaptor.forClass(Long.class);
            ArgumentCaptor<Long> dropCap = ArgumentCaptor.forClass(Long.class);
            verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(),
                    frontCap.capture(), dropCap.capture(), any());
            pos = posCap.getValue();
            frontier = frontCap.getValue();
            lastDropped = dropCap.getValue();
            anchor = now; // 第 1 轮后生产者锚点=now（now 固定 → 后续无新流逝，仅消费队列）
            currentBacklog = (Long) engine.timeBacklogSnapshot(1L).get("currentBacklogGameSeconds");
            if (pos == totalElapsed && currentBacklog == 0L) {
                break;
            }
            Mockito.clearInvocations(clockRepository);
        }
        assertTrue(round > 1 && round < 300, "应在有限轮次内追平，实际轮数=" + (round + 1));
        assertEquals(totalElapsed, pos, "引擎位置最终收敛到 起始+elapsed（所有游戏秒都被消费，无静默丢弃）");
        assertEquals(0L, currentBacklog, "追平后积压为 0");
        assertEquals(0L, lastDropped, "容量内：全程零显式丢弃");
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertTrue((Long) m.get("deferredRounds") > 1, "多轮积压后才追平，deferredRounds=" + m.get("deferredRounds"));
        assertEquals(Long.valueOf(85800L), m.get("peakBacklogGameSeconds"),
                "峰值积压=首轮 86400−600=85800 游戏秒（初始缺口，此后单调回落）");
    }

    /**
     * 未封顶路径语义保持：无屏障时（单轮消费上限=maxStep 86400 游戏秒），3600 游戏秒一次性全部消费——
     * 生产者锚点=now、积压=0、丢弃=0，与原正常推进语义等价；根治只改变被封顶时的行为（余量进队列）。
     */
    @Test
    void advanceUncappedDrainsFullyLeavesNoBacklog() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150)); // 150 真实秒×24=3600 游戏秒
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<LocalDateTime> baseCap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), baseCap.capture(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(3600L), posCap.getValue(), "未封顶：3600 游戏秒全部消费");
        assertEquals(now, baseCap.getValue(), "生产者锚点=now（墙钟时刻被本次授权消费干净）");
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertEquals(Long.valueOf(0L), m.get("currentBacklogGameSeconds"), "未封顶且全部消费 → 积压为 0");
        assertEquals(Long.valueOf(0L), m.get("droppedGameSeconds"), "未封顶且全部消费 → 丢弃为 0");
    }

    /**
     * 亚 tick 累计显式落库：不足一个 tick（elapsed=24 < 300 游戏秒）时状态=pending，
     * 但流逝不再丢失——授权前沿推进 24 并落库（updateEngineFrontier）、锚点刷新为 now，
     * 下一轮扫描从队列继续累计（任意 rate 都能自洽，慢速率表现为 tick 更稀疏而非丢时间）。
     */
    @Test
    void subTickElapsedPersistsInQueueFrontierNotLost() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(1)); // 1 真实秒×24=24 游戏秒 < 300
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("pending", r.get("status"), "不足一个 tick → pending（不空转）");
        verify(clockRepository).updateEngineFrontier(eq(1L), eq(24L), eq(now));
        verify(clockRepository, never()).updateEnginePosition(anyLong(), anyLong(), anyLong(), any(), anyLong(), anyLong(), any());
        verify(npcStateService, never()).advance(anyLong(), anyLong());
        // 亚 tick 余量已进队列（frontier=24），不因本 pending 轮而丢失
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertNotNull(m);
        assertEquals(Long.valueOf(24L), m.get("currentBacklogGameSeconds"), "亚 tick 余量显式留在队列");
    }

    /**
     * 容量溢出：授权前沿不得超过「已消费位置 + 容量」——超出部分显式计入 droppedGameSeconds
     * （显式丢弃并记录，WARN 可追溯），容量内的部分仍全部消费，世界不静默丢时间也不无限膨胀队列。
     * 2 真实小时回补（rate=24 → 172800 游戏秒），容量=3600：丢弃 169200，前沿=3600，全部消费。
     */
    @Test
    void capacityOverflowDropsAndRecordsExplicitly() {
        ReflectionTestUtils.setField(engine, "tickQueueCapacityGameSeconds", 3600L);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(2));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> frontCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> dropCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(),
                frontCap.capture(), dropCap.capture(), any());
        assertEquals(Long.valueOf(3600L), posCap.getValue(), "容量内的部分全部消费");
        assertEquals(Long.valueOf(3600L), frontCap.getValue(), "前沿被钳制到 已消费位置+容量");
        assertEquals(Long.valueOf(169200L), dropCap.getValue(), "超出容量部分显式丢弃并记录（172800−3600）");
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertEquals(Long.valueOf(169200L), m.get("droppedGameSeconds"), "显式丢弃累计落库口径一致");
        assertEquals(Long.valueOf(0L), m.get("currentBacklogGameSeconds"), "容量内已全部消费 → 积压 0");
        assertEquals(Long.valueOf(3600L), m.get("committedGameSecond"), "已消费位置快照");
    }

    /**
     * 稳态产销：每扫描轮墙钟生产恰好一个 tick（12.5 真实秒 × rate=24 = 300 游戏秒），
     * 世界每轮消费一个 tick——锚点=now 的 producer 语义保证亚秒残差不累积（now 每次前移）。
     */
    @Test
    void steadyStateProducesAndConsumesOneTickPerScan() {
        LocalDateTime now1 = LocalDateTime.of(2026, 8, 21, 12, 0);
        LocalDateTime now2 = now1.plusSeconds(12).plusNanos(500_000_000L); // +12.5 真实秒

        // 第 1 轮：锚点=now1−12.5s → 生产 300，消费 300
        ActorWorldClock c1 = clock(0, 0, 1, now1.minusSeconds(12).minusNanos(500_000_000L));
        stubBase(now1, c1);
        Map<String, Object> r1 = engine.advanceProject(1L, now1);
        assertEquals("advanced", r1.get("status"));
        ArgumentCaptor<Long> posCap1 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap1.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(300L), posCap1.getValue(), "第 1 轮消费 1 tick=300 游戏秒");
        Mockito.clearInvocations(clockRepository);

        // 第 2 轮：锚点=now1（上轮落库）→ 生产 300（now2−now1），消费 300 → 600
        ActorWorldClock c2 = clockWithQueue(300, 300, 0L, now1);
        stubBase(now2, c2);
        Map<String, Object> r2 = engine.advanceProject(1L, now2);
        assertEquals("advanced", r2.get("status"));
        ArgumentCaptor<Long> posCap2 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap2.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(600L), posCap2.getValue(), "第 2 轮消费 300 → 600（稳态每轮 1 tick）");
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertEquals(Long.valueOf(0L), m.get("currentBacklogGameSeconds"), "稳态：每轮产销平衡，积压恒 0");
        assertEquals(Long.valueOf(0L), m.get("droppedGameSeconds"), "稳态：零丢弃");
    }

    /**
     * 重启重建：授权前沿/丢弃量持久化在时钟行——重启后引擎直接从持久化状态继续，
     * 队列积压（frontier−committed）逐轮消费，不依赖墙钟差重算、不重复消费（无 double-simulate）。
     */
    @Test
    void restartReconstructsQueueFromPersistedFrontier() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        // 模拟重启中间态：已消费 3600、授权前沿 7200、显式丢弃 1200、锚点=重启时刻
        ActorWorldClock c = clockWithQueue(3600, 7200, 1200L, now);
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> dropCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(), anyLong(),
                dropCap.capture(), any());
        assertEquals(Long.valueOf(7200L), posCap.getValue(), "重启后从持久化队列继续：3600→7200（不重复、不丢）");
        assertEquals(Long.valueOf(1200L), dropCap.getValue(), "显式丢弃累计跨重启保持");
        // 3600 游戏秒 = 12 tick：恰消费一次（无 double-simulate）
        verify(npcStateService, times(12)).advance(eq(1L), anyLong());
        Map<String, Object> m = engine.timeBacklogSnapshot(1L);
        assertEquals(Long.valueOf(0L), m.get("currentBacklogGameSeconds"), "队列追平 → 积压 0");
    }

    /**
     * 外部时钟（Unity）路径同队列模型：上报目标推进授权前沿，本轮按上限消费；
     * 未消费余量留在队列（不再依赖 Unity 重新上报才自愈）；超长拨钟同样按容量显式丢弃并记录。
     */
    @Test
    void externalClockReportFeedsQueueAndConverges() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now);
        stubBase(now, c);

        // 目标 1800：前沿=1800，消费 1800（< 单轮上限）→ 追平
        Map<String, Object> r1 = engine.advanceProjectExternal(1L, 1800L);
        assertEquals("advanced", r1.get("status"));
        ArgumentCaptor<Long> posCap1 = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> frontCap1 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap1.capture(), anyLong(), any(),
                frontCap1.capture(), anyLong(), any());
        assertEquals(Long.valueOf(1800L), posCap1.getValue(), "外部目标 1800 全部消费");
        assertEquals(Long.valueOf(1800L), frontCap1.getValue(), "授权前沿=上报目标");
        Mockito.clearInvocations(clockRepository);

        // 目标 2700：已消费 1800 → 前沿 2700，消费 900
        ActorWorldClock c2 = clockWithQueue(1800, 1800, 0L, now);
        stubBase(now, c2);
        Map<String, Object> r2 = engine.advanceProjectExternal(1L, 2700L);
        assertEquals("advanced", r2.get("status"));
        ArgumentCaptor<Long> posCap2 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap2.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(2700L), posCap2.getValue(), "增量 900 消费 → 2700");
        Mockito.clearInvocations(clockRepository);

        // 超长拨钟（目标 1_000_000）＋容量 3600：显式丢弃并记录
        ReflectionTestUtils.setField(engine, "tickQueueCapacityGameSeconds", 3600L);
        ActorWorldClock c3 = clockWithQueue(2700, 2700, 0L, now);
        stubBase(now, c3);
        Map<String, Object> r3 = engine.advanceProjectExternal(1L, 1_000_000L);
        assertEquals("advanced", r3.get("status"));
        ArgumentCaptor<Long> posCap3 = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> frontCap3 = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> dropCap3 = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap3.capture(), anyLong(), any(),
                frontCap3.capture(), dropCap3.capture(), any());
        assertEquals(Long.valueOf(6300L), posCap3.getValue(), "前沿钳制到 2700+3600，容量内全部消费");
        assertEquals(Long.valueOf(6300L), frontCap3.getValue(), "授权前沿=已消费位置+容量");
        assertEquals(Long.valueOf(993700L), dropCap3.getValue(), "超出容量部分显式丢弃（1_000_000−6300）");
    }

    /**
     * 超时放行：屏障等待超时（在途 AI 链超过 max-wait-ms）时世界照常推进，并在摘要里留下可观测痕迹
     * ——「观测数据不得反噬业务」在引擎层的落点。
     */
    @Test
    void barrierTimeoutStillAdvancesWorld() {
        TickBarrier timeoutBarrier = new TickBarrier() {
            @Override
            public AwaitResult awaitQuiescence(Long projectId) {
                // 模拟「在途任务迟迟不结束、等待到点放行」
                return new AwaitResult(30_000L, 1, true);
            }
        };
        ReflectionTestUtils.setField(engine, "tickBarrier", timeoutBarrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"), "超时放行：世界不被慢依赖冻结");
        ArgumentCaptor<Long> posCap = ArgumentCaptor.forClass(Long.class);
        verify(clockRepository).updateEnginePosition(eq(1L), posCap.capture(), anyLong(), any(), anyLong(), anyLong(), any());
        assertEquals(Long.valueOf(3600L), posCap.getValue(), "时钟照常推进到目标");
        String summary = String.valueOf(r.get("summary"));
        assertTrue(summary.contains("屏障等待"), "摘要记录屏障等待（可观测）：" + summary);
        assertTrue(summary.contains("超时放行"), "摘要记录超时放行次数（可观测）：" + summary);
    }

    /**
     * 小时级决策异步派发：并行度&gt;1（屏障开启）时，同一目标小时的决策在线程池异步执行——
 * 引擎在预热/边界补发提交后立即返回（不等待 AI），世界不被自己的决策拖慢（
     * 小时边界零阻塞，替代旧「同步扇出等待」语义）。
     */
    @Test
    void hourlyDecisionsFanOutOnBoundedPool() throws Exception {
        TickBarrier barrier = new TickBarrier(); // parallel-dispatch 默认 4
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(engineConfig(5, 24)));
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.Set<String> threads = java.util.concurrent.ConcurrentHashMap.newKeySet();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        Mockito.doAnswer(inv -> {
            threads.add(Thread.currentThread().getName());
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        // 异步派发——advance 立即返回（不等待 AI），等任务落地后断言 2 次决策（预热去重后恰好 1 次/角色）
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "异步派发的 2 次决策应在批次内完成");
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
        assertTrue(threads.stream().anyMatch(n -> n.startsWith("world-dispatch-")),
                "并行度>1 时角色决策应在扇出线程池执行，实际线程=" + threads);
    }

    /**
     * 扇出并行度=1（或屏障未装配/已关闭）时退回串行：全部决策在引擎调用线程执行——
     * 逐行等价改造前行为（可回退开关的语义保证）。
     */
    @Test
    void hourlyDecisionsStaySerialWhenParallelismIsOne() {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "parallelDispatch", 1);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.Set<String> threads = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Mockito.doAnswer(inv -> {
            threads.add(Thread.currentThread().getName());
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        engine.advanceProject(1L, now);
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
        assertTrue(threads.stream().noneMatch(n -> n.startsWith("world-dispatch-")),
                "并行度=1 时不得创建/使用扇出线程池，实际线程=" + threads);
    }

    /**
     * 真并发证据：并行度&gt;1 时同一个目标小时的两个角色决策<b>同时</b>在途
     * （两边互相等待对方的 in-flight 信号；串行执行会因互相等待而超时）。
     */
    @Test
    void hourlyDecisionsRunConcurrentlyWithinOneHour() throws Exception {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "parallelDispatch", 2);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CyclicBarrier bothInFlight = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.atomic.AtomicBoolean concurrent = new java.util.concurrent.atomic.AtomicBoolean(false);
        Mockito.doAnswer(inv -> {
            try {
                bothInFlight.await(3, java.util.concurrent.TimeUnit.SECONDS);
                concurrent.set(true);
            } catch (Exception e) {
                // 串行执行：等不到对面的在途信号 → 超时（concurrent 保持 false）
            }
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        engine.advanceProject(1L, now);
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "异步派发的 2 次决策应在批次内完成");
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
        assertTrue(concurrent.get(), "同一目标小时的两个角色决策应同时在途（扇出并发，tick 耗时 Σ→max）");
    }

    /**
 * ⚠️ 回归（重写）：单次 AI 调用悬挂（对端连接半死：不返回也不关闭）不得冻结世界。
     *
 * <p> 前语义（jstack 抓修）：小时边界同步扇出等待，用无上限 {@code Future.get}
     * 收集结果会把世界推进线程的生死交给单次 AI 调用——改为有界等待预算（dispatch-wait-seconds）。
 * 后语义：小时边界<b>不再有任何同步等待</b>（预热 + 异步补发），悬挂的 AI 调用在池线程里
     * 继续跑、写库照常落地，引擎立即返回推进——dispatchTimeouts 恒 0（无等待即无放弃），
     * 且悬挂任务不被取消（放弃等待 ≠ 取消任务，已付费 AI 结果不丢）。</p>
     *
     * <p>断言：①推进立即返回（不被悬挂拖死）；②{@code dispatchTimeouts}=0（异步派发无等待）；
     * ③悬挂任务事后照常完成（不取消、不丢）；④批次预算窗口正确收尾。</p>
     */
    @Test
    void hangingDecisionDoesNotFreezeWorld() throws Exception {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(barrier, "parallelDispatch", 2);
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150)); // rate=24 → 恰好推进 1 游戏小时
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CountDownLatch hung = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger();
        Mockito.doAnswer(inv -> {
            if (seq.incrementAndGet() == 1) {
                // 模拟悬挂：远长于任何等待预算（真实故障=HTTP 连接半死，read 超时也没能兜住）
                try {
                    release.await(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        long t0 = System.currentTimeMillis();
        Map<String, Object> r = engine.advanceProject(1L, now);
        long elapsed = System.currentTimeMillis() - t0;
        hung.countDown(); // （保留兼容命名；异步派发下推进本就不等悬挂）

        assertEquals("advanced", r.get("status"), "悬挂的 AI 调用不得阻断世界推进");
        assertTrue(elapsed < 15_000, "推进必须立即返回（异步派发不等待 AI，实际 " + elapsed + "ms）");
        assertEquals(0, r.get("dispatchTimeouts"), "异步派发无等待 → 无放弃计数：" + r);
        assertEquals(2, r.get("actions"), "异步派发即计入派发数（提交 2 个角色）：" + r);
        // 悬挂任务事后照常完成（不取消、不丢已付费 AI 结果）
        release.countDown();
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "悬挂任务应在放行后照常完成");
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
    }

    // ==================== 引擎 AI 异步化/前瞻缓冲 ====================

    /**
 * 核心验收①：前瞻预热——小时中段（整点前 15 游戏分钟=2700 游戏秒）预热触发下一小时全体
     * 角色决策（异步、引擎立即返回），边界到达时去重跳过（每角色每游戏小时恰好 1 次决策入口）。
     *
     * <p>断言：①advance 立即返回（异步派发不等待 AI）；②恰好 2 次触发（预热 1 次/角色，边界跳过）；
 * ③决策感知时刻=预热触发 tick（2700， 口径，非整点 3600）；④摘要含「前瞻预热/边界跳过」。</p>
     */
    @Test
    void lookaheadPrefiresBeforeBoundaryAndDedupsAtBoundary() throws Exception {
        TickBarrier barrier = new TickBarrier(); // parallel-dispatch 默认 4 → 异步派发
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150)); // rate=24 → 推进 1 游戏小时
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        Mockito.doAnswer(inv -> {
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        long t0 = System.currentTimeMillis();
        Map<String, Object> r = engine.advanceProject(1L, now);
        long elapsed = System.currentTimeMillis() - t0;
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "预热派发的决策应在批次内完成");

        assertEquals("advanced", r.get("status"));
        assertTrue(elapsed < 15_000, "异步派发：advance 立即返回（不等待 AI），实际 " + elapsed + "ms");
        // 恰好 2 次触发（预热 1 次/角色；边界去重跳过，不重复触发）
        ArgumentCaptor<DecisionContext> ctxCap = ArgumentCaptor.forClass(DecisionContext.class);
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), ctxCap.capture());
        // 口径：感知时刻 = 预热触发 tick（2700=10:45），非边界整点（3600=11:00）
        for (DecisionContext ctx : ctxCap.getAllValues()) {
            assertEquals(Long.valueOf(2700L), ctx.gameSecond(),
                    "预热决策的感知时刻 = 预热触发 tick（2700），非边界整点：" + ctx);
        }
        assertEquals(2, r.get("actions"), "派发数=2（预热派发 2 个角色）：" + r);
        assertEquals(0, r.get("dispatchTimeouts"), "异步派发无等待超时：" + r);
        String summary = String.valueOf(r.get("summary"));
        assertTrue(summary.contains("前瞻预热"), "摘要应记录前瞻预热：" + summary);
        assertTrue(summary.contains("边界跳过 2"), "摘要应记录边界跳过 2 个已预热角色：" + summary);
        assertTrue(summary.contains("异步派发 2"), "摘要应记录异步派发数：" + summary);
    }

    /**
 * 核心验收②：边界异步兜底——lookahead 关闭（或冷启动未预热）时，边界对全部角色异步补发
     * 不等待（引擎零阻塞），感知时刻=边界整点（保持旧「整点决策」语义）。
     */
    @Test
    void lookaheadDisabledFallsBackToAsyncBoundaryDispatch() throws Exception {
        ReflectionTestUtils.setField(engine, "lookaheadEnabled", false);
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        Mockito.doAnswer(inv -> {
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        long t0 = System.currentTimeMillis();
        Map<String, Object> r = engine.advanceProject(1L, now);
        long elapsed = System.currentTimeMillis() - t0;
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "边界补发的决策应在批次内完成");

        assertEquals("advanced", r.get("status"));
        assertTrue(elapsed < 15_000, "边界补发异步：advance 立即返回（不等待 AI），实际 " + elapsed + "ms");
        ArgumentCaptor<DecisionContext> ctxCap = ArgumentCaptor.forClass(DecisionContext.class);
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), ctxCap.capture());
        // 边界补发语义：感知时刻 = 边界整点（3600=11:00，保持旧「整点决策」口径）
        for (DecisionContext ctx : ctxCap.getAllValues()) {
            assertEquals(Long.valueOf(3600L), ctx.gameSecond(), "边界补发的感知时刻 = 边界整点：" + ctx);
        }
        assertEquals(2, r.get("actions"), "边界补发派发 2 个角色：" + r);
        assertEquals(0, r.get("dispatchTimeouts"), "异步补发无等待超时：" + r);
    }

    /**
 * 去重记账：预热命中后，边界对同一目标小时不再重复触发（内存 preparedHour 记账）。
     * 跨两个推进调用验证：调用 1 预热小时 1（感知 2700）；调用 2 从 3600 推进到 7200——
     * 小时 2 的预热在 6300 触发（感知 6300）、边界 7200 跳过 → 每角色每游戏小时恰好 1 次。
     */
    @Test
    void lookaheadDedupAcrossAdvanceCalls() throws Exception {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(4);
        java.util.List<Long> seenSeconds = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Mockito.doAnswer(inv -> {
            seenSeconds.add(inv.getArgument(2, DecisionContext.class).gameSecond());
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        // 调用 1：0→3600（小时 1 档预热于 2700）——独立时钟实例，避免实体被引擎推进修改影响下一轮
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        Map<String, Object> r1 = engine.advanceProject(1L, now);
        assertEquals("advanced", r1.get("status"));
        // 调用 2：3600→7200（小时 2 档预热于 6300）——重新 stub 全新时钟实例（模拟 DB 重新读取）
        LocalDateTime now2 = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c2 = clock(1, 0, 1, now2.minusSeconds(150));
        stubBase(now2, c2);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        Map<String, Object> r2 = engine.advanceProject(1L, now2);
        assertEquals("advanced", r2.get("status"));

        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "两次推进的预热派发应在批次内完成");
        verify(agentRuntime, times(4)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
        // 每角色每游戏小时恰好 1 次：感知时刻 = 预热触发 tick（2700 / 6300），边界全部去重跳过
        assertEquals(4, seenSeconds.size());
        assertEquals(2, seenSeconds.stream().filter(s -> s == 2700L).count(), "小时 1 档预热 2 角色（2700）");
        assertEquals(2, seenSeconds.stream().filter(s -> s == 6300L).count(), "小时 2 档预热 2 角色（6300）");
    }

    /**
 * 串行路径（并行度=1/屏障未装配）：预热在引擎线程同步触发（逐行等价改造前行为），
     * 感知时刻=预热触发 tick，边界去重跳过——单测/回退开关语义保证。
     */
    @Test
    void lookaheadSerialPathPrefiresInlineWhenParallelismOne() {
        // 不装配 barrier → 串行路径
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.Set<String> threads = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Mockito.doAnswer(inv -> {
            threads.add(Thread.currentThread().getName());
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        Map<String, Object> r = engine.advanceProject(1L, now);
        assertEquals("advanced", r.get("status"));
        verify(agentRuntime, times(2)).trigger(eq(AgentTrigger.ENGINE_TICK), anyString(), any(DecisionContext.class));
        assertTrue(threads.stream().noneMatch(n -> n.startsWith("world-dispatch-")),
                "并行度=1 时预热应在引擎调用线程同步执行，实际线程=" + threads);
    }

    /**
 * 批次预算窗口生命周期：异步派发批次开启独立预算命名空间（BudgetGuard batch 窗口），
     * 批次全部任务完成后窗口关闭（begin/end 成对，无泄漏）。
     */
    @Test
    void lookaheadBatchBudgetWindowClosedAfterBatchDrains() throws Exception {
        TickBarrier barrier = new TickBarrier();
        ReflectionTestUtils.setField(engine, "tickBarrier", barrier);
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusSeconds(150));
        stubBase(now, c);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(character(1, 4), character(2, 3)));
        when(perceptionService.buildPerceptionText(eq(1L), anyString(), any())).thenReturn("【当前所见】测试感知");
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        Mockito.doAnswer(inv -> {
            done.countDown();
            return null;
        }).when(agentRuntime).trigger(any(), anyString(), any(DecisionContext.class));

        engine.advanceProject(1L, now);
        assertTrue(done.await(5, java.util.concurrent.TimeUnit.SECONDS), "批次任务应完成");
        // 批次窗口在任务的 finally 里关闭；latch 在 trigger 内先减，断言前轮询等 finally 收尾
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (budgetGuard.hasBatchWindow(1L) && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertFalse(budgetGuard.hasBatchWindow(1L), "批次全部完成后 batch 预算窗口应关闭（无泄漏）");
        // 引擎 tick 窗口独立于 batch 窗口：推进结束后 tick 窗口照常关闭
        assertEquals(-1, budgetGuard.budgetTotal(1L), "引擎 tick 预算窗口照常关闭（与 batch 命名空间互不干扰）");
    }

    // ==================== P0-02 根治：决策重试（可重试性） ====================

    /**
     * P0-02 根治（可重试性）：决策失败 → 先入队重试作业（不立即落缺失、不伪造活动文本）。
     * <p>旧止血行为：失败 → 立即 recordMissing（缺失留痕）。根治后：失败 → 入队
     * {@code actor_decision_retry}（PENDING，指数退避）——该角色的这一小时在上游时间推进后
     * <b>补算回填</b>，入队成功期间不落缺失（时间可以等作业）。</p>
     */
    @Test
    void decisionFailureEnqueuesRetryInsteadOfMissingImmediately() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        ActorCharacter a = character(1, 4);
        a.setLocation("城东市场");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        when(agentRuntime.trigger(any(), any(), any())).thenThrow(new RuntimeException("AI 不可用"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);
        com.holzyn.actor.shared.port.decision.DecisionRetryPort retryService =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionRetryPort.class);
        when(retryService.enqueue(anyLong(), anyLong(), anyString(), any(), anyLong(), anyString()))
                .thenReturn(true);
        ReflectionTestUtils.setField(engine, "decisionRetryPort", retryService);

        Map<String, Object> r = engine.advanceProject(1L, now);

        assertEquals("advanced", r.get("status"), "决策失败入队重试不阻断推进");
        // 24 游戏小时 × 1 角色：24 次失败全部入队重试（含原定时刻）
        verify(retryService, times(24)).enqueue(eq(1L), eq(1L), eq("npc:1"), any(), anyLong(), anyString());
        // 不可污染性：入队成功期间不落缺失、不伪造活动文本
        verify(ledger, never()).recordMissing(anyLong(), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), anyLong(), anyString());
        verify(characterRepository, never()).save(any(ActorCharacter.class));
        assertNull(a.getCurrentActivity(), "current_activity 保持上一小时值不变，不伪造");
    }

    /**
     * P0-02 根治回退：重试未启用/入队失败（返回 false）→ 退回止血 (a) 的显式缺失留痕。
     * <p>保证「重试能力缺席时世界仍有诚实记录」——入队是增强，缺失留痕是底线。</p>
     */
    @Test
    void decisionFailureRetryUnavailableFallsThroughToMissing() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        ActorCharacter a = character(1, 4);
        a.setLocation("城东市场");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        when(agentRuntime.trigger(any(), any(), any())).thenThrow(new RuntimeException("AI 不可用"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);
        com.holzyn.actor.shared.port.decision.DecisionRetryPort retryService =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionRetryPort.class);
        when(retryService.enqueue(anyLong(), anyLong(), anyString(), any(), anyLong(), anyString()))
                .thenReturn(false);
        ReflectionTestUtils.setField(engine, "decisionRetryPort", retryService);

        engine.advanceProject(1L, now);

        // 入队被拒 → 24 次决策缺失留痕（底线保持）
        verify(ledger, times(24)).recordMissing(eq(1L), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class),
                anyLong(), contains("AI 不可用"));
        verify(characterRepository, never()).save(any(ActorCharacter.class));
        assertNull(a.getCurrentActivity(), "回退路径同样不伪造活动文本");
    }

    /**
     * P0-02 验收 3（可重试性）：第一次调用必失败、第二次成功 → 重试作业重跑决策并
     * <b>回填到原定 gameSecond</b>（ctx.retry()=true + gameSecond=原定时刻），作业收口
     * SUCCEEDED，全程不落缺失、不伪造。
     * <p>「时间可以等作业」语义：世界在上游时间推进后补算该小时的决策，而不是停下来或编造。</p>
     */
    @Test
    void decisionFailureRetriesAndBackFillsToOriginalGameSecond() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        // 1 小时窗口（maxStepHours=1 → drainCap=3600 游戏秒 → 单小时边界，决策点确定性）+ 关预热
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(engineConfig(5, 1)));
        ReflectionTestUtils.setField(engine, "lookaheadEnabled", false);
        ActorCharacter a = character(1, 4);
        a.setLocation("城东市场");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        // 第一次调用必失败、第二次起成功（Mockito 连续打桩：首个抛异常、后续复用最后一个打桩）
        when(agentRuntime.trigger(any(), any(), any()))
                .thenThrow(new RuntimeException("AI 不可用"))
                .thenReturn(AgentResult.success(AgentTrigger.ENGINE_TICK, "npc:1", null, List.of("thinking"), "ok"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);

        // 真实 DecisionRetryService + mock 仓库（内存态保存，供到点扫描回读）
        ActorDecisionRetryRepository retryRepo = Mockito.mock(ActorDecisionRetryRepository.class);
        List<ActorDecisionRetry> saved = new ArrayList<>();
        Mockito.doAnswer(inv -> {
            ActorDecisionRetry row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(100L + saved.size());
            }
            saved.add(row);
            return row;
        }).when(retryRepo).save(any(ActorDecisionRetry.class));
        when(retryRepo.findByProjectIdAndCharacterIdAndGameSecond(eq(1L), eq(1L), anyLong()))
                .thenReturn(Optional.empty());
        when(retryRepo.countByProjectIdAndStatus(eq(1L), eq("PENDING"))).thenReturn(0L);
        when(retryRepo.claim(anyLong(), any())).thenReturn(1);
        when(retryRepo.findByProjectIdAndStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                eq(1L), eq("PENDING"), any()))
                .thenAnswer(inv -> saved.stream().filter(j -> "PENDING".equals(j.getStatus())).toList());
        when(retryRepo.findById(anyLong())).thenAnswer(inv -> saved.stream()
                .filter(j -> java.util.Objects.equals(j.getId(), inv.getArgument(0))).findFirst());
        DecisionRetryService retryService = new DecisionRetryService(retryRepo);
        ReflectionTestUtils.setField(retryService, "retryEnabled", true);
        ReflectionTestUtils.setField(retryService, "initialBackoffMs", 0L); // 立即到点，便于确定性排空
        com.holzyn.actor.shared.port.decision.DecisionRetryPort retryPort =
                new com.holzyn.actor.domain.agent.plugin.DecisionRetryPortAdapter(
                        com.holzyn.actor.testsupport.ViewFixtures.provider(retryService));
        ReflectionTestUtils.setField(engine, "decisionRetryPort", retryPort);

        // 第一轮：小时边界决策失败 → 入队（不落缺失）
        Map<String, Object> r1 = engine.advanceProject(1L, now);
        assertEquals("advanced", r1.get("status"));
        verify(ledger, never()).recordMissing(anyLong(), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), anyLong(), anyString());
        assertEquals(1, saved.size(), "1 个决策点入队 1 个重试作业");
        assertEquals(Long.valueOf(3600L), saved.get(0).getGameSecond(), "入队保存原定时刻");

        // 第二轮：扫描排空到点作业 → 重跑成功 → 作业收口 SUCCEEDED
        engine.advanceProject(1L, now);
        ArgumentCaptor<DecisionContext> retryCtxCap = ArgumentCaptor.forClass(DecisionContext.class);
        verify(agentRuntime, atLeast(2)).trigger(eq(AgentTrigger.ENGINE_TICK), eq("npc:1"),
                retryCtxCap.capture());
        DecisionContext retryCtx = retryCtxCap.getAllValues().stream()
                .filter(DecisionContext::retry).findFirst().orElse(null);
        assertNotNull(retryCtx, "重试重跑应带 retry 标记（决策循环据此打标 AI_RETRY）");
        assertEquals(Long.valueOf(3600L), retryCtx.gameSecond(), "重试回填到原定 gameSecond（验收 3）");
        assertEquals(Long.valueOf(1L), retryCtx.projectId());
        verify(ledger, never()).recordMissing(anyLong(), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), anyLong(), anyString());
        assertTrue(saved.stream().anyMatch(j -> "SUCCEEDED".equals(j.getStatus())
                        && j.getGameSecond() == 3600L),
                "重试成功作业收口 SUCCEEDED（决策点最终以 AI/AI_RETRY 落台账）");
        assertNull(a.getCurrentActivity(), "全程不伪造活动文本");
    }

    /**
     * P0-02 根治收口：重试耗尽（max-attempts=0，首次重试即超过上限）→ 作业 ABANDONED +
     * 显式决策缺失留痕（编年史「该时段无记录」），不伪造、不无限重试。
     */
    @Test
    void decisionRetryExhaustionRecordsExplicitMissing() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorWorldClock c = clock(0, 0, 1, now.minusHours(1));
        stubBase(now, c);
        when(engineRepository.findByProjectId(1L)).thenReturn(Optional.of(engineConfig(5, 1)));
        ReflectionTestUtils.setField(engine, "lookaheadEnabled", false);
        ActorCharacter a = character(1, 4);
        a.setLocation("城东市场");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(a));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(a));
        when(perceptionService.buildPerceptionText(anyLong(), anyString(), any())).thenReturn("【当前所见】测试感知");
        when(agentRuntime.trigger(any(), any(), any())).thenThrow(new RuntimeException("AI 不可用"));
        com.holzyn.actor.shared.port.decision.DecisionLedgerPort ledger =
                Mockito.mock(com.holzyn.actor.shared.port.decision.DecisionLedgerPort.class);
        ReflectionTestUtils.setField(engine, "decisionLedgerPort", ledger);

        ActorDecisionRetryRepository retryRepo = Mockito.mock(ActorDecisionRetryRepository.class);
        List<ActorDecisionRetry> saved = new ArrayList<>();
        Mockito.doAnswer(inv -> {
            ActorDecisionRetry row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(100L + saved.size());
            }
            saved.add(row);
            return row;
        }).when(retryRepo).save(any(ActorDecisionRetry.class));
        when(retryRepo.findByProjectIdAndCharacterIdAndGameSecond(eq(1L), eq(1L), anyLong()))
                .thenReturn(Optional.empty());
        when(retryRepo.countByProjectIdAndStatus(eq(1L), eq("PENDING"))).thenReturn(0L);
        when(retryRepo.claim(anyLong(), any())).thenReturn(1);
        when(retryRepo.findByProjectIdAndStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                eq(1L), eq("PENDING"), any()))
                .thenAnswer(inv -> saved.stream().filter(j -> "PENDING".equals(j.getStatus())).toList());
        when(retryRepo.findById(anyLong())).thenAnswer(inv -> saved.stream()
                .filter(j -> java.util.Objects.equals(j.getId(), inv.getArgument(0))).findFirst());
        DecisionRetryService retryService = new DecisionRetryService(retryRepo);
        ReflectionTestUtils.setField(retryService, "retryEnabled", true);
        ReflectionTestUtils.setField(retryService, "maxAttempts", 0); // 首次重试即耗尽
        ReflectionTestUtils.setField(retryService, "initialBackoffMs", 0L);
        com.holzyn.actor.shared.port.decision.DecisionRetryPort retryPort =
                new com.holzyn.actor.domain.agent.plugin.DecisionRetryPortAdapter(
                        com.holzyn.actor.testsupport.ViewFixtures.provider(retryService));
        ReflectionTestUtils.setField(engine, "decisionRetryPort", retryPort);

        // 第一轮：失败入队（不落缺失）
        engine.advanceProject(1L, now);
        verify(ledger, never()).recordMissing(anyLong(), any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), anyLong(), anyString());
        assertEquals(1, saved.size());

        // 第二轮：排空 → 重跑仍失败 → 重试耗尽 → ABANDONED + 显式缺失留痕（原定时刻）
        engine.advanceProject(1L, now);
        verify(ledger, times(1)).recordMissing(eq(1L),
                any(com.holzyn.actor.shared.dto.character.CharacterProfileView.class), eq(3600L),
                contains("决策重试耗尽"));
        assertTrue(saved.stream().anyMatch(j -> "ABANDONED".equals(j.getStatus())
                        && j.getGameSecond() == 3600L),
                "耗尽作业收口 ABANDONED（决策点落显式缺失，比编造更接近真实）");
        assertNull(a.getCurrentActivity(), "耗尽路径同样不伪造活动文本");
    }

    /**
     * 记录调用序列的屏障替身：仅观测 WorldEngine 的接线（不改屏障语义，继承真实实现）。
     */
    private static final class RecordingBarrier extends TickBarrier {

        private final List<String> calls = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public long beginTick(Long projectId) {
            calls.add("begin");
            return super.beginTick(projectId);
        }

        @Override
        public List<Runnable> drainDeferred(Long projectId) {
            calls.add("drain");
            return super.drainDeferred(projectId);
        }

        @Override
        public AwaitResult awaitQuiescence(Long projectId) {
            calls.add("await");
            return super.awaitQuiescence(projectId);
        }

        @Override
        public void endTick(Long projectId) {
            calls.add("end");
            super.endTick(projectId);
        }

        private int count(String call) {
            return (int) calls.stream().filter(call::equals).count();
        }
    }
}
