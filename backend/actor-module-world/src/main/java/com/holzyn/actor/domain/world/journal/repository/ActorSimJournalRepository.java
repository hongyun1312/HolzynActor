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

package com.holzyn.actor.domain.world.journal.repository;

import com.holzyn.actor.domain.world.journal.entity.ActorSimJournal;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 账本仓储（R4a-A3）。
 *
 * <p><b>为什么只有读查询 + 保留删除，没有「按条件更新」</b>：账本是追加式的，一行落下就不改。
 * 一旦出现 {@code save} 一个已存在的行（改状态、补字段），「回放能重现当时的事实」这个前提
 * 就失效了——回放读到的是后来改过的样子。写入唯一入口见 {@code EventJournalService#append}。</p>
 *
 * <p><b>为什么方法数比施工图说的「三个」多</b>：施工图列的三条查询（时间窗分页 / count / 按世界删）
 * 撑不起三件必须做的事——①水位要 {@code min}/{@code max}（{@code count} 给不出来）；
 * ②单世界超限要削最旧 10%（要按 {@code (game_second, id)} 取前 N 行）；
 * ③容器每日维护拿不到 {@code projectId}（它只知道「当前挂载的世界」），删除只能按
 * {@code created_at} 走，且要自己发现表里有哪些世界。三条各自都只做一件事，
 * 拼成通用查询反而会让「这个仓储能干什么」说不清。</p>
 */
public interface ActorSimJournalRepository extends JpaRepository<ActorSimJournal, Long> {

    /**
     * 回放主查询：按时间窗取行，{@code (game_second, id)} 升序。
     *
     * <p><b>为什么必须带 {@code Pageable}</b>：{@code limit} 是调用方给的（上限由服务钳制），
     * 而「取前 N 行」在 SQL 层做才不会被「先拉全表再截断」拖垮。</p>
     *
     * @param projectId 项目 ID
     *
     * @param fromGameSecond 起始游戏秒（含）
     *
     * @param toGameSecond 结束游戏秒（含）
     *
     * @param pageable 分页参数（只取 size，不看 page）
     *
     * @return 账本行（升序）
     */
    List<ActorSimJournal> findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
            Long projectId, Long fromGameSecond, Long toGameSecond, Pageable pageable);

    /**
     * 某世界的账本行数（水位与「是否超限」的唯一判据）。
     *
     * @param projectId 项目 ID
     *
     * @return 行数
     */
    long countByProjectId(Long projectId);

    /**
     * 某世界最早的一行（水位下界）。
     *
     * @param projectId 项目 ID
     *
     * @return 最早一行；空账本为空
     */
    Optional<ActorSimJournal> findFirstByProjectIdOrderByGameSecondAscIdAsc(Long projectId);

    /**
     * 某世界最晚的一行（水位上界）。
     *
     * @param projectId 项目 ID
     *
     * @return 最晚一行；空账本为空
     */
    Optional<ActorSimJournal> findFirstByProjectIdOrderByGameSecondDescIdDesc(Long projectId);

    /**
     * 某世界最旧的 N 行（超限削峰用；与回放同序，削掉的正是「回放最早看到的那批」）。
     *
     * @param projectId 项目 ID
     *
     * @param pageable 分页参数（只取 size）
     *
     * @return 最旧的行（升序）
     */
    List<ActorSimJournal> findByProjectIdOrderByGameSecondAscIdAsc(Long projectId, Pageable pageable);

    /**
     * 删除某时刻之前落账的行（保留策略；<b>不按 {@code projectId} 过滤</b>）。
     *
     * <p><b>为什么不带 {@code projectId}</b>：账本住在世界库（一世界一 {@code .mv.db}），
     * 当前挂载的世界库里的行都属于这个世界；而每日维护的调用方是容器，它只知道
     * 「世界挂上了」，并不知道（也不该猜）项目 ID。带 projectId 会逼容器去问「现在是哪个世界」，
     * 那是把数据路由的知识塞进容器。</p>
     *
     * @param cutoff 截止真实时刻（早于它的行被删）
     *
     * @return 删除行数
     */
    @Modifying
    @Query("delete from ActorSimJournal j where j.createdAt < :cutoff")
    int deleteCreatedBefore(@Param("cutoff") LocalDateTime cutoff);

    /**
     * 账本里出现过的世界 ID（每日削峰要知道「给谁削」）。
     *
     * <p>正常形态下一个世界库只有一行，但历史/搬迁库里可能有多行；发现列表而不是假设单值，
     * 才不会让「多出来的那个世界」永远不削峰。</p>
     *
     * @return 项目 ID 列表（永不 {@code null}）
     */
    @Query("select distinct j.projectId from ActorSimJournal j")
    List<Long> distinctProjectIds();
}
