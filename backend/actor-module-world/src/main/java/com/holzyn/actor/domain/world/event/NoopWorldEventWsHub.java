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

package com.holzyn.actor.domain.world.event;

import com.holzyn.actor.shared.dto.world.WorldEventView;
import org.springframework.stereotype.Component;

/**
 * 引擎 WS 事件通道的空实现（预留； 剩余次批随事件总线迁入世界域）。
 *
 * <p>Unity 的下行通道走 {@code SandboxSsePort}，引擎 WS 尚未接入，因此这里必须是
 * <b>静默 no-op</b>：总线每发布一条事件都会调它，任何日志都会把「尚未实现」变成日志噪音。</p>
 */
@Component
public class NoopWorldEventWsHub implements WorldEventWsHub {

    @Override
    public void publishWorldEvent(WorldEventView event) {
        // 引擎 WS 未接入：静默丢弃
    }
}
