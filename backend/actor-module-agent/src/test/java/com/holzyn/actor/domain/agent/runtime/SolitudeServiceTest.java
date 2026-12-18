package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 独处判定服务单元测试（实时行为决策系统，domain/agent/runtime，同包）。
 * <p>职责：验证独处判定（Q10 用户决策：同地点无其他特殊 NPC 且无人群 NPC 才算独处）——
 * 无人在场 / 有其他特殊 NPC / 有人群 NPC / 开关关闭 / 自身位置未知 等分支；独处段文本。</p>
 *
 * <p><b> agent 入边</b>：角色表读面改走 {@link CharacterQueryPort}（21 列档案摘要），
 * 夹具因此从实体改为投影；「是否特殊型」也由 P01 的 {@code isSpecialNpc} 回答，
 * 不再注入 npc 的 {@code NpcTypeResolver}。</p>
 */
class SolitudeServiceTest {

    private RealtimeDecisionProperties props;
    private CharacterQueryPort characterQueryPort;
    private SolitudeService service;

    @BeforeEach
    void setUp() {
        props = new RealtimeDecisionProperties();
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        service = new SolitudeService(characterQueryPort, props);
        lenient().when(characterQueryPort.isSpecialNpc(anyLong(), anyString())).thenReturn(true);
        lenient().when(characterQueryPort.profilesOfProject(anyLong())).thenReturn(List.of());
        lenient().when(characterQueryPort.profilesOfProjectIncludingDeleted(anyLong())).thenReturn(List.of());
    }

    /** 档案投影（21 列；只填 id / 地点 / 在世）。 */
    private static CharacterProfileView profileOf(Long id, String location) {
        return new CharacterProfileView(id, "角色" + id, null, null, null, null, null, null, null, false,
                null, null, "special", location, null, null, null, null, false, false, 1L);
    }

    /** 已故档案投影（decased=stage DECEASED，由 npc 侧结论给出）。 */
    private static CharacterProfileView deceasedOf(Long id, String location) {
        return new CharacterProfileView(id, "角色" + id, null, null, null, null, null, null, null, false,
                null, null, "special", location, null, null, "DECEASED", null, true, false, 1L);
    }

    @Test
    void isAlone_aloneWhenNoOneElse() {
        when(characterQueryPort.profilesOfProject(eq(1L))).thenReturn(List.of(profileOf(1L, "竹林茅舍")));
        assertTrue(service.isAlone(1L, "npc:1"), "同地点无其他特殊 NPC 且无人群 → 独处");
    }

    @Test
    void isAlone_notAloneWithOtherSpecial() {
        when(characterQueryPort.profilesOfProject(eq(1L)))
                .thenReturn(List.of(profileOf(1L, "茶馆"), profileOf(2L, "茶馆")));
        assertFalse(service.isAlone(1L, "npc:1"), "有其他特殊 NPC 同地点 → 非独处");
    }

    @Test
    void isAlone_notAloneWithCrowd() {
        when(characterQueryPort.profilesOfProject(eq(1L))).thenReturn(List.of(profileOf(1L, "茶馆")));
        when(characterQueryPort.profilesOfProjectIncludingDeleted(eq(1L)))
                .thenReturn(List.of(profileOf(12L, " 茶馆 ")));
        assertFalse(service.isAlone(1L, "npc:1"), "有人群 NPC 同地点（归一化）→ 非独处");
    }

    @Test
    void isAlone_differentLocationStillAlone() {
        when(characterQueryPort.profilesOfProject(eq(1L)))
                .thenReturn(List.of(profileOf(1L, "竹林茅舍"), profileOf(2L, "茶馆")));
        when(characterQueryPort.profilesOfProjectIncludingDeleted(eq(1L)))
                .thenReturn(List.of(profileOf(12L, "集市")));
        assertTrue(service.isAlone(1L, "npc:1"), "他人都在异地点 → 独处");
    }

    @Test
    void isAlone_deceasedNeighbourDoesNotCount() {
        when(characterQueryPort.profilesOfProject(eq(1L)))
                .thenReturn(List.of(profileOf(1L, "茶馆"), deceasedOf(2L, "茶馆")));
        assertTrue(service.isAlone(1L, "npc:1"), "已故角色不在场，不阻断独处");
    }

    @Test
    void isAlone_disabledReturnsFalse() {
        props.setSolitudeEnabled(false);
        when(characterQueryPort.profilesOfProject(eq(1L))).thenReturn(List.of(profileOf(1L, "竹林茅舍")));
        assertFalse(service.isAlone(1L, "npc:1"), "独处开关关 → 判定 false（不注入）");
    }

    @Test
    void isAlone_commonNpcNeverSolitary() {
        when(characterQueryPort.isSpecialNpc(anyLong(), anyString())).thenReturn(false);
        assertFalse(service.isAlone(1L, "npc:1"), "普通型 NPC 不做独处判定");
    }

    @Test
    void isAlone_unknownOwnLocationNotAlone() {
        when(characterQueryPort.profilesOfProject(eq(1L))).thenReturn(List.of(profileOf(1L, null)));
        assertFalse(service.isAlone(1L, "npc:1"), "自身位置未知 → 保守非独处");
    }

    @Test
    void solitudeSegment_returnsTextWhenAlone() {
        when(characterQueryPort.profilesOfProject(eq(1L))).thenReturn(List.of(profileOf(1L, "竹林茅舍")));
        assertEquals("【Alone】 No one else is around right now; you are on your own.",
                service.solitudeSegment(1L, "npc:1"));
    }

    @Test
    void solitudeSegment_emptyWhenNotAlone() {
        when(characterQueryPort.profilesOfProject(eq(1L)))
                .thenReturn(List.of(profileOf(1L, "茶馆"), profileOf(2L, "茶馆")));
        assertEquals("", service.solitudeSegment(1L, "npc:1"), "非独处 → 空串（不注入）");
    }
}
