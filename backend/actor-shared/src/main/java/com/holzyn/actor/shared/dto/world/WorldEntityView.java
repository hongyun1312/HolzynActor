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
 * 世界实体（{@code actor_world_entity}）的一条只读投影（P51）。
 *
 * <p><b>为什么只给四个字段</b>：形状是从实测消费点倒推的，不是照着实体类抄的。agent 侧
 * （上下文注入、时间性审计）只用到「这是谁/什么东西」（{@code name} + {@code entityKey}）、
 * 「现在还成立吗」（{@code validToGameDay}）、「状态文本说了什么」（{@code currentState}）。
 * 把实体的 20 多个列全搬过来，等于把 world 的表结构变成公共契约——那是 之后也不该发生的事。</p>
 *
 * <p><b>为什么 {@code validToGameDay} 是可空 {@code Long} 而不是 0 或 -1</b>：{@code null}
 * 在这张表里的语义是「仍然有效，没有失效日」（开放区间）。用 0 当哨兵会让「第 0 日失效」
 * 与「永不失效」在调用方看起来一样，而这两者在时间性审计里是完全相反的结论。</p>
 *
 * <p><b>为什么带 {@code entityKey} 而不是只给 {@code name}</b>：{@code entityKey} 是稳定标识
 * （{@code location:南溪茶馆} / {@code person:陈伯}），{@code name} 会随版本变化。审计要判断
 * 「引用的是不是同一实体」，只能靠 key。</p>
 *
 * @param id 实体行主键
 *
 * @param entityKey 稳定标识（如 {@code location:xxx} / {@code person:xxx}；可空）
 *
 * @param name 名称（可空）
 *
 * @param currentState 当前状态文本（可空；语义由 world 解释，如「关闭」「停业」）
 *
 * @param validToGameDay 失效游戏日（{@code null}=仍然有效）
 */
public record WorldEntityView(long id, String entityKey, String name,
                              String currentState, Long validToGameDay) {
}
