package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the chain reaction service, of the real-time behavioural decision system, in the same package
 * domain/agent/runtime.
 *
 * It verifies the static resolution of trigger targets, covering special NPCs at the same location and closely related
 * characters elsewhere with their threshold, cap and descending order, together with the chain stimulus text; and the
 * full onActionExecuted flow, where the switch being off skips the work, one hop prevents loops through the marker, the
 * location and the relationship network trigger CHAIN_REACTION, and a major action makes the crowd at the location watch
 * at zero AI cost.
 */
class ChainReactionServiceTest {

    private RealtimeDecisionProperties props;
    private ActorCharacterRepository characterRepository;
    private ActorCharacterRelationRepository relationRepository;
    private RealTimeDecisionService realtimeDecisionService;
    private com.holzyn.actor.shared.port.map.SandboxStatePort sandboxStateService;
    private com.holzyn.actor.shared.port.character.NpcActivityPort npcActivityStateService;
    private ChainReactionService service;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        relationRepository = Mockito.mock(ActorCharacterRelationRepository.class);
        realtimeDecisionService = Mockito.mock(RealTimeDecisionService.class);
        sandboxStateService = Mockito.mock(com.holzyn.actor.shared.port.map.SandboxStatePort.class);
        // characters and relationships are read only through contracts, with the real adapter wrapping the mock
        // repository.
        service = new ChainReactionService(props,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository),
                null);
        java.lang.reflect.Field f = ChainReactionService.class.getDeclaredField("realtimeDecisionService");
        f.setAccessible(true);
        f.set(service, realtimeDecisionService);
        java.lang.reflect.Field f2 = ChainReactionService.class.getDeclaredField("sandboxStateService");
        f2.setAccessible(true);
        f2.set(service, sandboxStateService);
        // G1a: the crowd reaction only refreshes last_action and writes the runtime state back to actor_state, so the
        // former ordinaryNpcRepository.saveAll no longer applies.
        npcActivityStateService = Mockito.mock(com.holzyn.actor.shared.port.character.NpcActivityPort.class);
        java.lang.reflect.Field f3 = ChainReactionService.class.getDeclaredField("npcActivityStateService");
        f3.setAccessible(true);
        f3.set(service, npcActivityStateService);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(List.of());
        // G1a: after the single-table change the ordinary NPCs are queried with a filter on type=common.
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(any(), any(), any()))
                .thenReturn(List.of());
        when(relationRepository.findByProjectId(any())).thenReturn(List.of());
    }

    /** A repository row; the port adapter maps the entity to a view, so the stub still needs an entity. */
    private ActorCharacter charOf(Long id, String name, String location) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setLocation(location);
        ch.setDeleted(0);
        return ch;
    }

    /** A contract view; the service entry point takes views. */
    private com.holzyn.actor.shared.dto.character.CharacterProfileView charView(Long id, String name, String location) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(id).projectId(1L).name(name).location(location).build();
    }

    /** A relationship row; the repository side needs an entity. */
    private ActorCharacterRelation relationRow(Long projectId, Long fromId, String fromRef, String fromName,
                                                Long toId, String toRef, String toName, int affinity, int trust) {
        ActorCharacterRelation r = new ActorCharacterRelation();
        r.setProjectId(projectId);
        r.setFromCharacterId(fromId);
        r.setFromRef(fromRef);
        r.setFromName(fromName);
        r.setToCharacterId(toId);
        r.setToRef(toRef);
        r.setToName(toName);
        r.setAffinity(affinity);
        r.setTrust(trust);
        return r;
    }

    private com.holzyn.actor.shared.dto.character.CharacterRelationView relation(Long projectId, Long fromId, String fromRef,
                                                                       String fromName, Long toId, String toRef,
                                                                       String toName, int affinity, int trust) {
        return com.holzyn.actor.testsupport.ViewFixtures.relation()
                .fromId(fromId).fromRef(fromRef).fromName(fromName)
                .toId(toId).toRef(toRef).toName(toName)
                .affinity(affinity).trust(trust)
                .build();
    }

    // ==================== Static resolution ====================

    /**
     * The static resolution of trigger targets, using the unified npc:{id} reference since G1a.
     */
    @Test
    void resolveLocationRefs_sameLocationOnlyExcludesSelf() {
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "村口"), charView(2L, "乙", "村口"), charView(3L, "丙", "茶馆"));
        List<String> refs = ChainReactionService.resolveLocationRefs(chars, "村口", 1L);
        assertEquals(List.of("npc:2"), refs, "同地点其他特殊 NPC，排除自身与异地点");
    }

    @Test
    void resolveRelatedRefs_thresholdMaxAndOrdering() {
        // G1a: the type is no longer encoded in the reference prefix, so NPC 12 sets type=common explicitly, which
        // actor_profile.type reports and the exclusion uses.
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        when(characterRepository.findById(12L)).thenReturn(java.util.Optional.of(crowdRow));
        List<com.holzyn.actor.shared.dto.character.CharacterRelationView> relations = List.of(
                relation(1L, 1L, "npc:1", "甲", 2L, "npc:2", "乙", 80, 70),   // Affinity 80.
                relation(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 50, 55),   // Affinity 55 is below 60, so it is excluded.
                relation(1L, 4L, "npc:4", "丁", 1L, "npc:1", "甲", 90, 20),   // Affinity 90 from the other direction.
                relation(1L, 1L, "npc:1", "甲", 12L, "npc:12", "伙计", 90, 90), // An ordinary character, so it is excluded.
                relation(1L, 1L, "npc:1", "甲", 5L, "npc:5", "戊", 70, 60));  // Affinity 70.
        List<String> refs = service.resolveRelatedRefs(relations, 1L, 1L, 60, 3);
        assertEquals(List.of("npc:4", "npc:2", "npc:5"), refs,
                "按亲密度降序（90>80>70）取前 3，阈值 60 过滤，普通型/自身排除");
    }

    @Test
    void resolveRelatedRefs_maxLimitCaps() {
        List<com.holzyn.actor.shared.dto.character.CharacterRelationView> relations = List.of(
                relation(1L, 1L, "npc:1", "甲", 2L, "npc:2", "乙", 90, 90),
                relation(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 80, 80),
                relation(1L, 1L, "npc:1", "甲", 4L, "npc:4", "丁", 70, 70),
                relation(1L, 1L, "npc:1", "甲", 5L, "npc:5", "戊", 60, 60));
        List<String> refs = service.resolveRelatedRefs(relations, 1L, 1L, 60, 2);
        assertEquals(List.of("npc:2", "npc:3"), refs, "上限 2：取亲密度前 2");
    }

    @Test
    void chainStimulusText_format() {
        assertEquals("你看到沈砚秋在村口：召集村民清点粮仓",
                ChainReactionService.chainStimulusText("沈砚秋", "村口", "召集村民清点粮仓"));
        assertEquals("你看到有人：做着一件要紧事",
                ChainReactionService.chainStimulusText(null, null, null), "缺失字段回退");
    }

    // ==================== The full onActionExecuted flow ====================

    @Test
    void onActionExecuted_disabledSkips() {
        props.setChainReactionEnabled(false);
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"清点粮仓\",\"urgency\":4}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_chainMarkerSkipsOneHop() {
        // One hop prevents loops: a response action produced by the chain, marked with _chainReaction, is not propagated
        // again.
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"去查看\",\"urgency\":2,\"_chainReaction\":true}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_triggersSameLocationAndRelatedNetwork() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口"), charOf(2L, "乙", "村口"), charOf(3L, "丙", "茶馆")));
        when(relationRepository.findByProjectId(eq(1L)))
                .thenReturn(List.of(relationRow(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 80, 80)));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"召集村民清点粮仓\",\"urgency\":3}"));
        // The character at the same location, Yi, plus the closely related character elsewhere, Bing, with an affinity of
        // 80 at or above 60.
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:2"),
                org.mockito.ArgumentMatchers.contains("你看到甲在村口"), any(), eq(List.of("甲")));
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:3"),
                org.mockito.ArgumentMatchers.contains("你看到甲在村口"), any(), eq(List.of("甲")));
    }

    @Test
    void onActionExecuted_noTargetsNoTrigger() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"独自做事\",\"urgency\":2}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_majorActionCrowdOnlook() {
        // A major action with urgency=5 at or above the threshold of 4 makes the crowd at the location watch at zero AI
        // cost, writing thought_text and pushing it over SSE.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        crowdRow.setLocation("村口");
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(eq(1L), eq("common"), eq(0)))
                .thenReturn(List.of(crowdRow));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"救火\",\"urgency\":5}"));
        verify(sandboxStateService).publishThought(eq(1L), eq("npc:12"),
                org.mockito.ArgumentMatchers.contains("救火"), eq("m4_crowd"), any());
        // G1a: the crowd text lands in actor_state.last_action, written back in one batch, with a null state meaning the
        // routine state is left unchanged.
        verify(npcActivityStateService).setActivities(eq(1L), any());
    }

    /** Filtering observers by routine: a character asleep according to its schedule does not receive the chain stimulus saying what it saw, while an awake one is triggered as usual. */
    @Test
    void onActionExecuted_skipsSleepingObservers() throws Exception {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口"), charOf(2L, "乙", "村口"), charOf(3L, "丙", "村口")));
        when(relationRepository.findByProjectId(eq(1L))).thenReturn(List.of());
        com.holzyn.actor.shared.port.world.WorldClockReadPort clock =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldClockReadPort.class);
        when(clock.currentEngineGameSecond(1L)).thenReturn(82800L);
        setField("worldClockService", clock);
        com.holzyn.actor.shared.port.map.NpcMovementPort movement =
                Mockito.mock(com.holzyn.actor.shared.port.map.NpcMovementPort.class);
        when(movement.scheduledActivityAt(1L, "npc:2", 82800L)).thenReturn(java.util.Optional.of("sleep"));
        when(movement.scheduledActivityAt(1L, "npc:3", 82800L)).thenReturn(java.util.Optional.of("work"));
        setField("npcMovementPort", new org.springframework.beans.factory.ObjectProvider<com.holzyn.actor.shared.port.map.NpcMovementPort>() {
            @Override
            public com.holzyn.actor.shared.port.map.NpcMovementPort getObject() {
                return movement;
            }

            @Override
            public com.holzyn.actor.shared.port.map.NpcMovementPort getIfAvailable() {
                return movement;
            }
        });
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"召集村民清点粮仓\",\"urgency\":2}"));
        verify(realtimeDecisionService, never()).onChainReaction(eq(1L), eq("npc:2"), any(), any(), any());
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:3"), any(), any(), any());
    }

    @Test
    void onActionExecuted_lowImportanceNoCrowdOnlook() {
        // A low-importance action with urgency=2 below the threshold of 4 makes no crowd watch.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        crowdRow.setLocation("村口");
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(eq(1L), eq("common"), eq(0)))
                .thenReturn(List.of(crowdRow));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"日常散步\",\"urgency\":2}"));
        verify(sandboxStateService, never()).publishThought(anyLong(), any(), any(), any(), any());
    }

    // ==================== Normalising the subject of crowd text (D9) ====================

    /** When the action text already starts with the actor name it is stripped, which avoids the name appearing twice in a row. */
    @Test
    void onlookBodyStripsLeadingActorName() {
        assertEquals("在米行门口等着掌柜",
                ChainReactionService.onlookBody("沈砚秋", "沈砚秋在米行门口等着掌柜",
                        java.util.Set.of("沈砚秋")));
    }

    /** A doubled name in the old data is stripped completely in one pass. */
    @Test
    void onlookBodyStripsRepeatedActorName() {
        String body = ChainReactionService.onlookBody("小满", "小满小满在阿蘅附近稍候片刻",
                java.util.Set.of("小满"));
        assertFalse(body.startsWith("小满"), body);
        assertTrue(body.startsWith("在阿蘅附近"), body);
    }

    /** A first-person opening drops the pronoun, so the text does not read as the name followed by "I". */
    @Test
    void onlookBodyStripsFirstPersonPronoun() {
        assertEquals("在米行附近稍候片刻，稍后再去",
                ChainReactionService.onlookBody("沈砚秋", "我在米行附近稍候片刻，稍后再去",
                        java.util.Set.of("沈砚秋")));
        // Only the pronoun is stripped and no adverb is guessed, so the phrase keeps its adverb, which the old
        // implementation turned into the name followed by "we".
        assertEquals("都把袖口紧了紧",
                ChainReactionService.onlookBody("沈砚秋", "我们都把袖口紧了紧",
                        java.util.Set.of("沈砚秋")));
    }

    /** When the text starts with somebody else's name the verb seeing is inserted, so one name is not followed directly by another. */
    @Test
    void onlookBodyInsertsVerbBeforeOtherName() {
        assertEquals("看见阿蘅拦在门口",
                ChainReactionService.onlookBody("沈砚秋", "阿蘅拦在门口",
                        java.util.Set.of("沈砚秋", "阿蘅")));
    }

    /** Handling for leading punctuation and for an empty text. */
    @Test
    void onlookBodyHandlesPunctuationAndBlank() {
        assertEquals("把袖口紧了紧",
                ChainReactionService.onlookBody("沈砚秋", "，把袖口紧了紧", java.util.Set.of()));
        assertEquals("做着一件要紧事",
                ChainReactionService.onlookBody("沈砚秋", "  ", java.util.Set.of()));
    }

    // ==================== Private helpers ====================

    /** Injects optional dependencies through reflection, since the constructor takes only the required ones and optional ports are filled in when needed. */
    private void setField(String name, Object value) throws Exception {
        java.lang.reflect.Field f = ChainReactionService.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    private com.holzyn.actor.shared.dto.agent.ActionPlanView plan() {
        return com.holzyn.actor.testsupport.ViewFixtures.plan().planId(1L).characterId(1L).build();
    }

    private tools.jackson.databind.JsonNode decisionJson(String json) {
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
