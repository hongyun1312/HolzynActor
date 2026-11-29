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

package com.holzyn.actor.shared.dto;

/**
 * 事实知悉记录视图（剩余次批；{@code actor_world_fact_knowledge} 的读投影）。
 *
 * <p><b>为什么需要它</b>：居民主动性要回答「这个 NPC 听说过哪些传闻」，数据在事实知悉表里。
 * 让它直接读世界域的实体，等于把「谁知道什么」这张表的列结构钉进 agent。</p>
 *
 * @param id 知悉记录 ID
 *
 * @param projectId 项目 ID
 *
 * @param factId 事实 ID
 *
 * @param knowerRef 知悉者 ref
 *
 * @param learnedGameSecond 知悉时的游戏秒
 *
 * @param sourceRef 来源 ref（可空）
 *
 * @param sourceType 来源类型（{@code rumor} / {@code witness} …；可空）
 *
 * @param distortionJson 失真载荷 JSON（可空）
 */
public record WorldFactKnowledgeView(
        Long id,
        Long projectId,
        Long factId,
        String knowerRef,
        Long learnedGameSecond,
        String sourceRef,
        String sourceType,
        String distortionJson
) {

    /**
     * 实体访问器兼容别名（剩余次批；R7 无调用方即删）。
     *
     * @return 知悉记录 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 事实 ID
     */
    public Long getFactId() {
        return factId;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 知悉者 ref
     */
    public String getKnowerRef() {
        return knowerRef;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 来源类型
     */
    public String getSourceType() {
        return sourceType;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 来源 ref
     */
    public String getSourceRef() {
        return sourceRef;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 知悉时的游戏秒
     */
    public Long getLearnedGameSecond() {
        return learnedGameSecond;
    }
}
