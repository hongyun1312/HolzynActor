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

package com.holzyn.actor.shared.port.unity;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 外部时钟权威状态契约（收尾；P49）。
 *
 * <p><b>谁提供</b>：{@code unity} 插件（{@code ExternalClockService}：Unity 时钟上报期间的偏移与
 * 钳制状态）。<b>谁消费</b>：{@code agent} 的 {@code WorldEngine}——外部时钟接管期间，引擎必须
 * <b>跳过</b>自己的「真实流逝 × 倍率」自走，否则两个写者同时推进世界时钟（历史现象：
 * 引擎自走与 Unity 拨钟交替生效，世界时间一天内来回跳）。</p>
 *
 * <p><b>为什么单独一个端口，而不是并进 P43 {@code UnitySessionPort}</b>：连接态与时钟权威是
 * 两件不同的事实，生命周期也不同——连接可以建立但时钟尚未接管（等待首帧上报），也可以先释放
 * 时钟再断开。合并成一个接口会让实现方被迫在「没连上」和「连上但没拨钟」之间二选一，
 * 而那正是双写器竞争的来源。两个问题两个方法，各自回答自己那一半。</p>
 *
 * <p><b>为什么只有 {@code isExternalClockActive} 一个方法</b>：引擎需要的唯一事实是「现在该不该
 * 自走」。上报、偏移、钳制都是 unity 侧的实现细节；把它们放进契约，等于让引擎有权替 Unity
 * 决定时钟怎么拨。</p>
 */
@FrozenApi(since = "1.2.0", owner = "unity", status = FrozenApi.Status.DRAFT,
        note = "P49；外部时钟接管期间 world/agent 不得自走（单写者）")
public interface ExternalClockPort {

    /**
     * 该世界当前是否由外部时钟（Unity 上报）接管。
     *
     * @param projectId 项目 ID
     *
     * @return true=外部时钟权威生效，引擎应跳过自走
     */
    boolean isExternalClockActive(long projectId);
}
