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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.dto.ai.GatewayLimiterStats;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.AiGateway;

/**
 * AI 网关内部观测契约（P145）。
 *
 * <p><b>用途</b>：评估台的「网关并发限流冒烟」在扇出 N 路调用后回读闸门实际表现，
 * 判据是「排队而非超时」。这是 AGENTS §8.1.11 里「读网关内部状态」那两处例外的收口口径：
 * 调用方从此只认这个只读面，不再 import 网关实现。</p>
 *
 * <p><b>为什么不像 {@link AiGateway} 那样用 providerId 抽象</b>：并发生效的是<b>进程内</b>
 * 的闸门，与供应商无关；换一家供应商，闸门还是同一个。因此本端口没有 projectId/providerId 参数。</p>
 *
 * <p><b>为什么返回 {@code null} 合法</b>：闸门本身是可关闭的（{@code enabled=false} 时
 * 有的部署干脆不装配该 Bean）。「没有闸门」与「闸门空闲」是两件事，
 * 前者应显示成 {@code null} 而不是一串 0——否则冒烟报告会读成「闸门装了但没拦过」。</p>
 */
@FrozenApi(since = "1.3.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "P145；ops 评估台并发冒烟回读网关闸门观测值（不暴露网关实现类）")
public interface GatewayIntrospectionPort {

    /**
     * 并发闸门观测值。
     *
     * @return 观测值；闸门未装配时返回 {@code null}
     */
    GatewayLimiterStats limiterStats();
}
