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

package com.holzyn.actor.ai.plugin;

import com.holzyn.actor.ai.spring.GatewayConcurrencyLimiter;
import com.holzyn.actor.shared.dto.ai.GatewayLimiterStats;
import com.holzyn.actor.shared.port.ai.GatewayIntrospectionPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * {@link GatewayIntrospectionPort}（P145）的过渡实现：把网关闸门的观测记录投影成契约记录。
 *
 * <p><b>为什么用 {@link ObjectProvider} 而不是直接注入</b>：闸门是可关闭的能力
 * （{@code enabled=false} 的部署里可能压根不装配）。契约允许返回 {@code null} 来表达
 * 「没有闸门」，这里就必须能容忍 Bean 缺失——直接构造器注入会在启动期就炸，
 * 等于把「可选能力」变成「必需依赖」。</p>
 */
@Component
public class GatewayIntrospectionAdapter implements GatewayIntrospectionPort {

    private final ObjectProvider<GatewayConcurrencyLimiter> limiterProvider;

    /**
     * 构造器。
     *
     * @param limiterProvider 并发闸门（可缺失）
     */
    public GatewayIntrospectionAdapter(ObjectProvider<GatewayConcurrencyLimiter> limiterProvider) {
        this.limiterProvider = limiterProvider;
    }

    @Override
    public GatewayLimiterStats limiterStats() {
        GatewayConcurrencyLimiter limiter = limiterProvider.getIfAvailable();
        if (limiter == null) {
            return null;
        }
        GatewayConcurrencyLimiter.Stats s = limiter.stats();
        if (s == null) {
            return null;
        }
        return new GatewayLimiterStats(s.maxConcurrent(), s.enabled(), s.inFlight(),
                s.maxInFlight(), s.totalWaits(), s.waitTimeouts());
    }
}
