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

package com.holzyn.actor.domain.mapgen.plugin;

import com.holzyn.actor.domain.sandbox.repository.ActorSandboxSceneRepository;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxStateRepository;
import com.holzyn.actor.domain.sandbox.service.ScenePlacementService;
import com.holzyn.actor.domain.sandbox.service.SandboxInterventionService;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.shared.port.map.SandboxInterventionPort;
import com.holzyn.actor.shared.port.map.SandboxQueryPort;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * sandbox 侧端口的过渡装配。
 *
 * <p>{@code WorldSandboxSseHub} 走 {@link ObjectProvider}：它可能在「沙盘不启用」的部署里缺席，
 * 也可能在纯单测上下文里根本没有容器。缺了它时端口仍然装配（发布/订阅静默无效），
 * 这样 Unity 插件的下行中心就能照常启动并打一条 warn，而不是让整个应用起不来。</p>
 */
@Configuration
public class SandboxPortConfiguration {

    /**
     * 沙盘广播端口。
     *
     * @param sseHubProvider 沙盘 SSE 中心（可能不存在）
     *
     * @param objectMapper JSON 编解码器（与全仓同一个 Jackson 3 实例）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SandboxSsePort.class)
    public SandboxSsePort sandboxSsePort(ObjectProvider<WorldSandboxSseHub> sseHubProvider,
                                         ObjectMapper objectMapper) {
        return new SandboxSsePortAdapter(sseHubProvider.getIfAvailable(), objectMapper);
    }

    /**
     * 沙盘干预端口（unity 门面不再直接持有 {@code SandboxController}）。
     *
     * @param interventionService 沙盘干预编排服务
     *
     * @param objectMapper JSON 编解码器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SandboxInterventionPort.class)
    public SandboxInterventionPort sandboxInterventionPort(SandboxInterventionService interventionService,
                                                           ObjectMapper objectMapper) {
        return new SandboxInterventionPortAdapter(interventionService, objectMapper);
    }

    /**
     * 沙盘查询端口（unity 初始化读场景/摆放/NPC 状态）。
     *
     * @param sandboxStateService 沙盘状态服务
     *
     * @param scenePlacementService 场景摆放服务
     *
     * @param objectMapper JSON 编解码器
     *
     * @param stateRepositoryProvider 沙盘状态仓储（可能不存在）
     *
     * @param sceneRepositoryProvider 沙盘场景仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SandboxQueryPort.class)
    public SandboxQueryPort sandboxQueryPort(WorldSandboxStateService sandboxStateService,
                                             ScenePlacementService scenePlacementService,
                                             ObjectMapper objectMapper,
                                             ObjectProvider<ActorSandboxStateRepository> stateRepositoryProvider,
                                             ObjectProvider<ActorSandboxSceneRepository> sceneRepositoryProvider) {
        return new SandboxQueryPortAdapter(sandboxStateService, scenePlacementService, objectMapper,
                stateRepositoryProvider.getIfAvailable(), sceneRepositoryProvider.getIfAvailable());
    }
}
