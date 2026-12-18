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

package com.holzyn.actor.shared.port.memory;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 知识库写入契约（P128）。
 *
 * <p><b>谁提供</b>：agent 插件（{@code domain.knowledge}）。<b>谁消费</b>：project
 * （建世界/导入世界观后把设定与人物卡灌进知识库）。</p>
 *
 * <p><b>为什么与 P119 {@code CharacterKnowledgePort} 分开</b>：那是「按角色读/写知识卡」的
 * 角色面；本端口是「把一批世界观文本灌进知识库」的<b>初始化面</b>——两者共享同一批表，
 * 但调用时机与参数形状完全不同（一个是 characterId，一个是整本设定）。合成一个端口会让
 * 「建世界」拿到不该有的角色读能力。</p>
 *
 * <p><b>为什么都是 int 返回</b>：初始化向导要把「同步了几条」写进工作流日志；
 * 返回 void 会让「同步了 0 条」与「同步成功」在日志里长得一样。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P128；B11 替代 project 直连 WorldKnowledgeSyncService / KnowledgeService / CharacterKnowledgeCardSyncService")
public interface KnowledgeIngestPort {

    /**
     * 把当前世界的设定文本同步进知识库（按标题 upsert，幂等）。
     *
     * @param userId    用户 ID（可空）
     *
     * @param projectId 项目 ID
     *
     * @return 写入/更新的条目数
     */
    int syncWorldSetting(Long userId, long projectId);

    /**
     * 全量同步本世界所有角色的人物知识卡。
     *
     * @param userId    用户 ID（可空）
     *
     * @param projectId 项目 ID
     *
     * @return 写入/更新的卡片数
     */
    int syncAllCharacterCards(Long userId, long projectId);

    /**
     * 写入一条原始知识文档（不做解析）。
     *
     * @param projectId 项目 ID
     *
     * @param title     标题
     *
     * @param content   正文
     */
    void createRawDoc(long projectId, String title, String content);

    /**
     * 对本项目全部知识文档做一次向量化。
     *
     * @param projectId 项目 ID
     *
     * @return 向量化条数
     */
    int vectorizeAll(long projectId);
}
