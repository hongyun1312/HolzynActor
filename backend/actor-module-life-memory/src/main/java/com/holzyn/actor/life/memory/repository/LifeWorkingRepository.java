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

package com.holzyn.actor.life.memory.repository;

import com.holzyn.actor.life.memory.entity.LifeWorking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * L1 工作项仓库：此刻正惦记的事。
 */
public interface LifeWorkingRepository extends JpaRepository<LifeWorking, Long> {

    /** 某角色有效工作项（按重要度、时间倒序）。 */
    List<LifeWorking> findByProjectIdAndCharacterRefAndStatusOrderByImportanceDescCreatedAtDesc(
            Long projectId, String characterRef, String status);

    /** 某角色某类工作项（单槽替换：同类只留最新一条）。 */
    List<LifeWorking> findByProjectIdAndCharacterRefAndItemTypeAndStatusOrderByCreatedAtDesc(
            Long projectId, String characterRef, String itemType, String status);

    /** 某角色工作项条数（上限淘汰）。 */
    long countByProjectIdAndCharacterRefAndStatus(Long projectId, String characterRef, String status);

    /** 项目内某状态工作项条数（健康度统计）。 */
    long countByProjectIdAndStatus(Long projectId, String status);
}
