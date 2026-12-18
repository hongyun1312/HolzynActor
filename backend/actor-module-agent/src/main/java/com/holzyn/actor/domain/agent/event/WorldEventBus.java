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

package com.holzyn.actor.domain.agent.event;

import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventListener;

import java.util.List;

/**
 * 世界事件总线门面（起源； 剩余次批降为纯翻译层）。
 *
 * <p><b>职责只剩「把 legacy 的 {@link EventSpec}/{@link EventQuery} 翻译成契约命令/查询」</b>：
 * 落库、幂等、因果链推导、滚动归档、SSE 广播、订阅回调全部搬进了世界域的
 * {@code WorldEventService}（它实现 {@code WorldEventPublishPort} 与 {@code WorldEventQueryPort}）。
 * 保留这层门面的唯一理由是 legacy 里 15 个发布点用 {@code EventSpec.builder()} 描述事件，
 * 一次性改成 17 字段的 record 构造会让 diff 全是噪声； 把 agent 域迁出时本接口随之删除。</p>
 *
 * <p><b>为什么签名改成返回视图</b>：实体 {@code ActorEvent} 住在世界构件里，legacy 不该再看见它
 * （这正是本轮要清零的入边）。视图是只读快照，调用方需要的字段一个不少。</p>
 *
 * <p><b>依赖方向（修正后）</b>：本接口只依赖 {@code shared}；世界域不再反向依赖 agent。
 * 事件发布与订阅的唯一实现都在 world 构件内。</p>
 */
public interface WorldEventBus {

    /**
     * 发布事件（落 {@code actor_event} + 幂等去重 + 滚动保护 + 广播）。
     *
     * <p>开关 {@code holzyn.actor.agent.events-enabled}（默认 true）由实现侧判定：false 时返回
     * {@code null} 且不落库不广播。</p>
     *
     * @param userId 归属用户 ID（仅透传）
     *
     * @param projectId 项目 ID
     *
     * @param spec 发布规格（kind/source/角色/地点/可见性/载荷/游戏时刻/幂等键/因果）
     *
     * @return 已发布（或幂等命中）的事件快照；开关关闭/入参非法返回 {@code null}
     */
    WorldEventView publish(Long userId, Long projectId, EventSpec spec);

    /**
     * 查询事件：按项目 + 类别/来源/地点/角色 ref（可见性过滤）/游戏时间窗。
     *
     * @param projectId 项目 ID
     *
     * @param query 查询条件（可空=最近 100 条）
     *
     * @return 事件快照列表（按 id 倒序，limit 截断）
     */
    List<WorldEventView> query(Long projectId, EventQuery query);

    /**
     * 注册事件订阅者（旁路消费；发布后回调，异常不阻断广播）。
     *
     * @param subscriber 订阅者
     */
    void subscribe(WorldEventListener subscriber);
}
