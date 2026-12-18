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

package com.holzyn.actor.shared.port.item;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 库存事实同步契约（P40）。
 *
 * <p><b>它同步的是什么</b>：物品一变，地点上的 {@code stock:* 世界事实}要跟着重写，
 * 让「这家铺子还剩几件」被旁人看见（M×I 对接）。写的是<b>世界侧</b>的事实表，
 * 由物品域在物品变更之后回调。</p>
 *
 * <p><b>为什么还要端口而不是直接调 {@code ItemStockFacts}</b>：{@code ItemStockFacts}
 * 现在住在 {@code domain.item.fact}，但它写的是 {@code actor_world_fact}——表所有权在 world。
 * 在 这一批里 world 是调用方，直接 import 它会让 {@code world -> item} 这条边留着；
 * 端口把「谁实现」与「谁调用」解耦，等 item 构件真正搬位时再决定实现放哪。</p>
 *
 * <p><b>为什么是三个方法而不是一个 {@code sync(scope)}</b>：三种范围的语义不同——
 * 单持有者、交易双方、整仓。合成一个枚举参数会让调用方每次都要拼 scope，
 * 而拼错的后果是「只同步了一半的库」。三个具名方法没有歧义。</p>
 *
 * <p><b>失败口径</b>：实现必须吞掉异常（同步失败不影响物品变更本身，只记日志）。
 * 这是原实现的既定行为：库存事实是「让人看见」，不是账本。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；world 效果结算后刷新 stock:* 事实的唯一入口")
public interface ItemStockPort {

    /**
     * 同步某个持有者的某件物品余量。
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用（只有 {@code loc:} 前缀会真正同步）
     *
     * @param itemKey 物品键
     *
     * @param gameSecond 游戏秒
     */
    void syncHolder(Long projectId, String holderRef, String itemKey, long gameSecond);

    /**
     * 同步交易双方的同一件物品余量。
     *
     * @param projectId 项目 ID
     *
     * @param fromRef 出货方
     *
     * @param toRef 收货方
     *
     * @param itemKey 物品键
     *
     * @param gameSecond 游戏秒
     */
    void syncPair(Long projectId, String fromRef, String toRef, String itemKey, long gameSecond);

    /**
     * 同步某个持有者的全部物品余量。
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用（只有 {@code loc:} 前缀会真正同步）
     *
     * @param gameSecond 游戏秒
     */
    void syncAll(Long projectId, String holderRef, long gameSecond);
}
