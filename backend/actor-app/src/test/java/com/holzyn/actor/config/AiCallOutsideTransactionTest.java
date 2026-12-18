package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.agent.thinking.service.PlanningService;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Regression of an architecture invariant: an AI call must never run inside a database transaction, a rule
 * fixed after three rounds of world run tests.
 *
 * The rule needs a test because H2 holds a row lock until the transaction commits, while an AI call is a
 * network wait measured in seconds. Real measurements gave an average of 42 seconds and a maximum of 65 for
 * day planning, 17.6 seconds for actions, and 6.2 seconds for crowd decisions. As soon as a transaction wraps
 * the AI call, the lock is held for tens of seconds, any other thread writing the same table hits the lock
 * timeout of ten seconds and fails again on retry, and an already paid AI result is discarded, as happened with
 * emotion evaluation, or world advance is dragged down.
 *
 * The evidence from the three rounds was as follows. The first round logged 56 lock timeouts on the actor state
 * table and lost 4 emotion write-backs, held by the L1 vectorisation HTTP call nested inside the transaction of
 * the action execution service. The second round proved with a thread dump that the world froze for 14 minutes,
 * because the hourly dispatch waited without a bound on a hung day plan whose transaction was provided by the
 * planning service. The third round logged 17 lock timeouts and 2 lost emotions, all inside the 40 second window
 * of crowd scheduling, held by the loop-level transaction of the programmatic crowd scheduling method, which
 * contained several crowd decision AI calls.
 *
 * This test uses reflection to assert that these methods carry no transactional annotation, so a later
 * reintroduction turns red here instead of costing several rounds of lock investigation during a world run. The
 * write phase is served by short downstream transactions such as recording a plan, applying a crowd action,
 * setting activities, setting daily plans, and crowd schedule notification.
 *
 * The class belongs to the config module, which holds regression tests of cross-domain architecture constraints
 * and stays decoupled from the domains it constrains.
 */
class AiCallOutsideTransactionTest {

    /**
     * Dialogue batch extraction: the digest call is a seconds-long AI call over the 40 most recent messages,
     * producing both memory and claims output, so it must run outside a transaction, and persistence is served
     * by the short transactions of the world fact service and the agent memory service.
     */
    @Test
    @DisplayName("对话批量抽取 dialog_digest 不得带 @Transactional（AI 在事务外）")
    void dialogDigestIsNotTransactional() throws Exception {
        Class<?> digest = Class.forName("com.holzyn.actor.domain.world.dialog.service.DialogDigestService");
        assertNoTransaction(digest, "digest",
                Class.forName("com.holzyn.actor.domain.world.dialog.model.DialogDigestRequest"));
    }

    /**
     * Behaviour adjudication: when the rules are unsure, one adjudication AI call runs outside the transaction
     * and only then does the short execution transaction start, so the adjudication entry point itself must carry
     * no transactional annotation.
     */
    @Test
    @DisplayName("行为裁决入口与 AI 裁决不得带 @Transactional（AI 在事务外，执行才进事务）")
    void actionAdjudicationIsNotTransactional() throws Exception {
        Class<?> svc = Class.forName("com.holzyn.actor.domain.world.adjudicate.service.ActionAdjudicationService");
        assertNoTransaction(svc, "executeGated", Long.class);
        assertNoTransaction(svc, "adjudicateBeforeExecute", Long.class);
        Class<?> ai = Class.forName("com.holzyn.actor.domain.world.adjudicate.service.AdjudicationAiService");
        assertNoTransaction(ai, "adjudicate",
                Class.forName("com.holzyn.actor.domain.world.adjudicate.model.AdjudicationContext"));
    }

    /**
     * World advance orchestration: both the self-driven path and the external clock path contain large amounts
     * of AI work such as decisions, planning, and world events, so they must carry no transaction.
     */
    @Test
    @DisplayName("世界引擎推进编排不得带 @Transactional（AI 调用在事务内会长期持锁）")
    void worldEngineAdvanceIsNotTransactional() throws Exception {
        Class<?> engine = Class.forName("com.holzyn.actor.domain.world.engine.WorldEngine");
        assertNoTransaction(engine, "advanceProject", Long.class, LocalDateTime.class);
        assertNoTransaction(engine, "advanceProject", Long.class, LocalDateTime.class, boolean.class);
        assertNoTransaction(engine, "advanceProjectExternal", Long.class, long.class);
    }

    /**
     * Daily plan chain: day planning is the slowest AI call in the whole system, averaging 42 seconds and
     * peaking at 65, so a transaction must never stay open across it.
     */
    @Test
    @DisplayName("规划服务（目标/日计划/重排）不得带 @Transactional")
    void planningServiceAiMethodsAreNotTransactional() throws Exception {
        Class<?> planning = PlanningService.class;
        assertNoTransaction(planning, "generateGoal", Long.class, String.class, Long.class);
        assertNoTransaction(planning, "ensurePlanDay", Long.class, String.class, Long.class);
        assertNoTransaction(planning, "planDay", Long.class, String.class, long.class);
        assertNoTransaction(planning, "replanOnDisruption", Long.class, String.class, Long.class, String.class);
    }

    /**
     * Crowd routine scheduling: one transaction would chain several resident crowd decisions of about six
     * seconds each, and it was the direct holder of the 17 lock timeouts in the third round.
     */
    @Test
    @DisplayName("人群作息调度不得带 @Transactional（循环内含多次人群 AI 决策）")
    void crowdScheduleIsNotTransactional() throws Exception {
        Class<?> crowd = OrdinaryNpcService.class;
        assertNoTransaction(crowd, "scheduleProgrammatic", Long.class);
        assertNoTransaction(crowd, "scheduleProgrammaticByGameHour", Long.class, int.class);
        assertNoTransaction(crowd, "scheduleProgrammaticByGameHour", Long.class, int.class, Long.class);
        // Batch persistence can trigger the two-stage fallback character creation of two AI calls per person,
        // so the transaction must be removed.
        assertNoTransaction(crowd, "batchSave", Long.class,
                Class.forName("java.util.List"));
    }

    /**
     * Emotion evaluation chain: the AI call and persistence are layered, with the AI outside the transaction and
     * persistence in a short transaction with backoff retries.
     */
    @Test
    @DisplayName("情绪/人群决策核心不得带 @Transactional（AI 在事务外，落库分层）")
    void npcEmotionAndCrowdDecisionAreNotTransactional() throws Exception {
        Class<?> state = Class.forName("com.holzyn.actor.domain.npc.state.service.NpcStateService");
        assertNoTransaction(state, "evaluateEmotion", Long.class, String.class, String.class, String.class,
                String.class, Long.class);
        assertNoTransaction(state, "decideCrowdAction", Long.class,
                Class.forName("com.holzyn.actor.domain.npc.profile.entity.ActorCharacter"), Long.class);
        assertNoTransaction(state, "decideCrowdAction", Long.class,
                Class.forName("com.holzyn.actor.domain.npc.profile.entity.ActorCharacter"), Long.class,
                String.class);
    }

    /**
     * Persona generation and completion chain, added later: neither the two-stage AI profile creation, which
     * averages 72 to 96 seconds, nor AI completion of missing dimensions may be wrapped in a transaction. Three
     * transactional methods inherited from the earlier persona work are removed here, and their persistence is
     * served by the short transaction of the persona save, which keeps the version history in the same
     * transaction.
     */
    @Test
    @DisplayName("档案 AI 生成/补全不得带 @Transactional（建档是数十秒级 AI 调用）")
    void characterCardAiMethodsAreNotTransactional() throws Exception {
        Class<?> cards = Class.forName("com.holzyn.actor.domain.character.service.CharacterCardService");
        assertNoTransaction(cards, "generateCard", Long.class);
        assertNoTransaction(cards, "generateCard", Long.class, boolean.class);
        assertNoTransaction(cards, "generateAllCards", Long.class);
        assertNoTransaction(cards, "generateMissingCards", Long.class);
        assertNoTransaction(cards, "completeMissingDims", Long.class);
    }

    /**
     * Spatial generation chain: AI generation of the space available at this moment, a seconds-long call, is
     * triggered by the space guard, the regeneration trigger, and the periodic recompute, and must never be
     * wrapped in a transaction. Persistence is served by the short transactions of the repositories themselves,
     * which commit the space row and the log row independently.
     */
    @Test
    @DisplayName("G2 此刻可发生空间生成链路不得带 @Transactional（空间 AI 生成是秒级调用）")
    void growthSpaceAiMethodsAreNotTransactional() throws Exception {
        Class<?> space = Class.forName("com.holzyn.actor.domain.growth.space.GrowthSpaceService");
        assertNoTransaction(space, "ensureSpace", Long.class, String.class, Long.class);
        assertNoTransaction(space, "triggerRegenerate", Long.class, String.class,
                Class.forName("com.holzyn.actor.domain.growth.space.GrowthSpaceTrigger"), Long.class);
        assertNoTransaction(space, "periodicRecompute", Long.class, Long.class);
    }

    /**
     * Life stage chain: the daily check, stage transition, and death path move AI narration to an asynchronous
     * virtual thread so the main flow is not blocked, but the methods themselves can still chain several AI
     * triggers such as space recompute and narration, so they must carry no transactional annotation.
     */
    @Test
    @DisplayName("G2 阶段机日检/跨越/死亡链路不得带 @Transactional（触发空间重算与 AI 叙事）")
    void developmentalStageAiMethodsAreNotTransactional() throws Exception {
        Class<?> stage = Class.forName("com.holzyn.actor.domain.growth.stage.DevelopmentalStageService");
        assertNoTransaction(stage, "backfillBirthSeconds", Long.class, Long.class);
        assertNoTransaction(stage, "dailyMaintenance", Long.class, Long.class);
        assertNoTransaction(stage, "checkStageTransitions", Long.class, Long.class);
        assertNoTransaction(stage, "refreshPhysioCoefs", Long.class);
        assertNoTransaction(stage, "executeDeath", Long.class,
                Class.forName("com.holzyn.actor.shared.dto.character.NpcDiagnosticView"), Long.class,
                String.class);
        assertNoTransaction(stage, "fastForwardAge", Long.class, Long.class, int.class, Long.class);
        assertNoTransaction(stage, "forceDeath", Long.class, Long.class, Long.class, String.class);
    }

    /**
     * Decision and dialogue chain: the decision path with its seconds-long action generation call and the
     * dialogue and group chat reply path with a streaming AI call are both long flows outside a transaction, so
     * the assertion is that they carry no transactional annotation.
     */
    @Test
    @DisplayName("G2 决策与对话/群聊链路不得带 @Transactional（AI 决策与流式回复在事务外）")
    void decisionAndRoleplayAiMethodsAreNotTransactional() throws Exception {
        Class<?> decision = Class.forName("com.holzyn.actor.domain.agent.thinking.DecisionService");
        assertNoTransaction(decision, "generateDecision",
                Class.forName("com.holzyn.actor.shared.dto.character.CharacterProfileView"),
                Long.class, String.class);
        Class<?> roleplay = Class.forName("com.holzyn.actor.domain.agent.roleplay.service.RoleplayService");
        assertNoTransaction(roleplay, "generateSingleReply",
                Class.forName("org.springframework.web.servlet.mvc.method.annotation.SseEmitter"),
                Class.forName("com.holzyn.actor.shared.dto.dialogue.ConversationView"),
                long.class, Long.class, Long.class);
        // Auto play drives the same single-chat beats without an SSE request; a transaction here would hold
        // the conversation rows for the whole performance
        assertNoTransaction(roleplay, "generateSingleReplyHeadless",
                Class.forName("com.holzyn.actor.shared.dto.dialogue.ConversationView"),
                long.class, Long.class, Long.class,
                java.util.concurrent.atomic.AtomicBoolean.class);
        assertNoTransaction(roleplay, "generateGroupMember",
                Class.forName("org.springframework.web.servlet.mvc.method.annotation.SseEmitter"),
                Class.forName("com.holzyn.actor.shared.dto.dialogue.ConversationView"),
                Class.forName("com.holzyn.actor.shared.dto.dialogue.ConversationMemberView"),
                Long.class, java.util.concurrent.atomic.AtomicBoolean.class, java.util.Set.class);
    }

    /**
     * Persona and mask chain: the persona shift evaluation, a seconds-long AI verdict, and the social mask PAD
     * computation, which sits on the perception hot path, delegates to breach detection, and writes back, must
     * never be wrapped in a transaction. Persistence is served by the short transactions of the repositories,
     * which commit the shift log row and the state row independently.
     */
    @Test
    @DisplayName("G3 人格偏移评估与面具表达计算不得带 @Transactional（AI 判定与感知热路径在事务外）")
    void growthG3AiMethodsAreNotTransactional() throws Exception {
        Class<?> shift = Class.forName("com.holzyn.actor.domain.growth.evolution.PersonalityShiftService");
        assertNoTransaction(shift, "assess", Long.class, String.class, String.class, Long.class);
        Class<?> mask = Class.forName("com.holzyn.actor.domain.growth.mask.MaskService");
        assertNoTransaction(mask, "computeExpressed", Long.class, String.class, Long.class,
                Class.forName("java.util.List"), String.class);
    }

    /**
     * Reproduction chain: the AI verdicts of attraction, proposal, and fertility, the wedding narrative, and the
     * newborn naming and appearance calls, together with the seven step newborn flow and the staged reveal of
     * the infant profile, which reuses AI completion of missing dimensions, must never be wrapped in a
     * transaction. Persistence is served by the short transactions of the repositories, which commit the
     * romantic and marriage edges, the pedigree edges, the genome row, and the newborn row independently.
     */
    @Test
    @DisplayName("G4 婚育/新生儿/婴儿揭示链路不得带 @Transactional（AI 判定与叙事在事务外）")
    void growthG4AiMethodsAreNotTransactional() throws Exception {
        Class<?> marriage = Class.forName("com.holzyn.actor.domain.growth.romance.MarriageService");
        assertNoTransaction(marriage, "dailyCheck", Long.class, Long.class);
        assertNoTransaction(marriage, "performWedding", Long.class,
                Class.forName("com.holzyn.actor.shared.dto.character.NpcDiagnosticView"),
                Class.forName("com.holzyn.actor.shared.dto.character.NpcDiagnosticView"), Long.class);
        Class<?> offspring = Class.forName("com.holzyn.actor.domain.growth.genetic.OffspringGenerator");
        assertNoTransaction(offspring, "createOffspring", Long.class, String.class, String.class, Long.class);
        Class<?> bootstrap = Class.forName("com.holzyn.actor.domain.growth.persona.PersonaBootstrapService");
        assertNoTransaction(bootstrap, "completeDims", Long.class, Long.class,
                Class.forName("java.util.List"));
        Class<?> reveal = Class.forName("com.holzyn.actor.domain.growth.infant.InfantRevealService");
        assertNoTransaction(reveal, "revealOnStageTransition", Long.class, Long.class, String.class);
    }

    /**
     * Decision model calls are AI calls too, since they wait on the network for milliseconds to seconds, so no
     * public method that contains one may carry a transactional annotation. Otherwise the call holds the state
     * row lock for a long time inside the transaction, which violates the architecture invariant that methods
     * containing an AI call use no transaction.
     */
    @Test
    @DisplayName("N1 决策模型 判定客户端不得带 @Transactional（决策模型 调用同样是 AI 调用）")
    void decisionClientIsNotTransactional() throws Exception {
        Class<?> decisionClient = Class.forName("com.holzyn.actor.ai.decision.DecisionCallClient");
        assertNoTransaction(decisionClient, "evaluate",
                Long.class, Long.class, Long.class, String.class, Class.forName("java.util.List"));
        assertNoTransaction(decisionClient, "evaluateOnce",
                Long.class, Long.class, Long.class, String.class, Class.forName("java.util.List"));
        assertNoTransaction(decisionClient, "healthCheck", Long.class, Long.class);
        Class<?> textDecision = Class.forName("com.holzyn.actor.ai.decision.text.TextDecisionClient");
        assertNoTransaction(textDecision, "evaluate",
                Long.class, Long.class, Long.class, String.class, Class.forName("java.util.List"));
    }

    /**
     * Decision model A/B batch orchestration, which chains the evaluate call of the decision model, a Qwen
     * re-ask of the same question, and judge scoring, together with the Qwen re-ask client that calls the chat
     * gateway, must carry no transactional annotation. Persistence is served by the short transactions of the
     * repositories, which save one sample at a time while comparing and scoring.
     */
    @Test
    @DisplayName("N2 决策模型 A/B 批跑与 Qwen 重问不得带 @Transactional（三路 AI 调用在事务外）")
    void decisionAbBatchIsNotTransactional() throws Exception {
        Class<?> abRunner = Class.forName("com.holzyn.actor.ai.decision.ab.DecisionAbBatchRunner");
        assertNoTransaction(abRunner, "runBatch", Long.class, String.class);
        Class<?> qwen = Class.forName("com.holzyn.actor.ai.decision.ab.QwenBaselineClient");
        assertNoTransaction(qwen, "ask",
                Long.class, Long.class, Long.class, String.class, String.class, String.class,
                Class.forName("com.holzyn.actor.ai.decision.DecisionQuestion"));
    }

    /**
     * Unified decision framework: the three decision question types and the batch form, the social willingness
     * gate with both the decision model and the Qwen escalation, the rejection cascade with its asynchronous
     * emotion evaluation, the three reproduction points, the two mask points, arbitration, and the guard rail
     * verdicts all go through AI, so none of them may carry a transactional annotation, and persistence is
     * served by the short transactions of the repositories.
     */
    @Test
    @DisplayName("N3 判定类落地全链路不得带 @Transactional（决策模型 判定 + 升级 Qwen + 拒绝连锁）")
    void decisionJudgeLayerIsNotTransactional() throws Exception {
        Class<?> gate = Class.forName("com.holzyn.actor.ai.decision.gate.DecisionGate");
        assertNoTransaction(gate, "booleanDecision", Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.ai.decision.DecisionState"), String.class);
        assertNoTransaction(gate, "choiceDecision", Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.ai.decision.DecisionState"), String.class);
        assertNoTransaction(gate, "scoreDecision", Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.ai.decision.DecisionState"), String.class);
        assertNoTransaction(gate, "booleanDecisions", Long.class, String.class, Class.forName("java.util.Map"),
                String.class);
        // Ownership changed: the social willingness gate moved into the decision domain together with the
        // decision layer, so the package name follows, while the assertion is still that evaluate and evaluate
        // batch carry no transactional annotation.
        Class<?> social = Class.forName("com.holzyn.actor.ai.decision.social.SocialWillingnessGate");
        assertNoTransaction(social, "evaluate", Long.class, Long.class, String.class, String.class);
        assertNoTransaction(social, "evaluateBatch", Long.class, Class.forName("java.util.Map"));
        Class<?> denial = Class.forName("com.holzyn.actor.domain.agent.roleplay.SocialDenialService");
        assertNoTransaction(denial, "onDenial", Long.class, String.class, String.class, String.class,
                String.class, String.class, Long.class);
        Class<?> escalation = Class.forName("com.holzyn.actor.ai.decision.gate.DecisionEscalationClient");
        assertNoTransaction(escalation, "ask", Long.class, Long.class, String.class, String.class,
                String.class, Class.forName("com.holzyn.actor.ai.decision.DecisionQuestion"));
        // The three reproduction verdicts, now routed through the decision gate port.
        Class<?> romance = Class.forName("com.holzyn.actor.domain.growth.romance.RomanceAttractionJudge");
        assertNoTransaction(romance, "decide",
                Class.forName("com.holzyn.actor.domain.growth.romance.RomanceDecisions$AttractionContext"));
        Class<?> proposal = Class.forName("com.holzyn.actor.domain.growth.romance.ProposalJudge");
        assertNoTransaction(proposal, "decide",
                Class.forName("com.holzyn.actor.domain.growth.romance.RomanceDecisions$ProposalContext"));
        Class<?> fertility = Class.forName("com.holzyn.actor.domain.growth.romance.FertilityJudge");
        assertNoTransaction(fertility, "decide",
                Class.forName("com.holzyn.actor.domain.growth.romance.RomanceDecisions$FertilityContext"));
        // The two mask verdicts.
        Class<?> maskCtx = Class.forName("com.holzyn.actor.domain.growth.mask.MaskContextJudge");
        assertNoTransaction(maskCtx, "decide", Long.class, String.class, String.class, String.class);
        Class<?> maskBreach = Class.forName("com.holzyn.actor.domain.growth.mask.MaskBreachJudge");
        assertNoTransaction(maskBreach, "detect", Long.class, String.class, String.class, String.class,
                String.class);
        // Arbitration and guard rails.
        Class<?> negotiate = Class.forName("com.holzyn.actor.ai.decision.gate.NegotiateJudge");
        assertNoTransaction(negotiate, "decide", Long.class, Long.class, String.class);
        Class<?> guard = Class.forName("com.holzyn.actor.ai.decision.gate.GuardSemanticJudge");
        assertNoTransaction(guard, "check", Long.class, String.class, String.class);
        // Delegating entry points of the existing implementations, which cover both the decision model verdict
        // and the Qwen verdict.
        Class<?> aiRomance = Class.forName("com.holzyn.actor.domain.growth.romance.AiRomanceDecisionSource");
        assertNoTransaction(aiRomance, "decide",
                Class.forName("com.holzyn.actor.domain.growth.romance.RomanceDecisions$AttractionContext"));
    }

    /**
     * Spatial candidate selection: the decision orchestration, which runs a batch of semantic boolean
     * preconditions and one forward pass over the action choices through the decision model, and the mixed
     * decision batch of the gate must carry no transactional annotation. The existing assertions already cover
     * the public entry points of the crowd action decision and the general decision generation.
     */
    @Test
    @DisplayName("N4 空间候选选择链路不得带 @Transactional（混合批量一次前向 = 决策模型 调用）")
    void decisionSpaceDecisionIsNotTransactional() throws Exception {
        Class<?> gate = Class.forName("com.holzyn.actor.ai.decision.gate.DecisionGate");
        assertNoTransaction(gate, "mixedDecisions", Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.ai.decision.DecisionState"), Class.forName("java.util.Map"));
        Class<?> utils = Class.forName("com.holzyn.actor.domain.growth.space.SpaceDecisionServiceUtils");
        assertNoTransaction(utils, "decide",
                Class.forName("com.holzyn.actor.shared.port.decision.DecisionGatePort"),
                Long.class, Long.class, Class.forName("java.util.List"),
                Class.forName("com.holzyn.actor.domain.growth.space.SpacePreconditionEvaluator$Context"),
                String.class);
    }

    /**
     * Cognitive attention and high-frequency micro decisions: the per tick batch for every NPC, which runs two
     * forward passes of the gate, the event relevance batch, the event-driven recompute trigger with its three
     * detection points and relationship delta evaluation, where a detection point may be submitted
     * asynchronously from inside a transactional stack, the accident verdict, which is disabled by default and
     * opened only for debugging, the persona shift assessment with its asynchronous and cycle check entry points,
     * and the mixed batch of the gate. None of them may carry a transactional annotation, and persistence is
     * served by the short transactions of the repositories.
     */
    @Test
    @DisplayName("N5 认知 LOD + 高频微决策 + 事件驱动重算全链路不得带 @Transactional")
    void decisionN5AiMethodsAreNotTransactional() throws Exception {
        Class<?> gate = Class.forName("com.holzyn.actor.ai.decision.gate.DecisionGate");
        assertNoTransaction(gate, "mixedBatchDecisions", Long.class, String.class,
                Class.forName("java.util.Map"), Class.forName("java.util.Map"));
        Class<?> attention = Class.forName("com.holzyn.actor.domain.growth.attention.CognitiveAttentionService");
        assertNoTransaction(attention, "tickAsync", Long.class, Long.class);
        assertNoTransaction(attention, "eventRelevanceAsync", Long.class,
                Class.forName("com.holzyn.actor.shared.dto.world.WorldEventView"));
        Class<?> trigger = Class.forName("com.holzyn.actor.domain.growth.space.SpaceTriggerJudge");
        assertNoTransaction(trigger, "onEmotionEval", Long.class, String.class, String.class,
                String.class, Double.class, Long.class);
        assertNoTransaction(trigger, "onRelationJump", Long.class, String.class, String.class,
                String.class, String.class, Long.class);
        assertNoTransaction(trigger, "onMaskContextChange", Long.class, String.class, String.class,
                String.class, Long.class);
        assertNoTransaction(trigger, "evaluateRelationDeltaAsync", Long.class, String.class, String.class,
                String.class, String.class, int.class, Long.class);
        Class<?> accident = Class.forName("com.holzyn.actor.domain.growth.evolution.AccidentJudge");
        assertNoTransaction(accident, "onEvent",
                Class.forName("com.holzyn.actor.shared.dto.world.WorldEventView"));
        Class<?> shift = Class.forName("com.holzyn.actor.domain.growth.evolution.PersonalityShiftService");
        assertNoTransaction(shift, "assessAsync", Long.class, String.class, String.class, Long.class);
        assertNoTransaction(shift, "cycleCheck", Long.class, Long.class);
    }

    /**
     * Memory write concurrency: the long AI chains of the memory and chronicle domains, namely reflection at
     * about 48 seconds with a nested L3 self edit at about 82, L1 to L2 and L2 to L3 distillation, L1 gradual
     * fuzzing with sleep cleanup and trivia merging, and chronicle instant and daily distillation with entity
     * state verdicts, must carry no transactional annotation. The old implementation wrapped the AI in
     * transactions, nesting a second AI round inside the reflection transaction and holding locks across entries
     * during distillation, fuzzing, and cleanup, which produced 79 lock timeouts on the memory table and 26
     * failed reflections that paid for the AI call again on retry. The write phase is served by short downstream
     * transactions such as recording a reflection, rechecking memories, downgrading evidence, and saving; the
     * positive assertions live in the memory write phase short transaction test.
     */
    @Test
    @DisplayName("P0-2 记忆/编年史 AI 链路不得带 @Transactional（反思/蒸馏/模糊/清洗/提炼）")
    void memoryAiChainsAreNotTransactional() throws Exception {
        // Reflection chain: both AI rounds run outside the transaction, and the second one runs after commit.
        Class<?> reflection = Class.forName("com.holzyn.actor.domain.agent.learning.ReflectionService");
        assertNoTransaction(reflection, "reflect", Long.class, String.class, Long.class);
        // Distillation chain: the L1 to L2 and L2 to L3 scans and the single entry variants, with the AI outside
        // the transaction and a short save transaction in the write phase.
        Class<?> distill = Class.forName("com.holzyn.actor.domain.memory.service.MemoryDistillService");
        assertNoTransaction(distill, "scanL1toL2", Long.class, Long.class);
        assertNoTransaction(distill, "distillL1toL2", Long.class,
                Class.forName("com.holzyn.actor.domain.memory.entity.ActorMemoryFuzzState"), Long.class);
        assertNoTransaction(distill, "scanL2toL3", Long.class, Long.class);
        assertNoTransaction(distill, "consolidateL2toL3", Long.class,
                Class.forName("com.holzyn.actor.domain.memory.entity.ActorMemory"), Long.class);
        // Fuzz and sleep cleanup chain: gradual fuzzing, sleep cleanup combining distillation and trivia merging,
        // and trivia merging itself, each with its own AI call.
        Class<?> fuzz = Class.forName("com.holzyn.actor.domain.memory.service.L1FuzzificationService");
        assertNoTransaction(fuzz, "scanDueFuzz", Long.class, Long.class);
        assertNoTransaction(fuzz, "fuzzOne", Long.class,
                Class.forName("com.holzyn.actor.domain.memory.entity.ActorMemoryFuzzState"), Long.class);
        assertNoTransaction(fuzz, "triggerFuzz", Long.class, Long.class, Long.class);
        assertNoTransaction(fuzz, "onSleepAction", Long.class, String.class, Long.class);
        assertNoTransaction(fuzz, "sleepCleanup", Long.class, String.class, Long.class);
        assertNoTransaction(fuzz, "mergeTrivia", Long.class, String.class, Class.forName("java.util.List"),
                Long.class);
        // Chronicle chain: instant and daily distillation, entity state verdicts, and consolidation backfill,
        // with the AI outside the transaction and one short transaction per persisted row.
        Class<?> worldMem = Class.forName("com.holzyn.actor.domain.world.service.WorldMemoryService");
        assertNoTransaction(worldMem, "instantDistill", Long.class, Long.class,
                Class.forName("com.holzyn.actor.domain.world.entity.ActorEvent"));
        assertNoTransaction(worldMem, "dailyDistillIfNeeded", Long.class, Long.class, Long.class);
        assertNoTransaction(worldMem, "applyEntityUpdates", Long.class, Long.class, Long.class,
                Class.forName("java.util.List"));
        assertNoTransaction(worldMem, "consolidateWorldMemory", Long.class, Long.class, Long.class);
    }

    /**
     * World map generation orchestration, whose AI call takes seconds to minutes, must carry no transactional
     * annotation, and persistence is served by the short transaction of the world map persistence service.
     */
    @Test
    @DisplayName("M1 世界地图生成编排不得带 @Transactional（AI 生成在事务外，落库分层）")
    void worldMapGenerationIsNotTransactional() throws Exception {
        Class<?> gen = Class.forName("com.holzyn.actor.domain.worldmap.service.WorldMapGenerationService");
        assertNoTransaction(gen, "generate", Long.class, Long.class,
                Class.forName("com.holzyn.actor.domain.worldmap.dto.WorldMapGenerateRequest"));
        assertNoTransaction(gen, "generateForInit", Long.class, Long.class);
    }

    /**
     * Encounter trigger on the way, whose AI verdict is a seconds-long call, must carry no transactional
     * annotation. The AI runs outside any transaction on a virtual thread, persistence is served by the short
     * transactions of the repositories, and the movement cancel method keeps no transaction either so that the
     * engine hot path can call it.
     */
    @Test
    @DisplayName("M3 途中轻量交互不得带 @Transactional（AI 判定在事务外，落库分层）")
    void moveEncounterIsNotTransactional() throws Exception {
        Class<?> enc = Class.forName("com.holzyn.actor.domain.worldmap.service.MoveEncounterService");
        assertNoTransaction(enc, "maybeEncounter", Long.class, String.class,
                double.class, double.class, Long.class);
        Class<?> movement = Class.forName("com.holzyn.actor.domain.worldmap.service.MovementService");
        assertNoTransaction(movement, "cancelMove", Long.class, String.class, Long.class);
    }

    /**
     * World common knowledge summary: a refined 300 to 500 character summary distilled by AI from the latest
     * worldview, a seconds-long chat gateway call, is triggered after the worldview save commits and by the
     * periodic scan, so it must carry no transactional annotation. Persistence is served by the short
     * transaction of the world setting repository save, following the precedent of the world setting knowledge
     * synchronisation.
     */
    @Test
    @DisplayName("世界常识摘要生成/定期扫描不得带 @Transactional（AI 提炼在事务外，落库分层）")
    void worldCommonKnowledgeIsNotTransactional() throws Exception {
        Class<?> svc = Class.forName("com.holzyn.actor.domain.world.service.WorldCommonKnowledgeService");
        assertNoTransaction(svc, "generate", Long.class, Long.class);
        assertNoTransaction(svc, "scanAndBackfill");
    }

    /**
     * World initialisation: both the single step execution of the setup wizard, which runs the character card,
     * ordinary NPC, relationship, and world time AI calls, and the one-click chain must carry no transactional
     * annotation. The world name and introduction suggestion call is equally free of transactions, and
     * persistence is served by the short transaction that applies the world metadata.
     */
    @Test
    @DisplayName("世界初始化单步执行与世界名生成不得带 @Transactional（AI 在事务外，落库分层）")
    void worldInitStepsAreNotTransactional() throws Exception {
        Class<?> init = Class.forName("com.holzyn.actor.domain.project.service.WorldInitService");
        Class<?> wf = Class.forName("com.holzyn.actor.domain.project.service.WorkflowLog");
        assertNoTransaction(init, "runInit", Long.class, Long.class, boolean.class, wf);
        assertNoTransaction(init, "runStep", Long.class, Long.class, String.class, boolean.class, wf);
        Class<?> meta = Class.forName("com.holzyn.actor.domain.project.service.WorldMetaSuggestService");
        assertNoTransaction(meta, "suggest", Long.class, Long.class);
    }

    /**
     * Project level assistant: the dialogue orchestration, which makes a JSON mode tool decision call and a
     * streaming final answer call lasting seconds to minutes, must carry no transactional annotation, and
     * persistence is served by the short transaction of the assistant session service.
     */
    @Test
    @DisplayName("项目级 AI 助手对话编排不得带 @Transactional（工具循环与流式回答在事务外）")
    void assistantChatIsNotTransactional() throws Exception {
        Class<?> chat = Class.forName("com.holzyn.actor.domain.assistant.service.AssistantChatService");
        assertNoTransaction(chat, "chat", Long.class, Long.class, String.class, String.class,
                Class.forName("com.holzyn.actor.domain.assistant.service.AssistantChatService$SseSink"));
    }

    /**
     * World intervention service of the project level assistant: planning, confirming, and revising all reach AI
     * on the execution path, since a reply is generated by the streaming roleplay call and an action is triggered
     * through the agent runtime decision, and revising executes through the same path, so none of them may carry
     * a transactional annotation. Persistence is served by the short transactions of the intervention plan
     * repository and the session service.
     */
    @Test
    @DisplayName("项目级 AI 助手世界干预不得带 @Transactional（执行路径触发插话回复与行动决策 AI）")
    void assistantInterventionIsNotTransactional() throws Exception {
        Class<?> svc = Class.forName("com.holzyn.actor.domain.assistant.service.AssistantInterventionService");
        assertNoTransaction(svc, "plan", Long.class, Long.class, Long.class, String.class,
                Class.forName("java.util.Map"));
        assertNoTransaction(svc, "confirm", Long.class, Long.class, Long.class);
        assertNoTransaction(svc, "cancel", Long.class, Long.class, Long.class);
        assertNoTransaction(svc, "revise", Long.class, Long.class, Long.class,
                Class.forName("java.util.Map"));
    }

    /**
     * Dialogue mode: single chat orchestration, which streams the reply over SSE at scene dialogue_reply for
     * seconds at a time, must carry no transactional annotation, and persistence is served by the short
     * transaction of the dialogue message service.
     */
    @Test
    @DisplayName("对谈单聊编排不得带 @Transactional（SSE 流式回复 AI 在事务外）")
    void dialogueChatIsNotTransactional() throws Exception {
        Class<?> chat = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueChatService");
        assertNoTransaction(chat, "chat", Long.class, Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueChatService$SseSink"));
    }

    /**
     * Dialogue mode: the AI generated opening line, a seconds-long call, must carry no transactional annotation,
     * and persistence is served by the short transaction of the dialogue message service.
     */
    @Test
    @DisplayName("对谈 AI 动态开场白不得带 @Transactional（开场白 AI 在事务外）")
    void dialogueGreetingIsNotTransactional() throws Exception {
        Class<?> greeting = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueGreetingService");
        assertNoTransaction(greeting, "generate", Long.class, Long.class, Long.class);
    }

    /**
     * Rewriting one character reply, which reuses the streaming reply generation, must carry no transactional
     * annotation, and truncation and persistence are served by the short transaction of the dialogue message
     * service.
     */
    @Test
    @DisplayName("对谈重写回复不得带 @Transactional（重写 AI 在事务外）")
    void dialogueRegenerateIsNotTransactional() throws Exception {
        Class<?> chat = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueChatService");
        assertNoTransaction(chat, "regenerate", Long.class, Long.class, Long.class, Long.class,
                Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueChatService$SseSink"));
    }

    /**
     * Automatic summary of the rolling window, a seconds-long AI summary once the window overflows, must carry no
     * transactional annotation, and the summary write-back is served by the short transaction of the dialogue
     * session update.
     */
    @Test
    @DisplayName("对谈滚动窗口自动摘要不得带 @Transactional（摘要 AI 在事务外，写回短事务）")
    void dialogueSummaryIsNotTransactional() throws Exception {
        Class<?> summary = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueSummaryService");
        assertNoTransaction(summary, "maybeSummarize", Long.class, Long.class, Long.class);
    }

    /**
     * Group chat reply orchestration, which streams one AI call per character in sequence, must carry no
     * transactional annotation, and persistence of player and character messages is served by the short
     * transaction of the dialogue message service.
     */
    @Test
    @DisplayName("对谈群聊回复编排不得带 @Transactional（逐角色 AI 在事务外，落库短事务）")
    void dialogueGroupChatIsNotTransactional() throws Exception {
        Class<?> group = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueGroupChatService");
        assertNoTransaction(group, "groupChat", Long.class, Long.class, Long.class, String.class,
                Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueChatService$SseSink"));
    }

    /**
     * Group chat opening lines, generated one character at a time for those present, must carry no transactional
     * annotation, and persistence of the opening lines is served by the short transaction of the dialogue message
     * service.
     */
    @Test
    @DisplayName("对谈群聊开场白不得带 @Transactional（逐角色开场 AI 在事务外）")
    void dialogueGroupGreetingIsNotTransactional() throws Exception {
        Class<?> greeting = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueGreetingService");
        assertNoTransaction(greeting, "generateGroup", Long.class, Long.class, Long.class);
    }

    /**
     * Consolidation confirmation card, a non-streaming JSON mode extraction of a few seconds, must carry no
     * transactional annotation. Persistence is served by the short transactions of the apply stage, namely
     * applying the consolidated relation, recording the observation, and marking the session consolidated.
     */
    @Test
    @DisplayName("对谈沉淀确认卡片不得带 @Transactional（AI 抽取在事务外，落库分层短事务）")
    void dialogueConsolidationIsNotTransactional() throws Exception {
        Class<?> consolidation = Class.forName("com.holzyn.actor.domain.dialogue.service.DialogueConsolidationService");
        assertNoTransaction(consolidation, "preview", Long.class, Long.class, Long.class);
    }

    /**
     * Player reply candidates: one short JSON call per character turn, on both the talk-session and the
     * chat-page path. The generation entry points must carry no transactional annotation, since the
     * repository read for context and the two single-row writes are served by the table owners' short
     * transactions.
     */
    @Test
    @DisplayName("候选回复生成不得带 @Transactional（AI 在事务外，落库交给两个短事务入口）")
    void replySuggestionIsNotTransactional() throws Exception {
        Class<?> suggestion = Class.forName("com.holzyn.actor.domain.dialogue.service.ReplySuggestionService");
        assertNoTransaction(suggestion, "suggestForDialogue", Long.class, Long.class, Long.class);
        assertNoTransaction(suggestion, "suggestForConversation", Long.class, Long.class);
    }

    /**
     * World map generation pipeline, where the profile, asset, and topology stages each make one AI call of
     * seconds to minutes, added to the guarded set. The orchestrator run method, which contains all AI work plus
     * a recompute of several seconds, and the three stage services must carry no transaction, and persistence is
     * served by the short transaction of the map persistence service, one per stage, lasting tens of
     * milliseconds.
     *
     * The environment makes this assertion unusual: the run method is package private and may only be submitted
     * to the thread pool through the generate and rerun entry points, so it is taken with the declared method
     * lookup. The ordinary lookup would make the test fail with a missing method instead of really checking the
     * annotation.
     */
    @Test
    @DisplayName("V1.1 地图管线编排与三个阶段服务不得带 @Transactional（三次 AI 在事务外）")
    void mapgenPipelineIsNotTransactional() throws Exception {
        Class<?> orch = Class.forName("com.holzyn.actor.domain.mapgen.service.MapGenOrchestrator");
        Method run = orch.getDeclaredMethod("run", Long.class, Long.class, int.class);
        assertNull(run.getAnnotation(Transactional.class),
                "MapGenOrchestrator#run 不得带 @Transactional：内部有 3 次 AI 调用 + 数秒地形侵蚀，"
                        + "事务包住它就是数分钟的 H2 行锁；落库由 MapPersistService 短事务承担");
        assertNoTransaction(orch, "generate", Long.class, Long.class);
        assertNoTransaction(orch, "rerunStage", Long.class, String.class);

        assertNoTransaction(Class.forName("com.holzyn.actor.domain.mapgen.service.WorldMapProfileService"),
                "build", Long.class, long.class);
        assertNoTransaction(Class.forName("com.holzyn.actor.domain.mapgen.service.MapAssetPolicyService"),
                "build", Long.class, Class.forName("com.holzyn.actor.domain.mapgen.model.MapProfile"));
        // The road plan builder gained an eighth parameter carrying the town radius in metres, so the reflective
        // signature must follow it; otherwise this fails with a missing method instead of a passing check, which
        // would silently switch the guard off.
        assertNoTransaction(Class.forName("com.holzyn.actor.domain.mapgen.service.MapRoadPlanService"),
                "build", Long.class,
                Class.forName("com.holzyn.actor.domain.mapgen.algo.TerrainData"),
                Class.forName("com.holzyn.actor.domain.mapgen.model.MapProfile"),
                Class.forName("com.holzyn.actor.domain.mapgen.model.MapAssetCatalog"),
                Class.forName("java.util.Map"), long.class, Class.forName("[F"), double.class);
    }

    /**
     * Temporal audit: the probe calls AI once per entry, so neither the batch form nor the single form may carry
     * a transaction, and the only write is the short transaction that saves the probe row.
     */
    @Test
    @DisplayName("时间性审计服务不得带 @Transactional（探针内含 AI 调用）")
    void temporalAuditServiceIsNotTransactional() throws Exception {
        Class<?> svc = Class.forName("com.holzyn.actor.domain.evaluation.temporal.service.TemporalAuditService");
        assertNoTransaction(svc, "runProbes", Long.class,
                Class.forName("com.holzyn.actor.domain.evaluation.temporal.service.TemporalAuditSupport$ProbeRequest"));
        assertNoTransaction(svc, "causal", Long.class, int.class);
        assertNoTransaction(svc, "distribution", Long.class, int.class);
        assertNoTransaction(svc, "decay", Long.class);
        assertNoTransaction(svc, "report", Long.class);
    }

    /**
     * Narrative director: the day boundary makes two model calls, one for the beat plan and one for
     * the day story. Neither half may carry a transaction, because a slow answer would hold the
     * line and beat rows while the whole world keeps ticking.
     */
    @Test
    @DisplayName("叙事导演日界编排不得带 @Transactional（节拍计划与今日故事两处 AI 在事务外）")
    void narrativeDirectorIsNotTransactional() throws Exception {
        Class<?> director = Class.forName("com.holzyn.actor.domain.world.narrative.service.NarrativeDirector");
        assertNoTransaction(director, "prepareDay", Long.class, long.class, long.class, long.class);
        assertNoTransaction(director, "finishDay", Long.class, long.class, long.class);
    }

    /** Asserts that the named public method exists and carries no transactional annotation; a missing method fails the test, so a signature change cannot silently let it through. */
    private void assertNoTransaction(Class<?> type, String name, Class<?>... params) throws Exception {
        Method m = type.getMethod(name, params);
        assertNull(m.getAnnotation(Transactional.class),
                type.getSimpleName() + "#" + name + " 不得带 @Transactional："
                        + "AI 调用（秒级）一旦在事务内执行，actor_state 行锁会被持有数十秒，"
                        + "其它线程的状态写回将连锁超时并可丢数据（详见类注释的三轮现场证据）");
    }
}
