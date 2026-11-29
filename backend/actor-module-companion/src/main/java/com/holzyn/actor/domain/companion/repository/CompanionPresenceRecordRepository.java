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

import com.holzyn.actor.domain.companion.entity.CompanionPresenceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色入场索引的仓库。
 */
public interface CompanionPresenceRecordRepository extends JpaRepository<CompanionPresenceRecord, Long> {

    /**
     * 按角色与项目查索引行（uk，至多 1 行）。
     *
     * @param companionId 陪伴角色 ID
     *
     * @param projectId 项目 ID
     *
     * @return 索引行；从未进过该世界时为空
     */
    Optional<CompanionPresenceRecord> findByCompanionIdAndProjectId(Long companionId, Long projectId);

    /**
     * 按状态查索引行（按最近更新倒序）。
     *
     * @param status 状态（{@code present} / {@code left}）
     *
     * @return 索引行（非空）
     */
    List<CompanionPresenceRecord> findByStatusOrderByUpdatedAtDesc(String status);

    /**
     * 某角色当前在场的索引行。
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 索引行；不在任何世界时为空
     */
    Optional<CompanionPresenceRecord> findFirstByCompanionIdAndStatusOrderByUpdatedAtDesc(
            Long companionId, String status);

    /**
     * 某角色的全部入场关系（按 ID 正序；档案导出时作为"她去过的世界"留档）。
     *
     * <p>只读导出、不参与导入：入场关系指向世界库主键，跨设备导入后那些 id 已不存在。</p>
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 索引行列表
     */
    List<CompanionPresenceRecord> findByCompanionIdOrderByIdAsc(Long companionId);
}
