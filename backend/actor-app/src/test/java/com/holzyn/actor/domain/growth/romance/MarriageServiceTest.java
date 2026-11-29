package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.CharacterRelationView;
import com.holzyn.actor.shared.dto.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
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
 * 婚育流程编排单元测试（O6 G4：Q1 混合引擎 / Q6 三插拔点编排）。
 *
 * <p>覆盖：① 心动检查（AI 判定 → ROMANTIC 边）；② 双向恋爱；③ 求婚检查（恋爱满 30 游戏日 →
 * 婚礼：谱系婚姻边 + 关系升格）；④ 生育意愿检查（门控 + AI 判定 → 受孕）；⑤ 冷却与周期门控。</p>
 *
 * <p><b>改写（growth 入边清零）</b>：{@code MarriageService} 的读面已迁到
 * {@link NpcDiagnosticsPort}/{@link CharacterQueryPort}、写面迁到 {@link CharacterEdgePort}，
 * 本类因此不再 mock 实体仓储：角色表/状态表用投影桩，关系表用「视图列表 + 内存写面」
 * （端口写的是不可变视图草稿，所以断言看的是列表里的替换结果，而不是实体 setter）。</p>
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
    @Mock private com.holzyn.actor.shared.port.ProjectPort projectRepository;

    private MarriageService service;
    /** 关系表（内存；写面草稿落到这里，读面从这里查）。 */
    private final List<CharacterRelationView> relations = new ArrayList<>();
    /** 角色表（内存；投影桩从这里取行）。 */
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
        // ===== 读面（投影桩）=====
        lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(characters);
        lenient().when(npcDiagnosticsPort.characterOf(anyLong())).thenAnswer(inv -> byId(inv.getArgument(0)));
        lenient().when(npcDiagnosticsPort.stateOf(anyLong(), anyString())).thenReturn(null);
        lenient().when(npcDiagnosticsPort.stateOf(1L, "npc:2")).thenReturn(state("npc:2", null));
        lenient().when(characterQueryPort.relationsOfProject(1L)).thenReturn(relations);
        lenient().when(characterQueryPort.profileInProject(anyLong(), anyLong())).thenReturn(null);
        // ===== 写面（内存关系表）=====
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
        // ===== 谱系（mock）=====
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
    // 夹具
    //

    /** 角色投影（27 列；只填本链路会读的列，其余留空）。 */
    private static NpcDiagnosticView npc(Long id, String name, String gender, Integer age, String stage) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, gender, null, null,
                null, null, age, null, stage, null, null, null, null, null, null, null, null, null,
                null, null, 0);
    }

    /** 状态投影（39 列；只填引用 + 最近分娩时刻，索引 37）。 */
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

    /** 关系视图（12 列）。 */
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
     * 关系边写面的内存实现（模拟 {@code actor_character_relation} 一行）。
     *
     * @param draft 草稿
     * @param retype true=按 {@code (from,to)} 定位并改写类型（{@code promoteEdge}）；
     *               false=按 {@code (from,to,type)} 定位（{@code upsertEdge}）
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

    /** 谱系婚姻边夹具（生育链路的前提）。 */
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
    // 用例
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
        // 血亲判定对称（男方视角与女方视角都拦）
        when(lineageService.isBloodRelated(1L, "npc:1", "npc:2")).thenReturn(true);
        when(lineageService.isBloodRelated(1L, "npc:2", "npc:1")).thenReturn(true);
        service.dailyCheck(1L, 10_000 * DAY);
        verify(romanceDecisionSource, never()).decide(any());
    }

    @Test
    @DisplayName("① 心动冷却：7 游戏日内已判定过 → 跳过（不重复判定）")
    void attractionCooldown() {
        // 上次判定 = 100,000 游戏日；在 100,000+5 游戏日检查 → 5 < 7 冷却 → 跳过
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,"
                + "\"last_check_game_second\":" + (100_000 * DAY) + "}";
        relations.add(relation(male, female, 80, null, meta));
        service.dailyCheck(1L, 100_000 * DAY + 5 * DAY);
        verify(romanceDecisionSource, never()).decide(any());
        // 冷却过后（+10 游戏日）→ 恢复判定
        service.dailyCheck(1L, 100_000 * DAY + 10 * DAY);
        verify(romanceDecisionSource, org.mockito.Mockito.atLeastOnce()).decide(any());
    }

    @Test
    @DisplayName("②③ 双向恋爱满 30 游戏日 + 求婚成功 → 婚礼（谱系婚姻边 + MARRIAGE 关系）")
    void proposalAndWedding() {
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,\"last_check_game_second\":0}";
        // 双向 ROMANTIC（恋爱 40 游戏日）
        relations.add(relation(male, female, 80, "ROMANTIC", meta));
        relations.add(relation(female, male, 80, "ROMANTIC", meta));
        when(proposalDecisionSource.decide(any())).thenReturn(
                RomanceDecisions.ProposalDecision.of(true, "npc:2", "感情深厚", "ai"));
        service.dailyCheck(1L, 40 * DAY);
        // 谱系婚姻边
        assertEquals(1, lineageEdges.size());
        assertEquals("npc:1", lineageEdges.get(0).getFromRef());
        assertEquals("npc:2", lineageEdges.get(0).getToRef());
        // 关系升格 MARRIAGE（双向）
        assertTrue(relations.stream().anyMatch(r -> "MARRIAGE".equals(r.relationType())
                && "npc:1".equals(r.fromRef())), "男方视角 MARRIAGE 边");
        assertTrue(relations.stream().anyMatch(r -> "MARRIAGE".equals(r.relationType())
                && "npc:2".equals(r.fromRef())), "女方视角 MARRIAGE 边");
        // 同一对角色之间仍只有两条边（升格不是新建，正是 promoteEdge 的语义）
        assertEquals(2, relations.size(), "升格不应新增边");
    }

    @Test
    @DisplayName("③ 求婚门控：恋爱未满 30 游戏日 → 不判定求婚")
    void proposalRequiresRomanceDuration() {
        String meta = "{\"romance_state\":\"courting\",\"state_game_second\":0,\"last_check_game_second\":null}";
        relations.add(relation(male, female, 80, "ROMANTIC", meta));
        relations.add(relation(female, male, 80, "ROMANTIC", meta));
        service.dailyCheck(1L, 10 * DAY); // 仅恋爱 10 游戏日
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
        when(npcDiagnosticsPort.stateOf(1L, "npc:2")).thenReturn(state("npc:2", 20 * DAY)); // 20 游戏日前刚分娩
        service.dailyCheck(1L, 40 * DAY);
        verify(fertilityDecisionSource, never()).decide(any());
    }

    @Test
    @DisplayName("④ 生育门控：人口上限 → 不判定（上限判定在进入周期判定之前）")
    void fertilityPopulationCap() {
        marryInLineage();
        when(lineageService.spouseOf(1L, "npc:2")).thenReturn(Optional.of("npc:1"));
        // 造 50 个在世村民 + 这对夫妇（人口上限 50）→ 52 人，超限
        characters.clear();
        for (long i = 100; i < 150; i++) {
            characters.add(npc(i, "村民" + i, "男", 30, GrowthStage.PRIME.name()));
        }
        characters.add(male);
        characters.add(female);
        service.dailyCheck(1L, 40 * DAY);
        verify(fertilityDecisionSource, never()).decide(any());
        // 超限在周期判定之前就返回：一轮之后仍可判定（未写基准），此后降回上限内立刻放开
        assertEquals(0, lineageEdges.stream().filter(e -> e.getActive() == 0).count(), "婚姻边仍存续");
    }
}
