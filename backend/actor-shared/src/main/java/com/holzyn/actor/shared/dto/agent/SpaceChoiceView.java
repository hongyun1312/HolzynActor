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

package com.holzyn.actor.shared.dto.agent;

/**
 * 空间候选判定选中的一项（{@link com.holzyn.actor.shared.port.agent.SpaceDecisionPort}）。
 *
 * <p><b>为什么把「通用项」与「空间项」放在同一张视图里</b>：判定结果可能是空间文档里的
 * {@code possible_actions}（有动作文本与目标地点），也可能是程序化注入的通用项（{@code rest} /
 * {@code chat}，动作文本由调用方按需求-地点匹配补）。两种情况都只有一个 {@code key} 是必需的，
 * 因此用 {@link #generic()} 告诉调用方「这条要不要再翻译一次」。</p>
 *
 * @param key 候选键（{@code possible_actions[].key} 或通用项键）
 *
 * @param action 动作文本（通用项为 {@code null}）
 *
 * @param target 目标地点名（无目标为 {@code null}）
 *
 * @param generic true=通用项，调用方需按需求补动作文本
 */
public record SpaceChoiceView(
        String key,
        String action,
        String target,
        boolean generic) {
}
