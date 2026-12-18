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
 * 一处制作设施（裁决层解析「这儿能不能打铁」的结果）。
 *
 * <p><b>为什么不是世界事实实体</b>：设施在世界侧本来就是一条 {@code ActorWorldFact}，
 * 但那是个 JPA 实体，把实体递给 world 之外的模块等于把「世界事实的表结构」变成公共契约。
 * 裁决层只用四个字段：它的键（写进效果草稿的 {@code facilityRef}）、它所在的地点 ID、
 * 给人看的名字、以及<b>已解析好</b>的设施类型。</p>
 *
 * <p><b>为什么 {@code facilityType} 是解析结果而不是原始 {@code attributesJson}」</b>：
 * 从 JSON 里认「type / facilityType / kind」是物品域的知识（{@code CraftFacilities}），
 * 解析规则只能有一份。把原始 JSON 交出去，等于允许第二个模块自己再认一遍。</p>
 *
 * @param factKey 事实键（形如 {@code fact:facility:loc:12}）
 *
 * @param locationId 设施所在地点 ID（可空：设施由行动者当前位置命中时为该地点 ID）
 *
 * @param name 设施名（可空，回落到地点名）
 *
 * @param facilityType 已解析的设施类型（如 {@code 铁匠炉}；可空=属性里没写）
 */
public record CraftFacilityView(
        String factKey,
        Long locationId,
        String name,
        String facilityType
) {
}
