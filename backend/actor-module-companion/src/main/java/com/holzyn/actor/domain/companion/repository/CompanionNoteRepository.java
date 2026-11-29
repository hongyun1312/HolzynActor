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

import com.holzyn.actor.domain.companion.entity.CompanionNote;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 自己的时间（笔记与独白）仓储。
 */
public interface CompanionNoteRepository extends JpaRepository<CompanionNote, Long> {

    /**
     * 某角色的笔记流（排除独白，按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param sourceKind 要排除的来源
     *
     * @param page 条数上限
     *
     * @return 笔记列表
     */
    List<CompanionNote> findByCompanionIdAndSourceKindNotOrderByIdDesc(Long companionId, String sourceKind,
                                                                      Pageable page);

    /**
     * 某角色某来源区间内新增的笔记（每日配额判定用）。
     *
     * @param companionId 角色 ID
     *
     * @param sourceKind 要排除的来源
     *
     * @param from 起始时刻（含）
     *
     * @return 条数
     */
    long countByCompanionIdAndSourceKindNotAndCreatedAtGreaterThanEqual(Long companionId, String sourceKind,
                                                                       LocalDateTime from);

    /**
     * 最近一条还没分享过的笔记（主动分享的候选）。
     *
     * @param companionId 角色 ID
     *
     * @param sourceKind 要排除的来源
     *
     * @return 笔记；没有时为空
     */
    Optional<CompanionNote> findFirstByCompanionIdAndSharedFalseAndSourceKindNotOrderByIdDesc(
            Long companionId, String sourceKind);

    /**
     * 某角色的全部笔记（按 ID 正序，档案导出用；含没说出口的独白）。
     *
     * @param companionId 角色 ID
     *
     * @return 笔记列表
     */
    List<CompanionNote> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 删除某角色的全部笔记（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
