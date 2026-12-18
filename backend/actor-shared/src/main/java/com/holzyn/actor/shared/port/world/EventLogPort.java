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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.world.EventBriefView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界事件只读契约（P08； 先落「最近参与事件」一条查询）。
 *
 * <p><b>为什么现在只有一个方法</b>：S4「新增 port 必须有真实调用方」。记忆路由只做两件事——
 * 拿最近事件当检索 query 的兜底、拿最近事件的重要度当紧迫度信号。<b>写事件</b>（append）留在
 * world 构件落地时再加：现在没有消费方需要写，加了就是猜签名。</p>
 *
 * <p><b>为什么返回 {@link EventBriefView} 而不是实体</b>：调用方只用得到标题/正文/重要度三个字段，
 * 把 {@code ActorEvent} 整行（含因果链、可见性、多租户列）搬进契约，等于把 world 的表结构钉进冻结面。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P08 的只读子集：最近参与事件（query 兜底 + 紧迫度信号）")
public interface EventLogPort {

    /**
     * 某角色最近参与的事件（按时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} 等，与 id 双口径匹配）
     *
     * @param limit 最多返回条数（{@code <=0} 按 1 处理）
     *
     * @return 事件摘要列表（永不 {@code null}；无数据返回空列表）
     */
    List<EventBriefView> recentEventsOf(long projectId, long characterId, String characterRef, int limit);

}
