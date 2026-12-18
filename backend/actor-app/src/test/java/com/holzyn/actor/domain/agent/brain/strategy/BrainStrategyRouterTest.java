package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for BrainStrategyRouter, the pluggable decision strategy router from P2-3.
 *
 * It verifies that the chain is assembled in descending priority order, that the chain of responsibility stops at the
 * first hit, meaning lower priorities are no longer tried after a high-priority hit, that applies filters by character
 * type and brain tier, that an empty chain returns null, that a hit writes a decision-chain trace with
 * stepType=brain_strategy, that the product carries the matched strategy, its priority and the step record, and that a
 * newly registered strategy joins the chain immediately, which is the semantics of the O6 injection point.
 */
class BrainStrategyRouterTest {

    private final Consumer<AiCallTrace>[] capturedSink = new Consumer[1];
    private final List<AiCallTrace> traces = new ArrayList<>();

    @BeforeEach
    void setUp() {
        AgentCallContext.bind(new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter());
    }

    @AfterEach
    void tearDown() {
        AgentCallContext.bind(null);
        AiCallContext.setSink(null);
    }

    private void captureTraces() {
        capturedSink[0] = traces::add;
        AiCallContext.setSink(capturedSink[0]);
    }

    /** A programmable test strategy with a fixed behaviour and a hit switch. */
    private static class StubStrategy implements BrainStrategy {
        private final String name;
        private final int priority;
        private final boolean hit;
        private final NpcKind kind;
        private final boolean programmaticOnly;
        private final boolean skipProgrammatic;

        StubStrategy(String name, int priority, boolean hit) {
            this(name, priority, hit, null, false, false);
        }

        StubStrategy(String name, int priority, boolean hit, NpcKind kind, boolean programmaticOnly) {
            this(name, priority, hit, kind, programmaticOnly, false);
        }

        StubStrategy(String name, int priority, boolean hit, NpcKind kind,
                     boolean programmaticOnly, boolean skipProgrammatic) {
            this.name = name;
            this.priority = priority;
            this.hit = hit;
            this.kind = kind;
            this.programmaticOnly = programmaticOnly;
            this.skipProgrammatic = skipProgrammatic;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public int priority() {
            return priority;
        }

        @Override
        public boolean applies(DecisionContext ctx) {
            if (kind != null && kind != ctx.kind()) {
                return false;
            }
            if (programmaticOnly && !"programmatic".equals(ctx.brainLevel())) {
                return false;
            }
            if (skipProgrammatic && "programmatic".equals(ctx.brainLevel())) {
                return false;
            }
            return true;
        }

        @Override
        public Optional<Map<String, Object>> decide(DecisionContext ctx) {
            if (!hit) {
                return Optional.empty();
            }
            return Optional.of(Map.of("action", "策略动作-" + name, "actionType", "custom"));
        }
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character() {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").currentActivity("在茶馆喝茶").build();
    }

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character(String stage) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type("special").currentActivity("在茶馆喝茶")
                .stage(stage).build();
    }

    private DecisionContext ctx(NpcKind kind, String brainLevel) {
        return new DecisionContext(100L, character(), 1L, kind, brainLevel, "情境", null, null, false);
    }

    /** The chain is tried in descending priority, so the highest priority hits first. */
    @Test
    void chainTriesByPriorityDescendingAndFirstHitWins() {
        AtomicInteger called = new AtomicInteger();
        BrainStrategy high = new StubStrategy("high", 100, true) {
            @Override
            public Optional<Map<String, Object>> decide(DecisionContext ctx) {
                called.incrementAndGet();
                return super.decide(ctx);
            }
        };
        BrainStrategy low = new StubStrategy("low", 10, true) {
            @Override
            public Optional<Map<String, Object>> decide(DecisionContext ctx) {
                called.incrementAndGet();
                return Optional.of(Map.of("action", "低优先级不应被调", "actionType", "custom"));
            }
        };
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(low, high));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out);
        assertEquals("high", out.hitStrategy(), "高优先级先命中");
        assertEquals(100, out.priority());
        assertEquals("策略动作-high", out.decision().get("action"));
        assertEquals(1, called.get(), "命中后低优先级不再尝试（链式责任首中即胜）");
        assertEquals("high✓命中", out.steps().get(out.steps().size() - 1));
    }

    /** A miss moves on to the next strategy until one hits, which is the chain of responsibility. */
    @Test
    void chainFallsThroughUntilHit() {
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("a", 90, false),
                new StubStrategy("b", 60, false),
                new StubStrategy("c", 30, true)));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out);
        assertEquals("c", out.hitStrategy());
        assertEquals(3, out.steps().size(), "前两步未命中记录在案");
        assertTrue(out.steps().contains("a×未命中"));
        assertTrue(out.steps().contains("b×未命中"));
    }

    /** When nothing hits, the empty chain returns null and the caller applies its own fallback. */
    @Test
    void chainEmptyReturnsNull() {
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("a", 90, false),
                new StubStrategy("b", 60, false)));

        assertNull(router.decide(ctx(NpcKind.SPECIAL, "full")));
    }

    /** applies filters by character type: a COMMON context never enters a strategy exclusive to SPECIAL. */
    @Test
    void appliesFiltersByKind() {
        BrainStrategy specialOnly = new StubStrategy("special_only", 90, true, NpcKind.SPECIAL, false);
        BrainStrategy commonOnly = new StubStrategy("common_only", 80, true, NpcKind.COMMON, false);
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(specialOnly, commonOnly));

        DecisionOutcome common = router.decide(ctx(NpcKind.COMMON, null));
        assertEquals("common_only", common.hitStrategy(), "COMMON 链只含 COMMON 策略");

        DecisionOutcome special = router.decide(ctx(NpcKind.SPECIAL, "full"));
        assertEquals("special_only", special.hitStrategy(), "SPECIAL 链只含 SPECIAL 策略");
    }

    /** applies filters by brain tier: the programmatic tier skips every strategy that is not programmatic. */
    @Test
    void appliesFiltersByBrainLevel() {
        BrainStrategy progOnly = new StubStrategy("prog", 50, true, NpcKind.SPECIAL, true);
        BrainStrategy nonProg = new StubStrategy("deliberate", 60, true, NpcKind.SPECIAL, false, true);
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(progOnly, nonProg));

        DecisionOutcome prog = router.decide(ctx(NpcKind.SPECIAL, "programmatic"));
        assertEquals("prog", prog.hitStrategy(), "programmatic 档跳过深思策略");
        assertFalse(prog.steps().contains("deliberate×未命中"), "不适用策略不进入链");

        DecisionOutcome full = router.decide(ctx(NpcKind.SPECIAL, "full"));
        assertEquals("deliberate", full.hitStrategy(), "full 档深思策略优先");
    }

    /** A hit writes the decision-chain trace with stepType=brain_strategy. */
    @Test
    void hitRecordsDecisionTraceStep() {
        captureTraces();
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("hit", 80, true),
                new StubStrategy("miss", 40, false)));

        router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertFalse(traces.isEmpty(), "命中应写 trace 行");
        assertEquals("brain_strategy", traces.get(0).getStepType());
        assertTrue(traces.get(0).getContent().contains("hit"), "trace 内容含命中策略名");
    }

    /** An exception thrown by a strategy only skips that strategy, because failures are isolated, and the chain still hits a later one. */
    @Test
    void strategyExceptionIsolatedAndChainContinues() {
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("boom", 90, true) {
                    @Override
                    public Optional<Map<String, Object>> decide(DecisionContext ctx) {
                        throw new IllegalStateException("策略炸了");
                    }
                },
                new StubStrategy("safe", 40, true)));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out);
        assertEquals("safe", out.hitStrategy(), "异常策略被跳过，链继续");
        assertTrue(out.steps().contains("boom×异常"));
    }

    /** Pluggability: a new strategy joins the chain as soon as it is registered in the strategy collection, which is the semantics of the O6 developmental gating injection point. */
    @Test
    void newlyRegisteredStrategyJoinsChain() {
        List<BrainStrategy> list = new ArrayList<>(List.of(
                new StubStrategy("base", 40, true)));
        BrainStrategyRouter router = new BrainStrategyRouter(list);

        // Simulate a future module registering a new strategy, such as the O6 developmental stage gating: joining the
        // collection means joining the chain.
        list.add(new StubStrategy("stage_gate", 70, true));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));
        assertEquals("stage_gate", out.hitStrategy(), "新策略按 priority 优先命中");
    }

    /** Proof of the O6 injection point: the real DevelopmentalGatingStrategy joins the chain on registration, hitting in a restricted stage and skipped once grown up. */
    @Test
    void realStageGatingStrategyJoinsChain() {
        DevelopmentalGatingStrategy gating =
                com.holzyn.actor.testsupport.PortStubs.fill(new DevelopmentalGatingStrategy());
        // The case is about the stage gate, so the growth switch has to be on; a stub that reports it off
        // would make the strategy decline before the chain order is ever exercised.
        com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthGate =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.growth.GrowthRuntimePort.class);
        org.mockito.Mockito.when(growthGate.growthEnabled()).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(gating, "growthProperties", growthGate);
        // the random source is injected by the container; without injection the skeleton orders
        // deterministically by content, and this case only asserts the chain order and the product.
        gating.setDeterministicRandom(com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource());
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("base", 40, true), gating));

        // Restricted stage CHILD: stage_gating with priority=90 hits before base.
        var child = character("CHILD");
        DecisionOutcome restricted = router.decide(new DecisionContext(
                100L, child, 1L, NpcKind.SPECIAL, "full", null, null, null, false));
        assertNotNull(restricted);
        assertEquals("stage_gating", restricted.hitStrategy(), "受限阶段 → 阶段门控按 priority=90 先命中");
        assertEquals(90, restricted.priority());
        assertNotNull(restricted.decision().get("actionDetail"), "阶段行为文本产出");

        // Adult stage YOUTH: gating does not apply, applies=false, so the chain continues to base.
        var adult = character("YOUTH");
        DecisionOutcome adultOut = router.decide(new DecisionContext(
                100L, adult, 1L, NpcKind.SPECIAL, "full", null, null, null, false));
        assertNotNull(adultOut);
        assertEquals("base", adultOut.hitStrategy(), "成年阶段 → 阶段门控不适用，链继续");
        assertFalse(adultOut.steps().contains("stage_gating×未命中"), "不适用策略不进链（applies 过滤）");
    }

    // ==================== Sideline checks (introspection versus behaviour consistency, candidate A) ====================

    /** The sideline checker, invoked automatically once the chain produces a decision and collected through DecisionPostCheck. */
    @Test
    void postChecksCalledAfterHit() {
        captureTraces();
        List<String> checked = new ArrayList<>();
        DecisionPostCheck check = new DecisionPostCheck() {
            @Override
            public String name() {
                return "self_check";
            }

            @Override
            public void check(DecisionContext ctx, Map<String, Object> decision) {
                checked.add(String.valueOf(decision.get("action")));
            }
        };
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("hit", 80, true)));
        ReflectionTestUtils.setField(router, "postChecks", List.of(check));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out, "校验器不阻断决策产出");
        assertEquals("策略动作-hit", out.decision().get("action"));
        assertEquals(1, checked.size(), "命中后调用旁路校验器一次");
        assertEquals("策略动作-hit", checked.get(0), "校验器收到已产出决策");
    }

    /** Sideline checker failure isolation: an exception thrown by the checker does not affect the returned decision. */
    @Test
    void postCheckExceptionIsolated() {
        captureTraces();
        DecisionPostCheck boom = new DecisionPostCheck() {
            @Override
            public String name() {
                return "self_check";
            }

            @Override
            public void check(DecisionContext ctx, Map<String, Object> decision) {
                throw new IllegalStateException("校验器炸了");
            }
        };
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("hit", 80, true)));
        ReflectionTestUtils.setField(router, "postChecks", List.of(boom));

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out, "校验器异常被隔离，决策照常返回");
        assertEquals("hit", out.hitStrategy());
    }

    /** When the sideline checker is not wired, meaning null, the decision proceeds as usual and no check runs. */
    @Test
    void postChecksUnwiredNoEffect() {
        captureTraces();
        BrainStrategyRouter router = new BrainStrategyRouter(List.of(
                new StubStrategy("hit", 80, true)));
        // postChecks defaults to List.of() when the field was not injected, so no check runs.

        DecisionOutcome out = router.decide(ctx(NpcKind.SPECIAL, "full"));

        assertNotNull(out);
        assertEquals("hit", out.hitStrategy());
    }
}
