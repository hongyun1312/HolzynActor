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

import com.holzyn.actor.shared.dto.world.WorldChronicleCommand;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界编年史写入契约（剩余次批：agent 的决策台账不再直连 {@code actor_world_chronicle}）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（编年史表的单一写入口）。
 * <b>谁消费</b>：agent 的决策台账（{@code DecisionLedgerService}：AI 决策缺失时补一条编年史，
 * 让「这一时段没决策」在世界史里留痕）。</p>
 *
 * <p><b>为什么只暴露 append 一个方法</b>：编年史还有提炼、归档、按日查询等能力，
 * 但它们都属于 world（提炼由 {@code WorldMemoryService} 驱动、查询由图谱/时间线读）。
 * 跨模块真正需要的只有「补一条」——把查询也放进来会让 agent 有能力绕开图谱读编年史，
 * 于是同一份史实在两个入口长得不一样。</p>
 *
 * <p><b>事务边界</b>：实现<b>自带事务</b>（单表插入）。调用方（决策台账）在自己的事务里调用，
 * 实现用 {@code REQUIRES_NEW} 或独立事务保证「台账写失败不连累决策主流程」——迁移前的
 * try/catch 兜的就是这个语义。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "决策台账的编年史补录收口；编年史表写入口归 world")
public interface WorldChroniclePort {

    /**
     * 追加一条编年史（失败由调用方隔离，实现不吞异常）。
     *
     * @param command 编年史内容
     */
    void append(WorldChronicleCommand command);
}
