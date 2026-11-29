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

package com.holzyn.actor.domain.character.service;

import java.util.Locale;

/**
 * 关系类型的展示归一（D3：消除「亲密的陌生人」）。
 *
 * <p><b>问题</b>：{@code actor_character_relation} 有两列各写各的——
 * {@code relation_type} 是自由文本（世界生成/关系识别时的类型，如「师徒」「宗亲」，
 * 缺失时落「未知关系」），{@code relation_state} 是状态机枚举
 * （{@code stranger/acquaintance/friend/intimate/rival/hostile}，由好感/信任算出）。
 * 世界 A 实测 48 条「未知关系 + intimate」：类型列说不知道，状态列说很亲近，
 * 页面上并排渲染就成了「亲密的陌生人」。</p>
 *
 * <p><b>为什么在<b>读</b>侧归一而不是改库</b>：类型缺失是<b>事实</b>（生成期确实没给），
 * 把「未知关系」改写成「关系亲近」再落库，等于让类型列去追状态列——状态一漂移，
 * 类型列就变成陈旧标签，矛盾只会换个地方出现。读侧按当前状态派生，两条永远一致，
 * 而且原始值仍留在库里可审计。</p>
 *
 * <p><b>为什么措辞不直接用状态标签</b>：状态已经单独一列展示（「亲密」），类型列再写一个
 * 「亲密」会变成两遍同一个词；「关系亲近 / 交好 / 有嫌隙」是关系性质的描述，与状态标签互补。</p>
 */
public final class RelationTypes {

    /** 类型列的「没写」哨兵值集合（历史数据 + 早期兜底值） */
    private static final String[] UNSPECIFIED = {"未知关系", "未知", "未标注", "未注明", "?"};

    private RelationTypes() {
    }

    /**
     * 关系类型展示值：有真实类型就原样返回，没写则按当前状态派生一个说得通的类型。
     *
     * @param type 关系类型原始值（可空）
     *
     * @param state 关系状态键（{@code intimate} 等；可空）
     *
     * @return 展示用类型（非空）
     */
    public static String display(String type, String state) {
        String t = type == null ? "" : type.trim();
        if (!t.isEmpty() && !isUnspecified(t)) {
            return t;
        }
        String derived = fromState(state);
        if (derived != null) {
            return derived;
        }
        return t.isEmpty() ? "未知关系" : t;
    }

    /**
     * 状态 → 关系性质（未识别状态返回 {@code null}，由调用方决定兜底）。
     *
     * @param state 关系状态键
     *
     * @return 关系性质文案；未识别时 {@code null}
     */
    public static String fromState(String state) {
        String s = state == null ? "" : state.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "intimate" -> "关系亲近";
            case "friend" -> "交好";
            case "acquaintance" -> "相识";
            case "stranger" -> "尚无往来";
            case "rival" -> "暗中较劲";
            case "hostile" -> "有嫌隙";
            default -> null;
        };
    }

    /** 是否属于「没写类型」的哨兵值。 */
    public static boolean isUnspecified(String type) {
        if (type == null || type.isBlank()) {
            return true;
        }
        String t = type.trim();
        for (String s : UNSPECIFIED) {
            if (s.equals(t)) {
                return true;
            }
        }
        return false;
    }
}
