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

import com.holzyn.actor.domain.companion.entity.CompanionDiary;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 陪伴日记仓储。
 */
public interface CompanionDiaryRepository extends JpaRepository<CompanionDiary, Long> {

    /**
     * 某角色某一天的日记。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 她的本地日
     *
     * @return 日记；那天没写时为空
     */
    Optional<CompanionDiary> findByCompanionIdAndLocalDate(Long companionId, LocalDate localDate);

    /**
     * 某角色最近的日记（按日期倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param page 条数上限
     *
     * @return 日记列表
     */
    List<CompanionDiary> findByCompanionIdOrderByLocalDateDesc(Long companionId, Pageable page);

    /**
     * 某角色是否写过某一天的日记。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 她的本地日
     *
     * @return true=已写
     */
    boolean existsByCompanionIdAndLocalDate(Long companionId, LocalDate localDate);

    /**
     * 最近若干天里还没写进长期记忆的日记（补写用）。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 起始日期（含）
     *
     * @return 日记列表（按日期正序）
     */
    List<CompanionDiary> findByCompanionIdAndMemoryWrittenFalseAndLocalDateGreaterThanEqualOrderByLocalDateAsc(
            Long companionId, LocalDate localDate);

    /**
     * 某角色的全部日记（按日期正序，档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 日记列表
     */
    List<CompanionDiary> findByCompanionIdOrderByLocalDateAsc(Long companionId);

    /**
     * 删除某角色的全部日记（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
