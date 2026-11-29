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

package com.holzyn.actor.shared.util;

import java.util.Locale;

/**
 * 地名词汇判定（店铺 / 聚落 / 「有买卖的地方」）。
 *
 * <p><b>为什么在 shared</b>：这三条判定原先住在 {@code item} 的 {@code ProvisionKit} 里，
 * 但它们的读者不止物品域——npc 的生理需求要把「去集市」说成「去买些吃食」，否则裁决器看见
 * 「用餐」就不会走交易，人到了集市也只是站着。 之前 npc 为这一个布尔值 import 了
 * item 的整段供给规则（一条 {@code npc -> item} 边）。地名词汇是<b>世界常识</b>，
 * 不是某个模块的策略，所以放这里，由两端共用一份实现。</p>
 *
 * <p><b>刻意保持「纯字符串」</b>：不查地点表、不看配置——同一段地名在任何模块、任何时刻
 * 都得到同一答案，这样「他到底去不去买东西」不会随装配状态漂移。</p>
 */
public final class PlaceKinds {

    /** 聚落后缀（判定「名字本身就是一个聚落」时用 endsWith）。 */
    private static final String[] SETTLEMENT_SUFFIXES = {"镇", "城", "村", "街", "巷", "关", "寨"};

    /** 工具类禁止实例化。 */
    private PlaceKinds() {
    }

    /**
     * 是否「有买卖的地方」：像店铺，或者本身就是聚落。
     *
     * <p><b>为什么聚落也算</b>：真跑一测就发现，地图生成常常只给「青溪村 / 临溪镇」两个地点，
     * 一个「铺/集市」都没有——只按 {@link #isShopLike} 判定的话，全镇唯一有柜台的地方
     * （聚落本身）在感知里完全不存在：没有【此处的货】、没有「买卖」可做，模型永远不会去买东西。</p>
     *
     * @param locationName 地点名（可空）
     *
     * @return true=可能是买卖发生的地方
     */
    public static boolean isMarketLike(String locationName) {
        return isShopLike(locationName) || isSettlementCore(locationName);
    }

    /**
     * 是否「本身就是聚落」（名字<b>以</b>聚落后缀结尾）。
     *
     * <p><b>为什么用 endsWith 而不是 contains</b>：包含匹配会把「镇口水井」「村口茅房」也算成聚落
     * ——一口井不是集市。只有以镇/城/村/街/巷/关/寨<b>结尾</b>的名字，才是「这个地方本身」。</p>
     *
     * @param locationName 地点名（可空）
     *
     * @return true=名字以聚落后缀结尾
     */
    public static boolean isSettlementCore(String locationName) {
        if (locationName == null) {
            return false;
        }
        String n = locationName.trim();
        if (n.isEmpty()) {
            return false;
        }
        for (String suffix : SETTLEMENT_SUFFIXES) {
            if (n.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否「像店铺的地方」：集市/铺/店/摊/仓/栈/行/坊。
     *
     * <p>刻意不把「广场」「祠堂」算进来——那里没有柜台，凭空铺货会让「货架」这个概念失去意义。
     * 单字只收专指店铺的字：「市/行/作」会把「城市广场」「人行道」「工作间」也判成店铺。</p>
     *
     * @param locationName 地点名（可空）
     *
     * @return true=像店铺
     */
    public static boolean isShopLike(String locationName) {
        if (locationName == null || locationName.isBlank()) {
            return false;
        }
        return containsAny(locationName, "集市", "市集", "铺", "店", "摊", "仓", "栈",
                "商行", "柜", "作坊", "工坊", "布庄", "钱庄", "茶庄", "饭庄");
    }

    /** 任一关键词命中（大小写不敏感；空关键词忽略）。 */
    private static boolean containsAny(String text, String... needles) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (needle != null && !needle.isEmpty() && lower.contains(needle.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
