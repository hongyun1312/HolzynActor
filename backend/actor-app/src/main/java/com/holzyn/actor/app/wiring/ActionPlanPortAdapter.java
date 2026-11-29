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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.shared.dto.ActionPlanView;
import com.holzyn.actor.shared.port.ActionPlanPort;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link ActionPlanPort} 的过渡实现：只把 {@code action_json} 取出来。
 *
 * <p><b>为什么不返回实体</b>：两个消费方（蒸馏相关性、注入紧迫度）都只解 JSON，不碰计划表的其余列。
 * 返回实体会让调用方开始读 {@code plannedTime}、{@code status} 之类的字段，于是「计划状态机」
 * 在记忆模块里长出第二份理解。</p>
 *
 * <p><b>为什么用 {@code statuses} 集合而不是单值</b>：legacy 注入侧要的是「进行中」，
 * 而进行中在数据里是两个状态（{@code planned} + {@code executing}）。契约若只收单值，
 * 调用方就得调两次再自己合并排序——那等于把「倒序」这条承诺拆成两半。</p>
 */
public class ActionPlanPortAdapter implements ActionPlanPort {

    private final ActorActionPlanRepository planRepository;

    /**
     * 延迟排程的执行者（{@code schedule.plan} 效果）。
     *
     * <p><b>为什么走 {@link ObjectProvider} 且在调用时取</b>：{@code AgentRuntime} 反向依赖
     * 裁决链（{@code ActionAdjudicationService → ActionEffectService → EffectApplier}），
     * 而效果层正是本端口的调用方——构造期注入会连成启动期 Bean 环。迁移前这里是一句
     * {@code @Lazy}；换成「调用时取」等价于惰性，且不用把 Spring 的代理注到字段上。</p>
     */
    private final ObjectProvider<AgentRuntime> agentRuntimeProvider;

    /**
     * 构造。
     *
     * @param planRepository 行动计划仓储
     *
     * @param agentRuntimeProvider 行动运行时（可能不存在；缺席时排程返回 {@code null}）
     */
    public ActionPlanPortAdapter(ActorActionPlanRepository planRepository,
                                 ObjectProvider<AgentRuntime> agentRuntimeProvider) {
        this.planRepository = planRepository;
        this.agentRuntimeProvider = agentRuntimeProvider;
    }

    @Override
    public List<String> actionJsonOf(long characterId, List<String> statuses, int limit) {
        int cap = Math.max(1, limit);
        List<String> out = new ArrayList<>();
        if (statuses == null || statuses.isEmpty()) {
            return out;
        }
        for (ActorActionPlan p : planRepository.findByCharacterIdAndStatusInOrderByIdDesc(characterId, statuses)) {
            if (out.size() >= cap) {
                break;
            }
            out.add(p.getActionJson() == null ? "" : p.getActionJson());
        }
        return out;
    }

    @Override
    public ActionPlanView actionPlanOf(long planId) {
        return planRepository.findById(planId).map(ActionPlanPortAdapter::toView).orElse(null);
    }

    @Override
    public List<ActionPlanView> plansOfCharacters(List<Long> characterIds) {
        if (characterIds == null || characterIds.isEmpty()) {
            return List.of();
        }
        List<ActionPlanView> out = new ArrayList<>();
        for (ActorActionPlan p : planRepository.findByCharacterIdInOrderByIdDesc(characterIds)) {
            out.add(toView(p));
        }
        return out;
    }

    /** 实体 → 视图（只搬契约声明的列；实体本身不出这层）。 */
    private static ActionPlanView toView(ActorActionPlan p) {
        return new ActionPlanView(p.getId(), p.getCharacterId(), p.getActionJson(), p.getTriggerType(),
                p.getStatus(), p.getPlannedTime(), p.getEventId(), p.getCreatedAt(),
                p.getConversationId(), p.getPlannedGameSecond(), p.getExecutedAt(),
                p.getVerdict(), p.getReasonCode());
    }

    @Override
    public Long planLater(long projectId, String actorRef, String actionJson, int delayMinutes,
                          Long gameSecond, Long eventId) {
        AgentRuntime runtime = agentRuntimeProvider.getIfAvailable();
        if (runtime == null) {
            return null;
        }
        return runtime.planLater(projectId, actorRef, actionJson, delayMinutes, gameSecond, eventId);
    }

    @Override
    public List<ActionPlanView> plansOfCharacter(long characterId) {
        List<ActionPlanView> out = new ArrayList<>();
        for (ActorActionPlan p : planRepository.findByCharacterIdOrderByIdDesc(characterId)) {
            out.add(toView(p));
        }
        return out;
    }

    @Override
    public List<ActionPlanView> dueRealTimePlans(String status, LocalDateTime upTo) {
        if (status == null || status.isBlank() || upTo == null) {
            return List.of();
        }
        List<ActionPlanView> out = new ArrayList<>();
        for (ActorActionPlan p : planRepository.findByStatusAndPlannedTimeLessThanEqual(status, upTo)) {
            // 等待类计划（planned_game_second 非空）由游戏时刻口径处理：真实时间定时器抢先执行
            // 会让「等到 X 时再做」的语义失效（实测排期后约 6 分钟被定时器抢走）
            if (p.getPlannedGameSecond() != null) {
                continue;
            }
            out.add(toView(p));
        }
        return out;
    }

    @Override
    public List<ActionPlanView> dueGameSecondPlans(String status, long gameSecond) {
        if (status == null || status.isBlank()) {
            return List.of();
        }
        List<ActionPlanView> out = new ArrayList<>();
        for (ActorActionPlan p : planRepository.findByStatusAndPlannedGameSecondLessThanEqual(status, gameSecond)) {
            out.add(toView(p));
        }
        return out;
    }
}
