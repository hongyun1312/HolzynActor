package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the mating and procreation orchestration for O6 G4, covering the hybrid engine of Q1 and the three
 * pluggable points of Q6.
 *
 * They cover the attraction check, where an AI decision creates a ROMANTIC edge, mutual romance, the proposal check
 * where 30 game days of romance lead to a wedding through a lineage marriage edge and a relation promotion, the wish for
 * a child where a gate plus an AI decision lead to conception, and the cooldown and period gates.
 *
 * The growth round, which cleared the growth inbound edges, moved the reading side of MarriageService to
 * NpcDiagnosticsPort and CharacterQueryPort and its writing side to CharacterEdgePort, so this class no longer mocks
 * entity repositories: the character and state tables use projection stubs and the relation table uses a view list with
 * an in-memory writing side, where the port writes an immutable draft and the assertions therefore inspect the replaced
 * entry of the list rather than an entity setter.
 */
@ExtendWith(MockitoExtension.class)
class MarriageServiceTest {

    private static final long DAY = 86400L;

    @Mock private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock private CharacterQueryPort characterQueryPort;
    @Mock private CharacterEdgePort characterEdgePort;
    @Mock private ActorGrowthLineageRepository lineageRepository;
    @Mock private GrowthMilestoneRepository milestoneRepository;
    @Mock private LineageService lineageService;
    @Mock private RomanceDecisionSource romanceDecisionSource;
    @Mock private ProposalDecisionSource proposalDecisionSource;
    @Mock private FertilityDecisionSource fertilityDecisionSource;
    @Mock private PregnancyService pregnancyService;
    @Mock private AgentMemoryService agentMemoryService;
    @Mock private WorldEventPublishPort worldEventBus;
    @Mock private IdentityPort currentUserProvider;
    @Mock private PromptCatalog promptTemplateService;
    @Mock private UsageMeter usageLogService;
    @Mock private AiDecisionSourceSupport aiSupport;
    @Mock private com.holzyn.actor.shared.port.project.ProjectPort projectRepository;

    private MarriageService service;
    /** The relation table, held in memory, where the writing side drops its drafts and the reading side looks them up. */
    private final List<CharacterRelationView> relations = new ArrayList<>();
    /** The character table, held in memory, from which the projection stub takes its rows. */
    private final List<NpcDiagnosticView> characters = new ArrayList<>();
    private final List<ActorGrowthLineage> lineageEdges = new ArrayList<>();

    private NpcDiagnosticView male;
    private NpcDiagnosticView female;

    @BeforeEach
    void setUp() {
        GrowthProperties props = new GrowthProperties();
        service = new MarriageService(npcDiagnosticsPort, characterQueryPort, characterEdgePort,
                lineageRepository, milestoneRepository, lineageService, props,
                romanceDecisionSource, proposalDecisionSource, fertilityDecisionSource, pregnancyService,
                ViewFixtures.memoryPort(agentMemoryService), worldEventBus, currentUserProvider, promptTemplateService,
                usageLogService, aiSupport, projectRepository);
        male = npc(1L, "沈青禾", "男", 25, GrowthStage.YOUTH.name());
        female = npc(2L, "白小满", "女", 22, GrowthStage.YOUTH.name());
        relations.clear();
        characters.clear();
        characters.add(male);
        characters.add(female);
        lineageEdges.clear();
        // ===== The reading side, a projection stub =====
        lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(characters);
        lenient().when(npcDiagnosticsPort.characterOf(anyLong())).thenAnswer(inv -> byId(inv.getArgument(0)));
        lenient().when(npcDiagnosticsPort.stateOf(anyLong(), anyString())).thenReturn(null);
        lenient().when(npcDiagnosticsPort.stateOf(1L, "npc:2")).thenReturn(state("npc:2", null));
        lenient().when(characterQueryPort.relationsOfProject(1L)).thenReturn(relations);
        lenient().when(characterQueryPort.profileInProject(anyLong(), anyLong())).thenReturn(null);
        // ===== The writing side, an in-memory relation table =====
        lenient().doAnswer(inv -> {
            writeEdge(inv.getArgument(0), false);
            return null;
        }).when(characterEdgePort).upsertEdge(any());
        lenient().doAnswer(inv -> {
            writeEdge(inv.getArgument(0), true);
            return null;
        }).when(characterEdgePort).promoteEdge(any());
        lenient().doAnswer(inv -> {
            String ref = inv.getArgument(1);
            String type = inv.getArgument(2);
            relations.removeIf(r -> (type == null || type.equals(r.relationType()))
                    && (ref.equals(r.fromRef()) || ref.equals(r.toRef())));
            return null;
        }).when(characterEdgePort).removeEdgesOf(anyLong(), any(), any());
        // ===== Lineage, mocked =====
        lenient().when(lineageRepository.findByProjectIdOrderByIdAsc(1L)).thenReturn(lineageEdges);
        lenient().when(lineageService.isMarried(anyLong(), anyString())).thenReturn(false);
        lenient().when(lineageService.isBloodRelated(anyLong(), anyString(), anyString())).thenReturn(false);
        lenient().when(lineageService.spouseOf(anyLong(), anyString())).thenReturn(Optional.empty());
        lenient().when(lineageService.childrenOf(anyLong(), anyString())).thenReturn(List.of());
        lenient().when(lineageService.parentEdgesOf(anyLong(), anyString())).thenReturn(List.of());
        lenient().when(lineageService.marry(anyLong(), anyString(), anyString(), any()))
                .thenAnswer(inv -> {
                    ActorGrowthLineage e = new ActorGrowthLineage();
                    e.setId((long) (lineageEdges.size() + 1));
                    e.setProjectId(1L);
                    e.setEdgeType(ActorGrowthLineage.EDGE_MARRIAGE);
                    e.setFromRef(inv.getArgument(1));
                    e.setToRef(inv.getArgument(2));
                    e.setActive(1);
                    lineageEdges.add(e);
                    return e;
                });
        lenient().when(milestoneRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    //
    // Fixtures
    //

    /** The character projection with 27 columns, filling only the ones this chain reads and leaving the rest empty. */
    private static NpcDiagnosticView npc(Long id, String name, String gender, Integer age, String stage) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, gender, null, null,
                null, null, age, null, stage, null, null, null, null, null, null, null, null, null,
                null, null, 0);
    }

    /** The state projection with 39 columns, filling only the reference and the latest delivery moment at index 37. */
    private static NpcStateDiagnosticView state(String npcRef, Long lastBirthGameSecond) {
        return new NpcStateDiagnosticView(npcRef, "common", "idle", null,
                /* hunger */ null, /* thirst */ null, /* energy */ null, /* bladder */ null,
                /* hygiene */ null, /* social */ null, /* fun */ null, /* comfort */ null,
                /* mood */ null, /* health */ null, /* emotionPleasure */ null, /* emotionArousal */ null,
                /* emotionDominance */ null, /* dominantEmotion */ null, /* emotionIntensity */ null,
                /* expressedPleasure */ null, /* expressedArousal */ null, /* expressedDominance */ null,
                /* urgencyLevel */ null, /* urgencyText */ null, /* envModifier */ null,
                /* gameSecond */ null, /* lastEatGameSecond */ null, /* lastSleepGameSecond */ null,
                /* physioJson */ null, /* physioCoefJson */ null, /* dailyPlanJson */ null,
                /* maskSnapshotJson */ null, /* updatedAt */ null, /* stageAtLastTick */ null,
                /* pregnancyFromRef */ null, /* pregnancyStartGameSecond */ null,
                /* pregnancyDueGameSecond */ null, /* lastBirthGameSecond */ lastBirthGameSecond,
                /* deleted */ null);
    }

    /** The relation view with 12 columns. */
    private static CharacterRelationView relation(NpcDiagnosticView from, NpcDiagnosticView to, int affinity,
                                                 String type, String description) {
        return new CharacterRelationView(from.characterId(), to.characterId(),
                "npc:" + from.characterId(), "npc:" + to.characterId(),
                from.name(), to.name(), type, null, affinity, null, 50, description);
    }

    private NpcDiagnosticView byId(Long id) {
        return characters.stream().filter(c -> id != null && id.equals(c.characterId())).findFirst().orElse(null);
    }

    private String nameOfId(long id) {
        NpcDiagnosticView v = byId(id);
        return v == null ? null : v.name();
    }

    /**
     * An in-memory implementation of the relation edge writing side, standing for one row of actor_character_relation.
     *
     * The draft is the incoming draft. With retype true the row is located by from and to and its type rewritten, which is
     * promoteEdge, and with retype false it is located by from, to and type, which is upsertEdge.
     */
    private void writeEdge(CharacterEdgeDraft draft, boolean retype) {
        long fromId = draft.fromCharacterId();
        long toId = draft.toCharacterId();
        int found = -1;
        for (int i = 0; i < relations.size(); i++) {
            CharacterRelationView r = relations.get(i);
            if (!Long.valueOf(fromId).equals(r.fromCharacterId())
                    || !Long.valueOf(toId).equals(r.toCharacterId())) {
                continue;
            }
            if (!retype && !draft.relationType().equals(r.relationType())) {
                continue;
            }
            found = i;
            break;
        }
        CharacterRelationView old = found < 0 ? null : relations.get(found);
        CharacterRelationView written = new CharacterRelationView(fromId, toId,
                "npc:" + fromId, "npc:" + toId,
                old == null ? nameOfId(fromId) : old.fromName(),
                old == null ? nameOfId(toId) : old.toName(),
                draft.relationType(),
                draft.relationState() != null ? draft.relationState() : old == null ? null : old.relationState(),
                draft.affinity() != null ? draft.affinity() : old == null ? null : old.affinity(),
                old == null ? null : old.relationId(),
                draft.trust() != null ? draft.trust() : old == null ? null : old.trust(),
                draft.description() != null ? draft.description() : old == null ? null : old.description());
        if (found < 0) {
            relations.add(written);
        } else {
            relations.set(found, written);
        }
    }

    /** Fixture of the lineage marriage edge, a precondition of the procreation chain. */
    private void marryInLineage() {
        ActorGrowthLineage marriage = new ActorGrowthLineage();
        marriage.setId(1L);
        marriage.setProjectId(1L);
        marriage.setEdgeType(ActorGrowthLineage.EDGE_MARRIAGE);
        marriage.setFromRef("npc:1");
        marriage.setToRef("npc:2");
        marriage.setGameSecond(0L);
        marriage.setActive(1);
        lineageEdges.add(marriage);
    }

    //
    // Cases
    //

    @Test
    @DisplayName("① 心动检查：好感达标 + AI 判定心动 → ROMANTIC 边落库")
    void attractionCreatesRomanceEdge() {
        relations.add(relation(male, female, 70, null, null));
        when(romanceDecisionSource.decide(any())).thenReturn(
                RomanceDecisions.AttractionDecision.of(true, 0.8, "两小无猜", "ai"));
        service.dailyCheck(1L, 10_000 * DAY);
        assertTrue(relations.stream().anyMatch(r -> "ROMANTIC".equals(r.relationType())
                && "npc:1".equals(r.fromRef()) && "npc:2".equals(r.toRef())),
                "心动 → ROMANTIC 边");
    }

    @Test
    @DisplayName("① 心动门控：好感不足 → 无 AI 判定（程序化预筛，零 AI 调用）")
    void attractionSkipsLowAffinity() {
        relations.add(relation(male, female, 30, null, null));
        service.dailyCheck(1L, 10_000 * DAY);
        verify(romanceDecisionSource, never()).decide(any());
        assertTrue(relations.stream().noneMatch(r -> "ROMANTIC".equals(r.relationType())));
    }

    @Test
    @DisplayName("① 心动门控：三代内血亲 → 无 AI 判定（禁婚硬门控，双向对称）")
    void attractionSkipsBloodRelative() {
        relations.add(relation(male, female, 80, null, null));
        // The blood-relation check is symmetric, blocking from both the man's and the woman's side
        when(lineageService.isBloodRelated(1L, "npc:1", "npc:2")).thenReturn(true);
        when(lineageService.isBloodRelated(1L, "npc:2", "npc:1")).thenReturn(true);
        service.dailyCheck(1L, 10_000 * DAY);
        verify(romanceDecisionSource, never()).decide(any());
    }

    @Test
    @DisplayName("① 心动冷却：7 游戏日内已判定过 → 跳过（不重复判定）")
    void attractionCooldown() {
        // The previous check was on game day 100000, so checking on day 100005 leaves 5 days, below the 7-day cooldown,
        // and the check is skipped
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,"
                + "\"last_check_game_second\":" + (100_000 * DAY) + "}";
        relations.add(relation(male, female, 80, null, meta));
        service.dailyCheck(1L, 100_000 * DAY + 5 * DAY);
        verify(romanceDecisionSource, never()).decide(any());
        // Once the cooldown has passed, ten days later, checking resumes
        service.dailyCheck(1L, 100_000 * DAY + 10 * DAY);
        verify(romanceDecisionSource, org.mockito.Mockito.atLeastOnce()).decide(any());
    }

    @Test
    @DisplayName("②③ 双向恋爱满 30 游戏日 + 求婚成功 → 婚礼（谱系婚姻边 + MARRIAGE 关系）")
    void proposalAndWedding() {
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,\"last_check_game_second\":0}";
        // ROMANTIC in both directions after 40 game days of romance
        relations.add(relation(male, female, 80, "ROMANTIC", meta));
        relations.add(relation(female, male, 80, "ROMANTIC", meta));
        when(proposalDecisionSource.decide(any())).thenReturn(
                RomanceDecisions.ProposalDecision.of(true, "npc:2", "感情深厚", "ai"));
        service.dailyCheck(1L, 40 * DAY);
        // The lineage marriage edge
        assertEquals(1, lineageEdges.size());
        assertEquals("npc:1", lineageEdges.get(0).getFromRef());
        assertEquals("npc:2", lineageEdges.get(0).getToRef());
        // The relation is promoted to MARRIAGE in both directions
        assertTrue(relations.stream().anyMatch(r -> "MARRIAGE".equals(r.relationType())
                && "npc:1".equals(r.fromRef())), "男方视角 MARRIAGE 边");
        assertTrue(relations.stream().anyMatch(r -> "MARRIAGE".equals(r.relationType())
                && "npc:2".equals(r.fromRef())), "女方视角 MARRIAGE 边");
        // The same pair of characters still has only two edges, since a promotion rewrites rather than adds, which is
        // exactly the semantics of promoteEdge
        assertEquals(2, relations.size(), "升格不应新增边");
    }

    @Test
    @DisplayName("③ 求婚门控：恋爱未满 30 游戏日 → 不判定求婚")
    void proposalRequiresRomanceDuration() {
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,\"last_check_game_second\":null}";
        relations.add(relation(male, female, 80, "ROMANTIC", meta));
        relations.add(relation(female, male, 80, "ROMANTIC", meta));
        service.dailyCheck(1L, 10 * DAY); // only 10 game days of romance
        verify(proposalDecisionSource, never()).decide(any());
        assertTrue(lineageEdges.isEmpty());
    }

    @Test
    @DisplayName("④ 生育意愿：婚后满 30 游戏日 + 门控过 + AI 想生 → 受孕")
    void fertilityStartsPregnancy() {
        marryInLineage();
        when(lineageService.spouseOf(1L, "npc:2")).thenReturn(Optional.of("npc:1"));
        when(fertilityDecisionSource.decide(any())).thenReturn(
                RomanceDecisions.FertilityDecision.of(true, "添丁兴旺", "ai"));
        service.dailyCheck(1L, 40 * DAY);
        verify(pregnancyService).startPregnancy(1L, "npc:2", "npc:1", 40 * DAY);
    }

    @Test
    @DisplayName("④ 生育门控：生育冷却 180 游戏日内 → 不判定")
    void fertilityCooldown() {
        marryInLineage();
        when(lineageService.spouseOf(1L, "npc:2")).thenReturn(Optional.of("npc:1"));
        when(npcDiagnosticsPort.stateOf(1L, "npc:2")).thenReturn(state("npc:2", 20 * DAY)); // delivered 20 game days ago
        service.dailyCheck(1L, 40 * DAY);
        verify(fertilityDecisionSource, never()).decide(any());
    }

    @Test
    @DisplayName("④ 生育门控：人口上限 → 不判定（上限判定在进入周期判定之前）")
    void fertilityPopulationCap() {
        marryInLineage();
        when(lineageService.spouseOf(1L, "npc:2")).thenReturn(Optional.of("npc:1"));
        // Build 50 living villagers plus the couple, which against a population cap of 50 gives 52 and exceeds it
        characters.clear();
        for (long i = 100; i < 150; i++) {
            characters.add(npc(i, "村民" + i, "男", 30, GrowthStage.PRIME.name()));
        }
        characters.add(male);
        characters.add(female);
        service.dailyCheck(1L, 40 * DAY);
        verify(fertilityDecisionSource, never()).decide(any());
        // Over the cap the check returns before the period check, so a round later it may still run because no baseline
        // was written, and once the population drops back under the cap it is released at once
        assertEquals(0, lineageEdges.stream().filter(e -> e.getActive() == 0).count(), "婚姻边仍存续");
    }
}
