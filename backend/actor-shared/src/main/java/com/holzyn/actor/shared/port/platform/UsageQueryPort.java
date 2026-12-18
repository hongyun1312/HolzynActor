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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.platform.UsageLogBrief;

import java.time.LocalDateTime;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 用量明细查询契约（P133）。
 *
 * <p><b>谁提供</b>：{@code platform}（{@code actor_usage_log} 的唯一写者，也是唯一读入口）。
 * <b>谁消费</b>：{@code ops} 调试台的用量图页（按天/场景/项目三维聚合）。</p>
 *
 * <p><b>为什么只给「区间明细」一个动词</b>：调试台要的是<b>原始明细</b>（它自己按三个维度聚合，
 * 且聚合口径与主前端的「AI 用量」页不同）。给一个「已聚合」的接口等于让提供方替消费方决定维度，
 * 下次加一个图表就要改契约；给仓储等于把表所有权让出去。区间明细是这两种极端之间的最小面。</p>
 *
 * <p><b>为什么写入用户 ID 由调用方给</b>：本地单用户模式恒为 1，但契约不替调用方决定归属——
 * 多用户化时这里就是唯一的改动点。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P133；ops 调试用量页不再直连 ActorUsageLogRepository")
public interface UsageQueryPort {

    /**
     * 某用户在某区间内的用量明细（按主键倒序）。
     *
     * @param userId 归属用户 ID
     *
     * @param from 起始时刻（含）
     *
     * @param to 结束时刻（含）
     *
     * @return 明细列表（无数据返回空列表）
     */
    List<UsageLogBrief> logsBetween(long userId, LocalDateTime from, LocalDateTime to);
}
