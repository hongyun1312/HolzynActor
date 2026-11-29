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
import com.holzyn.actor.shared.dto.ActionPlanView;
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
 * 到期计划读面（真实时间口径）单元测试 —— 从 {@code EngineSchedulerTest} 迁来。
 *
 * <p><b>为什么用例必须搬到适配器</b>：M4 冒烟抓到的缺陷是「等待类计划（
 * {@code planned_game_second} 非空）被真实时间定时器抢先执行」——排期「等三小时再做」的计划
 * 六分钟后就被跑掉了。当时的用例写在调度壳里（把真适配器包住 mock 仓储），
 * R4a-A2 把定时触发搬进容器之后，调度器只看得见 {@code dueRealTimePlans} 的返回结果，
 * <b>排除规则完全落在本适配器里</b>。判定搬家，用例就得跟到判定所在的那一层，
 * 否则这条历史缺陷会失去唯一的守门断言。</p>
 *
 * <p>范式：mock 仓储 + 真适配器，无 Spring 上下文（与同目录其余 PortAdapterTest 一致）。</p>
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
     * 计划行（真实时间到点）。
     *
     * @param id 计划 ID
     *
     * @param plannedGameSecond 游戏时刻排程（非空=等待类计划）
     *
     * @return 实体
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
