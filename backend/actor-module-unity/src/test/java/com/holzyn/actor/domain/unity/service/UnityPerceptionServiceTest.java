package com.holzyn.actor.domain.unity.service;

import com.holzyn.actor.domain.unity.config.UnityProperties;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.agent.StimulusPort;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unity 感知刺激服务单元测试（U 轨道 U1，domain/unity/service）——感知上报刺激源。
 * <p>职责：验证——目标导向触发（逐目标投递刺激）、非特殊 NPC 过滤（普通型 common 忽略）、
 * 禁用/参数无效拒绝、广播级项目冷却（独立档防刷屏）、广播目标数上限截断。</p>
 * <p>：刺激投递走 {@link StimulusPort}、类型判定走 {@link CharacterQueryPort}——
 * 用例逐条对应迁移前，只把「假对象」从 {@code RealTimeDecisionService}/{@code NpcTypeResolver}
 * 换成契约。刺激类型（{@code unity_perception}）现在钉在适配器里，所以这里不再断言类型参数。</p>
 */
class UnityPerceptionServiceTest {

    private UnityProperties props;
    private StimulusPort stimulusPort;
    private CharacterQueryPort characterQueryPort;
    private UnityPerceptionService service;

    @BeforeEach
    void setUp() {
        props = new UnityProperties();
        stimulusPort = Mockito.mock(StimulusPort.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        service = new UnityPerceptionService(props, stimulusPort, characterQueryPort);
        // G1a：npc:{id} 不再编码类型——非特殊型过滤改由 P01 端口查 actor_profile.type
        //（@Autowired(required=false) 字段注入，单测手动回填）
        // 默认判为特殊型：与迁移前 NpcTypeResolver「查不到行 → 回退 special」的口径一致；
        // 裸 mock 默认 false 会把所有目标都过滤掉，common 用例再单独打桩
        when(characterQueryPort.isSpecialNpc(anyLong(), anyString())).thenReturn(true);
    }

    @Test
    void disabled() {
        props.setEnabled(false);
        var r = service.onPerceptionReport(37L, List.of("npc:1"), "你好", 1000L, false);
        assertEquals("disabled", r.status());
        verify(stimulusPort, never()).onPerception(anyLong(), any(), any(), any());
    }

    @Test
    void invalidTargets() {
        var r = service.onPerceptionReport(37L, List.of(), "你好", 1000L, false);
        assertEquals("invalid", r.status());
        var r2 = service.onPerceptionReport(37L, null, "你好", 1000L, false);
        assertEquals("invalid", r2.status());
        verify(stimulusPort, never()).onPerception(anyLong(), any(), any(), any());
    }

    @Test
    void targetDrivenTriggersEachTarget() {
        // 5 号 NPC 显式 common（同项目）→ 被过滤；110/111 判为特殊型 → 放行
        when(characterQueryPort.isSpecialNpc(37L, "npc:5")).thenReturn(false);
        when(characterQueryPort.isSpecialNpc(37L, "npc:110")).thenReturn(true);
        when(characterQueryPort.isSpecialNpc(37L, "npc:111")).thenReturn(true);
        var r = service.onPerceptionReport(37L,
                List.of("npc:110", "npc:111", "npc:5"), "玩家朝你走来", 1000L, false);
        assertTrue(r.wasTriggered());
        assertEquals(2, r.triggered(), "普通型（common）被过滤，只触发 2 个特殊 NPC");
        verify(stimulusPort).onPerception(eq(37L), eq("npc:110"), eq("玩家朝你走来"), eq(1000L));
        verify(stimulusPort).onPerception(eq(37L), eq("npc:111"), eq("玩家朝你走来"), eq(1000L));
        verify(stimulusPort, never()).onPerception(eq(37L), eq("npc:5"), any(), any());
    }

    @Test
    void defaultStimulusTextWhenBlank() {
        service.onPerceptionReport(37L, List.of("npc:1"), "   ", 1000L, false);
        verify(stimulusPort).onPerception(eq(37L), eq("npc:1"), eq("你注意到有人朝你走来"), eq(1000L));
    }

    @Test
    void broadcastCooldownIndependent() {
        props.getPerception().setBroadcastCooldownGameMinutes(60); // 3600 游戏秒
        // 首次广播：触发
        var r1 = service.onPerceptionReport(37L, List.of("npc:1"), "有人大喊", 1000L, true);
        assertTrue(r1.wasTriggered());
        // 冷却期内（1000 → 2000 < 3600）：跳过
        var r2 = service.onPerceptionReport(37L, List.of("npc:1"), "又大喊", 2000L, true);
        assertEquals("skipped_broadcast", r2.status());
        verify(stimulusPort, times(1)).onPerception(anyLong(), any(), any(), any());
        // 冷却过后（5000 - 1000 > 3600）：再触发
        var r3 = service.onPerceptionReport(37L, List.of("npc:1"), "再喊", 5000L, true);
        assertTrue(r3.wasTriggered());
        verify(stimulusPort, times(2)).onPerception(anyLong(), any(), any(), any());
        // 目标导向不受广播冷却影响（不同档）
        var r4 = service.onPerceptionReport(37L, List.of("npc:1"), "单独找你", 2500L, false);
        assertTrue(r4.wasTriggered());
    }

    @Test
    void broadcastTargetCap() {
        props.getPerception().setBroadcastMaxTargets(2);
        var r = service.onPerceptionReport(37L,
                List.of("npc:1", "npc:2", "npc:3", "npc:4"), "全场注意", 1000L, true);
        assertTrue(r.wasTriggered());
        assertEquals(2, r.triggered(), "广播目标数截断到上限 2");
        verify(stimulusPort, times(2)).onPerception(anyLong(), any(), any(), any());
    }

    @Test
    void targetDrivenNoBroadcastCooldownEffect() {
        props.getPerception().setBroadcastCooldownGameMinutes(60);
        // 先触发一次广播（记录广播冷却）
        service.onPerceptionReport(37L, List.of("npc:1"), "广播", 1000L, true);
        // 目标导向立即再触发（不受广播档约束）
        var r = service.onPerceptionReport(37L, List.of("npc:2"), "单独互动", 1100L, false);
        assertTrue(r.wasTriggered());
        assertFalse("skipped_broadcast".equals(r.status()));
    }

    @Test
    void nullCharacterQueryPortFailsOpen() {
        // 端口未装配（纯单测直构）：按引用合法即放行——与迁移前「解析器未装配按 special」同口径
        var openService = new UnityPerceptionService(props, stimulusPort, null);
        var r = openService.onPerceptionReport(37L, List.of("npc:1"), "你好", 1000L, false);
        assertTrue(r.wasTriggered());
        verify(stimulusPort).onPerception(eq(37L), eq("npc:1"), eq("你好"), eq(1000L));
    }
}
