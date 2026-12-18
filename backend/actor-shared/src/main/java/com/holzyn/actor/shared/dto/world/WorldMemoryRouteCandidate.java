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
 * 记忆抽取结果里「该进世界记忆」的一条候选（P52 路由输入）。
 *
 * <p><b>为什么是 record 而不是复用世界的 {@code WorldMemoryService.RouteCandidate}</b>：
 * 后者是 world 内部模型的嵌套类型，跨模块引用它等于把世界记忆的实现细节写进记忆模块的
 * import 表——正是 要清掉的那类耦合。</p>
 *
 * <p><b>为什么只有三个字段</b>：路由判定只看「是什么类型的事」「说了什么」「有多重要」。
 * 角色、地点、时间这些上下文由提供方（世界记忆）自己按项目与当前游戏日补齐——
 * 调用方（记忆抽取）没有这些权威数据，传进来只会是猜的。</p>
 *
 * @param kind 记忆类型（{@code event} 事件类 → 编年史；{@code state} 状态类 → 实体状态表）
 *
 * @param content 内容文本
 *
 * @param importance 重要度（1~5）
 */
public record WorldMemoryRouteCandidate(String kind, String content, int importance) {
}
