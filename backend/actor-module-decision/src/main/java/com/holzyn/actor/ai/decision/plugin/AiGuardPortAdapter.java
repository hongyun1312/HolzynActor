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

package com.holzyn.actor.ai.decision.plugin;

import com.holzyn.actor.ai.decision.gate.GuardSemanticJudge;
import com.holzyn.actor.ai.guard.GuardRailPolicy;
import com.holzyn.actor.ai.guard.GuardRailTracker;
import com.holzyn.actor.shared.port.ai.AiGuardPort;

/**
 * {@link AiGuardPort} 的过渡实现：转发到 legacy 的 {@code GuardRailPolicy} + {@code GuardRailTracker}。
 *
 * <p>为什么允许 policy/tracker 为 null：网关的轻量构造器（测试与「护栏未装配」场景）传的就是 null，
 * 历史语义是「不判定、不计数、照常调用」。这里把 null 折叠成「不启用 + 计数无操作」，
 * 保证 {@code AiSpringChatGateway} 里原来的 5 处 null 判断可以安全退化成一次 {@link #enabled()}。</p>
 *
 * <p>语义复核（{@code guard_semantic}，默认关）另由判定层的 {@code GuardSemanticJudge} 承担，
 * 同样可为 null（判定层未装配/单测）：null 折叠成「不越界」，与原来「字段为 null 就不复核」等价。</p>
 */
public class AiGuardPortAdapter implements AiGuardPort {

    private final GuardRailPolicy policy;

    private final GuardRailTracker tracker;

    private final GuardSemanticJudge semanticJudge;

    /**
     * 构造（不含语义复核）。
     *
     * @param policy 护栏策略（可空）
     *
     * @param tracker 护栏统计（可空）
     */
    public AiGuardPortAdapter(GuardRailPolicy policy, GuardRailTracker tracker) {
        this(policy, tracker, null);
    }

    /**
     * 构造。
     *
     * @param policy 护栏策略（可空）
     *
     * @param tracker 护栏统计（可空）
     *
     * @param semanticJudge 决策模型语义复核（可空）
     */
    public AiGuardPortAdapter(GuardRailPolicy policy, GuardRailTracker tracker, GuardSemanticJudge semanticJudge) {
        this.policy = policy;
        this.tracker = tracker;
        this.semanticJudge = semanticJudge;
    }


    @Override
    public boolean enabled() {
        return policy != null && tracker != null && policy.enabled();
    }

    @Override
    public boolean isBlankOutput(String scene, String content) {
        return enabled() && policy.isBlankOutput(scene, content);
    }

    @Override
    public boolean isDuplicate(String scene, String traceId, String content) {
        return enabled() && policy.isDuplicate(scene, traceId, content);
    }

    @Override
    public boolean semanticCheck(Long projectId, String scene, String content) {
        return semanticJudge != null && Boolean.TRUE.equals(semanticJudge.check(projectId, scene, content));
    }

    @Override
    public boolean timedOut(Throwable error) {
        return enabled() && policy.classify(error) == GuardRailPolicy.FailureKind.TIMEOUT;
    }

    @Override
    public void recordBlankOutput(String scene) {
        if (enabled()) {
            tracker.recordBlankOutput(scene);
        }
    }

    @Override
    public void recordDuplicate(String scene) {
        if (enabled()) {
            tracker.recordDuplicate(scene);
        }
    }

    @Override
    public void recordDegraded(String scene) {
        if (enabled()) {
            tracker.recordDegraded(scene);
        }
    }

    @Override
    public void recordFailure(String scene) {
        if (enabled()) {
            tracker.recordFailure(scene);
        }
    }

    @Override
    public void recordTimeout(String scene) {
        if (enabled()) {
            tracker.recordTimeout(scene);
        }
    }

    @Override
    public void alert(String scene, String type, String message) {
        if (enabled()) {
            tracker.alert(scene, type, message);
        }
    }
}
