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

package com.holzyn.actor.runtime.tick;

import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.port.world.WorldActionDispatchPort;
import com.holzyn.actor.shared.port.world.WorldAdvancePort;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import com.holzyn.actor.shared.view.ActionDispatchReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 世界 tick 调度器：P5 之后它只剩「什么时候触发」。
 *
 * <p><b>为什么用例从 11 条缩到 5 条</b>：迁移前本类自己扫计划、判暂停、判激活、分流裁决/本体，
 * 那些断言守的是四条<b>不会在别处报错</b>的负向承诺——现在实现搬进了
 * {@code DueActionDispatchService}，断言也必须跟过去（{@code DueActionDispatchServiceTest}）。
 * 留在容器里测的只有容器自己还拥有的东西：开关、闸门、转调一次、账本维护。
 * 在容器里继续测「暂停不执行」，测的是一个已经不存在的实现。</p>
 */
class WorldTickSchedulerTest {

    private WorldAdvancePort worldAdvance;

    private WorldActionDispatchPort actionDispatch;

    private EventJournal journal;

    @BeforeEach
    void setUp() {
        worldAdvance = mock(WorldAdvancePort.class);
        actionDispatch = mock(WorldActionDispatchPort.class);
        journal = mock(EventJournal.class);
        when(actionDispatch.dispatchDueRealTimePlans()).thenReturn(ActionDispatchReport.EMPTY);
    }

    /**
     * 构造被测调度器（默认两个开关都开）。
     *
     * @param mounted 世界闸门是否放行（false=世界未挂载，入口必须零动作）
     *
     * @return 调度器
     */
    private WorldTickScheduler scheduler(boolean mounted) {
        return scheduler(mounted, true, true);
    }

    /**
     * 构造被测调度器。
     *
     * @param mounted 世界闸门是否放行
     *
     * @param scanEnabled 世界推进扫描开关
     *
     * @param executeEnabled 到期行动派发开关
     *
     * @return 调度器
     */
    private WorldTickScheduler scheduler(boolean mounted, boolean scanEnabled, boolean executeEnabled) {
        return new WorldTickScheduler(gate(mounted), worldAdvance, actionDispatch, journal,
                scanEnabled, executeEnabled);
    }

    /**
     * 世界闸门端口桩：放行时执行维护体，未放行时什么都不做（与生产 {@code WorldGate} 同语义）。
     *
     * @param mounted 世界是否已挂载
     *
     * @return 端口桩
     */
    private static WorldGatePort gate(boolean mounted) {
        WorldGatePort port = mock(WorldGatePort.class);
        when(port.tryMaintenance(anyString(), any())).thenAnswer(invocation -> {
            if (!mounted) {
                return false;
            }
            ((Runnable) invocation.getArgument(1)).run();
            return true;
        });
        return port;
    }

    // ==================== 三个入口：闸门 + 开关 ====================

    @Test
    @DisplayName("世界挂载时推进一次；开关关闭后不再推进")
    void worldScanAdvancesOnceAndRespectsSwitch() {
        scheduler(true).worldScan();
        scheduler(true, false, true).worldScan();

        verify(worldAdvance, times(1)).advanceRunningWorlds();
    }

    @Test
    @DisplayName("世界未挂载：两个写入口都不碰任何契约（零推进、零派发）")
    void noWorldMountedSkipsBothEntries() {
        WorldTickScheduler scheduler = scheduler(false);

        scheduler.worldScan();
        scheduler.runDuePlans();

        verifyNoInteractions(worldAdvance, actionDispatch);
    }

    @Test
    @DisplayName("到期行动：闸门放行时转调世界侧派发一次（容器不解释计划行）")
    void duePlansDelegatesToWorldDispatch() {
        scheduler(true).runDuePlans();

        verify(actionDispatch, times(1)).dispatchDueRealTimePlans();
    }

    @Test
    @DisplayName("派发开关关闭：一次都不调（不是「调了再跳过」）")
    void actionSwitchOffSkipsDispatch() {
        scheduler(true, true, false).runDuePlans();

        verifyNoInteractions(actionDispatch);
    }

    @Test
    @DisplayName("派发实现抛异常被隔离：定时器不抛（下一轮还会跑）")
    void dispatchFailureIsIsolated() {
        when(actionDispatch.dispatchDueRealTimePlans()).thenThrow(new IllegalStateException("dispatch down"));

        assertDoesNotThrow(() -> scheduler(true).runDuePlans());

        verify(actionDispatch, times(1)).dispatchDueRealTimePlans();
    }

    // ==================== 账本保留（A3 的第三个 @Scheduled） ====================

    @Test
    @DisplayName("账本保留维护：只在世界挂载时触发，未挂载一次都不碰账本")
    void journalRetentionRunsOnlyWhenWorldMounted() {
        when(journal.maintain()).thenReturn(3);

        scheduler(true).journalRetention();
        scheduler(false).journalRetention();

        verify(journal, times(1)).maintain();
    }

    @Test
    @DisplayName("账本保留维护失败被隔离：定时器不抛异常（下一次还会跑）")
    void journalRetentionFailureIsIsolated() {
        when(journal.maintain()).thenThrow(new IllegalStateException("journal down"));

        assertDoesNotThrow(() -> scheduler(true).journalRetention());

        verify(journal).maintain();
    }
}
