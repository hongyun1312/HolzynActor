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

package com.holzyn.actor.domain.world.vo;

import java.util.List;

/**
 * 单个物品的资源对账报告（P4「粮食流水对账」的读模型）。
 *
 * <p><b>它回答三个问题</b>：</p>
 * <ol>
 *   <li><b>账实相符吗</b>：{@code stackTotal - ledgerNet} 是否为 0（每一行栈变化都写了账）；</li>
 *   <li><b>每一笔有来处吗</b>：物资类流水（{@code consume}/{@code trade}/{@code craft}…）是否带
 *       幂等键——{@code plan:{id}:op:{i}} 或 {@code dialog:{id}:op:{i}}，空键意味着有人绕过了效果链路；</li>
 *   <li><b>来处的结论落了吗</b>：计划归因的流水，其计划行是否存在、{@code verdict} 是否已写
 *       （P4 之前失败路径由角色侧写结论，这里是最容易漏的一环）。</li>
 * </ol>
 *
 * <p><b>为什么 {@code balanced} 不只看数量</b>：数量相符但归因不全的账，是「结果对、过程不可解释」——
 * 世界一旦分叉就再也查不出是哪一步错的。所以归因问题也计入 {@code balanced=false}。</p>
 *
 * <p><b>为什么带 {@code buckets}</b>：只报净额无法区分「一分没动」与「进十袋出十袋」。
 * 按原因分桶（产出/转入/转出/消耗/腐坏）才能看出粮食这条链是不是真的在流。</p>
 *
 * @param itemKey 物品键（已归一）
 *
 * @param balanced 是否完全对得上（数量 + 归因 + 计划结论）
 *
 * @param stackTotal 持有栈总量
 *
 * @param ledgerNet 账本净额
 *
 * @param delta 差额（非 0 即账实不符）
 *
 * @param rows 账本条数
 *
 * @param journalRows 本次实际读取的流水条数（{@code < rows} 说明窗口不完整）
 *
 * @param journalSum 本次窗口的净额之和（窗口完整时应等于 {@code ledgerNet}）
 *
 * @param planAttributed 可归因到计划的流水条数
 *
 * @param unattributed 物资类但没有任何幂等键的流水条数
 *
 * @param orphanPlan 计划已不存在的归因条数
 *
 * @param planWithoutVerdict 计划存在但结论未落的条数
 *
 * @param buckets 按原因分桶的流水
 *
 * @param problems 人类可读的问题清单（空列表=没有问题）
 */
public record ResourceReconcileReport(
        String itemKey,
        boolean balanced,
        long stackTotal,
        long ledgerNet,
        long delta,
        int rows,
        int journalRows,
        long journalSum,
        int planAttributed,
        int unattributed,
        int orphanPlan,
        int planWithoutVerdict,
        List<ResourceBucket> buckets,
        List<String> problems
) {

    /**
     * 按原因分桶的流水汇总。
     *
     * @param reason 原因（{@code initial}/{@code craft}/{@code trade}/{@code consume}/{@code decay}…）
     *
     * @param qtyDelta 该原因的净额（消耗/腐坏为负）
     *
     * @param rows 该原因的条数
     */
    public record ResourceBucket(String reason, long qtyDelta, int rows) {
    }
}
