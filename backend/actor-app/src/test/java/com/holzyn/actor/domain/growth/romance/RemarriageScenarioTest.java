package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.evolution.PersonalityShiftService;
import com.holzyn.actor.domain.growth.infant.InfantRevealService;
import com.holzyn.actor.domain.growth.legacy.LegacyService;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.space.GrowthSpaceRepository;
import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.domain.growth.stage.DevelopmentalStageService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Scenario tests of the path from matching through death or divorce to falling in love again, for governance batch 0
 * card 5, in the same package domain/growth/romance.
 *
 * The difference from MarriageServiceTest is the lineage service: that class mocks LineageService, while this one wires
 * the real LineageService over an in-memory edge list to drive the real chain of matching, death and falling in love
 * again under G-REMARRY-01, and the chain of matching, divorce and falling in love again under G-DIVORCE-01, whose
 * divorce entry point was added by card 5 option A item 2.
 *
 * The test pattern is to build MarriageService, DevelopmentalStageService and LineageService by hand over in-memory edge
 * and relation tables, with every AI decision source mocked and stubbed to allow, so no real AI call happens.
 */
class RemarriageScenarioTest {

    private static final long DAY = 86400L;

    /** The in-memory lineage edge table, following the pattern of LineageServiceTest. */
    private final List<ActorGrowthLineage> edges = new ArrayList<>();
    /** The in-memory relation table, where made the view immutable and a write replaces the whole row. */
    private final List<CharacterRelationView> relations = new ArrayList<>();

    private ActorCharacterRepository characterRepository;
    private com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort;
    private com.holzyn.actor.shared.port.character.CharacterEdgePort characterEdgePort;
    private LineageService lineageService;
    private MarriageService marriageService;
    private DevelopmentalStageService stageService;
    private RomanceDecisionSource romanceDecisionSource;

    private ActorCharacter male;
    private ActorCharacter female;
    private ActorCharacter candidate;

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        ActorGrowthLineageRepository lineageRepository = Mockito.mock(ActorGrowthLineageRepository.class);
        GrowthMilestoneRepository milestoneRepository = Mockito.mock(GrowthMilestoneRepository.class);
        GrowthSpaceRepository spaceRepository = Mockito.mock(GrowthSpaceRepository.class);
        GrowthGateService growthGateService = Mockito.mock(GrowthGateService.class);
        GrowthSpaceService growthSpaceService = Mockito.mock(GrowthSpaceService.class);
        PromptCatalog promptTemplateService = Mockito.mock(PromptCatalog.class);
        AiSpringChatGateway aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        IdentityPort currentUserProvider = Mockito.mock(IdentityPort.class);
        UsageMeter usageLogService = Mockito.mock(UsageMeter.class);
        WorldEventPublishPort worldEventBus = Mockito.mock(WorldEventPublishPort.class);
        AgentMemoryService agentMemoryService = Mockito.mock(AgentMemoryService.class);
        PersonalityShiftService personalityShiftService = Mockito.mock(PersonalityShiftService.class);
        LegacyService legacyService = Mockito.mock(LegacyService.class);
        InfantRevealService infantRevealService = Mockito.mock(InfantRevealService.class);
        com.holzyn.actor.shared.port.map.SandboxSsePort sandboxSseHub =
                Mockito.mock(com.holzyn.actor.shared.port.map.SandboxSsePort.class);
        ProposalDecisionSource proposalDecisionSource = Mockito.mock(ProposalDecisionSource.class);
        FertilityDecisionSource fertilityDecisionSource = Mockito.mock(FertilityDecisionSource.class);
        PregnancyService pregnancyService = Mockito.mock(PregnancyService.class);
        AiDecisionSourceSupport aiSupport = Mockito.mock(AiDecisionSourceSupport.class);
        ProjectPort projectRepository = Mockito.mock(ProjectPort.class);

        GrowthProperties props = new GrowthProperties();
        // ===== Transitional ports: the lineage and stage machine read only shared projections, so the in-memory entities
        // are projected out here =====
        var npcDiagnosticsPort = Mockito.mock(com.holzyn.actor.shared.port.character.NpcDiagnosticsPort.class);
        var npcStatePort = Mockito.mock(com.holzyn.actor.shared.port.character.NpcStatePort.class);
        var characterCommandPort = Mockito.mock(com.holzyn.actor.shared.port.character.CharacterCommandPort.class);
        var characterQuery = Mockito.mock(com.holzyn.actor.shared.port.CharacterQueryPort.class);
        characterQueryPort = characterQuery;
        var characterEdge = Mockito.mock(com.holzyn.actor.shared.port.character.CharacterEdgePort.class);
        characterEdgePort = characterEdge;
        // The relation edge writing side, in memory, implementing both lookup rules of the port contract: orphan and
        // retype
        lenient().doAnswer(inv -> {
            writeEdge(inv.getArgument(0), false);
            return null;
        }).when(characterEdge).upsertEdge(any());
        lenient().doAnswer(inv -> {
            writeEdge(inv.getArgument(0), true);
            return null;
        }).when(characterEdge).promoteEdge(any());
        lenient().doAnswer(inv -> {
            String ref = inv.getArgument(1);
            String type = inv.getArgument(2);
            relations.removeIf(r -> (type == null || type.equals(r.relationType()))
                    && (ref.equals(r.fromRef()) || ref.equals(r.toRef())));
            return null;
        }).when(characterEdge).removeEdgesOf(anyLong(), any(), any());
        lenient().when(characterQuery.relationsOfProject(1L)).thenReturn(relations);
        lenient().when(npcDiagnosticsPort.characterOf(anyLong())).thenAnswer(inv ->
                characterRepository.findById(inv.getArgument(0))
                        .map(RemarriageScenarioTest::toView).orElse(null));
        lenient().when(npcDiagnosticsPort.charactersOfProject(anyLong())).thenAnswer(inv ->
                characterRepository.findByProjectIdAndDeletedOrderByIdAsc(inv.getArgument(0), 0)
                        .stream().map(RemarriageScenarioTest::toView).toList());
        lenient().when(npcDiagnosticsPort.stateOf(anyLong(), any())).thenReturn(null);
        lenient().when(characterQueryPort.profileInProject(anyLong(), anyLong())).thenReturn(null);
        lenient().doAnswer(inv -> {
            Long id = inv.getArgument(0);
            String stage = inv.getArgument(1);
            Integer age = inv.getArgument(2);
            Long birth = inv.getArgument(3);
            characterRepository.findById(id).ifPresent(c -> {
                if (stage != null) {
                    c.setStage(stage);
                }
                if (age != null) {
                    c.setAge(age);
                }
                if (birth != null) {
                    c.setBirthGameSecond(birth);
                }
            });
            return null;
        }).when(characterCommandPort).applyStage(anyLong(), any(), any(), any());

        // ===== The real LineageService over an in-memory edge table =====
        lineageService = new LineageService(lineageRepository, npcDiagnosticsPort, characterQueryPort, props);
        lenient().when(lineageRepository.save(any(ActorGrowthLineage.class))).thenAnswer(inv -> {
            ActorGrowthLineage e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId((long) (edges.size() + 1));
            }
            edges.add(e);
            return e;
        });
        lenient().when(lineageRepository.findByProjectIdOrderByIdAsc(1L)).thenReturn(edges);
        lenient().when(lineageRepository.findByProjectIdAndFromRefOrderByIdAsc(any(), any())).thenAnswer(inv ->
                edges.stream().filter(e -> e.getFromRef().equals(inv.getArgument(1))).toList());
        lenient().when(lineageRepository.findByProjectIdAndToRefOrderByIdAsc(any(), any())).thenAnswer(inv ->
                edges.stream().filter(e -> e.getToRef().equals(inv.getArgument(1))).toList());
        lenient().when(lineageRepository.findByProjectIdAndEdgeTypeAndFromRefOrderByIdAsc(any(), any(), any()))
                .thenAnswer(inv -> edges.stream().filter(e -> e.getEdgeType().equals(inv.getArgument(1))
                        && e.getFromRef().equals(inv.getArgument(2))).toList());
        lenient().when(lineageRepository.findByProjectIdAndEdgeTypeAndToRefOrderByIdAsc(any(), any(), any()))
                .thenAnswer(inv -> edges.stream().filter(e -> e.getEdgeType().equals(inv.getArgument(1))
                        && e.getToRef().equals(inv.getArgument(2))).toList());
        lenient().when(lineageRepository.findFirstByProjectIdAndEdgeTypeAndFromRefAndActiveOrderByIdDesc(
                        any(), any(), any(), any()))
                .thenAnswer(inv -> edges.stream().filter(e -> e.getEdgeType().equals(inv.getArgument(1))
                                && e.getFromRef().equals(inv.getArgument(2))
                                && Integer.valueOf(1).equals(e.getActive()))
                        .findFirst());
        lenient().when(lineageRepository.findFirstByProjectIdAndEdgeTypeAndToRefAndActiveOrderByIdDesc(
                        any(), any(), any(), any()))
                .thenAnswer(inv -> edges.stream().filter(e -> e.getEdgeType().equals(inv.getArgument(1))
                                && e.getToRef().equals(inv.getArgument(2))
                                && Integer.valueOf(1).equals(e.getActive()))
                        .findFirst());
        lenient().when(lineageRepository.findByProjectIdAndEdgeTypeAndFromRefAndToRef(any(), any(), any(), any()))
                .thenAnswer(inv -> edges.stream().filter(e -> e.getEdgeType().equals(inv.getArgument(1))
                                && e.getFromRef().equals(inv.getArgument(2))
                                && e.getToRef().equals(inv.getArgument(3)))
                        .toList());

        // ===== The characters =====
        male = ch(1L, "沈青禾", "男", 25, GrowthStage.YOUTH.name());
        female = ch(2L, "白小满", "女", 22, GrowthStage.YOUTH.name());
        candidate = ch(3L, "李翠花", "女", 20, GrowthStage.YOUTH.name());
        lenient().when(characterRepository.findById(1L)).thenReturn(Optional.of(male));
        lenient().when(characterRepository.findById(2L)).thenReturn(Optional.of(female));
        lenient().when(characterRepository.findById(3L)).thenReturn(Optional.of(candidate));
        lenient().when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(male, female, candidate));
        lenient().when(characterRepository.save(any(ActorCharacter.class))).thenAnswer(inv -> inv.getArgument(0));

        // ===== The relation table, in memory, read through the characterQueryPort projection =====
        lenient().when(characterQueryPort.relationsOfProject(1L)).thenReturn(relations);

        // ===== The state, milestone and space repositories, which executeDeath must walk through =====
        lenient().when(spaceRepository.findByProjectIdAndNpcRef(any(), any())).thenReturn(Optional.empty());
        lenient().when(milestoneRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // ===== The real MarriageService, wired with the real lineageService =====
        romanceDecisionSource = Mockito.mock(RomanceDecisionSource.class);
        lenient().when(romanceDecisionSource.decide(any()))
                .thenReturn(new RomanceDecisions.AttractionDecision(true, 0.9, "心动", "test"));
        marriageService = new MarriageService(npcDiagnosticsPort, characterQueryPort, characterEdgePort,
                lineageRepository, milestoneRepository, lineageService, props,
                romanceDecisionSource, proposalDecisionSource, fertilityDecisionSource, pregnancyService,
                ViewFixtures.memoryPort(agentMemoryService), worldEventBus, currentUserProvider, promptTemplateService,
                usageLogService, aiSupport, projectRepository);

        // ===== The real DevelopmentalStageService =====
        stageService = new DevelopmentalStageService(npcDiagnosticsPort, npcStatePort, characterCommandPort,
                characterQueryPort, characterEdgePort,
                milestoneRepository, spaceRepository, growthGateService,
                growthSpaceService, props, promptTemplateService, aiChatGateway,
                currentUserProvider, usageLogService, worldEventBus, ViewFixtures.memoryPort(agentMemoryService),
                personalityShiftService, legacyService, infantRevealService, sandboxSseHub,
                ViewFixtures.fixedRandomSource());
        // Card 5: the lineage service is field-injected, because executeDeath terminates the marriage at step 7 and field
        // injection leaves the constructor untouched
        org.springframework.test.util.ReflectionTestUtils.setField(stageService, "lineageService", lineageService);
    }

    private ActorCharacter ch(Long id, String name, String gender, int age, String stage) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setName(name);
        c.setGender(gender);
        c.setAge(age);
        c.setStage(stage);
        c.setProjectId(1L);
        return c;
    }

    /** Projects an in-memory entity into the shared view, moving only the columns the stage machine really reads and leaving the rest empty. */
    private static com.holzyn.actor.shared.dto.character.NpcDiagnosticView toView(ActorCharacter c) {
        return new com.holzyn.actor.shared.dto.character.NpcDiagnosticView(c.getId(), c.getProjectId(), c.getName(),
                c.getType(), null, c.getDetail(), null, c.getGender(), null, null, null, null,
                c.getAge(), c.getBirthGameSecond(), c.getStage(), null, null, null, null, null,
                c.getPersonaJson(), null, c.getLocation(), c.getLocationId(), null, null, c.getDeleted());
    }

    /** A MARRIAGE relation row, one direction of the pair that the wedding promotion writes. */
    private CharacterRelationView marriageRow(Long id, Long fromId, String fromRef, String fromName,
                                             Long toId, String toRef, String toName) {
        return new CharacterRelationView(fromId, toId, fromRef, toRef, fromName, toName,
                "MARRIAGE", "intimate", 80, id, 80, null);
    }

    /** A relation row whose affinity qualifies, a candidate for the attraction check. */
    private CharacterRelationView acquaintanceRow(Long id, Long fromId, String fromRef,
                                                  Long toId, String toRef, int affinity) {
        return new CharacterRelationView(fromId, toId, fromRef, toRef, "沈青禾", "李翠花",
                "acquaintance", "friend", affinity, id, 60, "老相识");
    }

    /**
     * An in-memory implementation of the relation edge writing side, standing for one row of actor_character_relation,
     * where the view is immutable and a write replaces the whole row.
     *
     * The draft is the incoming draft. With retype true the row is located by from and to and its type rewritten, which is
     * promoteEdge, and with retype false it is located by from, to and type, which is upsertEdge.
     */
    private void writeEdge(com.holzyn.actor.shared.dto.character.CharacterEdgeDraft draft, boolean retype) {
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
                old == null ? "沈青禾" : old.fromName(),
                old == null ? "李翠花" : old.toName(),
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

    /**
     * G-REMARRY-01, a repair assertion of card 5 that starts out failing: after a spouse dies the marriage edge is
     * terminated and a new romance may be started.
     *
     * The wrong behaviour under repair was that executeDeath never called terminateMarriage, which had no caller at all,
     * and spouseOf applied no alive filter, so the marriage edge stayed active, romanceEligible stayed false and a widow
     * or widower could never marry again.
     */
    @Test
    @DisplayName("G-REMARRY-01: 丧偶后婚姻边终止 + 可再婚（自然死亡/处死共用 executeDeath 路径）")
    void widow_canCourtAgain_afterSpouseDeath() {
        // 1. Matching, giving a lineage marriage edge and MARRIAGE rows in both directions of the relation table
        lineageService.marry(1L, "npc:1", "npc:2", 1000L);
        relations.add(marriageRow(1L, 1L, "npc:1", "沈青禾", 2L, "npc:2", "白小满"));
        relations.add(marriageRow(2L, 2L, "npc:2", "白小满", 1L, "npc:1", "沈青禾"));
        // 2. The spouse dies, through the real executeDeath path
        stageService.executeDeath(1L, toView(female), 2000L, "测试处死");
        // 3. The first hard assertion: the marriage edge is terminated at the source
        assertTrue(lineageService.spouseOf(1L, "npc:1").isEmpty(), "丧偶后配偶查询为空");
        assertEquals(0, edges.get(0).getActive(), "丧偶后婚姻边 active=0（历史保留）");
        assertFalse(lineageService.isMarried(1L, "npc:1"), "丧偶后不再已婚");
        // 4. The second hard assertion: no MARRIAGE row of the relation table points at the dead spouse
        assertTrue(relations.stream().noneMatch(r -> "MARRIAGE".equals(r.relationType())
                        && ("npc:2".equals(r.fromRef()) || "npc:2".equals(r.toRef()))),
                "关系表 MARRIAGE 行不得指向亡偶");
        // 5. The third assertion, a behavioural one: the widowed character may start a romance with a suitable partner,
        // where the attraction check creates a ROMANTIC edge
        relations.add(acquaintanceRow(3L, 1L, "npc:1", 3L, "npc:3", 80));
        marriageService.checkAttractions(1L, 3000L);
        assertTrue(relations.stream().anyMatch(r -> "ROMANTIC".equals(r.relationType())
                        && "npc:1".equals(r.fromRef()) && "npc:3".equals(r.toRef())),
                "丧偶者可再发起恋爱（心动检查 → ROMANTIC 边）");
    }

    /**
     * G-DIVORCE-01, a repair assertion of card 5 that starts out failing: after a divorce the marriage edge is terminated
     * and a remarriage becomes possible.
     *
     * No divorce entry point existed before, since neither the state machine of RelationDynamicsService nor the relation
     * CRUD offered one, and card 5 option A item 2 added MarriageService.divorce as that entry point inside the marriage
     * domain service. The wrong behaviour under repair was that a divorce changed only the relation status, or nothing at
     * all, while the lineage edge stayed active, keeping romanceEligible false.
     */
    @Test
    @DisplayName("G-DIVORCE-01: 离异后婚姻边终止 + 可再婚（离婚入口=MarriageService.divorce）")
    void divorcee_canCourtAgain_afterDivorce() {
        // 1. Matching, with the spouse alive
        lineageService.marry(1L, "npc:1", "npc:2", 4000L);
        relations.add(marriageRow(1L, 1L, "npc:1", "沈青禾", 2L, "npc:2", "白小满"));
        relations.add(marriageRow(2L, 2L, "npc:2", "白小满", 1L, "npc:1", "沈青禾"));
        // 2. The divorce entry point added by card 5 option A item 2
        marriageService.divorce(1L, "npc:1", "npc:2", 5000L);
        // 3. Hard assertion: the spouse lookup is empty and the marriage edge has active=0
        assertTrue(lineageService.spouseOf(1L, "npc:1").isEmpty(), "离异后配偶查询为空");
        assertEquals(0, edges.get(0).getActive(), "离异后婚姻边 active=0（历史保留）");
        assertFalse(lineageService.isMarried(1L, "npc:1"), "离异后不再已婚");
        assertTrue(relations.stream().noneMatch(r -> "MARRIAGE".equals(r.relationType())
                        && (("npc:1".equals(r.fromRef()) && "npc:2".equals(r.toRef()))
                        || ("npc:2".equals(r.fromRef()) && "npc:1".equals(r.toRef())))),
                "关系表 MARRIAGE 双向行已终止");
        // 4. The behavioural assertion: the divorced character may start a new romance
        relations.add(acquaintanceRow(3L, 1L, "npc:1", 3L, "npc:3", 80));
        marriageService.checkAttractions(1L, 6000L);
        assertTrue(relations.stream().anyMatch(r -> "ROMANTIC".equals(r.relationType())
                        && "npc:1".equals(r.fromRef()) && "npc:3".equals(r.toRef())),
                "离异者可再发起恋爱（心动检查 → ROMANTIC 边）");
    }
}
