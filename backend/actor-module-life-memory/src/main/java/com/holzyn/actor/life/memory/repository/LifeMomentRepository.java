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

import com.holzyn.actor.life.memory.entity.LifeMoment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * 时刻仓库：按情节取证据，按时间取最近发生的事。
 */
public interface LifeMomentRepository extends JpaRepository<LifeMoment, Long> {

    /** 某情节内的时刻（按顺序）。 */
    List<LifeMoment> findByEpisodeIdOrderBySeqAsc(Long episodeId);

    /** 批量取多个情节的时刻（渲染/时间线用，避免 N+1）。 */
    List<LifeMoment> findByEpisodeIdInOrderByEpisodeIdAscSeqAsc(Collection<Long> episodeIds);

    /** 某角色最近的时刻（"刚才发生了什么"）。 */
    List<LifeMoment> findTop30ByProjectIdAndCharacterRefOrderByGameSecondDescSeqDesc(
            Long projectId, String characterRef);

    /** 某角色某时间窗内的时刻。 */
    List<LifeMoment> findByProjectIdAndCharacterRefAndGameSecondBetweenOrderByGameSecondAscSeqAsc(
            Long projectId, String characterRef, Long from, Long to);

    /** 某角色时刻总数（统计/容量治理）。 */
    long countByProjectIdAndCharacterRef(Long projectId, String characterRef);

    /** 项目内时刻总数（健康度统计）。 */
    long countByProjectId(Long projectId);
}
