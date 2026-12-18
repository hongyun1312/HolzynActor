package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.domain.agent.thinking.DecisionService;
import com.holzyn.actor.domain.npc.physio.PhysioNeedService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.state.service.CrowdDecisionParse;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the six BrainStrategy implementations of the pluggable decision strategies from P2-3.
 *
 * It verifies the delegation and empty semantics of forcing for danger, spatial choice, fast choice, AI deliberation,
 * the probabilistic drive and the programmatic fallback, where a miss yields Optional.empty and the chain continues.
 * It also covers applies filtering by type and tier, the encoding and decoding of crowd action maps, and
 * postProcess=false in the fallback.
 */
class BrainStrategyStrategiesTest {

    private com.holzyn.actor.shared.dto.character.CharacterProfileView character(String type) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(3L).projectId(100L).name("林安").type(type).currentActivity("在茶馆喝茶").build();
    }

    private CrowdDecisionParse.CrowdAction crowdAction() {
        return new CrowdDecisionParse.CrowdAction("前往云来茶馆用餐", "eat", "云来茶馆", "测试理由");
    }

    /**
 * Character repository stub: since the drive and physio ports fetch the entity by characterId and
     * projectId and then hand it to the npc side.
     *
     * The stub resolves the fixture character of this class, id=3 in project=100. Only this lookup is stubbed, and
     * every other method keeps the Mockito default.
     */
    private com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository characterRepo() {
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository repo =
                mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setProjectId(100L);
        ch.setName("林安");
        ch.setType("special");
        when(repo.findByIdAndProjectId(3L, 100L)).thenReturn(Optional.of(ch));
        return repo;
    }

    /** Contract view variant; the strategy chain encodes and decodes through CrowdActionCodec and CrowdActionView. */
    private com.holzyn.actor.shared.dto.character.CrowdActionView crowdActionView() {
        return com.holzyn.actor.testsupport.ViewFixtures.crowd("前往云来茶馆用餐", "eat", "云来茶馆", "测试理由");
    }

    private DecisionContext ctx(NpcKind kind, String brainLevel) {
        return new DecisionContext(100L, character("special"), 1L, kind, brainLevel,
                "情境", 100000L, null, false);
    }

    // ==================== PhysioDangerStrategy (both types) ====================

    /** SPECIAL: a danger hit returns the danger decision, which is always tried first at priority=100. */
    @Test
    void physioDangerSpecialReturnsDangerDecision() {
        PhysioNeedService physio = mock(PhysioNeedService.class);
        // the npc side provides the candidate as a SpaceCandidateView, and PhysioDangerDecisions translates the
        // decision map uniformly.
        when(physio.dangerCandidates(anyLong(), any())).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.agent.SpaceCandidateView("physio_danger", "前往云来茶馆用餐",
                        "前往云来茶馆用餐（倾向 100%）", "云来茶馆", null, 1.0, false)));
        PhysioDangerStrategy s = new PhysioDangerStrategy();
        ReflectionTestUtils.setField(s, "physioPort",
                com.holzyn.actor.testsupport.ViewFixtures.physioPort(physio,
                        characterRepo()));

        assertTrue(s.applies(ctx(NpcKind.SPECIAL, "full")));
        Optional<Map<String, Object>> out = s.decide(ctx(NpcKind.SPECIAL, "full"));
        assertTrue(out.isPresent());
        assertEquals("前往云来茶馆用餐", out.get().get("action"));
        assertEquals("physio_danger", s.name());
        assertEquals(100, s.priority());
    }

    /** SPECIAL: no danger yields empty and the chain continues. */
    @Test
    void physioDangerSpecialEmptyWhenNoDanger() {
        PhysioNeedService physio = mock(PhysioNeedService.class);
        when(physio.dangerCandidates(anyLong(), any())).thenReturn(List.of());
        PhysioDangerStrategy s = new PhysioDangerStrategy();
        ReflectionTestUtils.setField(s, "physioPort",
                com.holzyn.actor.testsupport.ViewFixtures.physioPort(physio,
                        characterRepo()));

        assertTrue(s.decide(ctx(NpcKind.SPECIAL, "full")).isEmpty());
    }

    /** COMMON: a danger hit yields a crowd action map holding actionText, actionType, target and reason. */
    @Test
    void physioDangerCommonReturnsCrowdActionMap() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.dangerDrive(anyLong(), any(), any())).thenReturn(crowdAction());
        PhysioDangerStrategy s = new PhysioDangerStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        DecisionContext ctx = ctx(NpcKind.COMMON, null);
        Optional<Map<String, Object>> out = s.decide(ctx);
        assertTrue(out.isPresent());
        assertEquals("前往云来茶馆用餐", out.get().get("actionText"));
        assertEquals("eat", out.get().get("actionType"));
        assertEquals("云来茶馆", out.get().get("target"));
        assertEquals("测试理由", out.get().get("reason"));
    }

    /** COMMON: no danger yields empty, and the chain continues to the fast choice or the probabilistic drive. */
    @Test
    void physioDangerCommonEmptyWhenNoDanger() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.dangerDrive(anyLong(), any(), any())).thenReturn(null);
        PhysioDangerStrategy s = new PhysioDangerStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        assertTrue(s.decide(ctx(NpcKind.COMMON, null)).isEmpty());
    }

    /** When the dependency is not wired, as in this unit test, the result is empty and no exception is thrown. */
    @Test
    void physioDangerUnwiredReturnsEmpty() {
        PhysioDangerStrategy s = new PhysioDangerStrategy();
        assertTrue(s.decide(ctx(NpcKind.SPECIAL, "full")).isEmpty());
        assertTrue(s.decide(ctx(NpcKind.COMMON, null)).isEmpty());
    }

    // ==================== SpaceChoiceStrategy (SPECIAL fast path) ====================

    /** SPECIAL: a spatial candidate hit returns the product of trySpaceDecision. */
    @Test
    void spaceChoiceDelegatesToTrySpaceDecision() {
        DecisionService decisionService = mock(DecisionService.class);
        Map<String, Object> decision = Map.of("action", "去茶馆坐坐", "actionType", "start_action");
        when(decisionService.trySpaceDecision(any(), anyString())).thenReturn(decision);
        SpaceChoiceStrategy s = com.holzyn.actor.testsupport.PortStubs.fill(new SpaceChoiceStrategy());
        ReflectionTestUtils.setField(s, "decisionService", decisionService);

        DecisionContext ctx = ctx(NpcKind.SPECIAL, "full");
        assertTrue(s.applies(ctx));
        Optional<Map<String, Object>> out = s.decide(ctx);
        assertTrue(out.isPresent());
        assertEquals("去茶馆坐坐", out.get().get("action"));
    }

    /** A spatial miss, whether the check failed or is disabled, yields empty and the chain continues to AI deliberation. */
    @Test
    void spaceChoiceEmptyWhenMiss() {
        DecisionService decisionService = mock(DecisionService.class);
        when(decisionService.trySpaceDecision(any(), anyString())).thenReturn(null);
        SpaceChoiceStrategy s = com.holzyn.actor.testsupport.PortStubs.fill(new SpaceChoiceStrategy());
        ReflectionTestUtils.setField(s, "decisionService", decisionService);

        assertTrue(s.decide(ctx(NpcKind.SPECIAL, "full")).isEmpty());
    }

    /** SPECIAL only; the programmatic tier does not apply, which keeps the zero-AI semantics. */
    @Test
    void spaceChoiceAppliesOnlySpecialNonProgrammatic() {
        SpaceChoiceStrategy s = new SpaceChoiceStrategy();
        assertFalse(s.applies(ctx(NpcKind.COMMON, null)), "普通 NPC 不经空间快通道");
        assertFalse(s.applies(ctx(NpcKind.SPECIAL, "programmatic")), "programmatic 档 0 AI");
        assertTrue(s.applies(ctx(NpcKind.SPECIAL, "full")));
        assertEquals(80, s.priority());
    }

    // ==================== CrowdChoiceStrategy (COMMON fast choice) ====================

    /** COMMON: a fast choice hit yields a crowd action map. */
    @Test
    void crowdChoiceDelegatesToCrowdChoiceDrive() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.crowdChoiceDrive(anyLong(), any(), any(), any())).thenReturn(crowdAction());
        CrowdChoiceStrategy s = new CrowdChoiceStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        DecisionContext ctx = ctx(NpcKind.COMMON, null);
        assertTrue(s.applies(ctx));
        Optional<Map<String, Object>> out = s.decide(ctx);
        assertTrue(out.isPresent());
        assertEquals("前往云来茶馆用餐", out.get().get("actionText"));
        assertEquals("eat", out.get().get("actionType"));
    }

    /** When every fast choice fails the result is empty and the chain continues to the probabilistic drive. */
    @Test
    void crowdChoiceEmptyWhenMiss() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.crowdChoiceDrive(anyLong(), any(), any(), any())).thenReturn(null);
        CrowdChoiceStrategy s = new CrowdChoiceStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        assertTrue(s.decide(ctx(NpcKind.COMMON, null)).isEmpty());
    }

    /** COMMON only. */
    @Test
    void crowdChoiceAppliesOnlyCommon() {
        CrowdChoiceStrategy s = new CrowdChoiceStrategy();
        assertFalse(s.applies(ctx(NpcKind.SPECIAL, "full")));
        assertTrue(s.applies(ctx(NpcKind.COMMON, null)));
    }

    // ==================== DeliberateStrategy (SPECIAL AI deliberation) ====================

    /** SPECIAL: a deliberation hit returns the product of deliberateDecision. */
    @Test
    void deliberateDelegatesToDeliberateDecision() {
        DecisionService decisionService = mock(DecisionService.class);
        Map<String, Object> decision = Map.of("action", "前往城东市场采购药材", "actionType", "move_to");
        when(decisionService.deliberateDecision(any(), anyLong(), anyString())).thenReturn(decision);
        DeliberateStrategy s = new DeliberateStrategy();
        ReflectionTestUtils.setField(s, "decisionService", decisionService);

        DecisionContext ctx = ctx(NpcKind.SPECIAL, "full");
        assertTrue(s.applies(ctx));
        Optional<Map<String, Object>> out = s.decide(ctx);
        assertTrue(out.isPresent());
        assertEquals("前往城东市场采购药材", out.get().get("action"));
        assertEquals(60, s.priority());
    }

    /** When every retry fails the result is null and then empty, so the chain continues to the programmatic fallback. */
    @Test
    void deliberateEmptyOnAiFailure() {
        DecisionService decisionService = mock(DecisionService.class);
        when(decisionService.deliberateDecision(any(), anyLong(), anyString())).thenReturn(null);
        DeliberateStrategy s = new DeliberateStrategy();
        ReflectionTestUtils.setField(s, "decisionService", decisionService);

        assertTrue(s.decide(ctx(NpcKind.SPECIAL, "full")).isEmpty());
    }

    /** SPECIAL only, and only outside the programmatic tier. */
    @Test
    void deliberateAppliesOnlySpecialNonProgrammatic() {
        DeliberateStrategy s = new DeliberateStrategy();
        assertFalse(s.applies(ctx(NpcKind.COMMON, null)));
        assertFalse(s.applies(ctx(NpcKind.SPECIAL, "programmatic")), "programmatic 档 0 AI");
        assertTrue(s.applies(ctx(NpcKind.SPECIAL, "full")));
    }

    // ==================== ProbabilisticStrategy (COMMON probabilistic drive) ====================

    /** COMMON with the probabilistic drive enabled delegates to probabilisticDrive. */
    @Test
    void probabilisticDelegatesToProbabilisticDrive() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.isProbabilisticDriveEnabled()).thenReturn(true);
        when(npcStateService.probabilisticDrive(anyLong(), any(), any(), any())).thenReturn(crowdAction());
        ProbabilisticStrategy s = new ProbabilisticStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        DecisionContext ctx = ctx(NpcKind.COMMON, null);
        assertTrue(s.applies(ctx));
        Optional<Map<String, Object>> out = s.decide(ctx);
        assertTrue(out.isPresent());
        assertEquals("前往云来茶馆用餐", out.get().get("actionText"));
        assertEquals("eat", out.get().get("actionType"));
    }

    /** With the probabilistic drive disabled the strategy does not apply, so the chain skips it, matching the caller gate. */
    @Test
    void probabilisticNotAppliesWhenDriveDisabled() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.isProbabilisticDriveEnabled()).thenReturn(false);
        ProbabilisticStrategy s = new ProbabilisticStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        assertFalse(s.applies(ctx(NpcKind.COMMON, null)));
    }

    /** Without candidates the result is empty, so the caller's routine state machine takes over. */
    @Test
    void probabilisticEmptyWhenNoCandidate() {
        NpcStateService npcStateService = mock(NpcStateService.class);
        when(npcStateService.isProbabilisticDriveEnabled()).thenReturn(true);
        when(npcStateService.probabilisticDrive(anyLong(), any(), any(), any())).thenReturn(null);
        ProbabilisticStrategy s = new ProbabilisticStrategy();
        ReflectionTestUtils.setField(s, "crowdDrivePort",
                com.holzyn.actor.testsupport.ViewFixtures.crowdDrivePort(npcStateService,
                        characterRepo()));

        assertTrue(s.decide(ctx(NpcKind.COMMON, null)).isEmpty());
    }

    /** COMMON only. */
    @Test
    void probabilisticAppliesOnlyCommon() {
        ProbabilisticStrategy s = new ProbabilisticStrategy();
        assertFalse(s.applies(ctx(NpcKind.SPECIAL, "full")));
    }

    // ==================== ProgrammaticFallbackStrategy (SPECIAL fallback) ====================

    /** The fallback always hits and continues the current behaviour at zero AI cost, without the caller post-processing. */
    @Test
    void programmaticFallbackReturnsContinue() {
        ProgrammaticFallbackStrategy s = new ProgrammaticFallbackStrategy();

        assertTrue(s.applies(ctx(NpcKind.SPECIAL, "full")));
        Optional<Map<String, Object>> out = s.decide(ctx(NpcKind.SPECIAL, "full"));
        assertTrue(out.isPresent());
        assertEquals("continue", out.get().get("actionType"), "兜底=continue 当前行为");
        assertTrue(String.valueOf(out.get().get("action")).contains("继续"), "动作含「继续」");
        assertFalse(s.postProcess(), "程序化兜底不走护栏/前瞻/想法后处理");
        assertEquals(0, s.priority(), "链尾恒在");
    }

    /** SPECIAL only; the fallback for ordinary NPCs lives in the caller's routine state machine. */
    @Test
    void programmaticFallbackAppliesOnlySpecial() {
        ProgrammaticFallbackStrategy s = new ProgrammaticFallbackStrategy();
        assertFalse(s.applies(ctx(NpcKind.COMMON, null)));
    }

    // ==================== CrowdActionCodec encoding and decoding ====================

    /** The crowd action and the strategy chain map convert both ways without loss. */
    @Test
    void crowdActionCodecRoundTrips() {
        com.holzyn.actor.shared.dto.character.CrowdActionView a = crowdActionView();
        Map<String, Object> m = CrowdActionCodec.toMap(a);
        assertEquals("前往云来茶馆用餐", m.get("actionText"));
        com.holzyn.actor.shared.dto.character.CrowdActionView back = CrowdActionCodec.fromMap(m);
        assertNotNull(back);
        assertEquals("前往云来茶馆用餐", back.action());
        assertEquals("eat", back.type());
        assertEquals("云来茶馆", back.target());
        assertEquals("测试理由", back.reason());
    }

    /** An empty actionText or a missing one yields null, which the caller treats as an empty chain. */
    @Test
    void crowdActionCodecHandlesEmpty() {
        assertNotNull(CrowdActionCodec.toMap(null), "null → 空 Map 不抛");
        assertEquals(0, CrowdActionCodec.toMap(null).size());
        assertTrue(CrowdActionCodec.fromMap(null) == null);
        assertTrue(CrowdActionCodec.fromMap(Map.of()) == null);
        assertTrue(CrowdActionCodec.fromMap(Map.of("actionText", "  ")) == null);
    }

    /** NpcKind resolution follows the same criterion as the character type. */
    @Test
    void npcKindOfMatchesCharacterType() {
        assertEquals(NpcKind.SPECIAL, NpcKind.of(character("special")));
        assertEquals(NpcKind.COMMON, NpcKind.of(character("common")));
        assertEquals(NpcKind.SPECIAL, NpcKind.of(null), "null 角色按 SPECIAL 宽松");
    }
}
