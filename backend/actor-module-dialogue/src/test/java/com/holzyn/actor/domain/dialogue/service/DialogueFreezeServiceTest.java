package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.port.world.WorldRuntimePort;import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.dto.world.ClockView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 对谈冻结快照服务单元测试（零 AI）。
 * <p>职责：验证——运行中的世界<b>只快照不暂停</b>（冻结世界由运行模式负责）/已静止的快照口径一致/
 * 读取时钟失败时逐位降级/时钟与状态服务缺失时仍返回快照。</p>
 */
class DialogueFreezeServiceTest {

    private WorldRuntimePort worldClockService;
    /** 上下文注入换 P120 契约（原 {@code AiContextInjector}） */
    private com.holzyn.actor.shared.port.agent.AgentContextPort contextInjector;
    private CharacterQueryPort characterQueryPort;
    private NpcStatePort npcStatePort;
    private DialogueFreezeService service;

    @BeforeEach
    void setUp() {
        worldClockService = mock(WorldRuntimePort.class);
        contextInjector = mock(com.holzyn.actor.shared.port.agent.AgentContextPort.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        npcStatePort = mock(NpcStatePort.class);
        service = new DialogueFreezeService();
        ReflectionTestUtils.setField(service, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(service, "contextInjector", contextInjector);
        ReflectionTestUtils.setField(service, "characterQueryPort", characterQueryPort);
        ReflectionTestUtils.setField(service, "npcStatePort", npcStatePort);
    }

    private ClockView clock(Integer paused, Long engineGameSecond) {
        // 剩余次批：ClockView 扩到 20 列（补 lastGameHour/periodText/lastSimTime/
        // lastEngineRunAt/lastSummary/worldStartAt/worldStartGameHour），本测试未用到的列留 null
        return new ClockView(1, paused, 1, null, engineGameSecond, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private void stubWorld(Long gameSecond) {
        when(worldClockService.clockView(1L)).thenReturn(clock(0, gameSecond));
        when(contextInjector.worldDynamicsLine(1L)).thenReturn("青禾村历 0420-05-15 06时00分 · 初夏季 · 天气晴");
        when(characterQueryPort.nameOf(1L)).thenReturn("沈守拙");
        when(characterQueryPort.profileOf(1L)).thenReturn(profile(1L, "沈守拙", "村东水田"));
        when(characterQueryPort.profilesOfProject(1L)).thenReturn(List.of(
                profile(1L, "沈守拙", "村东水田"), profile(2L, null, "村东水田")));
        when(npcStatePort.innerStateOf(1L, "npc:1")).thenReturn(innerState("平静"));
    }

    /** 角色档案投影夹具（只填 id/name/location）。 */
    private static CharacterProfileView profile(Long id, String name, String location) {
        return new CharacterProfileView(id, name, null, null, null, null, null, null, null,
                false, null, null, null, location, null, null, null, null, false, false, 1L);
    }

    /** 状态投影夹具：只填主导情绪。 */
    private static NpcInnerStateView innerState(String dominantEmotion) {
        return new NpcInnerStateView(null, null, null, null, null, null, dominantEmotion, null,
                null, null, null, null, null, null, null);
    }

    @Test
    void freezeRunningWorldSnapshotsWithoutTouchingWorld() {
        stubWorld(13044175200L);
        DialogueFreezeService.FreezeSnapshot snap = service.freeze(1L, "npc:1");
        assertTrue(snap.wasRunning());
        assertEquals(13044175200L, snap.gameSecond());
        assertTrue(snap.worldDynamics().contains("青禾村历"));
        assertEquals("沈守拙", snap.characterName());
        assertEquals("村东水田", snap.characterLocation());
        assertEquals("平静", snap.characterMood());
        assertEquals(List.of("npc:2"), snap.presentRefs());
        // 世界停不停由运行模式决定：本服务<b>不得</b>写 paused，否则同一件事又多出一个写入口
        verify(worldClockService, never()).applyPaused(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void freezeAlreadyPausedSnapshotsTheSame() {
        when(worldClockService.clockView(1L)).thenReturn(clock(1, 13044175200L));
        DialogueFreezeService.FreezeSnapshot snap = service.freeze(1L, "npc:1");
        assertTrue(!snap.wasRunning());
        assertEquals(13044175200L, snap.gameSecond());
        verify(worldClockService, never()).applyPaused(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void freezeClockReadFailureDegrades() {
        when(worldClockService.clockView(1L)).thenThrow(new RuntimeException("时钟读取失败"));
        DialogueFreezeService.FreezeSnapshot snap = service.freeze(1L, "npc:1");
        // 读取失败=不知道世界在不在跑：wasRunning 归 false，fast 快照照常返回
        assertTrue(!snap.wasRunning());
        assertNull(snap.gameSecond());
    }

    @Test
    void freezeClockMissingDegrades() {
        ReflectionTestUtils.setField(service, "worldClockService", null);
        ReflectionTestUtils.setField(service, "contextInjector", null);
        ReflectionTestUtils.setField(service, "npcStatePort", null);
        DialogueFreezeService.FreezeSnapshot snap = service.freeze(1L, "npc:1");
        assertNull(snap.gameSecond());
        assertEquals("", snap.worldDynamics());
        assertNull(snap.characterMood());
    }
}
