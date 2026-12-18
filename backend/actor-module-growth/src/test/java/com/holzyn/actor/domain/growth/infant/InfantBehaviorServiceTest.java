package com.holzyn.actor.domain.growth.infant;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 婴儿行为程序化状态机单元测试（O6 G4，Q7：零 AI 状态机 + 啼哭刺激父母 + 位置跟随母亲）。
 *
 * <p><b>（growth 段）改法</b>：实体夹具换成 {@code shared.dto} 投影；
 * 因为视图不可变，「需求被改成多少、活动文本是什么」只能从
 * {@link NpcStatePort#applyNeeds} / {@link CharacterCommandPort#applyWhereabouts} 的入参里读——
 * 这恰好把「本类到底写了哪几列」变成测试可以逐字断言的事实。</p>
 */
@ExtendWith(MockitoExtension.class)
class InfantBehaviorServiceTest {

    private static final long DAY = 86400L;

    @Mock private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock private NpcStatePort npcStatePort;
    @Mock private CharacterCommandPort characterCommandPort;
    @Mock private LineageService lineageService;
    @Mock private WorldEventPublishPort worldEventBus;
    @Mock private IdentityPort currentUserProvider;

    private InfantBehaviorService service;
    private NpcDiagnosticView infant;

    @BeforeEach
    void setUp() {
        GrowthProperties props = new GrowthProperties();
        service = new InfantBehaviorService(npcDiagnosticsPort, npcStatePort, characterCommandPort,
                lineageService, props, worldEventBus, currentUserProvider);
        infant = view(50L, "沈小苗", GrowthStage.INFANT.name(), "家中");
        lenient().when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(infant));
        lenient().when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(70, 70, 80));
        // 母亲 npc:2（默认无谱系母亲 → 位置不跟随）
        lenient().when(lineageService.motherOf(anyLong(), anyString())).thenReturn(Optional.empty());
        lenient().when(lineageService.parentEdgesOf(anyLong(), anyString())).thenReturn(List.of());
    }

    /** 角色投影（27 列；只填 id/姓名/阶段/地点/活动）。 */
    private NpcDiagnosticView view(Long id, String name, String stage, String location) {
        return new NpcDiagnosticView(id, 1L, name, "common", null, null, null, null,
                null, null, null, null, 1, null, stage, null, null, null, null, null,
                null, null, location, null, null, null, null);
    }

    /** 状态投影（39 列；只填引用 + 需求四列）。 */
    private NpcStateDiagnosticView state(int hunger, int bladder, int energy) {
        return new NpcStateDiagnosticView("npc:50", "common", "idle", null,
                hunger, null, energy, bladder, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    /** 本轮写入的需求列（从端口入参读回；视图不可变，所以断言只能看这里）。 */
    private NpcNeedDraft capturedNeeds() {
        ArgumentCaptor<NpcNeedDraft> captor = ArgumentCaptor.forClass(NpcNeedDraft.class);
        verify(npcStatePort).applyNeeds(eq(1L), eq("npc:50"), captor.capture());
        return captor.getValue();
    }

    /** 本轮写入的活动文本（同理，从行踪写入的入参读回）。 */
    private String capturedActivity() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(characterCommandPort).applyWhereabouts(eq(50L), any(), any(), captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Q7：需求衰减 + 饥饿跌破阈值 → 啼哭，活动文本与喂食恢复生效")
    void cryWhenHungry() {
        when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(30, 60, 80));
        service.advanceInfants(1L, 100 * DAY);
        // 啼哭 → 程序化喂食恢复（hunger 30 - 3 + 35 = 62）
        assertTrue(capturedNeeds().hunger() > 30, "啼哭后应恢复 hunger：" + capturedNeeds().hunger());
        assertTrue(capturedActivity().contains("啼哭"), "活动文本应反映啼哭：" + capturedActivity());
    }

    @Test
    @DisplayName("Q7：需求正常 → 安睡/醒来，不啼哭不喂食")
    void noCryWhenSatisfied() {
        when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(70, 70, 90));
        service.advanceInfants(1L, 100 * DAY);
        String activity = capturedActivity();
        assertTrue(activity.contains("咿呀") || activity.contains("安睡"), "需求正常 → 醒着玩/安睡：" + activity);
        // 衰减后仍高于阈值
        assertTrue(capturedNeeds().hunger() >= 67, "hunger 衰减 2.5/小时：" + capturedNeeds().hunger());
    }

    @Test
    @DisplayName("Q7：啼哭 → 向父母发布世界事件（infant_cry，小时级幂等键）")
    void cryStimulusToParents() {
        when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(20, 70, 80));
        when(lineageService.parentEdgesOf(1L, "npc:50")).thenReturn(List.of(
                parentEdge("npc:2")));
        service.advanceInfants(1L, 100 * DAY + 3600L);
        verify(worldEventBus).publish(anyLong(), anyLong(), any());
    }

    private com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage parentEdge(String ref) {
        com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage e =
                new com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage();
        e.setProjectId(1L);
        e.setEdgeType(com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage.EDGE_PARENT_CHILD);
        e.setFromRef(ref);
        e.setToRef("npc:50");
        return e;
    }

    @Test
    @DisplayName("Q7：位置跟随母亲——母亲换地方，婴儿同步")
    void followsMotherLocation() {
        NpcDiagnosticView mother = new NpcDiagnosticView(2L, 1L, "白小满", "special", null, null, null, null,
                null, null, null, null, 30, null, GrowthStage.PRIME.name(), null, null, null, null, null,
                null, null, "东渠", 7L, null, null, null);
        when(lineageService.motherOf(1L, "npc:50")).thenReturn(Optional.of("npc:2"));
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(mother);
        when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(70, 70, 80));
        service.advanceInfants(1L, 100 * DAY + 7200L);
        ArgumentCaptor<String> location = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Long> locationId = ArgumentCaptor.forClass(Long.class);
        verify(characterCommandPort).applyWhereabouts(eq(50L), location.capture(), locationId.capture(), any());
        assertEquals("东渠", location.getValue(), "婴儿位置应跟随母亲");
        assertEquals(7L, locationId.getValue());
    }

    @Test
    @DisplayName("Q7：需求长期不满足 → 程序化喂食防止饿死（hunger 不触底）")
    void feedingPreventsStarvation() {
        when(npcDiagnosticsPort.stateOf(eq(1L), eq("npc:50"))).thenReturn(state(0, 80, 80));
        service.advanceInfants(1L, 100 * DAY);
        assertEquals(35, capturedNeeds().hunger(), "0 − 3（衰减取整）+ 35（喂食恢复）= 32~35");
        assertTrue(capturedNeeds().hunger() >= 30, "喂食后 hunger 恢复至阈值附近");
    }
}
