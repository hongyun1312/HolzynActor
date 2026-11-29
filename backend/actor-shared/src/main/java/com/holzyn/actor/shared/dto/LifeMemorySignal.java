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

package com.holzyn.actor.shared.dto;

import java.util.List;

/**
 * 记忆信号：一次回忆在当前情境下留下的结构化痕迹。
 *
 * <p><b>它解决什么</b>：只给一段提示词文本，消费方只能"把记忆塞进 prompt"，无法据此调整语气、
 * 决策或主动行为。本视图把"这次想起了多少、有多激动、还有几件没了的事、谁最该在意、确信度
 * 分布如何"拆成可读字段，供对话/决策/主动性按需取用。</p>
 *
 * <p><b>为什么只有这些字段</b>：每个字段都必须有真实消费方或真实评测口径；没有调用方的字段
 * 不进契约（否则就是给未来猜需求）。{@code recalledEpisodeIds} 只用于调试与 A/B 证据，
 * 不参与业务判断。</p>
 *
 * @param arousal 回忆唤醒度 0~1（越高，语气/动作越容易被带动）
 *
 * @param valence 回忆情绪价 -1~1（负=想起不痛快的事）
 *
 * @param unresolvedCount 当前挂着的未完成事项数
 *
 * @param topOpenLoop 最该提起的一条未完成事项（可空）
 *
 * @param salientPeople 此刻最该在意的人物引用（可空）
 *
 * @param recalledEpisodeIds 本次实际召回到的情节 ID（调试/评测用）
 *
 * @param clearCount 确信度"记得清"的条数
 *
 * @param vagueCount 确信度"大概记得"的条数
 *
 * @param barelyCount 确信度"只记得有这么回事/记不清"的条数
 */
public record LifeMemorySignal(
        double arousal,
        double valence,
        int unresolvedCount,
        String topOpenLoop,
        List<String> salientPeople,
        List<Long> recalledEpisodeIds,
        int clearCount,
        int vagueCount,
        int barelyCount) {

    /**
     * 空信号：内存未启用/无命中时使用，避免调用方判空。
     *
     * @return 全零信号（列表为空，永不为 {@code null}）
     */
    public static LifeMemorySignal empty() {
        return new LifeMemorySignal(0, 0, 0, null, List.of(), List.of(), 0, 0, 0);
    }
}
