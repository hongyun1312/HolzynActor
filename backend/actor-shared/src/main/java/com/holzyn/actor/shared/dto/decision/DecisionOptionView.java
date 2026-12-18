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
 * 判定层的一个单选题选项（{@link com.holzyn.actor.shared.port.decision.DecisionGatePort}）。
 *
 * <p><b>为什么不用 {@code Map<String,String>}</b>：契约签名禁则（V1.2.0 §5.2）不允许
 * {@code Map} 出现在签名里；而这里的候选项本来就是「有序的键值对序列」——顺序决定提示词里的
 * 编号，{@code HashMap} 的迭代序不是承诺，用过一次就会让同一次判定的 prompt 不可复现。</p>
 *
 * @param key 选项键（选中后回传的就是它）
 *
 * @param text 选项描述（写进提示词的人类可读文本）
 */
public record DecisionOptionView(
        String key,
        String text) {
}
