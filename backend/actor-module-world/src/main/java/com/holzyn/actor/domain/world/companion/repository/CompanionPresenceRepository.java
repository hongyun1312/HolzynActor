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

package com.holzyn.actor.domain.world.companion.repository;

import com.holzyn.actor.domain.world.companion.entity.CompanionPresence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色影子的仓库。
 *
 * <p>只有两组查询：按角色取一副身体、按项目取在场的一批。第三条路（跨项目列表）刻意没有——
 * 影子是按世界读写的，跨世界聚合属于目录库那份入场索引的事。</p>
 */
public interface CompanionPresenceRepository extends JpaRepository<CompanionPresence, Long> {

    /**
     * 按项目与角色查影子（uk，至多 1 行）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 影子行；从未进过这个世界时为空
     */
    Optional<CompanionPresence> findByProjectIdAndCompanionId(Long projectId, Long companionId);

    /**
     * 按项目查在场的影子（离场时间为空）。
     *
     * @param projectId 项目 ID
     *
     * @return 在场影子（非空；无人在场时为空列表）
     */
    List<CompanionPresence> findByProjectIdAndLeavedAtIsNullOrderByIdAsc(Long projectId);
}
