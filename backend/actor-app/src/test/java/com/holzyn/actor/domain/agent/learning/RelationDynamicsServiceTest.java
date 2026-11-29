package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.shared.dto.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.CharacterRefView;
import com.holzyn.actor.shared.dto.CharacterRelationView;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static com.holzyn.actor.testsupport.ViewFixtures.profile;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;

/**
 * 动态关系/好感服务（D1 F6，domain/agent/learning）单元测试。
 * <p>验证：互动增减好感（创建行/双向/钳制边界/中性 0 仅刷新）、信任随动、
 * 状态机（affinity+trust 双维度）、relation 事件发布（kind=relation/source=learning）、
 * 行动目标名称解析、普通型（common）端点支持（Q6 完全覆盖）、开关关闭跳过。</p>
 *
 * <p><b> 改造</b>：本服务已不再持有关系/角色仓储，改为消费
 * {@link CharacterQueryPort}（读角色与关系行）与 {@link CharacterEdgePort}（写关系数值）。
 * 测试因此用「内存关系表 + 两个端口桩」替代原先的「内存实体表 + 仓储 mock」：
 * 断言的仍是同一批数字（好感/信任/状态/双向/钳制），只是落点从实体 getter 换成视图分量。
 * {@code writes} 保留每次写入的草稿，用来断言「只刷新互动时间」这类实体上才看得见的细节。</p>
 */
class RelationDynamicsServiceTest {

    private static final long PROJECT = 100L;

    private static final Map<Long, String> NAMES = Map.of(3L, "林晚", 4L, "沈夜", 7L, "小二");

    private CharacterQueryPort characterQueryPort;
    private CharacterEdgePort characterEdgePort;
    private WorldEventBus worldEventBus;
    private IdentityPort currentUserProvider;
    private RelationDynamicsService service;

    /** 关系行内存存储（模拟 find-or-create 语义：写入后 relationBetween 可再命中） */
    private final List<CharacterRelationView> store = new ArrayList<>();
    /** 每次写入的草稿（中性互动只刷新时间，这种差别只能从草稿上看出来） */
    private final List<CharacterEdgeDraft> writes = new ArrayList<>();
    private final AtomicLong seq = new AtomicLong(1);

    @BeforeEach
    void setUp() {
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        characterEdgePort = Mockito.mock(CharacterEdgePort.class);
        worldEventBus = Mockito.mock(WorldEventBus.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);
        service = new RelationDynamicsService(characterQueryPort, characterEdgePort,
                worldEventBus, currentUserProvider);
        ReflectionTestUtils.setField(service, "relationsEnabled", true);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        // 角色档案：特殊角色 3/4 + 普通 NPC 7（单表后端点 id 恒为 actor_profile.id）
        for (Long id : NAMES.keySet()) {
            when(characterQueryPort.profileOf(id))
                    .thenReturn(profile().id(id).name(NAMES.get(id)).projectId(PROJECT).build());
        }
        when(characterQueryPort.refsOfProject(PROJECT)).thenReturn(List.of(
                new CharacterRefView(3L, NAMES.get(3L)),
                new CharacterRefView(4L, NAMES.get(4L)),
                new CharacterRefView(7L, NAMES.get(7L))));
        when(characterQueryPort.relationBetween(anyLong(), anyLong(), any(), anyLong(), any()))
                .thenAnswer(inv -> findByPair(inv.getArgument(1), inv.getArgument(3)));
        when(characterEdgePort.applyCurrentState(any(CharacterEdgeDraft.class))).thenAnswer(inv -> {
            CharacterEdgeDraft d = inv.getArgument(0);
            writes.add(d);
            CharacterRelationView existing = findByPair(d.fromCharacterId(), d.toCharacterId());
            Long id = existing == null ? Long.valueOf(seq.getAndIncrement()) : existing.relationId();
            CharacterRelationView row = new CharacterRelationView(
                    d.fromCharacterId(), d.toCharacterId(),
                    "npc:" + d.fromCharacterId(), "npc:" + d.toCharacterId(),
                    NAMES.get(d.fromCharacterId()), NAMES.get(d.toCharacterId()),
                    d.relationType() != null ? d.relationType()
                            : existing == null ? "未知关系" : existing.relationType(),
                    d.relationState() != null ? d.relationState()
                            : existing == null ? null : existing.relationState(),
                    d.affinity() != null ? d.affinity() : existing == null ? Integer.valueOf(0) : existing.affinity(),
                    id,
                    d.trust() != null ? d.trust() : existing == null ? Integer.valueOf(0) : existing.trust(),
                    d.description() != null ? d.description() : existing == null ? null : existing.description());
            if (existing == null) {
                store.add(row);
            } else {
                store.set(store.indexOf(existing), row);
            }
            return id;
        });
    }

    /** 内存关系表按「角色对」查一行（与服务端口的定位键一致：有向、不看类型）。 */
    private CharacterRelationView findByPair(long fromId, long toId) {
        for (CharacterRelationView r : store) {
            if (r.fromCharacterId() != null && r.toCharacterId() != null
                    && r.fromCharacterId() == fromId && r.toCharacterId() == toId) {
                return r;
            }
        }
        return null;
    }

    /** 首次互动：自动创建关系行（formal ref 落库）+ 好感增量 + 状态机 + 发布 relation 事件 */
    @Test
    void updateRelationCreatesRowAndAppliesDelta() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");

        assertEquals(1, store.size());
        CharacterRelationView saved = store.get(0);
        assertEquals(PROJECT, writes.get(0).projectId());
        assertEquals("npc:3", saved.fromRef());
        assertEquals(Long.valueOf(3L), saved.fromCharacterId());
        assertEquals("npc:4", saved.toRef());
        assertEquals(Integer.valueOf(20), saved.affinity());
        assertEquals(Integer.valueOf(10), saved.trust(), "信任随好感半幅变化");
        assertEquals("acquaintance", saved.relationState(), "好感 20 → 相识");
        assertNotNull(writes.get(0).lastInteractionAt());

        // 发布 kind=relation 事件（拓扑实时反映）
        ArgumentCaptor<EventSpec> eventCaptor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus).publish(anyLong(), anyLong(), eventCaptor.capture());
        EventSpec spec = eventCaptor.getValue();
        assertEquals("relation", spec.getKind());
        assertEquals("learning", spec.getSource());
        assertEquals(List.of("npc:3", "npc:4"), spec.getCharacterRefs());
        assertNotNull(spec.getSourceKey());
        assertEquals("global", spec.getVisibility());
    }

    /** 好感/信任越界钳制（同一行连续互动）：不超 ±100 / 0~100；状态机联动 */
    @Test
    void updateRelationClampsAffinityAndTrust() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 100, "极限互动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 100, "再互动");
        assertEquals(Integer.valueOf(100), store.get(0).affinity(), "好感钳制上限 100");
        assertEquals(Integer.valueOf(100), store.get(0).trust(), "信任钳制上限 100");
        assertEquals("intimate", store.get(0).relationState(), "好感 100+信任 100 → 亲密");

        service.updateRelation(PROJECT, "npc:3", "npc:4", -200, "翻脸");
        assertEquals(Integer.valueOf(-100), store.get(0).affinity(), "好感钳制下限 -100");
        assertEquals(Integer.valueOf(0), store.get(0).trust(), "信任钳制下限 0");
        assertEquals("hostile", store.get(0).relationState(), "好感 -100 → 敌对");
    }

    /**
     * D11：数值贴顶（好感/信任已满、状态未变）时，即使调用方给了正 delta，也不得发布关系事件。
     *
     * <p><b>复验缺陷</b>：动态流里刷满「好感 100→100（Δ0）」——用户读到的是一次没有任何变化的
     * 变化。判据只看「最终结果是否与原来完全一致」，不看入参 delta：钳制、整形、双向基线都可能
     * 把 delta 吃掉，只看入参就会漏判。</p>
     */
    @Test
    void saturatedRelationDoesNotPublishRelationEvent() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 100, "极限互动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 100, "再互动");
        assertEquals(Integer.valueOf(100), store.get(0).affinity());
        assertEquals(Integer.valueOf(100), store.get(0).trust());
        Mockito.clearInvocations(worldEventBus);
        int writesBefore = writes.size();

        service.updateRelation(PROJECT, "npc:3", "npc:4", 5, "再帮一次");

        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());
        assertEquals(writesBefore + 1, writes.size(), "值没变也要落一次互动时间（关系仍算刚接触过）");
        assertEquals(Integer.valueOf(100), store.get(0).affinity());
        assertEquals("intimate", store.get(0).relationState());
    }

    /**
     * D11 反向守卫：真的变了就必须发事件（防止把「无变化」判定写成「永远不发」）。
     */
    @Test
    void realChangeStillPublishesRelationEvent() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "又一次共同行动");

        assertEquals(Integer.valueOf(40), store.get(0).affinity());
        verify(worldEventBus).publish(anyLong(), anyLong(), any());
    }

    /** 中性互动（delta=0）：不新建行不发布事件；已有行仅刷新互动时间 */
    @Test
    void zeroDeltaOnlyTouchesExistingRelation() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 0, "中性行动");
        // 不新建（无落库）
        assertEquals(0, store.size());
        assertEquals(0, writes.size(), "中性互动且无既有行时不写表");
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        // 已有行：中性互动刷新 lastInteractionAt（无好感变化、无事件）
        service.updateRelation(PROJECT, "npc:3", "npc:4", 5, "先互动");
        assertEquals(1, store.size());
        int writesBefore = writes.size();
        service.updateRelation(PROJECT, "npc:3", "npc:4", 0, "中性行动");
        assertEquals(writesBefore + 1, writes.size(), "中性互动要写一次「只刷新时间」");
        assertNotNull(writes.get(writes.size() - 1).lastInteractionAt());
        assertEquals(null, writes.get(writes.size() - 1).affinity(), "中性互动不得改好感");
        assertEquals(Integer.valueOf(5), store.get(0).affinity(), "中性互动不改好感");
        // 建行那一次是「结识」，之后的中性互动不再上报（一笔小幅往来并入合并窗口）
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());
    }

    /** 对话双向：applyDialogPairDelta 对 A→B 与 B→A 各应用一次（各自落一行）。
     * <p>镜像基线 + 本次修复：先按基线把两方向行都建好，再统一叠加 delta，
     *  同一次互动不会被反向行重复计入（两边都是 1，而不是 1/2）。</p> */
    @Test
    void dialogPairAppliesBothDirections() {
        service.applyDialogPairDelta(PROJECT, "npc:3", "npc:4", 1, "群聊互动");
        assertEquals(2, store.size());
        assertEquals("npc:3", store.get(0).fromRef());
        assertEquals("npc:4", store.get(0).toRef());
        assertEquals("npc:4", store.get(1).fromRef());
        assertEquals("npc:3", store.get(1).toRef());
        assertEquals(Integer.valueOf(1), store.get(0).affinity());
        assertEquals(Integer.valueOf(1), store.get(1).affinity(), "双向各应用一次，不得重复计数");
        assertEquals("相识", store.get(0).relationType(),
                "新行起点类型必须可读（不得回退为「未知关系」）");
        assertEquals("相识", store.get(1).relationType(), "反向行继承同一类型");
    }

    /** 行动挂钩：target 命中项目内角色（名称解析）→ 单向好感（行动方→目标方） */
    @Test
    void actionDeltaResolvesTargetByName() {
        service.applyActionDelta(PROJECT, "npc:3", "沈夜", 3, "行动：帮助沈夜");
        assertEquals(1, store.size());
        assertEquals("npc:3", store.get(0).fromRef());
        assertEquals("npc:4", store.get(0).toRef(), "名称「沈夜」解析为 npc:4（正式引用）");
        assertEquals(Integer.valueOf(3), store.get(0).affinity());
    }

    /** 行动挂钩：target 为地点/未知名称 → 不建模（不新建行） */
    @Test
    void actionDeltaSkipsUnknownTarget() {
        service.applyActionDelta(PROJECT, "npc:3", "城东市场", 3, "行动：前往市场");
        assertEquals(0, store.size());
    }

    /** 自环/同端点 → 跳过 */
    @Test
    void updateRelationSkipsSelfLoop() {
        service.updateRelation(PROJECT, "npc:3", "npc:3", 10, "自环");
        service.applyDialogPairDelta(PROJECT, "npc:3", "npc:3", 1, "同人");
        assertEquals(0, store.size());
    }

    /** 开关关闭：互动不增减好感（不创建行不发布事件） */
    @Test
    void disabledSwitchIsNoOp() {
        ReflectionTestUtils.setField(service, "relationsEnabled", false);
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "互动");
        assertEquals(0, store.size());
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());
    }

    /** 状态机：affinity+trust 双维度阈值映射（纯逻辑） */
    @Test
    void stateMachineThresholds() {
        assertEquals("hostile", RelationDynamicsService.stateOf(-80, 0));
        assertEquals("rival", RelationDynamicsService.stateOf(-40, 10));
        assertEquals("stranger", RelationDynamicsService.stateOf(0, 0));
        assertEquals("stranger", RelationDynamicsService.stateOf(10, 30));
        assertEquals("acquaintance", RelationDynamicsService.stateOf(30, 20));
        assertEquals("acquaintance", RelationDynamicsService.stateOf(50, 10), "高好感低信任 → 相识");
        assertEquals("friend", RelationDynamicsService.stateOf(60, 40));
        assertEquals("intimate", RelationDynamicsService.stateOf(80, 60));
        // 中文标签
        assertEquals("敌对", RelationDynamicsService.stateLabel("hostile"));
        assertEquals("亲密", RelationDynamicsService.stateLabel("intimate"));
    }

    /** 普通型（common）端点互动：普通 NPC 参与（Q6 完全覆盖） */
    @Test
    void updateRelationSupportsCrowdRef() {
        service.updateRelation(PROJECT, "npc:3", "npc:7", 5, "与居民互动");
        assertEquals(1, store.size());
        CharacterRelationView saved = store.get(0);
        assertEquals("npc:7", saved.toRef());
        // G1a：单表后端点 id 恒为 actor_profile.id（原「crowd 端点不占角色表 id」的特例已消失）
        assertEquals(Long.valueOf(7L), saved.toCharacterId(), "单表后端点 id 恒为 actor_profile.id");
        assertEquals("小二", saved.toName());
        assertEquals("npc:3", saved.fromRef());
    }

    /** 幽灵端点（名称不命中）互动：不建模（无法关联真实角色） */
    @Test
    void updateRelationSkipsGhostEndpoint() {
        service.updateRelation(PROJECT, "npc:3", "阿明", 5, "与幽灵互动");
        assertEquals(0, store.size(), "幽灵端点无正式角色，不建立关系行");
    }

    // ==================== P0-2 关系显著性整形（shapeShift） ====================

    /** 负向通道：冲突/失信类触发源 → +1 小增量强制取负，且重要度随之上调。 */
    @Test
    void shapeShift_conflictFlipsSmallPositiveToNegative() {
        var s = RelationDynamicsService.shapeShift(40, 1, 0, "共同经历事件：两人为水渠吵了一架，翻脸");
        assertTrue(s.affinity() < 0, "冲突应走负向通道: " + s);
        assertTrue(s.affinity() <= -5, "冲突至少 -5（重要度 4 档）: " + s);
        assertEquals(4, s.importance(), "冲突事件重要度应高于日常: " + s);
    }

    /** 重大冲击：一次性 -8（高于阈值允许的负向幅度）。 */
    @Test
    void shapeShift_majorConflictReachesMinusEight() {
        var s = RelationDynamicsService.shapeShift(60, 1, 0, "共同经历事件：老吴与阿福当场绝交");
        assertEquals(-8, s.affinity(), "重大冲突应一次到位 -8: " + s);
        assertEquals(5, s.importance(), "重大冲突重要度 5: " + s);
    }

    /** 显著加权：互助/照拂的 +1 → +2（日常寒暄仍 +1，不被放大）。 */
    @Test
    void shapeShift_careUpgradesUnitDeltaOnly() {
        assertEquals(2, RelationDynamicsService.shapeShift(40, 1, 0, "行动：帮助沈夜").affinity());
        assertEquals(1, RelationDynamicsService.shapeShift(40, 1, 0, "群聊互动").affinity(), "普通互动保持 +1");
        assertEquals(3, RelationDynamicsService.shapeShift(40, 3, 1, "行动：帮助沈夜").affinity(),
                "±3 已有明确动作量级，不再放大");
    }

    /** 饱和转维：好感 100 之后不再空转 +1，增量转成信任。 */
    @Test
    void shapeShift_saturationRoutesToTrust() {
        var s = RelationDynamicsService.shapeShift(100, 1, 0, "群聊互动");
        assertEquals(0, s.affinity(), "好感打满后不再加好感: " + s);
        assertEquals(1, s.trust(), "增量转成信任: " + s);
        assertEquals(2, s.importance(), "空转的小变化重要度下调: " + s);
    }

    /** 显式量级放行：效果层/显式惩罚给的 |Δ|>3 原样透传（口径不被整形改写）。 */
    @Test
    void shapeShift_keepsExplicitMagnitude() {
        assertEquals(20, RelationDynamicsService.shapeShift(0, 20, 10, "共同行动").affinity());
        assertEquals(-200, RelationDynamicsService.shapeShift(100, -200, -100, "翻脸").affinity());
    }

    /** 端到端：+1 冲突互动落库后好感真的下降，事件带非 3 的重要度。 */
    @Test
    void updateRelationConflictLowersAffinityAndTagsImportance() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        service.applyDialogPairDelta(PROJECT, "npc:3", "npc:4", 1, "共同经历事件：为水渠的事争执不下");

        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.atLeastOnce()).publish(anyLong(), anyLong(), captor.capture());
        EventSpec last = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertTrue(last.getImportance() != null && last.getImportance() >= 4,
                "冲突型关系事件重要度应 ≥4: " + last.getImportance());
    }

    // ==================== 关系事件合并（时间线不再被逐笔 Δ1 淹没） ====================

    /**
     * 小幅往来先累计、攒够阈值才落一条：同一对 4 次互助（每次 +2）只产生 1 条事件，
     * 且叙述是「从哪儿到哪儿 + 累计幅度 + 往来次数」，不是最后一次的 +2。
     */
    @Test
    void smallShiftsCoalesceIntoOneNarrativeEvent() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "初次照面");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        EventSpec spec = captor.getValue();
        assertTrue(spec.getTitle().contains("往来渐密"),
                "4 次互助攒够 8 点才上报，标题是交情变化而非计数: " + spec.getTitle());
        assertTrue(spec.getContent().contains("好感 1→9"), "叙述起点是合并窗口开始前: " + spec.getContent());
        assertTrue(spec.getContent().contains("累计 Δ8"), "叙述给的是累计幅度: " + spec.getContent());
        assertTrue(spec.getContent().contains("4 次往来"), "叙述带往来次数: " + spec.getContent());
    }

    /** 跨档立即上报，且把窗口里挂着的零碎变化一并冲掉（不丢事件，也不碎成多条）。 */
    @Test
    void stateTransitionPublishesImmediatelyAndFlushesPending() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);
        // 挂一笔小往来（不足以单独上报）
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "闲聊");
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        // 好感 61→81、信任 31→41 → 跨入「朋友」
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");

        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        EventSpec spec = captor.getValue();
        assertTrue(spec.getTitle().contains("由相识转为朋友"), "跨档标题写清从什么变成什么: " + spec.getTitle());
        assertTrue(spec.getContent().contains("累计 Δ21"), "挂起的小往来要并进这一条: " + spec.getContent());
    }

    /** 冲突/失信（重要度 4）绕开合并窗口立即上报——翻脸不能被几条寒暄淹没。 */
    @Test
    void conflictBypassesCoalescing() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "为水渠的事争执不下");

        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus).publish(anyLong(), anyLong(), captor.capture());
        assertEquals(Integer.valueOf(15), store.get(0).affinity(), "冲突把好感拉下来");
        assertTrue(captor.getValue().getTitle().contains("龃龉"), "冲突标题带负面语气: "
                + captor.getValue().getTitle());
    }

    /** 合并按「关系对」分账：两对各自累计，一对攒够只冲它自己那条，不串账也不互相触发。 */
    @Test
    void coalescingKeysArePerPair() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "初次照面");
        service.updateRelation(PROJECT, "npc:3", "npc:7", 1, "初次照面");
        Mockito.clearInvocations(worldEventBus);

        for (int i = 0; i < 3; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
            service.updateRelation(PROJECT, "npc:3", "npc:7", 1, "行动：帮助沈夜");
        }
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        // 只让 (林晚→沈夜) 再攒两点：只有这一对跨过阈值
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        assertTrue(captor.getValue().getTitle().contains("沈夜"),
                "上报的应是攒够的那一对: " + captor.getValue().getTitle());
    }

    /** 好感软顶随信任抬升：信任 0 → 60，信任 50 → 80，信任 100 → 100；越界按边界算。 */
    @Test
    void affinityCeilingGrowsWithTrust() {
        assertEquals(60, RelationDynamicsService.affinityCeiling(0));
        assertEquals(80, RelationDynamicsService.affinityCeiling(50));
        assertEquals(100, RelationDynamicsService.affinityCeiling(100));
        assertEquals(60, RelationDynamicsService.affinityCeiling(-20), "信任下限钳制");
        assertEquals(100, RelationDynamicsService.affinityCeiling(180), "信任上限钳制");
    }

    /** 好感到了「信任撑得起的高度」：小增量不再堆好感，转成信任。 */
    @Test
    void smallDeltaAtCeilingSpillsIntoTrust() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 74, 35, "多年的往来");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");

        assertEquals(Integer.valueOf(74), store.get(0).affinity(), "好感停在软顶（信任 35 → 74）");
        assertEquals(Integer.valueOf(36), store.get(0).trust(), "多出来的喜欢转成信任");
    }

    /** 软顶之下不受影响：好感照常上涨。 */
    @Test
    void smallDeltaBelowCeilingStillRaisesAffinity() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 70, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");

        assertEquals(Integer.valueOf(71), store.get(0).affinity());
        assertEquals(Integer.valueOf(35), store.get(0).trust());
    }

    /** 增量不越过软顶：只补到上限为止，不多涨。 */
    @Test
    void deltaIsTrimmedToRemainingHeadroom() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 73, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 3, "并肩干活");

        assertEquals(Integer.valueOf(74), store.get(0).affinity(), "只剩 1 点空间就只涨 1 点");
    }

    /** 显式大增量是真事件（救人/翻脸/效果层），不被软顶吸收。 */
    @Test
    void explicitLargeDeltaIgnoresCeiling() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 74, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 8, "洪水中救起沈夜");

        assertEquals(Integer.valueOf(82), store.get(0).affinity(), "救命之恩不受日常天花板约束");
    }

    /** 到顶之后的往来仍算数，但慢得多：10 次往来只让好感涨 2（此前会涨 10），其余转成信任。 */
    @Test
    void trustSpillSlowsAffinityGrowth() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 60, 0, "初次照面");
        Mockito.clearInvocations(worldEventBus);

        for (int i = 0; i < 10; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");
        }

        assertEquals(Integer.valueOf(62), store.get(0).affinity(),
                "好感被信任卡住：信任每涨 2~3 点才放行 1 点好感");
        assertEquals(Integer.valueOf(8), store.get(0).trust(), "其余几次攒的都是信任");
        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        assertTrue(captor.getValue().getContent().contains("累计 Δ2"),
                "叙述给的是真实累计，不是 8 次往来: " + captor.getValue().getContent());
    }

    /** 好感打满之后只剩信任可涨：这时候不能读成「什么都没变」。 */
    @Test
    void saturatedAffinityOnlyGrowsTrust() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 100, 0, "多年相伴");
        Mockito.clearInvocations(worldEventBus);

        for (int i = 0; i < 8; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");
        }

        assertEquals(Integer.valueOf(100), store.get(0).affinity());
        assertEquals(Integer.valueOf(8), store.get(0).trust());
        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        assertTrue(captor.getValue().getTitle().contains("越发信得过彼此"),
                "好感不动、信任在涨时不能读成「没变化」: " + captor.getValue().getTitle());
    }
}
