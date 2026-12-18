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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;

/**
 * {@link ActionPlanCommandPort} 的过渡实现。
 *
 * <p><b>为什么只改一个字段</b>：{@code save(plan)} 会把整行写回去（含别人正在改的状态机字段），
 * 这里是读-改-写：只设 {@code effects_json} 再保存。行不存在时直接返回——
 * 效果已经落在世界上了，为一条丢失的计划行抛异常只会让调用方回滚真实变更。</p>
 */
@Slf4j
public class ActionPlanCommandPortAdapter implements ActionPlanCommandPort {

    private final ActorActionPlanRepository planRepository;

    /**
     * 构造。
     *
     * @param planRepository 行动计划仓储
     */
    public ActionPlanCommandPortAdapter(ActorActionPlanRepository planRepository) {
        this.planRepository = planRepository;
    }

    @Override
    public ActionPlanView createPlan(long characterId, Long conversationId, String actionJson, String triggerType,
                                     LocalDateTime plannedTime, Long plannedGameSecond) {
        ActorActionPlan plan = new ActorActionPlan();
        plan.setCharacterId(characterId);
        plan.setConversationId(conversationId);
        plan.setActionJson(actionJson);
        plan.setTriggerType(triggerType == null || triggerType.isBlank() ? "manual" : triggerType);
        plan.setStatus("planned");
        plan.setPlannedTime(plannedTime);
        plan.setPlannedGameSecond(plannedGameSecond);
        return toView(planRepository.save(plan));
    }

    @Override
    public void markExecuting(long planId) {
        ActorActionPlan plan = planRepository.findById(planId).orElse(null);
        if (plan == null) {
            return;
        }
        plan.setStatus("executing");
        plan.setExecutedAt(LocalDateTime.now());
        planRepository.save(plan);
    }

    @Override
    public void markDone(long planId) {
        transition(planId, "done", null, false);
    }

    @Override
    public void markCancelled(long planId, String reasonCode) {
        transition(planId, "cancelled", reasonCode, true);
    }

    @Override
    public void attachEvent(long planId, Long eventId) {
        ActorActionPlan plan = planRepository.findById(planId).orElse(null);
        if (plan == null) {
            return;
        }
        plan.setEventId(eventId);
        planRepository.save(plan);
    }

    @Override
    public void recordVerdict(long planId, String verdict, String reasonCode, String effectsJson) {
        ActorActionPlan plan = planRepository.findById(planId).orElse(null);
        if (plan == null) {
            return;
        }
        plan.setVerdict(verdict);
        plan.setReasonCode(reasonCode == null || reasonCode.isBlank()
                ? null : truncate(reasonCode.trim(), 40));
        plan.setEffectsJson(effectsJson == null || effectsJson.isBlank() ? "[]" : effectsJson);
        planRepository.save(plan);
    }

    @Override
    public void transitionTo(long planId, String status) {
        transition(planId, status, null, false);
    }

    /** 状态单列改写的公共体（{@code executedAt} 仅在取消/显式要求时写）。 */
    private void transition(long planId, String status, String reasonCode, boolean stampExecutedAt) {
        ActorActionPlan plan = planRepository.findById(planId).orElse(null);
        if (plan == null) {
            log.warn("[行动计划] 状态改写跳过：计划行不存在 plan={} status={}", planId, status);
            return;
        }
        plan.setStatus(status);
        if (stampExecutedAt) {
            plan.setExecutedAt(LocalDateTime.now());
        }
        if (reasonCode != null && !reasonCode.isBlank()) {
            plan.setReasonCode(truncate(reasonCode.trim(), 40));
        }
        planRepository.save(plan);
    }

    /** 截断到列宽（{@code reason_code} 是 40）。 */
    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 实体 → 视图（与 {@code ActionPlanPortAdapter.toView} 同形；实体本身不出这层）。 */
    private static ActionPlanView toView(ActorActionPlan p) {
        return new ActionPlanView(p.getId(), p.getCharacterId(), p.getActionJson(), p.getTriggerType(),
                p.getStatus(), p.getPlannedTime(), p.getEventId(), p.getCreatedAt(),
                p.getConversationId(), p.getPlannedGameSecond(), p.getExecutedAt(),
                p.getVerdict(), p.getReasonCode());
    }
}
