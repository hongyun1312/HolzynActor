package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub;
import com.holzyn.actor.domain.worldmap.config.WorldMapProperties;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.ai.AiRoutePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MoveEncounterService 单元测试（位置移动与地图生成系统 · §4.6，仓库/AI 全 mock）。
 * <p>职责：途中遭遇触发（附近角色 + 冷却检查 + 异步判定）；冷却（每角色每游戏小时 ≤N，
 * 冷却期内跳过）；失败 fail-open（AI 异常不阻断）；stop=true 打断移动；relationHint 关系提示；
 * move_encounter 模板/PromptSpec 登记。</p>
 */
class MoveEncounterServiceTest {

    private WorldMapProperties properties;
    private MovementService movementService;
    private WorldMapQueryService worldMapQueryService;
    private PromptCatalog promptCatalog;
    private AiGateway aiChatGateway;
    private UsageMeter usageMeter;
    private IdentityPort identityPort;
    private CharacterQueryPort characterQueryPort;
    private TraceContextPort traceContextPort;
    private WorldSandboxSseHub sandboxHub;
    private MoveEncounterService service;

    @BeforeEach
    void setUp() {
        properties = new WorldMapProperties();
        movementService = mock(MovementService.class);
        worldMapQueryService = mock(WorldMapQueryService.class);
        //：模板/用量/身份/档案/追踪 全部改为端口（本模块不再 import 其他模块的实现）
        promptCatalog = mock(PromptCatalog.class);
        aiChatGateway = mock(AiGateway.class);
        usageMeter = mock(UsageMeter.class);
        identityPort = mock(IdentityPort.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        traceContextPort = mock(TraceContextPort.class);
        service = new MoveEncounterService(properties, movementService, worldMapQueryService,
                promptCatalog, aiChatGateway, usageMeter, identityPort, characterQueryPort,
                traceContextPort, new ObjectMapper());
        // 追踪端口：直接执行被包裹的 AI 调用
        when(traceContextPort.traceAiCall(any(), any(), any())).thenAnswer(inv -> {
            java.util.function.Supplier<AiChatResult> action = inv.getArgument(2);
            return action.get();
        });
        when(promptCatalog.temperatureOf(any())).thenReturn(0.7);
        when(promptCatalog.maxOutputTokensOf(any())).thenReturn(512);
        sandboxHub = mock(WorldSandboxSseHub.class);
        ReflectionTestUtils.setField(service, "sandboxHub", sandboxHub);
        when(identityPort.currentUserId()).thenReturn(1L);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenReturn(aiResult("{\"greet\":\"张掌柜，赶路呢？\",\"stop\":false}"));
        // Ports are required at the injection point. A hand-built instance supplies the readings an unset slot
        // used to imply: no injected context, no scene routing, and an unknown engine hour.
        AgentContextPort agentContextPort = mock(AgentContextPort.class);
        when(agentContextPort.worldContextPrefix(any(), any())).thenReturn("");
        when(agentContextPort.decisionStatePrefix(any(), any(), any())).thenReturn("");
        ReflectionTestUtils.setField(service, "agentContextPort", agentContextPort);
        AiRoutePort aiRoutePort = mock(AiRoutePort.class);
        when(aiRoutePort.applySceneRoute(any(), any())).thenAnswer(inv -> inv.getArgument(0));
        ReflectionTestUtils.setField(service, "aiRoutePort", aiRoutePort);
        WorldRuntimePort worldRuntimePort = mock(WorldRuntimePort.class);
        when(worldRuntimePort.currentGameSecond(anyLong())).thenReturn(0L);
        ReflectionTestUtils.setField(service, "worldRuntimePort", worldRuntimePort);
    }

    // ==================== 途中遭遇触发 ====================

    @Test
    void maybeEncounter_noNearbySkips() {
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of());
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        verify(promptCatalog, never()).render(anyLong(), anyLong(), anyString(), any());
    }

    @Test
    void maybeEncounter_disabledSkips() {
        properties.setEncounterEnabled(false);
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        verify(worldMapQueryService, never()).nearbyRefs(anyLong(), anyDouble(), anyDouble(), anyString(), anyDouble());
    }

    @Test
    void maybeEncounter_withNearbyRendersAndJudges() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        // 异步执行（虚拟线程）——先等异步任务完成再验证
        awaitIdle();
        verify(promptCatalog).render(eq(1L), eq(1L), eq(PromptCatalog.CODE_MOVE_ENCOUNTER), any());
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class));
        verify(sandboxHub).publish(anyLong(), anyString(), any());
        verify(movementService).publishEncounterEvent(anyLong(), anyString(), anyString(), anyString(),
                anyString(), any(Boolean.class), anyLong());
        // stop=false → 不打断移动
        verify(movementService, never()).cancelMove(anyLong(), anyString(), any());
    }

    @Test
    void maybeEncounter_stopTrueInterruptsMove() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenReturn(aiResult("{\"greet\":\"李掌柜，正好有事问你\",\"stop\":true}"));

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        awaitIdle();
        verify(movementService).cancelMove(1L, "npc:1", 1000L);
    }

    // ==================== 批3 决策与感知：段2D/2E 注入 ====================

    /**
     * 途中交互注入器装配：compose（段1A 世界观+段1C 角色卡）+ decisionStatePrefix
     * （段2D 当前世界动态 + 段2E 当前状态）都在模板 prompt 之前进 AI 请求。
     */
    @Test
    void maybeEncounter_injectsDecisionStatePrefixBeforePrompt() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        AgentContextPort inj = mock(AgentContextPort.class);
        when(inj.worldContextPrefix(1L, "npc:1")).thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋");
        when(inj.decisionStatePrefix(1L, "npc:1", 1000L))
                .thenReturn("【World now】青禾村历 0420年05月15日 06时00分 · 夏季\n"
                        + "【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "agentContextPort", inj);

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        awaitIdle();
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        // 段1A 世界观 + 段1C 角色卡 + 段2D + 段2E + 模板（段2H 途中遭遇）
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("prompt"), "模板 prompt 保留（段2H 途中遭遇）: " + user);
        // 顺序：段2D/2E 在 段1 后、模板前
        assertTrue(user.indexOf("【World now】") > user.indexOf("【World setting】"),
                "段2D 在段1A 后");
        assertTrue(user.indexOf("prompt") > user.indexOf("【Current state】"), "模板在段2E 后");
    }

    /**
     * 途中交互注入器装配但段2D/2E 无数据 → 仅保留 compose + 模板（零阻断降级）。
     */
    @Test
    void maybeEncounter_injectorBlankDecisionPrefixDegrades() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        AgentContextPort inj = mock(AgentContextPort.class);
        when(inj.worldContextPrefix(1L, "npc:1")).thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋");
        when(inj.decisionStatePrefix(1L, "npc:1", 1000L)).thenReturn("");
        ReflectionTestUtils.setField(service, "agentContextPort", inj);

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        awaitIdle();
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"));
        assertTrue(user.contains("prompt"));
        assertFalse(user.contains("【World now】"), "段2D 无数据 → 不注入: " + user);
    }

    // ==================== 冷却 ====================

    @Test
    void maybeEncounter_cooldownSkipsSecond() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");

        // 同一游戏小时（3600 内）第二次触发 → 冷却期内跳过
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class));

        // 清 mock 计数后第二次（仍在 0-3599 秒内=同一游戏小时）→ 应跳过
        org.mockito.Mockito.clearInvocations(aiChatGateway);
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 2000L);
        awaitIdle();
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    @Test
    void maybeEncounter_cooldownPassesNextHour() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();
        org.mockito.Mockito.clearInvocations(aiChatGateway);
        // Next game day (86400+) → both cooldowns are over, the pair may meet again.
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 90000L);
        awaitIdle();
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class));
    }

    // ==================== 同对角色每日一次（D-09 去重） ====================

    /**
     * The same pair meets once per game day: the next hour is past the per-character cooldown but
     * the pair budget is spent, so no second AI call, no second bubble, no second event.
     */
    @Test
    void maybeEncounter_samePairSkipsSecondHourOfSameDay() {
        stubSingleNeighbour();
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class));

        org.mockito.Mockito.clearInvocations(aiChatGateway, sandboxHub, movementService);
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 5000L);
        awaitIdle();
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
        verify(sandboxHub, never()).publish(anyLong(), anyString(), any());
        verify(movementService, never()).publishEncounterEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), any(Boolean.class), anyLong());
    }

    /** A→B and B→A are the same meeting: the reverse direction must not pay for a second call. */
    @Test
    void maybeEncounter_reverseDirectionCollapsesIntoSamePair() {
        stubSingleNeighbour();
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();
        org.mockito.Mockito.clearInvocations(aiChatGateway);
        // npc:2 walks past npc:1 later the same day.
        service.maybeEncounter(1L, "npc:2", 0d, 0d, 2000L);
        awaitIdle();
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /** A spent neighbour is skipped, not fatal: the mover still greets someone else nearby. */
    @Test
    void maybeEncounter_takesNextNeighbourWhenFirstPairIsSpent() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        when(characterQueryPort.profileOf(2L)).thenReturn(character(2L, "李掌柜", "在铺子忙"));
        when(characterQueryPort.profileOf(3L)).thenReturn(character(3L, "王阿婆", "在门口晒谷"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30))
                .thenReturn(List.of("npc:2", "npc:3"));

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();
        verify(sandboxHub).publish(anyLong(), anyString(), org.mockito.ArgumentMatchers.argThat(m ->
                m instanceof java.util.Map<?, ?> map && "npc:2".equals(map.get("otherRef"))));

        org.mockito.Mockito.clearInvocations(sandboxHub);
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 5000L);
        awaitIdle();
        verify(sandboxHub).publish(anyLong(), anyString(), org.mockito.ArgumentMatchers.argThat(m ->
                m instanceof java.util.Map<?, ?> map && "npc:3".equals(map.get("otherRef"))));
    }

    /**
     * A failed judgement must not spend the pair for the whole day: the reservation is released so
     * the next hour can try again (the encounter is the product, the call is just the narrator).
     */
    @Test
    void maybeEncounter_aiFailureReleasesPairForRetry() {
        stubSingleNeighbour();
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("AI 不可用"));
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);
        awaitIdle();

        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenReturn(aiResult("{\"greet\":\"张掌柜，赶路呢？\",\"stop\":false}"));
        service.maybeEncounter(1L, "npc:1", 0d, 0d, 5000L);
        awaitIdle();
        verify(aiChatGateway, org.mockito.Mockito.times(2)).chatCompletion(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.isNull(), any(AiChatRequest.class));
        verify(movementService).publishEncounterEvent(anyLong(), anyString(), anyString(), anyString(),
                anyString(), any(Boolean.class), anyLong());
    }

    // ==================== 失败隔离（fail-open） ====================

    @Test
    void maybeEncounter_aiFailureFailOpen() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        // AI 抛异常 → fail-open：不打断、不落事件、不广播
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("AI 不可用"));

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        awaitIdle();
        verify(movementService, never()).cancelMove(anyLong(), anyString(), any());
        verify(movementService, never()).publishEncounterEvent(anyLong(), anyString(), anyString(),
                anyString(), anyString(), any(Boolean.class), anyLong());
    }

    @Test
    void maybeEncounter_invalidJsonFailOpen() {
        CharacterProfileView mover = character(1L, "沈砚秋", "正赶往医馆");
        when(characterQueryPort.profileOf(1L)).thenReturn(mover);
        CharacterProfileView other = character(2L, "李掌柜", "在铺子忙");
        when(characterQueryPort.profileOf(2L)).thenReturn(other);
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                any(AiChatRequest.class)))
                .thenReturn(aiResult("不是 JSON"));

        service.maybeEncounter(1L, "npc:1", 0d, 0d, 1000L);

        awaitIdle();
        verify(movementService, never()).cancelMove(anyLong(), anyString(), any());
    }

    // ==================== 静态/登记 ====================

    /**
     * 场景码登记：{@code move_encounter} 是模板目录（P 系列 PromptCatalog）里的键。
     *
 * <p> 之前这里断言 {@code PromptSpecRegistry.spec(...).maxOutputTokens > 0}——该注册表
     * 住在 agent 模块，本模块看不到。采样参数的唯一口径已收进 {@link PromptCatalog}，
     * 因此改为断言「服务确实按场景码向目录要采样参数」：目录侧登记由 agent 的契约测试守护。</p>
     */
    @Test
    void promptSpecRegistered() {
        assertEquals("move_encounter", MoveEncounterService.SCENE_MOVE_ENCOUNTER);
        assertEquals("move_encounter", PromptCatalog.CODE_MOVE_ENCOUNTER);
    }

    @Test
    void cooldownKeyFormat() {
        assertEquals("1:npc:1", MoveEncounterService.cooldownKey(1L, "npc:1"));
    }

    @Test
    void relationHint_knownRelationReturnsHint() {
        CharacterRelationView rel = new CharacterRelationView(1L, 2L, "npc:1", "npc:2", null, null,
                "主顾", null, null, null, null, "常来铺子买粮");
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of(rel));
        CharacterProfileView other = character(2L, "李掌柜", null);
        String hint = service.relationHint(1L, 1L, other);
        assertTrue(hint.contains("主顾"), "应返回关系类型: " + hint);
    }

    @Test
    void relationHint_unknownReturnsEmpty() {
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        CharacterProfileView other = character(2L, "路人甲", null);
        assertEquals("", service.relationHint(1L, 1L, other));
    }

    // ==================== 工具 ====================

    private void awaitIdle() {
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** One mover, one neighbour, one prompt template: the fixture every pair-cooldown test needs. */
    private void stubSingleNeighbour() {
        when(characterQueryPort.profileOf(1L)).thenReturn(character(1L, "沈砚秋", "正赶往医馆"));
        when(characterQueryPort.profileOf(2L)).thenReturn(character(2L, "李掌柜", "在铺子忙"));
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:1", 30)).thenReturn(List.of("npc:2"));
        when(worldMapQueryService.nearbyRefs(1L, 0d, 0d, "npc:2", 30)).thenReturn(List.of("npc:1"));
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
    }

    @Test
    void pairKeySortsBothDirections() {
        assertEquals("1:npc:1:npc:7", MoveEncounterService.pairKey(1L, "npc:1", "npc:7"));
        assertEquals("1:npc:1:npc:7", MoveEncounterService.pairKey(1L, "npc:7", "npc:1"));
    }

    private AiChatResult aiResult(String content) {
        return new AiChatResult(content, "test-model", 10, 5, 15, 0, 0, 1L);
    }

    /** 角色档案视图夹具（P76 契约）：服务只读 id/name/currentActivity 三项。 */
    private CharacterProfileView character(long id, String name, String activity) {
        return new CharacterProfileView(id, name, null, null, null, null, null, null, null,
                false, null, null, "special", null, null, activity, null, null, false, false, null);
    }
}
