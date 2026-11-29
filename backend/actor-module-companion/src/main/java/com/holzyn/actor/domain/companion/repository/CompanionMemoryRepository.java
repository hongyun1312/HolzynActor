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

package com.holzyn.actor.domain.companion.repository;

import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 陪伴长期记忆仓储。
 */
public interface CompanionMemoryRepository extends JpaRepository<CompanionMemory, Long> {

    /**
     * 某角色最近写入的记忆（拼上下文用，按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限
     *
     * @return 记忆列表
     */
    List<CompanionMemory> findByCompanionIdOrderByIdDesc(Long companionId, org.springframework.data.domain.Pageable limit);

    /**
     * 某角色某类别的记忆（按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param kind 类别
     *
     * @return 记忆列表
     */
    List<CompanionMemory> findByCompanionIdAndKindOrderByIdDesc(Long companionId, String kind);

    /**
     * 某角色全部记忆条数（诊断与界面上限提示）。
     *
     * @param companionId 角色 ID
     *
     * @return 条数
     */
    long countByCompanionId(Long companionId);

    /**
     * 同一角色下是否已有内容完全相同的记忆（去重）。
     *
     * @param companionId 角色 ID
     *
     * @param content 正文
     *
     * @return true=已存在
     */
    boolean existsByCompanionIdAndContent(Long companionId, String content);

    /**
     * 某角色的全部长期记忆（按 ID 正序，档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 记忆列表
     */
    List<CompanionMemory> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 删除某角色的全部记忆（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
