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

package com.holzyn.actor.domain.companion.rhythm;

/**
 * 一次陪伴回复被拆成的发送单元。
 *
 * <p><b>为什么分段与独白要分开</b>：分段是「要发出去的话」（界面上一条条出现），独白是「心里想的
 * 但不发出去」（只有她自己知道）。把两者混在一个字符串列表里，就必须在每个消费点重新判断哪条是心里话——
 * 而判断依据（括号里的「独白：」）恰恰是模型最不稳定的一部分。</p>
 *
 * <p><b>为什么 {@code silent} 是独立标志而不是「空列表」</b>：空列表也可能是一次失败的生成。
 * 「她决定不回」与「她没生成出内容」在界面上是两种完全不同的结果：前者该显示「已读」，
 * 后者该提示重试。</p>
 *
 * @param segments 要按顺序发出的分段（非空列表；{@code silent} 时为空）
 *
 * @param thoughts 独白（不发出，仅记录）
 *
 * @param silent 这次是否选择不回
 */
public record CompanionReply(java.util.List<String> segments, java.util.List<String> thoughts, boolean silent) {

    public CompanionReply {
        segments = segments == null ? java.util.List.of() : java.util.List.copyOf(segments);
        thoughts = thoughts == null ? java.util.List.of() : java.util.List.copyOf(thoughts);
    }

    /** 是否没有任何可发送内容（含「选择不回」）。 */
    public boolean isEmpty() {
        return segments.isEmpty();
    }

    /** 所有分段拼成的一段完整正文（落库正文用）。 */
    public String joined() {
        return String.join("\n", segments);
    }
}
