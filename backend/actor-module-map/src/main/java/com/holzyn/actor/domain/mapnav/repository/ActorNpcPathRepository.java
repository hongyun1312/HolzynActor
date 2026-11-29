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

package com.holzyn.actor.domain.mapnav.repository;

import com.holzyn.actor.domain.mapnav.entity.ActorNpcPath;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 角色轨迹仓储（actor_npc_path）。
 */
public interface ActorNpcPathRepository extends JpaRepository<ActorNpcPath, Long> {

    /**
     * 某项目的在途轨迹。
     *
     * @param projectId 项目 ID
     * @param status    状态（walking）
     * @return 轨迹
     */
    List<ActorNpcPath> findByProjectIdAndStatusOrderByIdAsc(Long projectId, String status);

    /**
     * 某角色最近一条轨迹（打断续走时取当前位置）。
     *
     * @param projectId 项目 ID
     * @param npcRef    角色引用
     * @param status    状态
     * @return 轨迹
     */
    List<ActorNpcPath> findByProjectIdAndNpcRefAndStatusOrderByIdDesc(Long projectId, String npcRef, String status);

    /**
     * 某角色的全部轨迹（不区分状态；时间性审计 R3 口径细分用）。
     *
     * @param projectId 项目 ID
     * @param npcRef    角色引用
     * @return 轨迹（最近的在前）
     */
    List<ActorNpcPath> findByProjectIdAndNpcRefOrderByIdDesc(Long projectId, String npcRef);

    /**
     * 某张图的全部轨迹（重生成时清理）。
     *
     * @param mapId 地图 ID
     */
    void deleteByMapId(Long mapId);
}
