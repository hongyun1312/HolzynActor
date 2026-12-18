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

package com.holzyn.actor.domain.world.dispatch.service;

import com.holzyn.actor.domain.world.adjudicate.service.ActionAdjudicationService;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.world.ClockView;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.view.ActionDispatchReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 到期行动派发（P5）：从容器搬来的四条负向承诺 + 三条降级口径。
 *
 * <p><b>为什么这些用例必须存在</b>：它们守的东西失效时，世界看起来完全正常——
 * 玩家把世界暂停了、角色却继续行动；实时决策没激活、到期计划却照样执行；
 * 裁决口缺席、计划被「判成已处理」却一行没执行。这三类事故都不会抛异常、
 * 不会让测试变红，只会让世界慢慢变得不对。</p>
 *
 * <p><b>为什么用 {@code ObjectProvider} 桩而不是真实 BeanFactory</b>：本服务的可空依赖有 6 个，
 * 逐个注册/不注册的写法会把用例写成装配测试；这里关心的是「依赖缺席时降级成什么行为」，
 * 直接把 provider 桩成「有」或「没有」最贴近要断言的语义。</p>
 */
class DueActionDispatchServiceTest {

    private ActionPlanPort actionPlanPort;

    private CharacterQueryPort characterQueryPort;

    private WorldRuntimePort worldRuntimePort;

    private DecisionActivationPort activation;

    private ActionAdjudicationService adjudication;

    private ActionExecutionPort execution;

    @BeforeEach
    void setUp() {
        actionPlanPort = mock(ActionPlanPort.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        worldRuntimePort = mock(WorldRuntimePort.class);
        activation = mock(DecisionActivationPort.class);
        adjudication = mock(ActionAdjudicationService.class);
        execution = mock(ActionExecutionPort.class);
        when(execution.available()).thenReturn(true);
        when(characterQueryPort.projectIdOf(1L)).thenReturn(1L);
        when(worldRuntimePort.findClockView(1L)).thenReturn(clock(0));
        when(activation.isActive(1L)).thenReturn(true);
    }

    /** 构造被测服务（全部依赖在场）。 */
    private DueActionDispatchService service() {
        return new DueActionDispatchService(provider(actionPlanPort), provider(characterQueryPort),
                provider(worldRuntimePort), provider(activation), provider(adjudication), provider(execution));
    }

    /** 构造被测服务（可指定缺席依赖）。 */
    private DueActionDispatchService service(boolean withPlan, boolean withAdjudication,
                                             boolean withExecution, boolean withActivation) {
        return new DueActionDispatchService(provider(withPlan ? actionPlanPort : null),
                provider(characterQueryPort), provider(worldRuntimePort),
                provider(withActivation ? activation : null),
                provider(withAdjudication ? adjudication : null),
                provider(withExecution ? execution : null));
    }

    /** 单元素可空 provider。 */
    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        ObjectProvider<T> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(bean);
        return p;
    }

    /** 行动计划视图（8 列兼容构造：只有 id / 角色两列参与判定）。 */
    private static ActionPlanView plan(long planId, Long characterId) {
        return new ActionPlanView(planId, characterId, "{}", "realtime", "planned",
                LocalDateTime.now().minusMinutes(1), null, LocalDateTime.now());
    }

    /** 世界时钟视图：只填 {@code paused}，其余列 null（口径）。 */
    private static ClockView clock(Integer paused) {
        return new ClockView(null, paused, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null);
    }

    /** 到期计划打桩（真实时间口径）。 */
    private void duePlans(ActionPlanView... plans) {
        when(actionPlanPort.dueRealTimePlans(eq("planned"), any(LocalDateTime.class)))
                .thenReturn(List.of(plans));
    }

    // ==================== 正向：世界运行且已激活 ====================

    @Test
    @DisplayName("世界未暂停且项目激活：到期计划交给裁决门（报告 due=1 dispatched=1）")
    void runningWorldDispatchesViaAdjudication() {
        duePlans(plan(10L, 1L));

        ActionDispatchReport report = service().dispatchDueRealTimePlans();

        verify(adjudication).executeGated(10L);
        verifyNoInteractions(execution);
        assertEquals(1, report.due());
        assertEquals(1, report.dispatched());
        assertEquals(0, report.failed());
        assertTrue(report.acted());
    }

    // ==================== 两条负向承诺：暂停 / 未激活 ====================

    @Test
    @DisplayName("世界暂停：计划不执行（暂停=时间冻结，角色不应继续行动），且不去问激活状态")
    void pausedWorldSkipsPlan() {
        when(worldRuntimePort.findClockView(1L)).thenReturn(clock(1));
        duePlans(plan(10L, 1L));

        ActionDispatchReport report = service().dispatchDueRealTimePlans();

        verifyNoInteractions(adjudication, execution);
        verify(activation, never()).isActive(anyLong());
        assertEquals(1, report.skippedPaused());
        assertEquals(0, report.dispatched());
    }

    @Test
    @DisplayName("实时决策未激活：计划不执行（世界未运行）")
    void inactiveProjectSkipsPlan() {
        when(activation.isActive(1L)).thenReturn(false);
        duePlans(plan(10L, 1L));

        ActionDispatchReport report = service().dispatchDueRealTimePlans();

        verifyNoInteractions(adjudication, execution);
        assertEquals(1, report.skippedInactive());
        assertEquals(0, report.dispatched());
    }

    @Test
    @DisplayName("计划没有角色（历史脏行）：视为未暂停，照常执行")
    void missingCharacterIsNotPaused() {
        duePlans(plan(10L, null));

        service().dispatchDueRealTimePlans();

        verify(adjudication).executeGated(10L);
        verify(characterQueryPort, never()).projectIdOf(anyLong());
    }

    // ==================== 三条降级：裁决缺席 / 无执行入口 / 单条炸 ====================

    @Test
    @DisplayName("裁决服务缺席：回落按行执行本体（否则计划会被「判成已处理」却一行没执行）")
    void adjudicationAbsentFallsBackToExecutePlan() {
        duePlans(plan(10L, 1L));

        service(true, false, true, true).dispatchDueRealTimePlans();

        verify(execution).executePlan(any(ActionPlanView.class));
    }

    @Test
    @DisplayName("执行端口不可用：计入 failed，绝不假装处理过")
    void unavailableExecutionCountsFailed() {
        when(execution.available()).thenReturn(false);
        duePlans(plan(10L, 1L));

        ActionDispatchReport report = service(true, false, true, true).dispatchDueRealTimePlans();

        assertEquals(1, report.failed());
        assertEquals(0, report.dispatched());
        verify(execution, never()).executePlan(any(ActionPlanView.class));
    }

    @Test
    @DisplayName("单条计划失败被隔离：同批其余照常执行，定时器不抛异常")
    void singlePlanFailureDoesNotBlockOthers() {
        doThrow(new RuntimeException("exec-fail")).when(adjudication).executeGated(10L);
        duePlans(plan(10L, 1L), plan(11L, 1L));

        ActionDispatchReport report = assertDoesNotThrow(() -> service().dispatchDueRealTimePlans());

        verify(adjudication, times(2)).executeGated(anyLong());
        assertEquals(2, report.due());
        assertEquals(1, report.dispatched());
        assertEquals(1, report.failed());
    }

    // ==================== 空输入 ====================

    @Test
    @DisplayName("没有到期计划：返回 EMPTY，不碰任何执行入口")
    void noDuePlansReturnsEmpty() {
        duePlans();

        ActionDispatchReport report = service().dispatchDueRealTimePlans();

        assertTrue(report.idle());
        verifyNoInteractions(adjudication, execution);
    }

    @Test
    @DisplayName("计划端口缺席（裁剪上下文）：返回 EMPTY，不抛")
    void planPortAbsentReturnsEmpty() {
        ActionDispatchReport report = service(false, true, true, true).dispatchDueRealTimePlans();

        assertTrue(report.idle());
        verifyNoInteractions(adjudication);
    }
}
