package com.holzyn.actor.domain.agent.learning;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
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
 * Unit tests for the dynamic relationship and affinity service (D1 F6, domain/agent/learning).
 *
 * It verifies affinity changes from interactions (row creation, both directions, clamping at the boundaries, and a
 * neutral delta of 0 that only refreshes the timestamp), trust following along, the state machine over the affinity and
 * trust dimensions, relation event publication with kind=relation and source=learning, the resolution of action target
 * names, support for ordinary endpoints (full Q6 coverage), and skipping when the switch is off.
 *
 * changed the design: this service no longer holds relationship or character repositories and consumes
 * CharacterQueryPort to read characters and relationship rows and CharacterEdgePort to write relationship values. The
 * tests therefore replace the in-memory entity table and repository mock with an in-memory relationship table and two
 * port stubs. The same numbers are asserted, affinity, trust, state, both directions and clamping, but they now come
 * from view components instead of entity getters. The writes list keeps the draft of every write, which makes details
 * such as "only the interaction time was refreshed" visible.
 */
class RelationDynamicsServiceTest {

    private static final long PROJECT = 100L;

    private static final Map<Long, String> NAMES = Map.of(3L, "林晚", 4L, "沈夜", 7L, "小二");

    private CharacterQueryPort characterQueryPort;
    private CharacterEdgePort characterEdgePort;
    private WorldEventBus worldEventBus;
    private IdentityPort currentUserProvider;
    private com.holzyn.actor.shared.port.world.WorldSettingPort languagePort;
    private RelationDynamicsService service;

    /** In-memory storage for relationship rows, simulating find-or-create so that relationBetween hits again after a write. */
    private final List<CharacterRelationView> store = new ArrayList<>();
    /** The draft of every write; a neutral interaction only refreshes the timestamp, and that difference is visible only in the draft. */
    private final List<CharacterEdgeDraft> writes = new ArrayList<>();
    private final AtomicLong seq = new AtomicLong(1);

    @BeforeEach
    void setUp() {
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        characterEdgePort = Mockito.mock(CharacterEdgePort.class);
        worldEventBus = Mockito.mock(WorldEventBus.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);
        // Language stub: a null language renders the Chinese default, which is what these rows pin.
        languagePort = Mockito.mock(com.holzyn.actor.shared.port.world.WorldSettingPort.class);
        service = new RelationDynamicsService(characterQueryPort, characterEdgePort,
                worldEventBus, currentUserProvider, languagePort);
        ReflectionTestUtils.setField(service, "relationsEnabled", true);
        // The merge tests below describe the mechanics of the window at a fixed width, so the width stays pinned here
        // instead of following the production default; defaultCoalescingThresholdIsTen guards that default.
        ReflectionTestUtils.setField(service, "eventMinDelta", 8);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        // Character profiles: special characters 3 and 4 plus ordinary NPC 7; after the single-table change the endpoint
        // id is always actor_profile.id.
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

    /** Looks up one row of the in-memory relationship table by character pair, using the same key as the service port: directed, and independent of the type. */
    private CharacterRelationView findByPair(long fromId, long toId) {
        for (CharacterRelationView r : store) {
            if (r.fromCharacterId() != null && r.toCharacterId() != null
                    && r.fromCharacterId() == fromId && r.toCharacterId() == toId) {
                return r;
            }
        }
        return null;
    }

    /** A first interaction creates the relationship row automatically, storing the formal ref, applies the affinity delta, advances the state machine and publishes the relation event. */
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

        // A kind=relation event is published, so the topology reflects the change immediately.
        ArgumentCaptor<EventSpec> eventCaptor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus).publish(anyLong(), anyLong(), eventCaptor.capture());
        EventSpec spec = eventCaptor.getValue();
        assertEquals("relation", spec.getKind());
        assertEquals("learning", spec.getSource());
        assertEquals(List.of("npc:3", "npc:4"), spec.getCharacterRefs());
        assertNotNull(spec.getSourceKey());
        assertEquals("global", spec.getVisibility());
    }

    /** Affinity and trust are clamped for repeated interactions on one row: affinity stays within plus or minus 100 and trust within 0 to 100, with the state machine following. */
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
     * D11: when the values are already at the ceiling, with affinity and trust full and the state unchanged, no
     * relationship event may be published even if the caller passed a positive delta.
     *
     * The defect found on re-verification was a dynamic feed full of "affinity 100 to 100, delta 0", which reads to the
     * user as a change that changes nothing. The criterion therefore only looks at whether the final result is exactly
     * what it was before, never at the incoming delta: clamping, shaping and the two-way baseline can all swallow the
     * delta, so looking only at the argument would let such cases slip through.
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
     * The D11 counterpart guard: a real change must publish an event, which prevents the no-change check from turning
     * into never publishing at all.
     */
    @Test
    void realChangeStillPublishesRelationEvent() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "又一次共同行动");

        assertEquals(Integer.valueOf(40), store.get(0).affinity());
        verify(worldEventBus).publish(anyLong(), anyLong(), any());
    }

    /** A neutral interaction with delta=0 creates no row and publishes no event, and an existing row only has its interaction time refreshed. */
    @Test
    void zeroDeltaOnlyTouchesExistingRelation() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 0, "中性行动");
        // Nothing is created, so nothing is persisted.
        assertEquals(0, store.size());
        assertEquals(0, writes.size(), "中性互动且无既有行时不写表");
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        // An existing row has lastInteractionAt refreshed by the neutral interaction, with no affinity change and no
        // event.
        service.updateRelation(PROJECT, "npc:3", "npc:4", 5, "先互动");
        assertEquals(1, store.size());
        int writesBefore = writes.size();
        service.updateRelation(PROJECT, "npc:3", "npc:4", 0, "中性行动");
        assertEquals(writesBefore + 1, writes.size(), "中性互动要写一次「只刷新时间」");
        assertNotNull(writes.get(writes.size() - 1).lastInteractionAt());
        assertEquals(null, writes.get(writes.size() - 1).affinity(), "中性互动不得改好感");
        assertEquals(Integer.valueOf(5), store.get(0).affinity(), "中性互动不改好感");
        // The row creation counts as befriending, and later neutral interactions are not reported again, since the
        // small exchange joins the merge window.
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());
    }

    /** Dialogue both ways: applyDialogPairDelta applies once from A to B and once from B to A, each on its own row.
     *  The mirrored baseline plus this fix create both directional rows from the baseline first and then add the delta
     *  on top, so a single interaction is not counted twice through the reverse row; both sides read 1 instead of 1 and
     *  2. */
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

    /** An English world stores the English starting type: the column is display text, so the Chinese
     *  default would surface in the relation panel and in every prompt quoting the tie. */
    @Test
    void defaultTypeFollowsTheWorldLanguage() {
        when(languagePort.contentLanguage(PROJECT))
                .thenReturn(com.holzyn.actor.shared.view.ContentLanguage.EN_US);

        service.applyDialogPairDelta(PROJECT, "npc:3", "npc:4", 1, "群聊互动");

        assertEquals("acquaintance", store.get(0).relationType());
        assertEquals("acquaintance", store.get(1).relationType(), "反向行继承同一类型");
    }

    /** Action hook: when the target resolves to a character inside the project by name, a one-way affinity applies from the actor to the target. */
    @Test
    void actionDeltaResolvesTargetByName() {
        service.applyActionDelta(PROJECT, "npc:3", "沈夜", 3, "行动：帮助沈夜");
        assertEquals(1, store.size());
        assertEquals("npc:3", store.get(0).fromRef());
        assertEquals("npc:4", store.get(0).toRef(), "名称「沈夜」解析为 npc:4（正式引用）");
        assertEquals(Integer.valueOf(3), store.get(0).affinity());
    }

    /** Action hook: a target that is a location or an unknown name is not modelled, so no row is created. */
    @Test
    void actionDeltaSkipsUnknownTarget() {
        service.applyActionDelta(PROJECT, "npc:3", "城东市场", 3, "行动：前往市场");
        assertEquals(0, store.size());
    }

    /** A self-loop or identical endpoints is skipped. */
    @Test
    void updateRelationSkipsSelfLoop() {
        service.updateRelation(PROJECT, "npc:3", "npc:3", 10, "自环");
        service.applyDialogPairDelta(PROJECT, "npc:3", "npc:3", 1, "同人");
        assertEquals(0, store.size());
    }

    /** With the switch off an interaction changes no affinity, creates no row and publishes no event. */
    @Test
    void disabledSwitchIsNoOp() {
        ReflectionTestUtils.setField(service, "relationsEnabled", false);
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "互动");
        assertEquals(0, store.size());
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());
    }

    /** State machine: the threshold mapping over the affinity and trust dimensions as pure logic. */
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
        // Chinese labels.
        assertEquals("敌对", RelationDynamicsService.stateLabel("hostile"));
        assertEquals("亲密", RelationDynamicsService.stateLabel("intimate"));
    }

    /** An ordinary endpoint interaction: an ordinary NPC takes part, which is the full Q6 coverage. */
    @Test
    void updateRelationSupportsCrowdRef() {
        service.updateRelation(PROJECT, "npc:3", "npc:7", 5, "与居民互动");
        assertEquals(1, store.size());
        CharacterRelationView saved = store.get(0);
        assertEquals("npc:7", saved.toRef());
        // G1a: after the single-table change the endpoint id is always actor_profile.id, so the old special case where a
        // crowd endpoint did not occupy a character table id is gone.
        assertEquals(Long.valueOf(7L), saved.toCharacterId(), "单表后端点 id 恒为 actor_profile.id");
        assertEquals("小二", saved.toName());
        assertEquals("npc:3", saved.fromRef());
    }

    /** A ghost endpoint interaction, where the name does not match, is not modelled because no real character can be associated. */
    @Test
    void updateRelationSkipsGhostEndpoint() {
        service.updateRelation(PROJECT, "npc:3", "阿明", 5, "与幽灵互动");
        assertEquals(0, store.size(), "幽灵端点无正式角色，不建立关系行");
    }

    // ==================== P0-2 relationship salience shaping through shapeShift ====================

    /** Negative channel: a small delta of +1 from a conflict or broken-trust trigger is forced negative, and the importance is raised accordingly. */
    @Test
    void shapeShift_conflictFlipsSmallPositiveToNegative() {
        var s = RelationDynamicsService.shapeShift(40, 1, 0, "共同经历事件：两人为水渠吵了一架，翻脸");
        assertTrue(s.affinity() < 0, "冲突应走负向通道: " + s);
        assertTrue(s.affinity() <= -5, "冲突至少 -5（重要度 4 档）: " + s);
        assertEquals(4, s.importance(), "冲突事件重要度应高于日常: " + s);
    }

    /** A major shock: a one-off -8, which exceeds the negative magnitude allowed by the threshold. */
    @Test
    void shapeShift_majorConflictReachesMinusEight() {
        var s = RelationDynamicsService.shapeShift(60, 1, 0, "共同经历事件：老吴与阿福当场绝交");
        assertEquals(-8, s.affinity(), "重大冲突应一次到位 -8: " + s);
        assertEquals(5, s.importance(), "重大冲突重要度 5: " + s);
    }

    /** Salience weighting: +1 for mutual help or care becomes +2, while everyday small talk stays at +1 and is not amplified. */
    @Test
    void shapeShift_careUpgradesUnitDeltaOnly() {
        assertEquals(2, RelationDynamicsService.shapeShift(40, 1, 0, "行动：帮助沈夜").affinity());
        assertEquals(1, RelationDynamicsService.shapeShift(40, 1, 0, "群聊互动").affinity(), "普通互动保持 +1");
        assertEquals(3, RelationDynamicsService.shapeShift(40, 3, 1, "行动：帮助沈夜").affinity(),
                "±3 已有明确动作量级，不再放大");
    }

    /** Saturation transfer: after affinity reaches 100 the +1 no longer spins idle and the delta becomes trust. */
    @Test
    void shapeShift_saturationRoutesToTrust() {
        var s = RelationDynamicsService.shapeShift(100, 1, 0, "群聊互动");
        assertEquals(0, s.affinity(), "好感打满后不再加好感: " + s);
        assertEquals(1, s.trust(), "增量转成信任: " + s);
        assertEquals(2, s.importance(), "空转的小变化重要度下调: " + s);
    }

    /** Explicit magnitudes pass through: an absolute delta above 3 from the effect layer or an explicit penalty is passed on unchanged, so shaping does not rewrite it. */
    @Test
    void shapeShift_keepsExplicitMagnitude() {
        assertEquals(20, RelationDynamicsService.shapeShift(0, 20, 10, "共同行动").affinity());
        assertEquals(-200, RelationDynamicsService.shapeShift(100, -200, -100, "翻脸").affinity());
    }

    /** End to end: after a conflict interaction with +1 is persisted, affinity really drops and the event carries an importance other than 3. */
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

    // ==================== Relationship event merging, so the timeline is no longer flooded by single deltas ====================

    /**
     * Small exchanges accumulate and produce a single row only once the threshold is reached: four mutual helps of +2
     * each between the same pair yield one event, whose narrative gives the starting and ending values, the accumulated
     * magnitude and the number of exchanges rather than the +2 of the last one.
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

    /** Crossing a tier is reported immediately and flushes the pending fragments in the window, so no change is lost and the result does not fragment into several rows. */
    @Test
    void stateTransitionPublishesImmediatelyAndFlushesPending() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);
        // Pending one small exchange, which is not enough to be reported on its own.
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "闲聊");
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());

        // Affinity goes from 61 to 81 and trust from 31 to 41, which crosses into friend.
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, "共同行动");

        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        EventSpec spec = captor.getValue();
        assertTrue(spec.getTitle().contains("由相识转为朋友"), "跨档标题写清从什么变成什么: " + spec.getTitle());
        assertTrue(spec.getContent().contains("累计 Δ21"), "挂起的小往来要并进这一条: " + spec.getContent());
    }

    /** A conflict or broken trust carries importance 4 and bypasses the merge window to report immediately, because a falling-out must not be drowned by a few pleasantries. */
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

    /** Merging is accounted per relationship pair: the two pairs accumulate separately, and one pair reaching the threshold flushes only its own row, with no cross-accounting and no mutual triggering. */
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

        // Only the pair from Lin Wan to Shen Ye accumulates two more points, so only that pair crosses the threshold.
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        ArgumentCaptor<EventSpec> captor = ArgumentCaptor.forClass(EventSpec.class);
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), captor.capture());
        assertTrue(captor.getValue().getTitle().contains("沈夜"),
                "上报的应是攒够的那一对: " + captor.getValue().getTitle());
    }

    /**
     * Ordinary creep is narrated once per pair per game day: the second window inside the same day is dropped, and the
     * next day tells its own span. The cap is what keeps the timeline from turning back into a ledger.
     */
    @Test
    void narrationIsCappedToOneLinePerPairPerGameDay() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);
        com.holzyn.actor.shared.kernel.SimClock clock = Mockito.mock(com.holzyn.actor.shared.kernel.SimClock.class);
        long dayOne = 100L * 86400L;
        when(clock.gameSecond(PROJECT)).thenReturn(dayOne);
        service.setSimClock(clock);

        for (int i = 0; i < 8; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        }
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());

        for (int i = 0; i < 8; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        }
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());

        when(clock.gameSecond(PROJECT)).thenReturn(dayOne + 86400L);
        for (int i = 0; i < 8; i++) {
            service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "行动：帮助沈夜");
        }
        verify(worldEventBus, Mockito.times(2)).publish(anyLong(), anyLong(), any());
    }

    /**
     * Relations are stored per direction, so one dialog round moves two rows. The gate sits on the pair, otherwise every
     * line would be told twice on the same day with the names swapped.
     */
    @Test
    void bothDirectionsOfAPairShareOneLine() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);
        com.holzyn.actor.shared.kernel.SimClock clock = Mockito.mock(com.holzyn.actor.shared.kernel.SimClock.class);
        when(clock.gameSecond(PROJECT)).thenReturn(100L * 86400L);
        service.setSimClock(clock);

        for (int i = 0; i < 8; i++) {
            service.applyDialogPairDelta(PROJECT, "npc:3", "npc:4", 1, "闲聊");
        }

        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());
    }

    /** A turning point may speak outside the daily allowance, but two conflicts inside one game hour are one scene. */
    @Test
    void milestoneSpeakingIsCappedToOneLinePerPairPerGameHour() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 20, 20, "共同行动");
        Mockito.clearInvocations(worldEventBus);
        com.holzyn.actor.shared.kernel.SimClock clock = Mockito.mock(com.holzyn.actor.shared.kernel.SimClock.class);
        long hourTen = 100L * 86400L + 10L * 3600L;
        when(clock.gameSecond(PROJECT)).thenReturn(hourTen);
        service.setSimClock(clock);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "为水渠的事争执不下");
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又吵了一架");
        verify(worldEventBus, Mockito.times(1)).publish(anyLong(), anyLong(), any());

        when(clock.gameSecond(PROJECT)).thenReturn(hourTen + 3600L);
        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "再次争执");
        verify(worldEventBus, Mockito.times(2)).publish(anyLong(), anyLong(), any());
    }

    /** The production default is 10 points of accumulated change: an 8-point window still let a day of a small world emit about a hundred "往来渐密" rows. */
    @Test
    void defaultCoalescingThresholdIsTen() {
        RelationDynamicsService fresh = new RelationDynamicsService(characterQueryPort, characterEdgePort,
                worldEventBus, currentUserProvider, languagePort);
        assertEquals(10, ReflectionTestUtils.getField(fresh, "eventMinDelta"),
                "合并阈值默认值应保持 10（D3 实跑 8 点时占到当日事件 44%）");
    }

    /** The model-free ceiling of affinity rises with trust: trust 0 gives 60, trust 50 gives 80 and trust 100 gives 100, with out-of-range values clamped to the boundary. */
    @Test
    void affinityCeilingGrowsWithTrust() {
        assertEquals(60, RelationDynamicsService.affinityCeiling(0));
        assertEquals(80, RelationDynamicsService.affinityCeiling(50));
        assertEquals(100, RelationDynamicsService.affinityCeiling(100));
        assertEquals(60, RelationDynamicsService.affinityCeiling(-20), "信任下限钳制");
        assertEquals(100, RelationDynamicsService.affinityCeiling(180), "信任上限钳制");
    }

    /** Once affinity reaches the height that trust can support, a small delta no longer stacks affinity and becomes trust instead. */
    @Test
    void smallDeltaAtCeilingSpillsIntoTrust() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 74, 35, "多年的往来");
        Mockito.clearInvocations(worldEventBus);

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");

        assertEquals(Integer.valueOf(74), store.get(0).affinity(), "好感停在软顶（信任 35 → 74）");
        assertEquals(Integer.valueOf(36), store.get(0).trust(), "多出来的喜欢转成信任");
    }

    /** Below the soft ceiling nothing changes and affinity rises as usual. */
    @Test
    void smallDeltaBelowCeilingStillRaisesAffinity() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 70, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 1, "又见一面");

        assertEquals(Integer.valueOf(71), store.get(0).affinity());
        assertEquals(Integer.valueOf(35), store.get(0).trust());
    }

    /** A delta that does not cross the soft ceiling fills up to the cap and no further. */
    @Test
    void deltaIsTrimmedToRemainingHeadroom() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 73, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 3, "并肩干活");

        assertEquals(Integer.valueOf(74), store.get(0).affinity(), "只剩 1 点空间就只涨 1 点");
    }

    /** An explicit large delta is a real event, such as saving a life, a falling-out or the effect layer, so the soft ceiling does not absorb it. */
    @Test
    void explicitLargeDeltaIgnoresCeiling() {
        service.updateRelation(PROJECT, "npc:3", "npc:4", 74, 35, "多年的往来");

        service.updateRelation(PROJECT, "npc:3", "npc:4", 8, "洪水中救起沈夜");

        assertEquals(Integer.valueOf(82), store.get(0).affinity(), "救命之恩不受日常天花板约束");
    }

    /** Exchanges after reaching the top still count, but far slower: ten exchanges raise affinity by only 2, where they used to raise it by 10, and the rest becomes trust. */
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

    /** Once affinity is full only trust can still rise, and that must not be read as nothing having changed. */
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
