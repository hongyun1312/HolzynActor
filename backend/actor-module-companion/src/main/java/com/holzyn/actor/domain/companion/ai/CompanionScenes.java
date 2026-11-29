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

package com.holzyn.actor.domain.companion.ai;

/**
 * 陪伴域的场景码（提示词登记、用量记账、链路留痕共用一套标识）。
 *
 * <p><b>为什么场景码要集中</b>：同一个场景在四处出现——{@code PromptSpecRegistry} 的登记、
 * 提示词目录（{@code prompts/<code>/}）、模板取温度的查表、用量记账的行。任何一处拼错都不会编译失败，
 * 只会表现为"温度退回默认""读不到提示词"或"用量记到别的场景"，而这几种症状都不会有人主动去看。</p>
 */
public final class CompanionScenes {

    /** 对话（她在回你的话）。 */
    public static final String CHAT = "companion_chat";

    /** 心情判定（聊完之后她心里怎么变）。 */
    public static final String MOOD = "companion_mood";

    /** 日记（睡前把今天过一遍）。 */
    public static final String DIARY = "companion_diary";

    /** 自己的时间（她看到什么、想到什么）。 */
    public static final String NOTE = "companion_note";

    /** 上下文压缩（把更早的一段对话压成一段提要，替代原文继续留在上下文里）。 */
    public static final String COMPRESS = "companion_compress";

    private CompanionScenes() {
    }
}
