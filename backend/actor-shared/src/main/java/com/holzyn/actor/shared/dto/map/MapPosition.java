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

package com.holzyn.actor.shared.dto.map;

/**
 * 角色在沙盘上的位置快照（{@link com.holzyn.actor.shared.port.map.MapQueryPort#positionOf}）。
 *
 * <p>字段来自 {@code actor_sandbox_state}，但<b>刻意少了</b> {@code thoughtText} /
 * {@code thoughtSource}：那是 agent 的内心独白，写进位置契约会被 unity / world 读到，
 * 等于把「角色在想什么」泄露给不该知道的模块。</p>
 *
 * <p>{@code gameSecond} 是「这个位置对应哪个世界时刻」——没有它，位置只是一张不知道什么时候的照片，
 * 跨模块比对（Map × Unity × 事件）时无法判断谁更新。</p>
 *
 * @param characterRef 角色引用
 * @param x 沙盘 X（格）
 * @param y 高度（当前实现恒 0，保留以对齐 Unity 的 Vector3）
 * @param z 沙盘 Z（格）
 * @param heading 朝向（弧度）
 * @param moveState 移动状态（{@code idle} / {@code walking} / {@code running} …）
 * @param actionText 当前动作的文字描述（可空）
 * @param gameSecond 该位置对应的世界时刻（游戏秒）
 */
public record MapPosition(
        String characterRef,
        double x,
        double y,
        double z,
        double heading,
        String moveState,
        String actionText,
        long gameSecond) {
}
