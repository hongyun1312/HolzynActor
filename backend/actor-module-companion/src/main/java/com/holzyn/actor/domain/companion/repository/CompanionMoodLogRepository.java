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

import com.holzyn.actor.domain.companion.entity.CompanionMoodLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 心情变化记录仓储。
 */
public interface CompanionMoodLogRepository extends JpaRepository<CompanionMoodLog, Long> {

    /**
     * 某角色最近的心情变化（心情曲线用，按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param page 条数上限
     *
     * @return 记录列表
     */
    List<CompanionMoodLog> findByCompanionIdOrderByIdDesc(Long companionId, Pageable page);

    /**
     * 某角色最近的一次心情记录（曲线采样用：判断"距上个点多久了、漂移了多少"）。
     *
     * @param companionId 角色 ID
     *
     * @return 最近一条（按 ID 倒序取第一条）；没有记录时为空
     */
    java.util.Optional<CompanionMoodLog> findFirstByCompanionIdOrderByIdDesc(Long companionId);

    /**
     * 某角色记录条数（诊断用）。
     *
     * @param companionId 角色 ID
     *
     * @return 条数
     */
    long countByCompanionId(Long companionId);

    /**
     * 某角色的全部心情记录（按 ID 正序，档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 记录列表
     */
    List<CompanionMoodLog> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 按主键游标分页取某角色的心情记录（档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @param afterId     只取 ID 大于该值的行（首页传 0）
     *
     * @param pageable    分页（按 ID 正序取一页）
     *
     * @return 记录列表（正序）
     */
    List<CompanionMoodLog> findByCompanionIdAndIdGreaterThanOrderByIdAsc(
            Long companionId, Long afterId, Pageable pageable);

    /**
     * 删除某角色的全部心情记录（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
