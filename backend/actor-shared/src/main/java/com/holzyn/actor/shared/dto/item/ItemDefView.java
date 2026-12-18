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

package com.holzyn.actor.shared.dto.item;

/**
 * 物品定义只读视图（P18 {@code ItemQueryPort.defOf} 的返回）。
 *
 * <p><b>为什么单独一个视图而不是复用 {@link ItemView}</b>：{@code ItemView} 是「某一堆东西」
 * （带数量/品质/耐久），定义是「这类东西是什么」（堆叠上限/基准价/腐坏时长/装备槽）。
 * 两者字段交集只有名称与分类，合成一个 record 会让调用方分不清「数量 0」是没货还是没有这一堆。</p>
 *
 * @param itemKey    物品键（已归一：小写、空白折叠）
 *
 * @param name       展示名
 *
 * @param category   分类（food / weapon / tool / material …）
 *
 * @param stackMax   单堆上限
 *
 * @param basePrice  基准价（0=不定价）
 *
 * @param decayHours 腐坏时长（小时；null=不腐坏）
 *
 * @param equipSlot  装备槽（null=不可装备）
 */
public record ItemDefView(
        String itemKey,
        String name,
        String category,
        int stackMax,
        int basePrice,
        Integer decayHours,
        String equipSlot) {
}
