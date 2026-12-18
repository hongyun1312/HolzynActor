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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.shared.dto.agent.ActionPlanBrief;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.AgentActionTriggerPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 手动触发行动端口的过渡实现（写入； 随 agent 构件收口）。
 *
 * <p><b>为什么只固定三个入参</b>：{@code AgentRuntime.triggerAction} 有七个参数，其中四个
 * （会话 ID / 计划时刻 / 情境 / 触发类型）在沙盘干预链路里恒为 {@code null}/{@code null}/
 * {@code null}/{@code "manual"}。把七个原样搬进契约，等于让每个新调用方都要回答
 * 「我该传什么情境」——那是 agent 的编排细节。这里固定成调用方本来就会传的那三项。</p>
 *
 * <p><b>为什么返回摘要而不是计划实体</b>：计划实体带 {@code actionJson}/{@code effectsJson}
 * 与状态机，干预方只回显四个字段。返回实体等于把计划格式变成公共 API（的 P56 同一条裁定）。
 * 计划为空时仍返回一个 {@code planId=null} 的摘要，而不是 {@code null}——契约注释写明
 * 「{@code planId} 可空=未生成计划」，调用方（{@code SandboxInterventionService.action}）
 * 直接读四个访问器，不该再判空一次。</p>
 *
 * <p><b>为什么走 {@code ObjectProvider}</b>：{@code AgentRuntime} 的装配链包含感知/决策/记忆，
 * 沙盘干预是「调试面板」能力，不该成为整机启动的必需依赖；缺席时摘要退化为「未生成计划」，
 * 与「触发后没有产出计划」同一形状，调用方无需区分。</p>
 *
 * <p><b>事务语义</b>：不开事务（§5.4 T2）。触发链内部若要写库由 {@code AgentRuntime} 自己
 * 与调用方事务协作；适配器包一层只会让「触发失败」把干预接口的其他写入一起回滚。</p>
 */
public class AgentActionTriggerPortAdapter implements AgentActionTriggerPort {

    /** 手工触发时固定的触发类型（与迁移前沙盘干预写入的值一致） */
    private static final String TRIGGER_TYPE_MANUAL = "manual";

    /** 智能体运行时（agent；可空——裁剪装配下没有它，摘要退化为「未生成计划」） */
    private final ObjectProvider<AgentRuntime> agentRuntimeProvider;

    /**
     * 构造器。
     *
     * @param agentRuntimeProvider 智能体运行时提供者（装配期不解析）
     */
    public AgentActionTriggerPortAdapter(ObjectProvider<AgentRuntime> agentRuntimeProvider) {
        this.agentRuntimeProvider = agentRuntimeProvider;
    }

    @Override
    public ActionPlanBrief triggerAction(long characterId, long userId, String reason) {
        AgentRuntime runtime = agentRuntimeProvider == null ? null : agentRuntimeProvider.getIfAvailable();
        if (runtime == null) {
            return new ActionPlanBrief(null, characterId, null, TRIGGER_TYPE_MANUAL);
        }
        ActionPlanView plan = runtime.triggerAction(characterId, userId, TRIGGER_TYPE_MANUAL,
                null, reason, null, null);
        if (plan == null) {
            return new ActionPlanBrief(null, characterId, null, TRIGGER_TYPE_MANUAL);
        }
        return new ActionPlanBrief(plan.planId(), plan.characterId(), plan.status(), plan.triggerType());
    }
}
