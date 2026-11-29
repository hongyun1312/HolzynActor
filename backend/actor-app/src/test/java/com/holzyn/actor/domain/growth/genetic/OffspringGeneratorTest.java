package com.holzyn.actor.domain.growth.genetic;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.romance.AiDecisionSourceSupport;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.port.MemoryQueryPort;
import com.holzyn.actor.shared.dto.NewbornDraft;
import com.holzyn.actor.shared.dto.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.NpcNeedDraft;
import com.holzyn.actor.shared.port.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.NpcStatePort;
import com.holzyn.actor.shared.port.SandboxSsePort;
import com.holzyn.actor.shared.port.WorldEventQueryPort;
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
 * 新生儿生成器单元测试（O6 G4：七步流程全链路——校验/遗传合成/人格基底/关系模板/阶段初始化/
 * 初始记忆/世界广播）。
 *
 * <p> 起本类只碰契约：档案读 {@link NpcDiagnosticsPort}、档案写
 * {@link CharacterCommandPort}、状态写 {@link NpcStatePort}、关系写
 * {@link CharacterEdgePort}——所以断言从「实体被改成什么样」变成
 * 「toward npc 的那次写入带了什么」（视图不可变，实体不再跨模块流动）。</p>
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
    /** 新生儿登记草稿（stub 的答案里回读，保证「写进去什么」与「读回来什么」一致）。 */
    private final AtomicReference<NewbornDraft> draft = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        GrowthProperties props = new GrowthProperties();
        generator = new OffspringGenerator(npcDiagnosticsPort, npcStatePort, genomeRepository,
                characterEdgePort, eventRepository, memoryQueryPort,
                milestoneRepository, lineageService, personaService, props, ViewFixtures.memoryPort(agentMemoryService),
                worldEventBus, sandboxSseHub, org.mockito.Mockito.mock(com.holzyn.actor.shared.port.SandboxStatePort.class),
                currentUserProvider, aiSupport, characterCommandPort, characterQueryPort,
                ViewFixtures.fixedRandomSource());
        mother = ch(2L, "白小满", "女", 22, GrowthStage.YOUTH.name(), "家中");
        father = ch(1L, "沈青禾", "男", 25, GrowthStage.YOUTH.name(), "家中");
        // 人口计数（默认只母亲+父亲）
        npcDiagnosticsPortStubs();
        // 新生儿登记：分配 id=60，并把草稿记下来供 characterOf(60) 回读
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
        // AI 起名失败 → 程序化兜底（不阻塞）
        lenient().when(aiSupport.call(anyLong(), anyLong(), anyString(), any())).thenReturn(null);
    }

    private void npcDiagnosticsPortStubs() {
        lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(mother, father));
        lenient().when(npcDiagnosticsPort.characterOf(2L)).thenReturn(mother);
        lenient().when(npcDiagnosticsPort.characterOf(1L)).thenReturn(father);
    }

    /** 27 列投影：只填与出生链路相关的列。 */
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
        // 档案行：登记草稿一次写对 stage/age/birth 三列
        NewbornDraft d = draft.get();
        assertNotNull(d, "必须走 registerNewborn 登记（而不是自己拼实体）");
        assertEquals(1L, d.projectId());
        assertEquals(0, d.age(), "新生儿年龄 0");
        assertEquals(GrowthStage.INFANT.name(), d.stage());
        assertEquals(1_000_000L, d.birthGameSecond());
        assertEquals(mother.location(), d.location(), "出生地跟随母亲");
        // 基因行（父母推断各 1 行 + 子代 inherited 1 行；取 inherited 断言）
        ArgumentCaptor<ActorGrowthGenome> genomeCaptor = ArgumentCaptor.forClass(ActorGrowthGenome.class);
        verify(genomeRepository, org.mockito.Mockito.atLeast(3)).save(genomeCaptor.capture());
        ActorGrowthGenome childGenome = genomeCaptor.getAllValues().stream()
                .filter(g -> "inherited".equals(g.getSource()))
                .findFirst().orElseThrow();
        assertEquals("npc:60", childGenome.getNpcRef());
        assertEquals(2L, childGenome.getSourceParentA());
        assertEquals(1L, childGenome.getSourceParentB());
        assertEquals("inherited", childGenome.getSource());
        // 谱系亲子边（父 + 母）
        verify(lineageService).addParentChild(1L, "npc:2", "npc:60",
                ActorGrowthLineage.REL_MOTHER, 1_000_000L);
        verify(lineageService).addParentChild(1L, "npc:1", "npc:60",
                ActorGrowthLineage.REL_FATHER, 1_000_000L);
        // 运行态（婴儿需求列 + 阶段码 + 生理 JSON）
        ArgumentCaptor<NpcNeedDraft> needCaptor = ArgumentCaptor.forClass(NpcNeedDraft.class);
        verify(npcStatePort).applyNeeds(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq("npc:60"), needCaptor.capture());
        assertEquals(60, needCaptor.getValue().hunger());
        assertEquals(100, needCaptor.getValue().health());
        verify(npcStatePort).markStage(1L, "npc:60", GrowthStage.INFANT.name());
        verify(npcStatePort).applyPhysioJson(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.eq("npc:60"),
                org.mockito.ArgumentMatchers.contains("sleep_need_hours"));
        // 里程碑（birth）
        verify(milestoneRepository).save(any());
        // 母亲产后：孕期清空 + 冷却基准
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
        // 父母基因行缺失 → 程序化推断（任何角色可成为父母）
        when(genomeRepository.findByProjectIdAndNpcRef(anyLong(), anyString())).thenReturn(Optional.empty());
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNotNull(child);
        // 基因行已落库（推断出的父母基因 + 合成的子代基因）
        verify(genomeRepository, org.mockito.Mockito.atLeast(3)).save(any(ActorGrowthGenome.class));
        // 档案落库（出生只填 ①②③④⑩；Q4）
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
     * G-GENOME-02（卡9 守护断言，起始 PASS）：出生路径 actor_growth_genome 表侧写入不受 detach 剥离影响。
     * <p>与 G-GENOME-01 互为对照：档案侧剥离 genome（不落 persona_json） / 表侧保留（出生数据仍完整）。
     * detach 剥离只作用于档案保存管线，不得波及 {@link OffspringGenerator#createOffspring} 的基因行写入。</p>
     */
    @Test
    @DisplayName("G-GENOME-02: 出生路径 actor_growth_genome 表侧写入不受档案 detach 剥离影响")
    void createOffspring_genomeTableSideUnaffectedByArchiveDetach() {
        NpcDiagnosticView child = generator.createOffspring(1L, "npc:2", "npc:1", 1_000_000L);
        assertNotNull(child, "新生儿应创建成功");
        // 基因行（父母推断各 1 行 + 子代 inherited 1 行；取 inherited 断言）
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
