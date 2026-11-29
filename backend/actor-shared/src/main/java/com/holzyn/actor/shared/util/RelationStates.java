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

/**
 * 关系状态码 ↔ 中文标签（跨模块共同词汇）。
 *
 * <p><b>为什么放进 shared</b>：这六个状态码（{@code hostile/rival/stranger/acquaintance/friend/intimate}）
 * 是<b>关系表的取值域</b>，agent（状态机、提示词）、npc（关系拓扑、关系编辑）、前端（展示）都要用同一份
 * 标签文案。B7 之前只有 agent 的 {@code RelationDynamicsService} 里有这份 map，npc 为了拿一个中文标签
 * 就 import 了 agent 的整个服务——一条纯映射表撑起一条模块边。映射抽到 shared 后两端共用一份实现，
 * 谁的展示都不会和别人的对不上。</p>
 *
 * <p><b>为什么只搬 label、不搬 stateOf</b>：{@code stateOf(affinity, trust)} 依赖
 * {@code RelationDynamicsService} 里的六个阈值常量（HOSTILE_MAX / INTIMATE_TRUST…），
 * 那是<b>关系演化算法的参数</b>，属于 agent 的策略而非词汇；搬过来会让任何阈值调整都变成
 * shared 的改动。标签是纯文案，阈值不是。</p>
 */
public final class RelationStates {

    /** 工具类禁止实例化。 */
    private RelationStates() {
    }

    /**
     * 状态码 → 中文标签（未知码原样返回，{@code null} 回退「未知」）。
     *
     * @param state 关系状态码（可空）
     *
     * @return 中文标签（永不 {@code null}）
     */
    public static String label(String state) {
        if (state == null) {
            return "未知";
        }
        return switch (state) {
            case "hostile" -> "敌对";
            case "rival" -> "对手";
            case "stranger" -> "陌生";
            case "acquaintance" -> "相识";
            case "friend" -> "朋友";
            case "intimate" -> "亲密";
            default -> state;
        };
    }
}
