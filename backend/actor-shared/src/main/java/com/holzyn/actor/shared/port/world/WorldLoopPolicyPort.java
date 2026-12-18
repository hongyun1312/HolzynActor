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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.agent.InitiativePolicy;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界循环策略只读契约（剩余次批）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code WorldLoopProperties}）。
 * <b>谁消费</b>：agent 的主动性调度（{@code NpcInitiativeService}：紧迫度阈值、每小时上限、
 * 缺席天数、到访通知、两层开关）。</p>
 *
 * <p><b>为什么配置要过端口</b>：配置类带 Spring 注解与可变 setter，不能进契约层（§8.1.9）；
 * 而消费方确实需要这些值（它按阈值决定「这小时要不要主动发起」）。投影成
 * {@link InitiativePolicy} 之后，配置键的绑定细节留在 world，消费方只看见语义值。</p>
 *
 * @see InitiativePolicy
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "WorldLoopProperties 的只读投影；agent 主动性调度不再直连配置类")
public interface WorldLoopPolicyPort {

    /**
     * 当前世界循环策略（含缺省值补齐）。
     *
     * @return 策略投影（永不 {@code null}；提供方缺席时返回 {@link InitiativePolicy#disabled()}）
     */
    InitiativePolicy initiativePolicy();
}
