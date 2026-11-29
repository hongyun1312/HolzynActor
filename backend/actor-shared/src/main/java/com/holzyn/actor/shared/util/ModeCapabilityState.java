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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 一项能力在某个模式下的可用性（三态）。
 *
 * <p><b>为什么不是 {@code boolean}</b>：能力矩阵里的「◇」是第三种状态——<b>先切模式才可用</b>
 * （如世界模式下想「深度对谈」，要先切到聊天模式；聊天模式下想「看到世界事件」，要先切回世界模式）。
 * 折成布尔后，前端只有两个选择：当成可用（点了没反应，或打到后端 403）或当成不可用（入口直接消失，
 * 用户不知道「切一下就能用」）。三态把「为什么不能点」变成可展示的信息，也让后端拒绝时能给出一致原因。</p>
 *
 * <p><b>它只描述能力，不描述模式</b>：模式本身由 {@link OperatingMode} 表达。一个模式可以同时提供
 * 若干 {@link #AVAILABLE} 能力、若干 {@link #SWITCH_REQUIRED} 能力；模式之间没有优劣，
 * 只有「这一层此刻能做什么」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "三态是能力矩阵「✓ / ◇ / —」的直接映射；新增第四态等于改前端交互约定")
public enum ModeCapabilityState {

    /** 当前模式直接可用。 */
    AVAILABLE,

    /** 本模式不提供，但切到指定模式后可用（前端应引导切换，而不是隐藏或置灰）。 */
    SWITCH_REQUIRED,

    /** 任何模式都不提供（或该层根本不具备此能力，如陪伴空间的「世界推进」）。 */
    UNAVAILABLE
}
