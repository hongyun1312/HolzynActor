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
 * 选择题分布里的一个候选权重（P116）。
 *
 * <p>概率之和不必为 1：判定层会先做「可接受集交集」再归一化。把这个归一化留给调用方，
 * 是因为<b>可接受集只有调用方知道</b>（哪些候选被程序化事实否掉了）。</p>
 *
 * @param key 候选项键
 *
 * @param weight 权重/概率（&gt;0 才有意义）
 */
public record DecisionWeightView(String key, double weight) {
}
