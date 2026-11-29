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

import com.holzyn.actor.domain.companion.entity.CompanionBondLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 养成流水仓储（只追加；查询按 ID 倒序取最近）。
 */
public interface CompanionBondLogRepository extends JpaRepository<CompanionBondLog, Long> {

    /**
     * 某角色最近的养成变化（面板"最近变化"用，按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param page 条数上限
     *
     * @return 流水列表（倒序）
     */
    List<CompanionBondLog> findByCompanionIdOrderByIdDesc(Long companionId, Pageable page);

    /**
     * 某角色从某时刻起的流水（曲线用，按 ID 正序）。
     *
     * @param companionId 角色 ID
     *
     * @param fromEpochMs 起始时刻（Unix 毫秒，含）
     *
     * @param page 条数上限
     *
     * @return 流水列表（正序）
     */
    List<CompanionBondLog> findByCompanionIdAndAtEpochMsGreaterThanEqualOrderByIdAsc(
            Long companionId, Long fromEpochMs, Pageable page);

    /**
     * 某角色全部流水（档案导出用，按 ID 正序）。
     *
     * @param companionId 角色 ID
     *
     * @return 流水列表（正序）
     */
    List<CompanionBondLog> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 删除某角色全部流水（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
