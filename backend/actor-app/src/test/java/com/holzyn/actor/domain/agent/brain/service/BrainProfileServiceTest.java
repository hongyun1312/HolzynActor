package com.holzyn.actor.domain.agent.brain.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService.DefaultBrain;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService.ParsedRef;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for BrainProfileService, the brain configuration of stage C, C1, in the same package
 * domain/agent/brain/service.
 *
 * It verifies default value resolution (special, ordinary, and the fallback for illegal input), the idempotence of
 * ensureProfile (an existing row is not rebuilt, a missing one is added from the defaults, and an illegal argument
 * does not touch the repository), getProfile returning null when the row is missing (separated semantics, so a query
 * never creates a row), resolveByRef (npc:{id} resolves special or ordinary through actor_profile.type, and an
 * illegal reference returns null), plus the backfill traversal and its failure isolation.
 */
class BrainProfileServiceTest {

    private ActorAgentProfileRepository profileRepository;
    private ActorCharacterRepository characterRepository;
    private BrainProfileService service;

    @BeforeEach
    void setUp() {
        profileRepository = Mockito.mock(ActorAgentProfileRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        // profiles are read and written only through AgentProfilePort, with the real adapter wrapping a mock
        // repository; the type decision goes through CharacterQueryPort.
        service = new BrainProfileService(
                com.holzyn.actor.testsupport.ViewFixtures.agentProfilePort(profileRepository));
        ReflectionTestUtils.setField(service, "characterQueryPort",
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null));
    }

    // ==================== Default resolution (static pure logic) ====================

    /**
     * Defaults for a special agent: full tier, auto premium mode, realtime pacing, with planning and reflection on;
     * the authority is section 2.4 of the system framework V2.0.
     */
    @Test
    void defaultsForSpecial() {
        DefaultBrain d = BrainProfileService.defaultsFor("special");
        assertEquals("full", d.brainLevel());
        assertEquals("auto", d.modelTier());
        assertEquals("realtime", d.decisionFrequency());
        assertEquals(1, d.thinkingEnabled());
        assertEquals(1, d.planningEnabled());
        assertEquals(1, d.reflectionEnabled());
    }

    /**
     * Defaults for an ordinary agent: light tier, auto standard mode, per_interval pacing, with planning and
     * reflection off.
     */
    @Test
    void defaultsForOrdinary() {
        DefaultBrain d = BrainProfileService.defaultsFor("ordinary");
        assertEquals("light", d.brainLevel());
        assertEquals("auto", d.modelTier());
        assertEquals("per_interval", d.decisionFrequency());
        assertEquals(1, d.thinkingEnabled());
        assertEquals(0, d.planningEnabled());
        assertEquals(0, d.reflectionEnabled());
    }

    /**
     * Fallback for an illegal or unknown type: programmatic, meaning fully procedural at zero AI cost, with every
     * component switch off.
     */
    @Test
    void defaultsForUnknownFallsBackProgrammatic() {
        for (String unknown : new String[]{"bogus", "", null, "npc"}) {
            DefaultBrain d = BrainProfileService.defaultsFor(unknown);
            assertEquals("programmatic", d.brainLevel(), "未知类型=" + unknown);
            assertEquals("auto", d.modelTier());
            assertEquals("per_interval", d.decisionFrequency());
            assertEquals(0, d.thinkingEnabled());
            assertEquals(0, d.planningEnabled());
            assertEquals(0, d.reflectionEnabled());
        }
    }

    // ==================== ensureProfile (idempotent row creation) ====================

    /**
     * A missing row is added from the defaults, special to full and so on, and the fields handed to save match
     * defaultsFor.
     */
    @Test
    void ensureProfileCreatesWithDefaultsWhenMissing() {
        when(profileRepository.findByAgentTypeAndAgentRefId("special", 3L)).thenReturn(Optional.empty());
        when(profileRepository.save(any(ActorAgentProfile.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        com.holzyn.actor.shared.dto.character.AgentProfileView p = service.ensureProfile("special", 3L);

        assertNotNull(p);
        assertEquals("special", p.agentType());
        assertEquals(Long.valueOf(3L), p.agentRefId());
        assertEquals("full", p.brainLevel());
        assertEquals("auto", p.modelTier());
        assertEquals("realtime", p.decisionFrequency());
        assertEquals(1, p.thinkingEnabled());
        assertEquals(1, p.planningEnabled());
        assertEquals(1, p.reflectionEnabled());
        assertNull(p.memoryBudget(), "memory_budget 默认 null（继承全局）");
        assertNull(p.aiBudgetPerTick(), "ai_budget_per_tick 默认 null（继承项目）");
        verify(profileRepository).save(any(ActorAgentProfile.class));
    }

    /**
     * Idempotence: an existing row is returned directly, mapped to a view, and never rebuilt, so save is not called.
     */
    @Test
    void ensureProfileIdempotentReturnsExisting() {
        ActorAgentProfile existing = new ActorAgentProfile();
        existing.setId(10L);
        existing.setAgentType("ordinary");
        existing.setAgentRefId(5L);
        when(profileRepository.findByAgentTypeAndAgentRefId("ordinary", 5L))
                .thenReturn(Optional.of(existing));

        com.holzyn.actor.shared.dto.character.AgentProfileView p = service.ensureProfile("ordinary", 5L);

        assertEquals(Long.valueOf(10L), p.profileId(), "返回的正是既有那一行（不新建）");
        assertEquals("ordinary", p.agentType());
        verify(profileRepository, never()).save(any(ActorAgentProfile.class));
    }

    /**
     * An illegal argument, an empty type or an empty ID, returns null and does not touch the repository.
     */
    @Test
    void ensureProfileInvalidArgsReturnsNull() {
        assertNull(service.ensureProfile(null, 1L));
        assertNull(service.ensureProfile("", 1L));
        assertNull(service.ensureProfile("special", null));
        verify(profileRepository, never()).findByAgentTypeAndAgentRefId(anyString(), any());
        verify(profileRepository, never()).save(any(ActorAgentProfile.class));
    }

    // ==================== getProfile (read only, never creates a missing row) ====================

    /**
     * getProfile returns null when the row is missing; the semantics are separated, so a query never creates a row.
     */
    @Test
    void getProfileMissingReturnsNull() {
        when(profileRepository.findByAgentTypeAndAgentRefId("special", 9L)).thenReturn(Optional.empty());
        assertNull(service.getProfile("special", 9L));
        verify(profileRepository, never()).save(any(ActorAgentProfile.class));
    }

    /**
     * getProfile returns the view when the row is found.
     */
    @Test
    void getProfilePresentReturnsEntity() {
        ActorAgentProfile existing = new ActorAgentProfile();
        existing.setId(1L);
        when(profileRepository.findByAgentTypeAndAgentRefId("special", 1L)).thenReturn(Optional.of(existing));
        assertEquals(Long.valueOf(1L), service.getProfile("special", 1L).profileId());
    }

    // ==================== resolveByRef (unified character reference resolution) ====================

    /**
     * npc:{id} resolves through actor_profile.type: type=special yields ("special", id) and type=common yields
     * ("ordinary", id), and ensureProfile then runs.
     *
     * Since G1a the type is no longer encoded in the reference prefix, so the special: and crowd: forms are
     * deprecated.
     */
    @Test
    void resolveByRefResolvesTypeFromProfile() {
        when(profileRepository.findByAgentTypeAndAgentRefId(anyString(), any())).thenReturn(Optional.empty());
        when(profileRepository.save(any(ActorAgentProfile.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        // 3 is the special type, the entity default of type=special; 12 is the ordinary type, set explicitly to common.
        when(characterRepository.findById(3L)).thenReturn(Optional.of(character(3L)));
        when(characterRepository.findById(12L)).thenReturn(Optional.of(npc(12L)));

        com.holzyn.actor.shared.dto.character.AgentProfileView sp = service.resolveByRef("npc:3");
        assertNotNull(sp);
        assertEquals("special", sp.agentType());
        assertEquals(Long.valueOf(3L), sp.agentRefId());
        assertEquals("full", sp.brainLevel(), "special 解析后按默认 full");

        com.holzyn.actor.shared.dto.character.AgentProfileView cr = service.resolveByRef("npc:12");
        assertNotNull(cr);
        assertEquals("ordinary", cr.agentType());
        assertEquals(Long.valueOf(12L), cr.agentRefId());
        assertEquals("light", cr.brainLevel(), "ordinary 解析后按默认 light");
    }

    /**
     * An illegal reference returns null and does not touch the repository: a missing npc: prefix, the historical
     * double prefix, an empty reference, or a non-numeric id.
     */
    @Test
    void resolveByRefInvalidReturnsNull() {
        assertNull(service.resolveByRef("bogus:1"));
        assertNull(service.resolveByRef("special:3"), "历史 special: 前缀不再是合法身份引用");
        assertNull(service.resolveByRef("crowd:3"), "历史 crowd: 前缀不再是合法身份引用");
        assertNull(service.resolveByRef("npc:abc"));
        assertNull(service.resolveByRef(""));
        assertNull(service.resolveByRef(null));
        verify(profileRepository, never()).findByAgentTypeAndAgentRefId(anyString(), any());
        verify(profileRepository, never()).save(any(ActorAgentProfile.class));
    }

    /**
     * parseRef resolution, an instance method since G1a because it needs NpcTypeResolver to read actor_profile.type:
     * npc:{id} yields ("special" or "ordinary", id), and an illegal reference falls back to null.
     */
    @Test
    void parseRefResolvesTypeFromProfile() {
        when(characterRepository.findById(7L)).thenReturn(Optional.of(character(7L)));
        when(characterRepository.findById(99L)).thenReturn(Optional.of(npc(99L)));

        ParsedRef sp = service.parseRef("npc:7");
        assertNotNull(sp);
        assertEquals("special", sp.type());
        assertEquals(7L, sp.id());
        ParsedRef cr = service.parseRef("npc:99");
        assertNotNull(cr);
        assertEquals("ordinary", cr.type());
        assertEquals(99L, cr.id());
        assertNull(service.parseRef("other:1"));
        assertNull(service.parseRef("special:7"), "历史 special: 前缀不再是合法身份引用");
        assertNull(service.parseRef("npc:"));
        assertNull(service.parseRef(null));
    }

    // ==================== backfillExisting (startup backfill plus failure isolation) ====================

    /**
     * Backfill walks the special characters that are not deleted, meaning deleted=0, and calls
     * ensureProfile("special"), then walks all ordinary NPCs and calls ensureProfile("ordinary"), and returns the
     * number of rows ensured.
     */
    @Test
    void backfillExistingIteratesCharactersAndNpcs() {
        ActorCharacter c1 = character(1L);
        ActorCharacter c2 = character(2L);
        ActorCharacter n1 = npc(5L);
        when(characterRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(c1, c2, n1));
        when(profileRepository.findByAgentTypeAndAgentRefId(anyString(), any())).thenReturn(Optional.empty());
        when(profileRepository.save(any(ActorAgentProfile.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        int ensured = service.backfillExisting();

        assertEquals(3, ensured);
        ArgumentCaptor<ActorAgentProfile> captor = ArgumentCaptor.forClass(ActorAgentProfile.class);
        verify(profileRepository, times(3)).save(captor.capture());
        List<ActorAgentProfile> saved = captor.getAllValues();
        assertTrue(saved.stream().anyMatch(p -> "special".equals(p.getAgentType()) && p.getAgentRefId() == 1L));
        assertTrue(saved.stream().anyMatch(p -> "special".equals(p.getAgentType()) && p.getAgentRefId() == 2L));
        assertTrue(saved.stream().anyMatch(p -> "ordinary".equals(p.getAgentType()) && p.getAgentRefId() == 5L));
    }

    /**
     * Backfill failure isolation: an exception thrown while adding one row does not stop the rest, which are added
     * as usual, and startup is not interrupted.
     */
    @Test
    void backfillExistingIsolatesFailures() {
        ActorCharacter c1 = character(1L);
        ActorCharacter c2 = character(2L);
        ActorCharacter n1 = npc(5L);
        when(characterRepository.findByDeletedOrderByIdAsc(0)).thenReturn(List.of(c1, c2, n1));
        when(profileRepository.findByAgentTypeAndAgentRefId(anyString(), any())).thenReturn(Optional.empty());
        // Adding the row for special character 1 fails with a simulated SQL exception, and the rest succeed.
        when(profileRepository.save(any(ActorAgentProfile.class))).thenAnswer(inv -> {
            ActorAgentProfile p = inv.getArgument(0);
            if ("special".equals(p.getAgentType()) && p.getAgentRefId() == 1L) {
                throw new RuntimeException("模拟建行失败");
            }
            return p;
        });

        int ensured = service.backfillExisting();

        assertEquals(2, ensured, "失败的 1 条不计入，其余 2 条成功");
        ArgumentCaptor<ActorAgentProfile> captor = ArgumentCaptor.forClass(ActorAgentProfile.class);
        // Three save attempts were made, including the one that threw; Mockito records the throwing call, and the
        // other two rows are persisted.
        verify(profileRepository, times(3)).save(captor.capture());
        List<ActorAgentProfile> saved = captor.getAllValues();
        assertTrue(saved.stream().anyMatch(p -> "special".equals(p.getAgentType()) && p.getAgentRefId() == 2L));
        assertTrue(saved.stream().anyMatch(p -> "ordinary".equals(p.getAgentType()) && p.getAgentRefId() == 5L));
    }

    // ==================== Helpers ====================

    private ActorCharacter character(Long id) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        return c;
    }

    private ActorCharacter npc(Long id) {
        ActorCharacter n = new ActorCharacter();
        n.setId(id);
        // G1a: in the single main table an ordinary character must set type to common explicitly, because the entity
        // default is special.
        n.setType("common");
        return n;
    }
}
