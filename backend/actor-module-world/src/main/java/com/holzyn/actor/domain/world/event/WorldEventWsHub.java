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

/**
 * 引擎 WS 事件通道（预留； 剩余次批随事件总线迁入世界域）。
 *
 * <p>当前唯一实现是 {@link NoopWorldEventWsHub}（Unity 走独立的 {@code SandboxSsePort} 通道）。
 * 保留接口而不是直接删掉，是因为事件总线在发布后需要一个「引擎侧下行」的挂点：
 * 真正的引擎 WS 通道接入时只换实现，不动总线。</p>
 */
public interface WorldEventWsHub {

    /**
     * 向引擎推送一条世界事件。
     *
     * @param event 事件快照
     */
    void publishWorldEvent(WorldEventView event);
}
