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

import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 惦记与提醒仓储。
 */
public interface CompanionCommitmentRepository extends JpaRepository<CompanionCommitment, Long> {

    /**
     * 某角色某状态的全部惦记（按到点时刻正序；未定时的排在最后）。
     *
     * @param companionId 角色 ID
     *
     * @param status 状态
     *
     * @return 惦记列表
     */
    List<CompanionCommitment> findByCompanionIdAndStatusOrderByDueAtAscIdAsc(Long companionId, String status);

    /**
     * 某角色到点的惦记（含早该触发但还留着的）。
     *
     * @param companionId 角色 ID
     *
     * @param status 状态
     *
     * @param at 当前时刻（含）
     *
     * @return 惦记列表（按到点时刻正序）
     */
    List<CompanionCommitment> findByCompanionIdAndStatusAndDueAtLessThanEqualOrderByDueAtAscIdAsc(
            Long companionId, String status, LocalDateTime at);

    /**
     * 某角色全部惦记（按 ID 倒序，界面「她惦记着什么」用）。
     *
     * @param companionId 角色 ID
     *
     * @return 惦记列表
     */
    List<CompanionCommitment> findByCompanionIdOrderByIdDesc(Long companionId);

    /**
     * 某角色某状态的条数（诊断用）。
     *
     * @param companionId 角色 ID
     *
     * @param status 状态
     *
     * @return 条数
     */
    long countByCompanionIdAndStatus(Long companionId, String status);

    /**
     * 某角色的全部惦记（按 ID 正序，档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 惦记列表
     */
    List<CompanionCommitment> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 删除某角色的全部惦记（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}
