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

import com.holzyn.actor.shared.dto.world.WorldEntityView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界实体只读端口（P51）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_entity} 的读侧）。
 * <b>谁消费</b>：agent（上下文注入「世界近况」、时间性审计的实体失效判定）。</p>
 *
 * <p><b>为什么只有「按项目全量倒序」一个方法</b>：两个消费点都做同一件事——一次性拉全量、
 * 在内存里按名字建索引或扫一遍找失效行。项目级实体数量在几十到几百，逐条查反而变成 N+1。
 * 倒序（{@code id DESC}）是既有查询口径：最新版本排在前，消费方用
 * {@code putIfAbsent} 天然取到「该名字的最新一版」。换成升序会让两个消费点的
 * {@code putIfAbsent} 语义反转——那是会静默改变审计结论的改动，所以顺序是契约的一部分。</p>
 *
 * <p><b>为什么不提供按 key 查、按名查</b>：契约面越小越好。两个消费方都已经把全量拿在手里，
 * 再加查询方法只会诱导新调用方走 N+1，而不会让现有代码更短。</p>
 *
 * <p><b>事务边界</b>：只读，实现不开事务（§5.4 T2）；调用方在事务里则参与该事务。</p>
 *
 * <p><b>空语义</b>：无实体返回空列表，不为 {@code null}——两个消费点都直接 {@code for}。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P51；世界实体状态表的只读投影（上下文注入 + 时间性审计）")
public interface WorldEntityPort {

    /**
     * 项目下全部世界实体，按 {@code id} 倒序（最新版本在前）。
     *
     * @param projectId 项目 ID
     *
     * @return 实体视图列表（无实体时为空列表，不为 {@code null}）
     */
    List<WorldEntityView> entitiesOfProjectDesc(long projectId);
}
