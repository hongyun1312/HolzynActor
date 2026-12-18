package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.state.service.CrowdDecisionParse;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DevelopmentalGatingStrategy, the developmental stage gating strategy of O6 developmental evolution.
 *
 * It verifies the applies filter on restricted stages (minors and the elderly apply, while adults, infants and the
 * deceased do not, and the switch can turn it off), the takeover when idle and the yield on stimulus (a non-empty
 * situation in the special chain or a non-empty environmental stimulus in the ordinary chain makes the chain
 * continue), the contract products of both chains (the SPECIAL ReAct map and the COMMON CrowdAction map), the AI
 * polish (adopted on a probability hit, with rollback on failure and on out-of-bounds output, and no call at
 * probability zero), and the time-of-day resolution through ctx.gameSecond or the engine clock.
 */
class DevelopmentalGatingStrategyTest {

    private GrowthProperties growthProperties;
    private com.holzyn.actor.shared.port.growth.GrowthCompliancePort compliancePort;
    private WorldClockService worldClockService;
    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private UsageMeter usageLogService;
    private DevelopmentalGatingStrategy strategy;

    @BeforeEach
    void setUp() {
        growthProperties = new GrowthProperties();
        growthProperties.getStageGating().setPolishRateSpecial(0.4);
        growthProperties.getStageGating().setPolishRateCommon(0.2);
        compliancePort = Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthCompliancePort.class);
        when(compliancePort.forbiddenItems(anyLong(), any())).thenReturn(java.util.List.of());
        when(compliancePort.stageInfo(anyString())).thenReturn(
                new com.holzyn.actor.shared.dto.growth.StageInfoView("CHILD", "学龄期",
                        "具体推理、好动、听大人的话但开始有自己的主意、时间视野约一周"));
        worldClockService = Mockito.mock(WorldClockService.class);
        when(worldClockService.currentEngineGameSecond(any())).thenReturn(14L * 3600);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        when(promptTemplateService.render(any(), any(), anyString(), any())).thenReturn("润色 Prompt");
        when(promptTemplateService.systemMessage(any(), any(), anyString(), any())).thenReturn("");
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("蹲在门槛上逗蚂蚁，捡起一片落叶", "test-model", 10, 5, 15, 1L));
        usageLogService = Mockito.mock(UsageMeter.class);
        strategy = com.holzyn.actor.testsupport.PortStubs.fill(new DevelopmentalGatingStrategy());
        // the random source is now derived from the container through setter injection; the test supplies a
        // fixed stub, so the polish probability gate can still hit.
        strategy.setDeterministicRandom(com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource());
        ReflectionTestUtils.setField(strategy, "growthProperties",
                com.holzyn.actor.testsupport.ViewFixtures.growthRuntimePort(growthProperties));
        ReflectionTestUtils.setField(strategy, "compliancePort", compliancePort);
        ReflectionTestUtils.setField(strategy, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(strategy, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(strategy, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(strategy, "usageLogService", usageLogService);
        com.holzyn.actor.testsupport.PortStubs.fill(strategy);
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character(String stage) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("测试娃").type("special")
                .stage(stage).age(8).location("村里").currentActivity("在院子里玩").build();
    }

    private DecisionContext ctx(NpcKind kind, String stage, String situation, String environmentText, Long gs) {
        return new DecisionContext(100L, character(stage), 1L, kind, "full", situation, gs, environmentText, false);
    }

    private DecisionContext ctxStimulus(NpcKind kind, String stage, String situation, Long gs) {
        return new DecisionContext(100L, character(stage), 1L, kind, "full", situation, gs, null, true);
    }

    // ==================== applies filtering ====================

    @Test
    void appliesRestrictedStagesOnly() {
        for (String s : new String[]{"TODDLER", "CHILD", "ADOLESCENT", "ELDER", "ANCIENT"}) {
            assertTrue(strategy.applies(ctx(NpcKind.SPECIAL, s, null, null, null)),
                    s + " 适用");
        }
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "INFANT", null, null, null)),
                "INFANT 不适用（链外状态机）");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "YOUTH", null, null, null)),
                "青年不适用");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "PRIME", null, null, null)),
                "壮年不适用");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "MIDDLE", null, null, null)),
                "中年不适用");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "DECEASED", null, null, null)),
                "已故不适用");
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, null, null, null, null)),
                "null 阶段不适用");
        assertFalse(strategy.applies(null), "null 上下文不适用");
    }

    @Test
    void appliesDisabledByConfig() {
        growthProperties.setEnabled(false);
        assertFalse(strategy.applies(ctx(NpcKind.SPECIAL, "CHILD", null, null, null)),
                "growth.enabled=false 时策略整体不适用（受限阶段回到既有链）");
    }

    @Test
    void appliesWorksForCommonKind() {
        assertTrue(strategy.applies(ctx(NpcKind.COMMON, "ELDER", null, null, 1000L)),
                "普通链同样适用（双链接入）");
    }

    // ==================== Takeover when idle and yield on stimulus ====================

    @Test
    void decideSpecialIdleProducesStageBehaviorMap() {
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent(), "特殊链空闲 → 阶段行为接管");
        Map<String, Object> m = d.get();
        assertEquals("start_action", m.get("actionType"), "ReAct 规范 actionType");
        assertNotNull(m.get("actionDetail"), "actionDetail 非空");
        assertFalse(String.valueOf(m.get("actionDetail")).isBlank());
        assertEquals(m.get("actionDetail"), m.get("action"), "旧键 action 与新键 actionDetail 一致");
        assertEquals(2, m.get("urgency"));
        assertTrue(String.valueOf(m.get("reason")).contains("发育阶段行为"), "reason 标注来源");
        assertNotNull(m.get("type"), "旧键 type 推断非空");
        // D28: a skeleton decision must report itself as procedural. It used to carry no marker, and the downstream
        // layer treats a NULL as AI when writing the column, so 129 skeleton actions were recorded as AI decisions in
        // action_log.
        assertEquals(com.holzyn.actor.domain.agent.runtime.DecisionSource.FALLBACK_PROGRAMMATIC.name(),
                m.get(com.holzyn.actor.domain.agent.runtime.DecisionSources.KEY),
                "骨架决策必须显式标记 FALLBACK_PROGRAMMATIC");
    }

    @Test
    void decideSpecialStimulusYieldsToChain() {
        // The STIMULUS immediate channel, hasStimulus=true, makes stage gating yield and the chain continue, so
        // children respond to events too.
        Optional<Map<String, Object>> d = strategy.decide(ctxStimulus(NpcKind.SPECIAL, "CHILD",
                "母亲在喊他回家吃饭", 14L * 3600));
        assertFalse(d.isPresent(), "特殊链有刺激（hasStimulus=true）→ 让路链继续");
    }

    @Test
    void decideSpecialPerceptionTextWithoutStimulusIsIdle() {
        // Engine main decision: situation holds the assembled perception text, such as the "what is seen now" block,
        // plus the behavioural variety ripple, yet hasStimulus=false, because perception is not a stimulus, so stage
        // gating takes over. This is the key semantics that the smoke run exercised.
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                "【当前所见】村口人来人往…\n【状态涟漪】\n· 今日心绪略偏「好奇探索」（意愿 62%）",
                null, 14L * 3600));
        assertTrue(d.isPresent(), "引擎主决策（感知文本但无刺激标记）→ 视为空闲，阶段行为接管");
    }

    @Test
    void decideCommonIdleProducesCrowdActionMap() {
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.COMMON, "ELDER",
                null, null, 10L * 3600));
        assertTrue(d.isPresent(), "普通链空闲 → 阶段行为接管");
        Map<String, Object> m = d.get();
        assertNotNull(m.get("actionText"), "CrowdAction 契约 actionText");
        assertFalse(String.valueOf(m.get("actionText")).isBlank());
        assertTrue(String.valueOf(m.get("reason")).contains("发育阶段行为"));
        com.holzyn.actor.shared.dto.character.CrowdActionView a = CrowdActionCodec.fromMap(m);
        assertNotNull(a, "可解码回 CrowdAction");
        assertEquals(m.get("actionText"), a.action());
    }

    @Test
    void decideCommonEnvironmentYieldsToChain() {
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.COMMON, "ELDER",
                null, "天色骤变，大雨将至", 10L * 3600));
        assertFalse(d.isPresent(), "普通链有环境刺激 → 让路链继续（老人也要躲雨）");
    }

    // ==================== AI polish ====================

    @Test
    void decidePolishAdoptsAiText() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent());
        assertEquals("蹲在门槛上逗蚂蚁，捡起一片落叶", d.get().get("actionDetail"), "润色文本被采纳");
        // D-05: polish is a production form, not narrative content, so the phrase "AI polish" must not appear in
        // reason; it is recorded only in the trace through recordStep and in the logs.
        assertFalse(String.valueOf(d.get().get("reason")).contains("AI 润色"), "reason 不得含实现层标记");
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== Batch 5, world and narrative: segment 1A, 1C, 2D and 2E prefixes ====================

    /**
     * The developmental stage behaviour polish (growth_stage_behavior) is prefixed with the V2.0 memoryChainContext
     * (segment 1A worldview, segment 1C character card, segment 2D current world dynamics and segment 2E current
     * state), so that the AI knows the world and its own situation when expanding the behaviour skeleton into a
     * personal action.
     */
    @Test
    void decidePolish_prependsMemoryChainContextPrefix() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(100L, "npc:3", 14L * 3600))
                .thenReturn("【World setting】青禾村志\n【Who you are】测试娃（8 岁）\n"
                        + "【World now】青禾村历 0420年 秋 · 天气晴\n【Current state】\n- 需求：安闲");
        ReflectionTestUtils.setField(strategy, "aiContextInjector", inj);
        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.ai.AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.ai.AiChatRequest.class);

        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent());
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("润色 Prompt"), "模板 prompt 保留: " + user);
    }

    /** Without the injector wired up the polish request carries no prefix; nothing is blocked, and behaviour matches the state before batch 5. */
    @Test
    void decidePolish_skipsPrefixWhenInjectorMissing() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        ReflectionTestUtils.setField(strategy, "aiContextInjector", com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.domain.agent.context.AiContextInjector.class));
        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.ai.AiChatRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.ai.AiChatRequest.class);

        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent());
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), org.mockito.ArgumentMatchers.isNull(),
                reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(!user.contains("【World setting】"), "未装配 → 不注入前缀: " + user);
        assertTrue(user.contains("润色 Prompt"), "模板 prompt 保留: " + user);
    }

    @Test
    void decidePolishFailureFallsBackToSkeleton() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(null, "test-model", 10, 5, 15, 1L));
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent(), "AI 失败不阻断（回退骨架）");
        assertTrue(String.valueOf(d.get().get("actionDetail")).length() > 0, "骨架原文产出");
        assertTrue(String.valueOf(d.get().get("reason")).length() > 0, "reason 给出行为理由");
        // The skeleton and the polish are implementation forms and never enter narrative fields (D-05): the
        // player-visible reason must not say "programmatic skeleton (0 AI)".
        assertFalse(String.valueOf(d.get().get("reason")).contains("程序化骨架"), "reason 不得含实现层标记");
    }

    @Test
    void decidePolishForbiddenConflictFallsBackToSkeleton() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        // The hard gate forbids travelling alone; when the polished AI text hits that, it is out of bounds and falls
        // back to the skeleton.
        when(compliancePort.forbiddenItems(anyLong(), any()))
                .thenReturn(java.util.List.of("不能独自远行"));
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("独自远行去山上摘果子", "test-model", 10, 5, 15, 1L));
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent(), "越界回退骨架而非阻断");
        assertFalse(String.valueOf(d.get().get("actionDetail")).contains("独自远行"),
                "越界文本被丢弃，骨架产出");
    }

    @Test
    void decidePolishRateZeroNeverCallsAi() {
        growthProperties.getStageGating().setPolishRateSpecial(0.0);
        growthProperties.getStageGating().setPolishRateCommon(0.0);
        strategy.decide(ctx(NpcKind.SPECIAL, "CHILD", null, null, 14L * 3600));
        strategy.decide(ctx(NpcKind.COMMON, "ELDER", null, null, 10L * 3600));
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    @Test
    void decidePolishBlankTextFallsBack() {
        growthProperties.getStageGating().setPolishRateSpecial(1.0);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("   ", "test-model", 10, 5, 15, 1L));
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 14L * 3600));
        assertTrue(d.isPresent(), "空白润色回退骨架");
        assertTrue(String.valueOf(d.get().get("reason")).length() > 0, "reason 给出行为理由");
        assertFalse(String.valueOf(d.get().get("reason")).contains("程序化骨架"), "reason 不得含实现层标记");
    }

    // ==================== Time-of-day resolution ====================

    @Test
    void decideUsesCtxGameSecondForPeriod() {
        // Ten o'clock is daytime, so reason contains "daytime".
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 10L * 3600));
        assertTrue(d.isPresent());
        assertTrue(String.valueOf(d.get().get("reason")).contains("白天"), "10 点=昼");
    }

    @Test
    void decideFallsBackToEngineClockWhenGameSecondNull() {
        when(worldClockService.currentEngineGameSecond(100L)).thenReturn(6L * 3600);
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, null));
        assertTrue(d.isPresent(), "gameSecond null → 引擎时钟兜底（6 点=晨）");
        assertTrue(String.valueOf(d.get().get("reason")).contains("清晨"));
    }

    // ==================== Exception isolation ====================

    @Test
    void decideToleratesMissingDependencies() {
        strategy = com.holzyn.actor.testsupport.PortStubs.fill(new DevelopmentalGatingStrategy()); // No dependency is wired.
        Optional<Map<String, Object>> d = strategy.decide(ctx(NpcKind.SPECIAL, "CHILD",
                null, null, 10L * 3600));
        assertTrue(d.isPresent(), "依赖全缺失 → 程序化骨架照常产出（零阻断）");
        assertTrue(String.valueOf(d.get().get("actionDetail")).length() > 0);
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }
}
