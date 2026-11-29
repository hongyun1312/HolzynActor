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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.service.LifeEntityIndexer;
import com.holzyn.actor.life.memory.service.LifeImpressionService;
import com.holzyn.actor.life.memory.service.LifeMemoryRenderer;
import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.life.memory.service.LifeOpenLoopService;
import com.holzyn.actor.life.memory.service.LifeRecallService;
import com.holzyn.actor.life.memory.repository.LifeDiaryRepository;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import com.holzyn.actor.life.memory.repository.LifeImpressionRepository;
import com.holzyn.actor.life.memory.repository.LifeMomentRepository;
import com.holzyn.actor.life.memory.repository.LifeOpenLoopRepository;
import com.holzyn.actor.life.memory.repository.LifeWorkingRepository;
import com.holzyn.actor.shared.port.LifeMemorySignalPort;
import com.holzyn.actor.shared.port.MemoryInspectionPort;
import com.holzyn.actor.shared.port.MemoryPort;
import com.holzyn.actor.shared.port.MemoryQueryPort;
import com.holzyn.actor.shared.port.WorkingMemoryPort;
import com.holzyn.actor.shared.port.WorldEventListener;
import tools.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 生活记忆插件的装配：{@code holzyn.actor.plugins.memory.implementation=life} 时接管全部记忆端口。
 *
 * <p><b>为什么是整组接管而不是只换写入口</b>：记忆的写与读必须落在同一套表上。若只换
 * {@link MemoryPort} 而读面仍指向旧表，对话读到的记忆与刚写进去的记忆会是两份，
 * 表现为"她刚答应过的事，下一句就不记得"——这正是插件化要避免的假切换。</p>
 *
 * <p><b>切回旧实现</b>：把配置值改回 {@code legacy} 即可，旧模块的装配条件与守卫会重新生效；
 * 本类的 Bean 全部不装配，生活记忆表保持只读不动。因此 A/B 对比不需要改代码。</p>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = LifeMemoryConfiguration.IMPL_PROPERTY, havingValue = LifeMemoryConfiguration.IMPL_LIFE)
public class LifeMemoryConfiguration {

    /** 与旧模块同值的装配键（构件之间不共享常量，由启动守卫用真实 Environment 兜底校验）。 */
    public static final String IMPL_PROPERTY = "holzyn.actor.plugins.memory.implementation";

    /** 生活记忆实现的取值。 */
    public static final String IMPL_LIFE = "life";

    /**
     * 记忆写面。
     *
     * @param writer 写入服务
     *
     * @param recall 召回服务
     *
     * @param diary  日记服务
     *
     * @return 记忆端口
     */
    @Bean
    public MemoryPort lifeMemoryPort(LifeMemoryWriter writer, LifeRecallService recall,
                                     LifeEpisodeRepository episodeRepo) {
        return new LifeMemoryPortAdapter(writer, recall, episodeRepo);
    }

    /**
     * 记忆读面。
     *
     * @param writer       写入服务（时钟与回写）
     *
     * @param recall       召回服务
     *
     * @param renderer     渲染器
     *
     * @param episodeRepo  情节仓储
     *
     * @param identityRepo 自我叙事仓储
     *
     * @return 读面端口
     */
    @Bean
    public MemoryQueryPort lifeMemoryQueryPort(LifeMemoryWriter writer, LifeRecallService recall,
                                               LifeMemoryRenderer renderer,
                                               LifeEpisodeRepository episodeRepo,
                                               LifeIdentityRepository identityRepo) {
        return new LifeMemoryQueryAdapter(writer, recall, renderer, episodeRepo, identityRepo);
    }

    /**
     * 工作记忆写面。
     *
     * @param writer   写入服务
     *
     * @param renderer 渲染器
     *
     * @return 工作记忆端口
     */
    @Bean
    public WorkingMemoryPort lifeWorkingMemoryPort(LifeMemoryWriter writer, LifeMemoryRenderer renderer) {
        return new LifeWorkingMemoryAdapter(writer, renderer);
    }

    /**
     * 记忆自省面。
     *
     * @param episodeRepo   情节仓储
     *
     * @param momentRepo    时刻仓储
     *
     * @param loopRepo      未完成仓储
     *
     * @param impressionRepo 印象仓储
     *
     * @param diaryRepo     日记仓储
     *
     * @param workingRepo   工作项仓储
     *
     * @param identityRepo  自我叙事仓储
     *
     * @param openLoop      未完成服务
     *
     * @param mapper        JSON 序列化
     *
     * @return 自省端口
     */
    @Bean
    public MemoryInspectionPort lifeMemoryInspectionPort(LifeEpisodeRepository episodeRepo,
                                                         LifeMomentRepository momentRepo,
                                                         LifeOpenLoopRepository loopRepo,
                                                         LifeImpressionRepository impressionRepo,
                                                         LifeDiaryRepository diaryRepo,
                                                         LifeWorkingRepository workingRepo,
                                                         LifeIdentityRepository identityRepo,
                                                         LifeOpenLoopService openLoop,
                                                         ObjectMapper mapper) {
        return new LifeMemoryInspectionAdapter(episodeRepo, momentRepo, loopRepo, impressionRepo, diaryRepo,
                workingRepo, identityRepo, openLoop, mapper);
    }

    /**
     * 对话事件订阅：按完整正文把双方台词写进生活记忆。
     *
     * <p>只在 {@code life} 下装配：切回 {@code legacy} 时该 Bean 不存在，事件总线少一个
     * 订阅方，旧记忆路径完全不受影响。</p>
     *
     * @param writer 写入服务
     *
     * @return 世界事件订阅器
     */
    @Bean
    public WorldEventListener lifeDialogueListener(LifeMemoryWriter writer) {
        return new LifeDialogueListener(writer);
    }

    /**
     * 记忆信号面（只有生活记忆实现，旧实现不提供）。
     *
     * @param recall    召回服务
     *
     * @param entityIndexer 实体索引
     *
     * @param impression 印象服务
     *
     * @param openLoop  未完成服务
     *
     * @return 信号端口
     */
    @Bean
    public LifeMemorySignalPort lifeMemorySignalPort(LifeRecallService recall,
                                                     LifeEntityIndexer entityIndexer,
                                                     LifeImpressionService impression,
                                                     LifeOpenLoopService openLoop) {
        return new LifeMemorySignalAdapter(recall, entityIndexer, impression, openLoop);
    }
}
