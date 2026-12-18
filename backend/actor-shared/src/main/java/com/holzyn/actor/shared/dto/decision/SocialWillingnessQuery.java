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

package com.holzyn.actor.shared.dto.decision;

/**
 * 批量社交意愿判定的一项输入（新增）。
 *
 * <p><b>为什么是「键 + 三项情境」而不是一张 Map</b>：契约面不收 {@code Map}（键的语义与顺序
 * 都会随调用方变化），改成列表后结果按 {@code key} 对回原成员即可；调用方仍可先用 Map 组装，
 * 再摊平成列表——那一步留在调用方，不让契约承担字典语义。</p>
 *
 * @param key 调用方键（成员引用/任意可对回原集合的标识）
 *
 * @param characterId 角色 ID（trace/用量归属；可空）
 *
 * @param npcName 角色名（升级重问上下文；可空）
 *
 * @param stateText 情境文本（当前行动/身体与情绪/对方是谁与关系/场合）
 */
public record SocialWillingnessQuery(String key, Long characterId, String npcName, String stateText) {
}
