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
 * 世界演化场景（{@code actor_scene}）的一条只读投影（P54）。
 *
 * <p><b>为什么只有四个字段</b>：消费方（角色扮演的选角与场景背景组装）只读「这是哪」
 * 「叫什么」「什么样」「背景设定是什么」。场景表还有启用标记、排序、创建时间等列，
 * 那些是 world 的调度口径，不该出现在扮演层的契约里。</p>
 *
 * @param id 场景行主键
 *
 * @param name 场景名（可空）
 *
 * @param description 一句话描述（可空）
 *
 * @param background 场景背景设定（可空）
 */
public record WorldSceneView(Long id, String name, String description, String background) {
}
