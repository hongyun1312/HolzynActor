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
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Transitional implementation of ActionPlanPort that exposes only action_json.
 *
 * Entities are not returned because both consumers, distillation relevance and injection urgency, only parse
 * the JSON and never touch the remaining columns of the plan table. Returning an entity would lead callers to
 * read fields such as plannedTime and status, and the plan state machine would grow a second interpretation
 * inside the memory module.
 *
 * The statuses set is used instead of a single value because the legacy injection side needs what is in
 * progress, and in the data that is two states, planned and executing. A contract taking a single value would
 * force callers to issue two queries and then merge and sort the results themselves, which would split the
 * promise of reverse ordering in half.
 */
public class ActionPlanPortAdapter implements ActionPlanPort {

    private final ActorActionPlanRepository planRepository;

    /**
     * Executor of the delayed schedule, used by the schedule.plan effect.
     *
     * It is obtained from an ObjectProvider at call time because AgentRuntime depends back on the adjudication
     * chain (ActionAdjudicationService to ActionEffectService to EffectApplier), and the effect layer is the
     * caller of this port, so constructor injection would form a startup bean cycle. Before the migration this
     * was a @Lazy annotation, and resolving at call time is equally lazy without injecting a Spring proxy into
     * the field.
     */
    private final ObjectProvider<AgentRuntime> agentRuntimeProvider;

    /**
     * Creates the adapter with the action plan repository and the agent runtime provider, which may be
     * absent; scheduling returns null in that case.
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

    /** Converts an entity into a view carrying only the columns declared by the contract; the entity never leaves this layer. */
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
            // Waiting plans, recognised by a non-null planned_game_second, are handled by the game-time path:
            // letting the real-time timer run first would break the semantics of "do it at time X", and a
            // measured case had the timer take a plan about six minutes after it was scheduled.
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
