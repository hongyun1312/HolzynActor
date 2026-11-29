/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.world.mode;

import com.holzyn.actor.domain.world.dto.ModeCapabilityMatrixView;
import com.holzyn.actor.domain.world.dto.WorldClockDTO;
import com.holzyn.actor.domain.world.entity.ActorOperatingMode;
import com.holzyn.actor.domain.world.repository.ActorOperatingModeRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import com.holzyn.actor.shared.dto.ModeView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.DecisionActivationPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.WorldEngineConfigPort;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模式服务的行为断言（缺行语义、切换映射、幂等、解冻确认、偏离现算）。
 *
 * <p>这里刻意用 mock 而不是起容器：模式切换的正确性由「写了哪几列、写成了什么值」决定，
 * 与 Spring 装配无关；装配是否成立由 {@code RuntimeModulesWiringTest} 与
 * {@code ApplicationContextSmokeTest} 守。分开之后，这一组用例可以在毫秒级跑完，
 * 失败时直接指向一条业务规则。</p>
 */
class OperatingModeServiceTest {

    private static final long PROJECT_ID = 1L;

    private ActorOperatingModeRepository repository;

    private WorldClockService worldClockService;

    private WorldEngineConfigPort engineConfigPort;

    private IdentityPort identityPort;

    private DecisionActivationPort decisionActivationPort;

    private OperatingModeService service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(ActorOperatingModeRepository.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        engineConfigPort = Mockito.mock(WorldEngineConfigPort.class);
        identityPort = Mockito.mock(IdentityPort.class);
        decisionActivationPort = Mockito.mock(DecisionActivationPort.class);
        when(identityPort.currentUserId()).thenReturn(1L);
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.empty());
        service = new OperatingModeService(repository, worldClockService, engineConfigPort, identityPort);
        service.setDecisionActivationPort(decisionActivationPort);
    }

    @Test
    @DisplayName("缺行按世界模式返回，不抛异常")
    void missingRowFallsBackToWorld() {
        assertEquals(OperatingMode.WORLD, service.modeOf(PROJECT_ID));
    }

    @Test
    @DisplayName("无法识别的模式取值按世界模式处理（不因为一行脏数据让接口失败）")
    void unknownTokenFallsBackToWorld() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("legacy-mode")));
        assertEquals(OperatingMode.WORLD, service.modeOf(PROJECT_ID));
    }

    @Test
    @DisplayName("视图：开关与预设一致时没有自定义标记")
    void viewWithoutDeviation() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("chat", true, true, false)));
        stubSwitches(true, true, false);

        ModeView view = service.viewOf(PROJECT_ID);
        assertEquals(OperatingMode.CHAT, view.mode());
        assertFalse(view.customized());
        assertEquals(List.of(), view.deviations());
        assertTrue(view.capabilities().contains(ModeCapabilities.DIALOGUE_FROZEN));
    }

    @Test
    @DisplayName("视图：手动解冻后现算出 customized 与偏离项，不依赖库里的缓存列")
    void viewComputesCustomizedOnRead() {
        ActorOperatingMode row = row("chat", true, true, false);
        row.setCustomized(false);
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row));
        // 用户手动把世界解冻了（paused=0），库里的 customized 仍是旧值
        stubSwitches(false, true, false);

        ModeView view = service.viewOf(PROJECT_ID);
        assertTrue(view.customized());
        assertEquals(List.of(ModePreset.DEVIATION_PAUSED), view.deviations());
    }

    @Test
    @DisplayName("切到当前已是的模式：幂等，不写时钟也不写实时决策")
    void switchingToSameModeIsNoop() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("chat", true, true, false)));
        stubSwitches(true, true, false);

        ModeView view = service.switchMode(PROJECT_ID, OperatingMode.CHAT, "manual", false);
        assertEquals(OperatingMode.CHAT, view.mode());
        verify(worldClockService, never()).updateClock(anyLong(), anyLong(), any());
        verify(decisionActivationPort, never()).setManual(anyLong(), Mockito.anyBoolean());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("聊天模式切回世界模式必须先确认解冻（409），不能默默恢复世界时间")
    void thawRequiresConfirmation() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("chat", true, true, false)));
        stubSwitches(true, true, false);

        BizException e = assertThrows(BizException.class,
                () -> service.switchMode(PROJECT_ID, OperatingMode.WORLD, "manual", false));
        assertEquals(409, e.getCode());
        verify(worldClockService, never()).updateClock(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("世界 → 聊天：冻结世界、保留常驻开关、关掉实时决策，并落库预设快照")
    void switchToChatFreezesWorld() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("world", false, true, true)));
        // 切换前：世界在跑；切换后：已冻结（第二次读取发生在事务内重新取状态时）
        when(worldClockService.findClockView(PROJECT_ID))
                .thenReturn(clock(false, 1), clock(true, 1));
        when(engineConfigPort.realtimeDecisionEnabled(PROJECT_ID)).thenReturn(true, false);

        ModeView view = service.switchMode(PROJECT_ID, OperatingMode.CHAT, "manual", false);

        ArgumentCaptor<WorldClockDTO> clockCap = ArgumentCaptor.forClass(WorldClockDTO.class);
        verify(worldClockService).updateClock(eq(PROJECT_ID), eq(1L), clockCap.capture());
        assertTrue(clockCap.getValue().paused(), "聊天模式必须冻结世界时间");
        assertEquals(1, clockCap.getValue().worldRunning(), "常驻开关保留，便于切回");
        verify(decisionActivationPort).setManual(PROJECT_ID, false);

        ArgumentCaptor<ActorOperatingMode> rowCap = ArgumentCaptor.forClass(ActorOperatingMode.class);
        verify(repository).save(rowCap.capture());
        ActorOperatingMode saved = rowCap.getValue();
        assertEquals("chat", saved.getMode());
        assertTrue(saved.getPresetPaused());
        assertTrue(saved.getPresetWorldRunning());
        assertFalse(saved.getPresetRealtimeDecision());
        assertFalse(saved.isCustomized());

        assertEquals(OperatingMode.CHAT, view.mode());
        assertFalse(view.customized());
    }

    @Test
    @DisplayName("世界 → 陪伴：冻结世界并关闭常驻开关（这一层没有世界可跑）")
    void switchToCompanionStopsWorld() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("world", false, true, false)));
        when(worldClockService.findClockView(PROJECT_ID))
                .thenReturn(clock(false, 1), clock(true, 0));
        when(engineConfigPort.realtimeDecisionEnabled(PROJECT_ID)).thenReturn(false);

        service.switchMode(PROJECT_ID, OperatingMode.COMPANION, "manual", false);

        ArgumentCaptor<WorldClockDTO> clockCap = ArgumentCaptor.forClass(WorldClockDTO.class);
        verify(worldClockService).updateClock(eq(PROJECT_ID), eq(1L), clockCap.capture());
        assertTrue(clockCap.getValue().paused());
        assertEquals(0, clockCap.getValue().worldRunning());
    }

    @Test
    @DisplayName("聊天 → 世界（确认解冻）：解冻世界但不自动打开实时决策")
    void switchBackToWorldThaws() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row("chat", true, true, false)));
        when(worldClockService.findClockView(PROJECT_ID))
                .thenReturn(clock(true, 1), clock(false, 1));
        when(engineConfigPort.realtimeDecisionEnabled(PROJECT_ID)).thenReturn(false);

        service.switchMode(PROJECT_ID, OperatingMode.WORLD, "manual", true);

        ArgumentCaptor<WorldClockDTO> clockCap = ArgumentCaptor.forClass(WorldClockDTO.class);
        verify(worldClockService).updateClock(eq(PROJECT_ID), eq(1L), clockCap.capture());
        assertFalse(clockCap.getValue().paused(), "确认解冻后世界时间恢复");
        assertEquals(1, clockCap.getValue().worldRunning());
        verify(decisionActivationPort, never()).setManual(anyLong(), Mockito.anyBoolean());
    }

    @Test
    @DisplayName("重算 customized：把偏离结果写进缓存列")
    void refreshCustomizedPersistsFlag() {
        ActorOperatingMode row = row("chat", true, true, false);
        row.setCustomized(false);
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(row));
        stubSwitches(false, true, false);

        ModeView view = service.refreshCustomized(PROJECT_ID);
        assertTrue(row.isCustomized());
        assertTrue(view.customized());
    }

    @Test
    @DisplayName("能力判定：未知词抛 IllegalArgumentException，已知词给三态")
    void capabilityOfRejectsUnknownToken() {
        assertThrows(IllegalArgumentException.class,
                () -> service.capabilityOf(PROJECT_ID, "not.a.capability"));
        // 缺行项目按世界模式：陪伴空间与任何世界无关，在世界模式里不可用
        assertEquals(ModeCapabilityState.UNAVAILABLE,
                service.capabilityOf(PROJECT_ID, ModeCapabilities.COMPANION_SPACE));
    }

    @Test
    @DisplayName("能力矩阵：三个模式各一行，键集与词表一致")
    void capabilityMatrixCoversAllModes() {
        ModeCapabilityMatrixView matrix = service.capabilityMatrix();
        assertEquals(3, matrix.modes().size());
        assertEquals(ModeCapabilities.ALL, matrix.capabilities());
        for (ModeCapabilityMatrixView.ModeEntry entry : matrix.modes()) {
            assertEquals(ModeCapabilities.ALL.size(), entry.states().size());
            assertTrue(entry.states().keySet().containsAll(ModeCapabilities.ALL));
        }
    }

    // ==================== 构造辅助 ====================

    /** 模式行（预设全部给定 + customized=false）。 */
    private ActorOperatingMode row(String mode, boolean presetPaused, boolean presetRunning, boolean presetRealtime) {
        ActorOperatingMode row = row(mode);
        row.setPresetPaused(presetPaused);
        row.setPresetWorldRunning(presetRunning);
        row.setPresetRealtimeDecision(presetRealtime);
        return row;
    }

    /** 只有模式取值的行（预设为空，表示历史行）。 */
    private ActorOperatingMode row(String mode) {
        ActorOperatingMode row = new ActorOperatingMode();
        row.setProjectId(PROJECT_ID);
        row.setMode(mode);
        row.setCustomized(false);
        return row;
    }

    /** 时钟视图（只关心两个开关）。 */
    private WorldClockVO clock(boolean paused, Integer worldRunning) {
        WorldClockVO vo = new WorldClockVO();
        vo.setProjectId(PROJECT_ID);
        vo.setPaused(paused ? 1 : 0);
        vo.setWorldRunning(worldRunning);
        return vo;
    }

    /** 单次读取的三个开关值（视图路径与切换前的现状读取共用）。 */
    private void stubSwitches(boolean paused, boolean running, boolean realtime) {
        when(worldClockService.findClockView(PROJECT_ID)).thenReturn(clock(paused, running ? 1 : 0));
        when(engineConfigPort.realtimeDecisionEnabled(PROJECT_ID)).thenReturn(realtime);
    }
}
