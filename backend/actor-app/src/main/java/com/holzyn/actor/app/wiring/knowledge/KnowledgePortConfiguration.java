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

package com.holzyn.actor.app.wiring.knowledge;

import com.holzyn.actor.domain.agent.plugin.CharacterKnowledgePortAdapter;
import com.holzyn.actor.domain.agent.plugin.KnowledgeIngestPortAdapter;

import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.knowledge.service.CharacterKnowledgeCardSyncService;
import com.holzyn.actor.shared.port.CharacterKnowledgePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 知识契约的过渡装配（P119，；R7 随 knowledge 构件收口）。
 *
 * <p><b>为什么单独一个包</b>：{@code transition} 下的子包按<b>提供方</b>组织
 * （{@code npc/}、{@code memory/}、{@code growth/} …），{@link CharacterKnowledgePort}
 * 的提供方是知识域，套进任何现有子包都会让「谁实现了这个契约」读不出来。
 * R7 收口时本包整体搬进 knowledge 构件，其他包不受影响。</p>
 */
@Configuration(proxyBeanMethods = false)
public class KnowledgePortConfiguration {

    /**
     * 角色知识文档端口。
     *
     * <p>两个依赖都走 {@link ObjectProvider}：知识文档仓储与卡片同步服务都可能因裁剪装配
     * （单测、无向量化环境的演练）而缺席，缺席时端口退化为「读空、写 no-op」，
     * 而不是让整个上下文装配失败。</p>
     *
     * @param docRepositoryProvider 知识文档仓储（可能不存在）
     *
     * @param cardSyncProvider 人物知识卡同步服务（可能不存在）
     *
     * @return 角色知识文档端口
     */
    @Bean
    public CharacterKnowledgePort characterKnowledgePort(
            ObjectProvider<ActorKnowledgeDocRepository> docRepositoryProvider,
            ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService>
                    retrievalServiceProvider) {
        return new CharacterKnowledgePortAdapter(docRepositoryProvider, cardSyncProvider,
                retrievalServiceProvider);
    }

    /**
     * 知识库写入端口（P128；：建世界/导入世界观后灌设定与人物卡）。
     *
     * @param worldSyncProvider 世界设定同步服务（可能不存在）
     *
     * @param cardSyncProvider  人物卡同步服务（可能不存在）
     *
     * @param knowledgeServiceProvider 知识文档服务（可能不存在）
     *
     * @return 知识库写入端口
     */
    @Bean
    public com.holzyn.actor.shared.port.KnowledgeIngestPort knowledgeIngestPort(
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.WorldKnowledgeSyncService>
                    worldSyncProvider,
            ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
            ObjectProvider<com.holzyn.actor.domain.knowledge.service.KnowledgeService>
                    knowledgeServiceProvider) {
        return new KnowledgeIngestPortAdapter(worldSyncProvider, cardSyncProvider,
                knowledgeServiceProvider);
    }
}
