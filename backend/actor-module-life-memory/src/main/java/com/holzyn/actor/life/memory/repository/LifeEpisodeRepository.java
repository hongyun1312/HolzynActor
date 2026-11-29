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

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * 情节仓库。
 *
 * <p>召回只取近期窗口（按起始时间倒序），避免全表扫描；时间线视图按天分页；
 * 项目级大事记以 {@code characterRef IS NULL} 区分。</p>
 */
public interface LifeEpisodeRepository extends JpaRepository<LifeEpisode, Long> {

    /** 某角色近期情节（召回候选池，倒序）。 */
    List<LifeEpisode> findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
            Long projectId, String characterRef, Boolean deleted);

    /** 最近一条情节（写入时判断"是否并入上一段经历"；同一游戏秒按 id 兜底排序）。 */
    LifeEpisode findTop1ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDescIdDesc(
            Long projectId, String characterRef, Boolean deleted);

    /** 某角色某类情节数（按类型计数，供读面统计）。 */
    long countByProjectIdAndCharacterRefAndEventKindAndDeleted(
            Long projectId, String characterRef, String eventKind, Boolean deleted);

    /** 项目级情节（{@code characterRef is null}，世界大事记）。 */
    List<LifeEpisode> findTop200ByProjectIdAndCharacterRefIsNullAndDeletedOrderByGameSecondStartDesc(
            Long projectId, Boolean deleted);

    /** 项目内全部角色情节（调试台/自省用）。 */
    List<LifeEpisode> findTop200ByProjectIdAndDeletedOrderByGameSecondStartDesc(Long projectId, Boolean deleted);

    /** 项目内情节总数（健康度统计）。 */
    long countByProjectIdAndDeleted(Long projectId, Boolean deleted);

    /** 指定类型的项目情节（里程碑/日记投影用）。 */
    List<LifeEpisode> findTop200ByProjectIdAndEventKindInAndDeletedOrderByGameSecondStartDesc(
            Long projectId, Collection<String> eventKinds, Boolean deleted);

    /** 某角色某时间窗内的情节（回溯/时间线）。 */
    List<LifeEpisode> findByProjectIdAndCharacterRefAndDeletedAndGameSecondStartBetweenOrderByGameSecondStartAsc(
            Long projectId, String characterRef, Boolean deleted, Long from, Long to);

    /** 某角色某游戏日的情节（日结用）。 */
    List<LifeEpisode> findByProjectIdAndCharacterRefAndGameDayAndDeletedOrderByGameSecondStartAsc(
            Long projectId, String characterRef, Long gameDay, Boolean deleted);

    /** 某角色情节总数（统计/容量治理）。 */
    long countByProjectIdAndCharacterRefAndDeleted(Long projectId, String characterRef, Boolean deleted);

    /** 某角色最近一条情节的结束时间（游标推进用）。 */
    @Query("SELECT MAX(e.gameSecondEnd) FROM LifeEpisode e "
            + "WHERE e.projectId = :projectId AND e.characterRef = :characterRef AND e.deleted = false")
    Long findMaxGameSecondEnd(@Param("projectId") Long projectId, @Param("characterRef") String characterRef);

    /** 到期可淡出的情节（长期未被召回且不重要）。 */
    List<LifeEpisode> findTop200ByProjectIdAndCharacterRefAndStatusAndDeletedOrderByLastRecallAtAsc(
            Long projectId, String characterRef, String status, Boolean deleted);
}
