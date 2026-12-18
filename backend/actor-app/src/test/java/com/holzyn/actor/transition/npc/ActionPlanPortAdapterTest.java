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

package com.holzyn.actor.app.plugin.npc;

import com.holzyn.actor.app.wiring.ActionPlanPortAdapter;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the read side of due plans, measured in real time; migrated from EngineSchedulerTest for the
 * one hundred and fifty-eighth time.
 *
 * The cases had to move into the adapter because of a defect caught by the smoke run: waiting plans, that is plans
 * whose planned_game_second is not empty, were executed by the real-time timer ahead of time, so a plan scheduled to
 * "wait three hours" ran after six minutes. The cases were originally written inside the scheduling shell, which
 * wrapped the real adapter around a mock repository. After moved the timer trigger into the container, the
 * scheduler only sees what dueRealTimePlans returns, and the exclusion rule lives entirely in this adapter. When the
 * decision moves, the cases must follow it to the layer where the decision now lives; otherwise this historical defect
 * loses its only guarding assertion.
 *
 * The pattern is a mock repository plus the real adapter, with no Spring context, matching the other PortAdapterTest
 * classes in this package.
 */
class ActionPlanPortAdapterTest {

    private ActorActionPlanRepository planRepository;

    private ActionPlanPortAdapter adapter;

    @BeforeEach
    void setUp() {
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        adapter = new ActionPlanPortAdapter(planRepository, com.holzyn.actor.testsupport.ViewFixtures.noProvider());
    }

    /**
     * A plan row whose real-time instant has come, where a non-null planned game second marks it as a waiting plan.
     */
    private static ActorActionPlan plan(long id, Long plannedGameSecond) {
        ActorActionPlan p = new ActorActionPlan();
        p.setId(id);
        p.setCharacterId(7L);
        p.setTriggerType("realtime");
        p.setActionJson("{\"action\":\"休息\"}");
        p.setPlannedTime(LocalDateTime.now().minusMinutes(1));
        p.setStatus("planned");
        p.setPlannedGameSecond(plannedGameSecond);
        return p;
    }

    @Test
    @DisplayName("M4：等待类计划（planned_game_second 非空）不得进入真实时间口径（历史缺陷回归）")
    void dueRealTimePlansExcludesWaitPlans() {
        when(planRepository.findByStatusAndPlannedTimeLessThanEqual(anyString(), any()))
                .thenReturn(List.of(plan(10L, 123456L), plan(11L, null)));

        List<ActionPlanView> due = adapter.dueRealTimePlans("planned", LocalDateTime.now());

        assertEquals(1, due.size(), "只有非等待类计划到点：等待类由游戏时刻口径处理");
        assertEquals(11L, due.get(0).planId());
    }

    @Test
    @DisplayName("投影：计划行按契约列取，等待类标记（plannedGameSecond）原样带出")
    void dueRealTimePlansMapsColumns() {
        when(planRepository.findByStatusAndPlannedTimeLessThanEqual(anyString(), any()))
                .thenReturn(List.of(plan(11L, null)));

        ActionPlanView view = adapter.dueRealTimePlans("planned", LocalDateTime.now()).get(0);

        assertEquals(11L, view.planId());
        assertEquals(7L, view.characterId());
        assertEquals("planned", view.status());
        assertEquals("realtime", view.triggerType());
        assertNull(view.plannedGameSecond(), "非等待类计划的游戏时刻列必须为空");
        assertTrue(view.plannedTime() != null, "真实时间排程列必须带出（到期扫描的判定依据）");
    }

    @Test
    @DisplayName("参数非法（状态空 / 时刻空）直接返回空表，不碰仓储")
    void dueRealTimePlansRejectsBlankArguments() {
        assertTrue(adapter.dueRealTimePlans(" ", LocalDateTime.now()).isEmpty());
        assertTrue(adapter.dueRealTimePlans("planned", null).isEmpty());
        verify(planRepository, never()).findByStatusAndPlannedTimeLessThanEqual(anyString(), any());
    }
}
