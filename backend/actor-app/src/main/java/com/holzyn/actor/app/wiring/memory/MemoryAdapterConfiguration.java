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

package com.holzyn.actor.app.wiring.memory;

import com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter;
import com.holzyn.actor.domain.memory.plugin.MemoryImplementationGuard;
import com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter;
import com.holzyn.actor.domain.memory.plugin.WorkingMemoryPortAdapter;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.shared.port.MemoryPort;
import com.holzyn.actor.shared.port.MemoryQueryPort;
import com.holzyn.actor.shared.port.WorkingMemoryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 记忆插件的<b>默认</b>实现装配（B2）。
 *
 * <p>与 {@code com.holzyn.actor.memory.plugin.MemoryPluginConfiguration} 成对：
 * 同一个 {@link MemoryPort} 类型由两处各提供一个 Bean，
 * 由 {@code holzyn.actor.plugins.memory.implementation} 二选一——
 * {@code legacy}（默认，行为与今天完全一致）/ {@code ephemeral}（进程内演练实现）。</p>
 *
 * <p><b>为什么必须二选一而不是「叠一层装饰器」</b>：装饰器会让两个实现同时活着，
 * 于是「切掉 legacy 后世界还能不能跑」这个问题永远测不出来。条件装配是硬切换，
 * 切过去之后 legacy 的 6 张表、抽取管线、巩固 AI 调用一次都不会发生——这正是 R4 要的证据。</p>
 *
 * <p><b>配置键重复声明</b>：本类与插件里的 {@code MemoryPluginConfiguration} 各自持有一份常量。
 * 构件之间不能共享这个常量——插件不能依赖 legacy（拓扑禁止），
 * 而 shared 是契约层，不该记住一个插件的装配键。两份常量由
 * {@link MemoryImplementationGuard} 在启动时用真实 Environment 值兜底校验（拼错即 fail-fast）。</p>
 */
@Configuration(proxyBeanMethods = false)
public class MemoryAdapterConfiguration {

    /** 与 {@code MemoryPluginConfiguration.IMPL_PROPERTY} 同值（见类注释：构件间不共享配置键常量）。 */
    static final String IMPL_PROPERTY = "holzyn.actor.plugins.memory.implementation";

    /** 默认实现的取值：遗留实现桥接。 */
    static final String IMPL_LEGACY = "legacy";

    /**
     * 默认实现：把契约调用原样转给尚未搬完的 {@link AgentMemoryService}。
     *
     * <p>{@code matchIfMissing = true}：不配这个键时走遗留实现，与 B1 之前的运行行为逐位一致；
     * 这样「迁移期任何一次忘记配置」都不会静默换掉记忆后端。</p>
     *
     * @param agentMemoryService 遗留记忆实现
     *
     * @param fuzzificationProvider L1 模糊化服务（隔夜清洗挂钩；可能不存在）
     *
     * @param coreMemoryProvider L3 核心记忆服务（自编辑；可能不存在）
     *
     * @param archiveProvider 归档服务（证据降级；可能不存在）
     *
     * @param consolidationProvider 批量巩固服务（游戏日边界；可能不存在）
     *
     * @return MemoryPort 的默认实现
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public MemoryPort legacyMemoryPort(AgentMemoryService agentMemoryService,
                                       ObjectProvider<L1FuzzificationService> fuzzificationProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.CoreMemoryService>
                                               coreMemoryProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryArchiveService>
                                               archiveProvider,
                                       ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryConsolidationService>
                                               consolidationProvider) {
        return new LegacyMemoryPortAdapter(agentMemoryService, fuzzificationProvider.getIfAvailable(),
                coreMemoryProvider.getIfAvailable(), archiveProvider.getIfAvailable(),
                consolidationProvider.getIfAvailable());
    }

    /**
     * 记忆读面（P116，）：成长域的人格偏移证据、遗传表观输入、可发生空间候选都从这里读。
     *
     * <p><b>为什么必须条件装配</b>：读面查的是旧记忆表。换用其它记忆实现后，这些表不再写入，
     * 读面会返回一份"冻结的旧数据"，而写入侧已经在别的表上——表现为"刚记住的事读不出来"。
     * 因此只在本实现被选中时装配；{@code matchIfMissing=true} 保持不配置时的历史行为。</p>
     *
     * @param memoryRepository L2 记忆仓储
     *
     * @param coreMemoryRepository L3 核心记忆仓储
     *
     * @param agentMemoryService 记忆服务（检索打分）
     *
     * @param coreMemoryService 核心记忆服务（L3 段渲染；可空）
     *
     * @return 记忆读面端口
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public MemoryQueryPort memoryQueryPort(com.holzyn.actor.domain.memory.repository.ActorMemoryRepository memoryRepository,
                                           com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository coreMemoryRepository,
                                           AgentMemoryService agentMemoryService,
                                           ObjectProvider<com.holzyn.actor.domain.memory.service.CoreMemoryService>
                                                   coreMemoryProvider) {
        return new MemoryQueryPortAdapter(memoryRepository, coreMemoryRepository, agentMemoryService,
                coreMemoryProvider.getIfAvailable());
    }

    /**
     * 工作记忆写面（P118，）：成长域的注意力打分与意外判定把采纳后的感知写进短期层。
     *
     * <p><b>为什么吃 {@link ObjectProvider} 而不是直接注入服务</b>：工作记忆服务属于
     * memory 构件，在裁剪装配（单测/插件演练）里可能整个缺席；构造注入会让本配置类
     * 在那种场景下装配失败，连带把整个记忆端口一起拖死。</p>
     *
     * <p><b>为什么条件装配</b>：与读面同理——工作记忆有自己的表，换实现后必须由新实现接管，
     * 否则同一个 L1 层会出现两个写入口。</p>
     *
     * @param workingProvider 工作记忆服务（可能不存在）
     *
     * @return 工作记忆写面端口
     */
    @Bean
    @ConditionalOnProperty(name = IMPL_PROPERTY, havingValue = IMPL_LEGACY, matchIfMissing = true)
    public WorkingMemoryPort workingMemoryPort(
            ObjectProvider<com.holzyn.actor.domain.memory.service.MemoryWorkingService> workingProvider) {
        return new WorkingMemoryPortAdapter(workingProvider.getIfAvailable());
    }
}
