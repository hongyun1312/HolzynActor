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

package com.holzyn.actor.shared.dto.world;

/**
 * 世界事件查询条件（剩余次批；{@link com.holzyn.actor.shared.port.world.WorldEventQueryPort} 的入参）。
 *
 * <p><b>谁组装</b>：感知（角色视角可见事件）、时间线、前端事件列表、调试事件流、宏观/成长侧的
 * 「最近事件」扫描。<b>谁消费</b>：{@code world} 插件的事件查询实现。</p>
 *
 * <p><b>为什么把过滤条件收成一个 record 而不是给端口开七个重载</b>：过滤条件是<b>组合</b>使用的
 * （类别 × 来源 × 地点 × 角色视角 × 时间窗），七个重载只能覆盖少数组合；而 {@code Map} 在契约层被禁。
 * 一个 record 让「查什么」在调用点一眼可见，也让实现只写一遍过滤逻辑。</p>
 *
 * <p><b>为什么 {@code limit} 是 {@code int} 而不是 {@code Integer}</b>：条数没有「不限制」的语义——
 * 事件表按项目滚动保留，不设上限的查询会随项目时长线性变慢。{@code 0} 或负数由实现按默认值处理，
 * 调用方不需要表达「全部」。</p>
 *
 * @param kind 类别过滤（{@code action}/{@code world}/{@code fact}…，可空=不过滤）
 *
 * @param source 来源过滤（可空=不过滤）
 *
 * @param locationId 地点过滤（可空=不过滤；带角色视角时仅作为「同地点在场」判据）
 *
 * @param characterRef 角色视角（{@code special:{id}} / {@code crowd:{id}}，可空=不按可见性过滤）
 *
 * @param fromGameHour 起始游戏小时（含，可空）
 *
 * @param toGameHour 结束游戏小时（含，可空）
 *
 * @param limit 条数上限（≤0 由实现取默认值）
 */
public record WorldEventQuery(
        String kind,
        String source,
        Long locationId,
        String characterRef,
        Long fromGameHour,
        Long toGameHour,
        int limit
) {

    /**
     * 最近 N 条（无任何过滤）。
     *
     * @param limit 条数上限
     *
     * @return 查询条件
     */
    public static WorldEventQuery recent(int limit) {
        return new WorldEventQuery(null, null, null, null, null, null, limit);
    }

    /**
     * 角色视角可见事件（可见性过滤 + 可选地点/起始时间）。
     *
     * @param characterRef 角色 ref
     *
     * @param locationId 角色所在地点（可空）
     *
     * @param sinceGameHour 起始游戏小时（可空）
     *
     * @param limit 条数上限
     *
     * @return 查询条件
     */
    public static WorldEventQuery forCharacter(String characterRef, Long locationId, Long sinceGameHour, int limit) {
        return new WorldEventQuery(null, null, locationId, characterRef, sinceGameHour, null, limit);
    }

    /**
     * 游戏时间窗内的事件（含两端；{@code null} 表示该端不限制）。
     *
     * @param fromGameHour 起始游戏小时（可空）
     *
     * @param toGameHour 结束游戏小时（可空）
     *
     * @param limit 条数上限
     *
     * @return 查询条件
     */
    public static WorldEventQuery window(Long fromGameHour, Long toGameHour, int limit) {
        return new WorldEventQuery(null, null, null, null, fromGameHour, toGameHour, limit);
    }
}
