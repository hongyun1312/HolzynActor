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

import com.holzyn.actor.domain.agent.runtime.RealtimeDecisionActivationService;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;

/**
 * {@link DecisionActivationPort} 的遗留实现桥接（P27）。
 *
 * <p><b>为什么它住在 legacy</b>：{@code RealtimeDecisionActivationService} 属 {@code agent} 构件，
 * 它读的是沙盘连接状态、手动开关与演化开关三源判定。 agent 构件落地后由其插件实现本端口。</p>
 *
 * <p><b>行为等价性</b>：1:1 直调 {@code isActive(projectId)}，不加工、不吞异常。
 * 实现方自己已处理 {@code null}（返回未激活），本类不得再补一层判断——两层判断迟早会分叉。</p>
 */
public class DecisionActivationPortAdapter implements DecisionActivationPort {

    private final RealtimeDecisionActivationService activationService;

    /**
     * 构造适配器。
     *
     * @param activationService 遗留激活判定
     */
    public DecisionActivationPortAdapter(RealtimeDecisionActivationService activationService) {
        this.activationService = activationService;
    }

    /**
     * 该项目此刻是否处于运行态。
     *
     * @param projectId 项目 ID（可空）
     *
     * @return true=运行中
     */
    @Override
    public boolean isActive(Long projectId) {
        return activationService.isActive(projectId);
    }

    @Override
    public boolean isManualEnabled(Long projectId) {
        return activationService.isManualEnabled(projectId);
    }

    @Override
    public void setManual(long projectId, boolean enabled) {
        activationService.setManual(projectId, enabled);
    }

    @Override
    public boolean isSandboxActive(Long projectId) {
        return activationService.isSandboxActive(projectId);
    }

    @Override
    public boolean isEvolutionActive(Long projectId) {
        return activationService.isEvolutionActive(projectId);
    }

    @Override
    public void markPageClosed(long projectId, String reason) {
        activationService.markClose(projectId, reason);
    }

    @Override
    public boolean isUnityConnected(Long projectId) {
        return activationService.isUnityConnected(projectId);
    }

    @Override
    public void markUnityConnected(long projectId) {
        activationService.markUnityConnected(projectId);
    }

    @Override
    public void markUnityDisconnected(long projectId) {
        activationService.markUnityDisconnected(projectId);
    }
}
