package com.holzyn.actor.domain.growth.genetic;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.romance.AiDecisionSourceSupport;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.shared.dto.character.NewbornDraft;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the newborn generator for O6 G4, covering the whole seven-step flow: validation, genetic synthesis, the
 * personality base, the relation template, stage initialisation, initial memory and the world broadcast.
 *
 * Since this class touches contracts only, reading the profile through NpcDiagnosticsPort and writing it through
 * CharacterCommandPort, the state through NpcStatePort and relations through CharacterEdgePort. The assertions therefore
 * moved from what the entity was changed into to what the write toward a given npc carried, because views are immutable
 * and entities no longer cross module boundaries.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OffspringGeneratorTest {

    @Mock private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock private NpcStatePort npcStatePort;
    @Mock private ActorGrowthGenomeRepository genomeRepository;
    @Mock private CharacterEdgePort characterEdgePort;
    @Mock private WorldEventQueryPort eventRepository;
    @Mock private MemoryQueryPort memoryQueryPort;
    @Mock private GrowthMilestoneRepository milestoneRepository;
    @Mock private LineageService lineageService;
    @Mock private PersonaService personaService;
    @Mock private AgentMemoryService agentMemoryService;
    @Mock private WorldEventPublishPort worldEventBus;
    @Mock private SandboxSsePort sandboxSseHub;
    @Mock private IdentityPort currentUserProvider;
    @Mock private AiDecisionSourceSupport aiSupport;
    @Mock private CharacterCommandPort characterCommandPort;
    @Mock private CharacterQueryPort characterQueryPort;

    private OffspringGenerator generator;
    private NpcDiagnosticView mother;
    private NpcDiagnosticView father;
    /** The newborn registration draft, read back from the stubbed answer so that what was written and what is read back stay consistent. */
    private final AtomicReference<NewbornDraft> draft = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        GrowthProperties props = new GrowthProperties();
        generator = new OffspringGenerator(npcDiagnosticsPort, npcStatePort, genomeRepository,
                characterEdgePort, eventRepository, memoryQueryPort,
                milestoneRepository, lineageService, personaService, props, ViewFixtures.memoryPort(agentMemoryService),
                worldEventBus, sandboxSseHub, org.mockito.Mockito.mock(com.holzyn.actor.shared.port.map.SandboxStatePort.class),
                currentUserProvider, aiSupport, characterCommandPort, characterQueryPort,
                ViewFixtures.fixedRandomSource());
        mother = ch(2L, "白小满", "女", 22, GrowthStage.YOUTH.name(), "家中");
        father = ch(1L, "沈青禾", "男", 25, GrowthStage.YOUTH.name(), "家中");
        // Population count, by default only the mother and the father
        npcDiagnosticsPortStubs();
        // Newborn registration: allocate id=60 and record the draft so that characterOf(60) reads it back
        lenient().when(characterCommandPort.registerNewborn(any(NewbornDraft.class))).thenAnswer(inv -> {
            draft.set(inv.getArgument(0));
            return 60L;
        });
        lenient().when(npcDiagnosticsPort.characterOf(60L)).thenAnswer(inv -> {
            NewbornDraft d = draft.get();
            if (d == null) {
                return null;
            }
            return new NpcDiagnosticView(60L, d.projectId(), d.name(), d.type(), null, null, null,
                    d.gender(), d.race(), d.subRace(), d.affiliation(), null, d.age(), d.birthGameSecond(),
                    d.stage(), null, d.importance(), null, d.status(), null, null, d.currentActivity(),
                    d.location(), d.locationId(), null, null, null);
        });
        lenient().when(characterQueryPort.relationsOfProject(anyLong())).thenReturn(List.of());
        lenient().when(genomeRepository.save(any(ActorGrowthGenome.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(milestoneRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(lineageService.childrenOf(anyLong(), anyString())).thenReturn(List.of());
        lenient().when(lineageService.motherOf(anyLong(), anyString())).thenReturn(Optional.empty());
        lenient().when(lineageService.parentEdgesOf(anyLong(), anyString())).thenReturn(List.of());
        // The AI naming fails, so the programmatic fallback applies without blocking
        lenient().when(aiSupport.call(anyLong(), anyLong(), anyString(), any())).thenReturn(null);
    }

    private void npcDiagnosticsPortStubs() {
        lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(mother, father));
        lenient().when(npcDiagnosticsPort.characterOf(2L)).thenReturn(mother);
        lenient().when(npcDiagnosticsPort.characterOf(1L)).thenReturn(father);
    }

    /** A 27-column projection, filling only the columns relevant to the birth path. */
    private NpcDiagnosticView ch(Long id, String name, String gender, int age, String stage, String location) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, gender, null, null,
                null, null, age, null, stage, null, 3, null, null, null, null, null, location, null,
                null, null, null);
    }

    @Test
    @DisplayName("七步：出生全链路——INFANT 档案行 + 基因行 + 谱系亲子边 + 运行态 + 里程碑 + 母亲产后清空")
    void createOffspringFullChain() {
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNotNull(child, "新生儿应创建成功");
        assertEquals(GrowthStage.INFANT.name(), child.stage());
        assertEquals(1_000_000L, child.birthGameSecond());
        assertTrue("男".equals(child.gender()) || "女".equals(child.gender()),
                "新生儿性别 50/50 随机：" + child.gender());
        assertTrue(child.name().startsWith("沈"), "姓氏随父：沈");
        // The profile row: the registration draft sets stage, age and birth correctly in one write
        NewbornDraft d = draft.get();
        assertNotNull(d, "必须走 registerNewborn 登记（而不是自己拼实体）");
        assertEquals(1L, d.projectId());
        assertEquals(0, d.age(), "新生儿年龄 0");
        assertEquals(GrowthStage.INFANT.name(), d.stage());
        assertEquals(1_000_000L, d.birthGameSecond());
        assertEquals(mother.location(), d.location(), "出生地跟随母亲");
        // Genome rows: one inferred row per parent plus one inherited row for the child, of which the inherited row is
        // the one asserted
        ArgumentCaptor<ActorGrowthGenome> genomeCaptor = ArgumentCaptor.forClass(ActorGrowthGenome.class);
        verify(genomeRepository, org.mockito.Mockito.atLeast(3)).save(genomeCaptor.capture());
        ActorGrowthGenome childGenome = genomeCaptor.getAllValues().stream()
                .filter(g -> "inherited".equals(g.getSource()))
                .findFirst().orElseThrow();
        assertEquals("npc:60", childGenome.getNpcRef());
        assertEquals(2L, childGenome.getSourceParentA());
        assertEquals(1L, childGenome.getSourceParentB());
        assertEquals("inherited", childGenome.getSource());
        // Lineage parent-child edges, one for the father and one for the mother
        verify(lineageService).addParentChild(1L, "npc:2", "npc:60",
                ActorGrowthLineage.REL_MOTHER, 1_000_000L);
        verify(lineageService).addParentChild(1L, "npc:1", "npc:60",
                ActorGrowthLineage.REL_FATHER, 1_000_000L);
        // Runtime state: the infant need columns, the stage code and the physiological JSON
        ArgumentCaptor<NpcNeedDraft> needCaptor = ArgumentCaptor.forClass(NpcNeedDraft.class);
        verify(npcStatePort).applyNeeds(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq("npc:60"), needCaptor.capture());
        assertEquals(60, needCaptor.getValue().hunger());
        assertEquals(100, needCaptor.getValue().health());
        verify(npcStatePort).markStage(1L, "npc:60", GrowthStage.INFANT.name());
        verify(npcStatePort).applyPhysioJson(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq("npc:60"),
                org.mockito.ArgumentMatchers.contains("sleep_need_hours"));
        // The birth milestone
        verify(milestoneRepository).save(any());
        // The mother after delivery: the pregnancy is cleared and the cooldown baseline set
        verify(npcStatePort).endPregnancy(1L, "npc:2", 1_000_000L);
    }

    @Test
    @DisplayName("Step1 校验：人口已达上限 → 不落地（零阻断）")
    void populationCapBlocksBirth() {
        List<NpcDiagnosticView> crowd = new ArrayList<>();
        for (long i = 100; i < 150; i++) {
            crowd.add(ch(i, "村民" + i, "男", 30, GrowthStage.PRIME.name(), "村中"));
        }
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(crowd);
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNull(child, "人口满 50 → 不落地");
        verify(characterCommandPort, never()).registerNewborn(any(NewbornDraft.class));
    }

    @Test
    @DisplayName("Step1 校验：母亲已故/不存在 → 不落地")
    void deceasedMotherBlocksBirth() {
        when(npcDiagnosticsPort.characterOf(2L))
                .thenReturn(ch(2L, "白小满", "女", 22, GrowthStage.DECEASED.name(), "家中"));
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNull(child);
    }

    @Test
    @DisplayName("Step2/3：遗传合成与人格基底——子代 OCEAN 由父母 midparent 回归派生")
    void geneticSynthesisAndOcean() {
        // The genome rows of the parents are missing, so the parents are inferred programmatically and any character can
        // become a parent
        when(genomeRepository.findByProjectIdAndNpcRef(anyLong(), anyString())).thenReturn(Optional.empty());
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNotNull(child);
        // The genome rows are persisted: the inferred parent genomes plus the synthesised child genome
        verify(genomeRepository, org.mockito.Mockito.atLeast(3)).save(any(ActorGrowthGenome.class));
        // The profile is persisted and birth fills dimensions 1 to 4 and 10 only, per Q4
        ArgumentCaptor<com.holzyn.actor.domain.growth.persona.PersonaProfile> personaCaptor =
                ArgumentCaptor.forClass(com.holzyn.actor.domain.growth.persona.PersonaProfile.class);
        verify(personaService).savePersona(org.mockito.ArgumentMatchers.eq(60L), personaCaptor.capture(),
                org.mockito.ArgumentMatchers.eq("genetic"));
        var dims = personaCaptor.getValue().getDims();
        assertNotNull(dims.getPersonality(), "④ 人格基底（基因 → OCEAN）");
        assertNotNull(dims.getPersonality().getOcean(), "OCEAN 五维");
        assertNotNull(dims.getPhysio(), "③ 生理基线");
        assertNotNull(dims.getIdentity(), "① 身份");
        assertNotNull(dims.getAppearance(), "② 外貌");
        assertNull(dims.getValues(), "⑤ 价值观出生不填（Q4 分阶段揭示）");
        assertNull(dims.getExperience(), "⑨ 经历出生不填（Q4 分阶段揭示）");
    }

    /**
     * G-GENOME-02, a guard assertion of card 9 that already starts out passing: the table-side write into
     * actor_growth_genome on the birth path is not stripped by the detach step.
     *
     * It pairs with G-GENOME-01: the profile side strips genome so it never reaches persona_json while the table side
     * keeps it so the birth data stays complete. Detach stripping applies only to the profile save pipeline and must not
     * reach the genome row write of OffspringGenerator.createOffspring.
     */
    @Test
    @DisplayName("G-GENOME-02: 出生路径 actor_growth_genome 表侧写入不受档案 detach 剥离影响")
    void createOffspring_genomeTableSideUnaffectedByArchiveDetach() {
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNotNull(child, "新生儿应创建成功");
        // Genome rows: one inferred row per parent plus one inherited row for the child, of which the inherited row is
        // the one asserted
        ArgumentCaptor<ActorGrowthGenome> genomeCaptor = ArgumentCaptor.forClass(ActorGrowthGenome.class);
        verify(genomeRepository, org.mockito.Mockito.atLeast(3)).save(genomeCaptor.capture());
        ActorGrowthGenome childGenome = genomeCaptor.getAllValues().stream()
                .filter(g -> "inherited".equals(g.getSource()))
                .findFirst().orElseThrow();
        assertEquals("npc:60", childGenome.getNpcRef(), "子代基因行 npcRef");
        assertEquals(2L, childGenome.getSourceParentA(), "source_parent_a=母亲 id");
        assertEquals(1L, childGenome.getSourceParentB(), "source_parent_b=父亲 id");
    }
}
