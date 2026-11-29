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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 引擎连接查询契约（P43）。
 *
 * <p><b>谁提供</b>：{@code unity} 插件（{@code UnitySessionRegistry} 直接实现）。
 * <b>谁消费</b>：{@code world}（{@code WorldAuthorityResolverImpl} 判断「引擎是否接管世界时钟」）。</p>
 *
 * <p><b>为什么需要它</b>：世界权威裁决（引擎接管 / 内部推进）要看「这个项目此刻有没有 Unity
 * 引擎连着」，而会话表在 unity 构件里。world 迁移（B5）之后不能 import unity 的实现类，
 * 所以这个「一个布尔」必须先成为契约——它是 B3 与 B5 之间的唯一接缝，越小越好。</p>
 *
 * <p><b>为什么只有一个方法</b>：会话数、seq、最后活跃时间都是 unity 自己的运行时细节
 * （{@code /unity/status} 自用）。world 只需要「连没连」，把 {@code sessionCount} 之类也搬进来
 * 等于让 world 有权解释 unity 的会话模型。</p>
 *
 * <p><b>为什么由 unity 直接实现而不是 transition 适配器</b>：unity 已是独立构件，
 * 「自己实现自己的契约」是最短路径；适配器只在提供方还住在 legacy 时才需要（§8.1.9）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "unity", status = FrozenApi.Status.DRAFT,
        note = "P43；world → unity 的唯一接缝")
public interface UnitySessionPort {

    /**
     * 该项目是否有已连接的引擎会话。
     *
     * <p>参数用 {@code Long} 而不是 {@code long}：与 {@code UnitySessionRegistry} 的既有签名一致，
     * 且 world 侧批量裁决时确实可能持有空值（按「未连接」处理）。</p>
     *
     * @param projectId 项目 ID（可为 {@code null}）
     *
     * @return {@code true}=至少一条活跃会话
     */
    boolean isConnected(Long projectId);
}
