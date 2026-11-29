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

package com.holzyn.actor.domain.item.repository;

import com.holzyn.actor.domain.item.entity.ActorItemLedger;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 物品账本仓储（设计文档 V1.2 §4.4.5）。
 *
 * <p>幂等判定只认 {@code (project_id, idempotency_key)}：唯一索引是最后一道闸门，
 * 但正常路径先用 {@link #existsByProjectIdAndIdempotencyKey} 短路，避免把
 * 约束冲突异常抛进事务（H2 会把事务标成 rollback-only）。</p>
 */
@Repository
public interface ActorItemLedgerRepository extends JpaRepository<ActorItemLedger, Long> {

    /**
     * 幂等键是否已存在。
     *
     * @param projectId      项目 ID
     * @param idempotencyKey 幂等键
     *
     * @return true=已处理过
     */
    boolean existsByProjectIdAndIdempotencyKey(Long projectId, String idempotencyKey);

    /**
     * 某项目的全部账本（按写入顺序；冒烟/对账用）。
     *
     * @param projectId 项目 ID
     *
     * @return 账本列表
     */
    List<ActorItemLedger> findByProjectIdOrderByIdAsc(Long projectId);

    /**
     * 某项目最近的账本（新→旧，可分页）。
     *
     * <p>M6 物品面板的「最近流水」：世界跑久了账本会有上万行，绝不能整表往回读。</p>
     *
     * @param projectId 项目 ID
     *
     * @param pageable  分页（第 0 页 + 每页条数）
     *
     * @return 账本列表
     */
    org.springframework.data.domain.Page<ActorItemLedger> findByProjectIdOrderByIdDesc(
            Long projectId, org.springframework.data.domain.Pageable pageable);

    /**
     * 与某持有者相关的最近账本（新→旧）。
     *
     * <p>账本没有 {@code holder_ref} 列：一次变动是「从 A 到 B」，持有者出现在任一端。
     * 所以按 {@code fromRef = holder 或 toRef = holder} 查，而不是硬加一列冗余。</p>
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者 ref
     *
     * @param pageable  分页
     *
     * @return 账本列表
     */
    @org.springframework.data.jpa.repository.Query("select l from ActorItemLedger l "
            + "where l.projectId = :projectId and (l.fromRef = :holderRef or l.toRef = :holderRef) "
            + "order by l.id desc")
    org.springframework.data.domain.Page<ActorItemLedger> findRecentByHolder(
            @org.springframework.data.repository.query.Param("projectId") Long projectId,
            @org.springframework.data.repository.query.Param("holderRef") String holderRef,
            org.springframework.data.domain.Pageable pageable);

    /**
     * 某项目的账本条数。
     *
     * @param projectId 项目 ID
     *
     * @return 条数
     */
    long countByProjectId(Long projectId);

    /**
     * 按物品汇总账本净额（P4 资源账本对账：账本侧）。
     *
     * <p>返回 {@code Object[]{itemKey, sumQtyDelta, rowCount}}。<b>口径：qtyDelta 是世界层面的净增减</b>
     * ——产出为 +qty、消耗为 −qty、转移为 0（转移是守恒的，方向由 from/to 表达）。因此
     * {@code Σ qty_delta} 应当恒等于 {@code Σ stack.quantity}，可以直接对账。</p>
     *
     * <p><b>为什么这里还要对 from/to 双非空的行做 CASE 归零</b>：V1.1.4 之前的库存实现给转移行也写了
     * {@code +qty}，存量库里这类历史行仍在；只改写入侧的话，老世界打开后照样「账实不符」。
     * 读侧按同一口径归零，历史数据与新数据一起对得上，不需要迁移脚本。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 汇总行（可能为空）
     */
    @Query("select l.itemKey, coalesce(sum(case when l.fromRef is not null and l.toRef is not null"
            + " then 0 else l.qtyDelta end), 0), count(l) from ActorItemLedger l "
            + "where l.projectId = :projectId group by l.itemKey")
    List<Object[]> netGroupByItem(@Param("projectId") Long projectId);

    /**
     * 某物品的账本净额（单个物品对账用）。
     *
     * <p><b>为什么拆成两个标量查询而不是一行两列</b>：返回 {@code Object[]} 的单行多列写法在
     * Hibernate 这里会退化成「整个结果集的数组」（{@code Object[]{Object[]{sum, count}}}），
     * 于是 {@code ((Number) row[0])} 抛 {@code ClassCastException}——P4 冒烟真实复现。
     * 标量返回没有这层歧义，多一次 count 查询换「永远不会静默错位」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键（已归一）
     *
     * @return 账本净额（无记录时 0）
     */
    @Query("select coalesce(sum(case when l.fromRef is not null and l.toRef is not null"
            + " then 0 else l.qtyDelta end), 0) from ActorItemLedger l "
            + "where l.projectId = :projectId and l.itemKey = :itemKey")
    Long netOfItem(@Param("projectId") Long projectId, @Param("itemKey") String itemKey);

    /**
     * 某物品的账本条数（单个物品对账用；与 {@link #netOfItem} 成对）。
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键（已归一）
     *
     * @return 条数（无记录时 0）
     */
    @Query("select count(l) from ActorItemLedger l "
            + "where l.projectId = :projectId and l.itemKey = :itemKey")
    long countOfItem(@Param("projectId") Long projectId, @Param("itemKey") String itemKey);

    /**
     * 某物品的流水（新→旧；P4 对账的明细面）。
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键
     *
     * @param fromGameSecond 起始游戏秒（含；{@code null}=不限）
     *
     * @param pageable 分页（第 0 页 + 每页条数）
     *
     * @return 账本行
     */
    @Query("select l from ActorItemLedger l where l.projectId = :projectId and l.itemKey = :itemKey "
            + "and (:fromGameSecond is null or l.gameSecond >= :fromGameSecond) order by l.id desc")
    List<ActorItemLedger> journal(@Param("projectId") Long projectId,
                                 @Param("itemKey") String itemKey,
                                 @Param("fromGameSecond") Long fromGameSecond,
                                 org.springframework.data.domain.Pageable pageable);
}
