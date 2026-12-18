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
 * 玩家背包里的一格物品。
 *
 * <p><b>为什么用 {@link #defKey()} 而不是物品表主键</b>：玩家背包是世界的轻量附属物，
 * 它不依赖完整的物品域（那一域可能整体关闭）。{@code defKey} 是"这是什么东西"的语义标识，
 * 两种存在形态都能用它——物品域开着时由那边解析出名称与图标，关着时至少还能显示标识。</p>
 *
 * @param defKey 物品定义键（如 {@code bread}）
 *
 * @param quantity 数量（≥1）
 *
 * @param note 附注（可空；如"捡到的""某人给的"）
 */
public record PlayerItemView(String defKey, int quantity, String note) {
}
