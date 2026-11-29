package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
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
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.dto.CharacterRelationView;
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
 * 婚配→死亡/离异→再恋爱场景编排测试（治理批次 0 · 卡5，{@code domain/growth/romance} 同包）。
 *
 * <p><b>与 MarriageServiceTest 的区别</b>：MarriageServiceTest 用 {@code @Mock LineageService}；
 * 本类用<b>真实 LineageService</b>（内存边列表）编排「婚配→死亡→再恋爱」真实链路
 * （G-REMARRY-01），以及「婚配→离婚→再恋爱」链路（G-DIVORCE-01，离婚入口为卡5-方案A ②新增）。</p>
 *
 * <p>测试范式：手工构造 MarriageService / DevelopmentalStageService / LineageService +
 * 内存边表/关系表 fake；AI 判定源全 mock 并 stub「允许」；无真实 AI 调用。</p>
 */
class RemarriageScenarioTest {

    private static final long DAY = 86400L;

    /** 内存谱系边表（照 LineageServiceTest 范式） */
    private final List<ActorGrowthLineage> edges = new ArrayList<>();
    /** 内存关系表（视图不可变，写面草稿整条替换） */
    private final List<CharacterRelationView> relations = new ArrayList<>();

    private ActorCharacterRepository characterRepository;
    private com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort;
    private com.holzyn.actor.shared.port.CharacterEdgePort characterEdgePort;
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
        com.holzyn.actor.shared.port.SandboxSsePort sandboxSseHub =
                Mockito.mock(com.holzyn.actor.shared.port.SandboxSsePort.class);
        ProposalDecisionSource proposalDecisionSource = Mockito.mock(ProposalDecisionSource.class);
        FertilityDecisionSource fertilityDecisionSource = Mockito.mock(FertilityDecisionSource.class);
        PregnancyService pregnancyService = Mockito.mock(PregnancyService.class);
        AiDecisionSourceSupport aiSupport = Mockito.mock(AiDecisionSourceSupport.class);
        ProjectPort projectRepository = Mockito.mock(ProjectPort.class);

        GrowthProperties props = new GrowthProperties();
        // ===== 过渡端口（谱系/阶段机只认 shared 投影，这里把内存实体投影出去）=====
        var npcDiagnosticsPort = Mockito.mock(com.holzyn.actor.shared.port.NpcDiagnosticsPort.class);
        var npcStatePort = Mockito.mock(com.holzyn.actor.shared.port.NpcStatePort.class);
        var characterCommandPort = Mockito.mock(com.holzyn.actor.shared.port.CharacterCommandPort.class);
        var characterQuery = Mockito.mock(com.holzyn.actor.shared.port.CharacterQueryPort.class);
        characterQueryPort = characterQuery;
        var characterEdge = Mockito.mock(com.holzyn.actor.shared.port.CharacterEdgePort.class);
        characterEdgePort = characterEdge;
        // 关系边写面（内存）：orphan/retype 两种定位规则照端口契约实现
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

        // ===== 真实 LineageService（内存边表）=====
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

        // ===== 角色 =====
        male = ch(1L, "沈青禾", "男", 25, GrowthStage.YOUTH.name());
        female = ch(2L, "白小满", "女", 22, GrowthStage.YOUTH.name());
        candidate = ch(3L, "李翠花", "女", 20, GrowthStage.YOUTH.name());
        lenient().when(characterRepository.findById(1L)).thenReturn(Optional.of(male));
        lenient().when(characterRepository.findById(2L)).thenReturn(Optional.of(female));
        lenient().when(characterRepository.findById(3L)).thenReturn(Optional.of(candidate));
        lenient().when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(List.of(male, female, candidate));
        lenient().when(characterRepository.save(any(ActorCharacter.class))).thenAnswer(inv -> inv.getArgument(0));

        // ===== 关系表（内存；读面走 characterQueryPort 投影）=====
        lenient().when(characterQueryPort.relationsOfProject(1L)).thenReturn(relations);

        // ===== 状态/里程碑/空间仓库（executeDeath 走查必需）=====
        lenient().when(spaceRepository.findByProjectIdAndNpcRef(any(), any())).thenReturn(Optional.empty());
        lenient().when(milestoneRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // ===== 真实 MarriageService（lineageService=真实）=====
        romanceDecisionSource = Mockito.mock(RomanceDecisionSource.class);
        lenient().when(romanceDecisionSource.decide(any()))
                .thenReturn(new RomanceDecisions.AttractionDecision(true, 0.9, "心动", "test"));
        marriageService = new MarriageService(npcDiagnosticsPort, characterQueryPort, characterEdgePort,
                lineageRepository, milestoneRepository, lineageService, props,
                romanceDecisionSource, proposalDecisionSource, fertilityDecisionSource, pregnancyService,
                ViewFixtures.memoryPort(agentMemoryService), worldEventBus, currentUserProvider, promptTemplateService,
                usageLogService, aiSupport, projectRepository);

        // ===== 真实 DevelopmentalStageService =====
        stageService = new DevelopmentalStageService(npcDiagnosticsPort, npcStatePort, characterCommandPort,
                characterQueryPort, characterEdgePort,
                milestoneRepository, spaceRepository, growthGateService,
                growthSpaceService, props, promptTemplateService, aiChatGateway,
                currentUserProvider, usageLogService, worldEventBus, ViewFixtures.memoryPort(agentMemoryService),
                personalityShiftService, legacyService, infantRevealService, sandboxSseHub,
                ViewFixtures.fixedRandomSource());
        // 卡5：谱系服务字段注入（executeDeath ⑦ 婚姻终止；字段注入不改构造器）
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

    /** 内存实体 → shared 投影（只搬阶段机真正会读的列；其余留空即可）。 */
    private static com.holzyn.actor.shared.dto.NpcDiagnosticView toView(ActorCharacter c) {
        return new com.holzyn.actor.shared.dto.NpcDiagnosticView(c.getId(), c.getProjectId(), c.getName(),
                c.getType(), null, c.getDetail(), null, c.getGender(), null, null, null, null,
                c.getAge(), c.getBirthGameSecond(), c.getStage(), null, null, null, null, null,
                c.getPersonaJson(), null, c.getLocation(), c.getLocationId(), null, null, c.getDeleted());
    }

    /** MARRIAGE 关系行（婚礼升格语义的双向行之一）。 */
    private CharacterRelationView marriageRow(Long id, Long fromId, String fromRef, String fromName,
                                             Long toId, String toRef, String toName) {
        return new CharacterRelationView(fromId, toId, fromRef, toRef, fromName, toName,
                "MARRIAGE", "intimate", 80, id, 80, null);
    }

    /** 好感达标的关系行（心动检查候选）。 */
    private CharacterRelationView acquaintanceRow(Long id, Long fromId, String fromRef,
                                                  Long toId, String toRef, int affinity) {
        return new CharacterRelationView(fromId, toId, fromRef, toRef, "沈青禾", "李翠花",
                "acquaintance", "friend", affinity, id, 60, "老相识");
    }

    /**
     * 关系边写面的内存实现（模拟 {@code actor_character_relation} 一行；视图不可变 → 整条替换）。
     *
     * @param draft 草稿
     * @param retype true=按 {@code (from,to)} 定位并改写类型（{@code promoteEdge}）；
     *               false=按 {@code (from,to,type)} 定位（{@code upsertEdge}）
     */
    private void writeEdge(com.holzyn.actor.shared.dto.CharacterEdgeDraft draft, boolean retype) {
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
     * G-REMARRY-01（卡5 修复断言，起始 FAIL）：丧偶后婚姻边终止 + 可再发起恋爱。
     * <p>现状错误值：executeDeath 不调 terminateMarriage（L89 零调用方）且 spouseOf 无 alive 过滤 →
     * 婚姻边 active 仍 1 → romanceEligible=false → 丧偶者终身不能再婚。</p>
     */
    @Test
    @DisplayName("G-REMARRY-01: 丧偶后婚姻边终止 + 可再婚（自然死亡/处死共用 executeDeath 路径）")
    void widow_canCourtAgain_afterSpouseDeath() {
        // ① 婚配（谱系婚姻边 + 关系表 MARRIAGE 双向行）
        lineageService.marry(1L, "npc:1", "npc:2", 1000L);
        relations.add(marriageRow(1L, 1L, "npc:1", "沈青禾", 2L, "npc:2", "白小满"));
        relations.add(marriageRow(2L, 2L, "npc:2", "白小满", 1L, "npc:1", "沈青禾"));
        // ② 配偶死亡（executeDeath 真实路径）
        stageService.executeDeath(1L, toView(female), 2000L, "测试处死");
        // ③ 硬断言①：婚姻边终止（源头）
        assertTrue(lineageService.spouseOf(1L, "npc:1").isEmpty(), "丧偶后配偶查询为空");
        assertEquals(0, edges.get(0).getActive(), "丧偶后婚姻边 active=0（历史保留）");
        assertFalse(lineageService.isMarried(1L, "npc:1"), "丧偶后不再已婚");
        // ④ 硬断言②：关系表无 MARRIAGE 行指向亡偶
        assertTrue(relations.stream().noneMatch(r -> "MARRIAGE".equals(r.relationType())
                        && ("npc:2".equals(r.fromRef()) || "npc:2".equals(r.toRef()))),
                "关系表 MARRIAGE 行不得指向亡偶");
        // ⑤ 硬断言③（行为断言）：丧偶者可对适龄对象再发起恋爱（心动检查创建 ROMANTIC 边）
        relations.add(acquaintanceRow(3L, 1L, "npc:1", 3L, "npc:3", 80));
        marriageService.checkAttractions(1L, 3000L);
        assertTrue(relations.stream().anyMatch(r -> "ROMANTIC".equals(r.relationType())
                        && "npc:1".equals(r.fromRef()) && "npc:3".equals(r.toRef())),
                "丧偶者可再发起恋爱（心动检查 → ROMANTIC 边）");
    }

    /**
     * G-DIVORCE-01（卡5 修复断言，起始 FAIL）：离异后婚姻边终止 + 可再婚。
     * <p>离婚入口此前不存在（RelationDynamicsService 状态机/关系 CRUD 均无离婚操作）——卡5-方案 A ②
     * 新增 {@link MarriageService#divorce} 为离婚入口（婚姻域服务）。现状错误值：离婚只改 relation
     * 状态（或什么都不改），lineage 边 active 仍 1 → romanceEligible=false。</p>
     */
    @Test
    @DisplayName("G-DIVORCE-01: 离异后婚姻边终止 + 可再婚（离婚入口=MarriageService.divorce）")
    void divorcee_canCourtAgain_afterDivorce() {
        // ① 婚配（配偶存活）
        lineageService.marry(1L, "npc:1", "npc:2", 4000L);
        relations.add(marriageRow(1L, 1L, "npc:1", "沈青禾", 2L, "npc:2", "白小满"));
        relations.add(marriageRow(2L, 2L, "npc:2", "白小满", 1L, "npc:1", "沈青禾"));
        // ② 离婚入口（卡5-方案 A ② 新增）
        marriageService.divorce(1L, "npc:1", "npc:2", 5000L);
        // ③ 硬断言：配偶查询为空 + 婚姻边 active=0
        assertTrue(lineageService.spouseOf(1L, "npc:1").isEmpty(), "离异后配偶查询为空");
        assertEquals(0, edges.get(0).getActive(), "离异后婚姻边 active=0（历史保留）");
        assertFalse(lineageService.isMarried(1L, "npc:1"), "离异后不再已婚");
        assertTrue(relations.stream().noneMatch(r -> "MARRIAGE".equals(r.relationType())
                        && (("npc:1".equals(r.fromRef()) && "npc:2".equals(r.toRef()))
                        || ("npc:2".equals(r.fromRef()) && "npc:1".equals(r.toRef())))),
                "关系表 MARRIAGE 双向行已终止");
        // ④ 硬断言（行为断言）：离异者可再发起恋爱
        relations.add(acquaintanceRow(3L, 1L, "npc:1", 3L, "npc:3", 80));
        marriageService.checkAttractions(1L, 6000L);
        assertTrue(relations.stream().anyMatch(r -> "ROMANTIC".equals(r.relationType())
                        && "npc:1".equals(r.fromRef()) && "npc:3".equals(r.toRef())),
                "离异者可再发起恋爱（心动检查 → ROMANTIC 边）");
    }
}
