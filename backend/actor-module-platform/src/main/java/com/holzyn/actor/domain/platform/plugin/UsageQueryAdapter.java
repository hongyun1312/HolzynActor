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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.usage.entity.ActorUsageLog;
import com.holzyn.actor.domain.usage.repository.ActorUsageLogRepository;
import com.holzyn.actor.shared.dto.platform.UsageLogBrief;
import com.holzyn.actor.shared.port.platform.UsageQueryPort;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link UsageQueryPort} 的过渡实现：ops 调试用量页的区间明细读取。
 *
 * <p><b>为什么查询口径原样搬</b>：{@code findByUserIdAndCreatedAtBetweenOrderByIdDesc} 就是迁移前
 * 调试页用的同一条派生查询——换一条（比如按项目过滤）会改变图表的数字。适配器只做类型投影，
 * 不做任何筛选或聚合。</p>
 */
public class UsageQueryAdapter implements UsageQueryPort {

    private final ActorUsageLogRepository logRepository;

    /**
     * 构造。
     *
     * @param logRepository 用量日志仓库
     */
    public UsageQueryAdapter(ActorUsageLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    @Override
    public List<UsageLogBrief> logsBetween(long userId, LocalDateTime from, LocalDateTime to) {
        List<ActorUsageLog> logs = logRepository
                .findByUserIdAndCreatedAtBetweenOrderByIdDesc(userId, from, to);
        List<UsageLogBrief> list = new ArrayList<>(logs.size());
        for (ActorUsageLog l : logs) {
            list.add(new UsageLogBrief(l.getCreatedAt(), l.getScene(), l.getProjectId(), l.getTokenIn(),
                    l.getTokenOut(), l.getCacheHitTokens(), l.getCacheMissTokens(), l.getDurationMs()));
        }
        return list;
    }
}
