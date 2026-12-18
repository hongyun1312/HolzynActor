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

import com.holzyn.actor.domain.knowledge.service.CharacterKnowledgeCardSyncService;
import com.holzyn.actor.domain.knowledge.service.KnowledgeService;
import com.holzyn.actor.domain.knowledge.service.WorldKnowledgeSyncService;
import com.holzyn.actor.shared.port.memory.KnowledgeIngestPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 知识库写入的过渡实现（P128； 随 knowledge 构件收口）。
 *
 * <p><b>为什么三个依赖全走 {@link ObjectProvider}</b>：知识库是可选能力（无向量化环境、
 * 裁剪装配的单测里都可能缺席）。缺席时端口退化为「写 0 条」，而不是让建世界流程装配失败——
 * 世界可以先建起来，知识库后补。</p>
 */
public class KnowledgeIngestPortAdapter implements KnowledgeIngestPort {

    private final ObjectProvider<WorldKnowledgeSyncService> worldSyncProvider;

    private final ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider;

    private final ObjectProvider<KnowledgeService> knowledgeServiceProvider;

    /**
     * 构造。
     *
     * @param worldSyncProvider       世界设定同步服务（可能不存在）
     *
     * @param cardSyncProvider        人物卡同步服务（可能不存在）
     *
     * @param knowledgeServiceProvider 知识文档服务（可能不存在）
     */
    public KnowledgeIngestPortAdapter(ObjectProvider<WorldKnowledgeSyncService> worldSyncProvider,
                                      ObjectProvider<CharacterKnowledgeCardSyncService> cardSyncProvider,
                                      ObjectProvider<KnowledgeService> knowledgeServiceProvider) {
        this.worldSyncProvider = worldSyncProvider;
        this.cardSyncProvider = cardSyncProvider;
        this.knowledgeServiceProvider = knowledgeServiceProvider;
    }

    @Override
    public int syncWorldSetting(Long userId, long projectId) {
        WorldKnowledgeSyncService service = worldSyncProvider.getIfAvailable();
        return service == null ? 0 : service.syncWorldSetting(userId, projectId);
    }

    @Override
    public int syncAllCharacterCards(Long userId, long projectId) {
        CharacterKnowledgeCardSyncService service = cardSyncProvider.getIfAvailable();
        return service == null ? 0 : service.syncAllCards(userId, projectId);
    }

    @Override
    public void createRawDoc(long projectId, String title, String content) {
        KnowledgeService service = knowledgeServiceProvider.getIfAvailable();
        if (service != null) {
            service.createRaw(projectId, title, content);
        }
    }

    @Override
    public int vectorizeAll(long projectId) {
        KnowledgeService service = knowledgeServiceProvider.getIfAvailable();
        return service == null ? 0 : service.vectorizeAll(projectId);
    }
}
