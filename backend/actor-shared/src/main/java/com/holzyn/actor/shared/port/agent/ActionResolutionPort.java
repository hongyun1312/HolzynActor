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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.agent.ActionResolved;

/**
 * 行动结论回送契约（P165，P4 路线图「{@code ActionResolved} 回 CE」）。
 *
 * <p><b>方向与 owner</b>：结论由 world 产出（它裁决），<b>怎么记住这件事</b>属于角色心智——
 * 所以 owner 是 {@code agent}（CE 提供能力），实现住在 agent，world 只是调用方。这与 P56
 * {@code ActionExecutionPort}（owner=agent，world 调）同一取向：跨引擎调用里，owner 是
 * 「提供这项能力的一方」，不是「发起这一次调用的一方」。</p>
 *
 * <p><b>为什么必须有一条回送，而不是让角色侧自己看计划表</b>：结论的<b>解释权</b>在世界
 * （它知道规则、AI、效果各落了几条），角色侧要的是<b>一句人话 + 一个三态</b>。让 CE 自己去读
 * {@code actor_action_plan.verdict/effects_json} 等于让两个引擎各自解一遍同一份记录，
 * 一边按 verdict、一边按 effects_json 判断，迟早出现「世界说成了、角色记得没成」。</p>
 *
 * <p><b>为什么只有「没成」的结论会被角色记住</b>：成功路径上，行动本体执行时已经写过
 * 一条经历记忆（{@code AgentActionService#recordActionMemory}）。再回送一条只会得到两条
 * 同义记忆，把检索预算浪费在重复上。失败（{@code fail}）与「部分成功但一条效果都没落下」
 * （{@code partial} 且 {@code appliedEffects=0}）则完全没有记忆承载——那正是
 * 「他说要去买粮，集市关门了，第二天照样空着手去」的根因。普通的部分成功（行动做了、
 * 效果也落了一部分）不补写，避免每个低重要度放行都沉淀一条。</p>
 *
 * <p><b>异常语义</b>：调用方（world）必须把本端口的异常收敛为日志——结论回送是<b>旁路增强</b>，
 * 记忆写失败不能把已经落地的世界变更回滚。实现方自己也不得开事务（§5.4 T2）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P4：world 裁决结论回送 CE（成功不重复沉淀，失败/部分成功补一条经历记忆）；"
                + "调用方必须吞异常，不得因此回滚世界变更")
public interface ActionResolutionPort {

    /**
     * 接收一条行动结论（世界侧裁决完成后调用一次）。
     *
     * @param resolved 结论（非空；实现方按 {@link ActionResolved#succeeded()} 自行决定是否沉淀）
     */
    void onActionResolved(ActionResolved resolved);
}
