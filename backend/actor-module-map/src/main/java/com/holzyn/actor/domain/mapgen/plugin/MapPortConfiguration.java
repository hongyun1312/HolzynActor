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

import com.holzyn.actor.domain.mapgen.repository.ActorMapFeatureRepository;
import com.holzyn.actor.domain.mapgen.repository.ActorWorldMapRepository;
import com.holzyn.actor.domain.mapgen.service.MapGenOrchestrator;
import com.holzyn.actor.domain.mapnav.repository.ActorNpcPathRepository;
import com.holzyn.actor.domain.mapnav.service.NpcIntentLock;
import com.holzyn.actor.domain.mapnav.service.NpcMovementService;
import com.holzyn.actor.domain.mapnav.service.NpcPlaceView;
import com.holzyn.actor.domain.mapnav.service.NpcPositionService;
import com.holzyn.actor.domain.mapnav.service.NpcSpatialView;
import com.holzyn.actor.domain.mapnav.service.TargetResolver;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxStateRepository;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.domain.worldmap.service.MovementService;
import com.holzyn.actor.domain.worldmap.service.WorldMapGenerationService;
import com.holzyn.actor.domain.worldmap.service.WorldMapQueryService;
import com.holzyn.actor.shared.port.map.MapGenerationPort;
import com.holzyn.actor.shared.port.map.MapQueryPort;
import com.holzyn.actor.shared.port.map.MapRuntimePort;
import com.holzyn.actor.shared.port.map.MovementPort;
import com.holzyn.actor.shared.port.map.NpcMovementPort;
import com.holzyn.actor.shared.port.map.SandboxStatePort;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * map 侧端口（P11 / P55 / P68–P71 / P78）的装配。
 *
 * <p><b>为什么单独一个配置类</b>：端口归属决定装配位置——这些端口由地图构件最终提供，
 * 把它们塞进 world 的配置类会让「谁提供」这件事在装配层失真（起 P55 就放在这里）。</p>
 *
 * <p><b>为什么依赖一律走 {@link ObjectProvider}</b>：纯地图生成上下文（只有要素仓储，没有跑动的
 * 坐标服务）、纯对话单测、{@code @WebMvcTest} 切片都可能只装配其中一部分；缺席时读返回空、
 * 写 no-op，而不是启动失败。这与 legacy 调用点的 {@code if (x != null)} 口径一致。</p>
 *
 * <p><b>为什么用 {@code @ConditionalOnMissingBean}</b>：端口实现随批次搬家（在 legacy transition、
 * 已搬进本构件）。保留这个条件，两个实现同时存在时由后装配者让位，不会出现「同一类型两个 bean」
 * 的启动失败。</p>
 */
@Configuration
public class MapPortConfiguration {

    /**
     * 地图运行面端口（P55；地图域米制坐标 + 要素覆盖）。
     *
     * @param positionServiceProvider 角色坐标服务（可能不存在）
     *
     * @param mapRepositoryProvider 地图行仓储（可能不存在）
     *
     * @param featureRepositoryProvider 地图要素仓储（可能不存在）
     *
     * @param pathRepositoryProvider 角色轨迹仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(MapRuntimePort.class)
    public MapRuntimePort mapRuntimePort(ObjectProvider<NpcPositionService> positionServiceProvider,
                                        ObjectProvider<ActorWorldMapRepository> mapRepositoryProvider,
                                        ObjectProvider<ActorMapFeatureRepository> featureRepositoryProvider,
                                        ObjectProvider<ActorNpcPathRepository> pathRepositoryProvider) {
        return new MapRuntimePortAdapter(positionServiceProvider.getIfAvailable(),
                mapRepositoryProvider.getIfAvailable(),
                featureRepositoryProvider.getIfAvailable(),
                pathRepositoryProvider.getIfAvailable());
    }

    /**
     * 地图/沙盘查询端口（P11；沙盘格制坐标、住所、区域、状态行投影）。
     *
     * @param stateRepositoryProvider 沙盘状态仓储（可能不存在）
     *
     * @param queryServiceProvider 世界地图查询服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(MapQueryPort.class)
    public MapQueryPort mapQueryPort(ObjectProvider<ActorSandboxStateRepository> stateRepositoryProvider,
                                     ObjectProvider<WorldMapQueryService> queryServiceProvider) {
        return new MapQueryPortAdapter(stateRepositoryProvider.getIfAvailable(),
                queryServiceProvider.getIfAvailable());
    }

    /**
     * 沙盘状态编排端口（P68）。
     *
     * @param sandboxStateServiceProvider 沙盘状态服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SandboxStatePort.class)
    public SandboxStatePort sandboxStatePort(ObjectProvider<WorldSandboxStateService> sandboxStateServiceProvider) {
        return new SandboxStatePortAdapter(sandboxStateServiceProvider.getIfAvailable());
    }

    /**
     * 沙盘移动端口（P69；格制 {@code actor_movement}）。
     *
     * @param movementServiceProvider 沙盘移动服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(MovementPort.class)
    public MovementPort movementPort(ObjectProvider<MovementService> movementServiceProvider) {
        return new MovementPortAdapter(movementServiceProvider.getIfAvailable());
    }

    /**
     * 空间事实只读端口（P70）。
     *
     * @param placeViewProvider 地点快照（可能不存在）
     *
     * @param spatialViewProvider 空间读取口径（可能不存在）
     *
     * @param queryServiceProvider 世界地图查询（可能不存在）
     *
     * @param targetResolverProvider 落点解析（可能不存在）
     *
     * @param pathRepositoryProvider 权威路径仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SpatialQueryPort.class)
    public SpatialQueryPort spatialQueryPort(ObjectProvider<NpcPlaceView> placeViewProvider,
                                             ObjectProvider<NpcSpatialView> spatialViewProvider,
                                             ObjectProvider<WorldMapQueryService> queryServiceProvider,
                                             ObjectProvider<TargetResolver> targetResolverProvider,
                                             ObjectProvider<ActorNpcPathRepository> pathRepositoryProvider) {
        return new SpatialQueryPortAdapter(placeViewProvider.getIfAvailable(),
                spatialViewProvider.getIfAvailable(),
                queryServiceProvider.getIfAvailable(),
                targetResolverProvider.getIfAvailable(),
                pathRepositoryProvider.getIfAvailable());
    }

    /**
     * 地图生成端口（P71；世界初始化的两步生成）。
     *
     * @param generationServiceProvider 地图生成服务（可能不存在）
     *
     * @param orchestratorProvider 程序化管线编排（可能不存在）
     *
     * @param mapRepositoryProvider 地图行仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(MapGenerationPort.class)
    public MapGenerationPort mapGenerationPort(ObjectProvider<WorldMapGenerationService> generationServiceProvider,
                                               ObjectProvider<MapGenOrchestrator> orchestratorProvider,
                                               ObjectProvider<ActorWorldMapRepository> mapRepositoryProvider) {
        return new MapGenerationPortAdapter(generationServiceProvider.getIfAvailable(),
                orchestratorProvider.getIfAvailable(),
                mapRepositoryProvider.getIfAvailable());
    }

    /**
     * 权威移动端口（P78；米制 {@code actor_npc_path} + 意图驻留窗口）。
     *
     * @param npcMovementServiceProvider 权威移动服务（可能不存在）
     *
     * @param intentLockProvider 意图驻留锁（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(NpcMovementPort.class)
    public NpcMovementPort npcMovementPort(ObjectProvider<NpcMovementService> npcMovementServiceProvider,
                                           ObjectProvider<NpcIntentLock> intentLockProvider) {
        return new NpcMovementPortAdapter(npcMovementServiceProvider.getIfAvailable(),
                intentLockProvider.getIfAvailable());
    }
}
