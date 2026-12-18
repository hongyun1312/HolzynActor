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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.ActorDecisionLogRepository;
import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionLog;
import com.holzyn.actor.shared.dto.decision.DecisionLogView;
import com.holzyn.actor.shared.port.decision.DecisionLedgerQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link DecisionLedgerQueryPort}（P142）的过渡实现：按游戏日逐天读账本并投影。
 *
 * <p><b>为什么逐天循环而不是一次范围查询</b>：账本的索引是 {@code (project_id, game_day)}，
 * 仓储只有按日的方法；逐天查走的是同一条索引，天数量级是几十（审计窗口上限 30 天），
 * 加一个范围查询方法要改仓储接口与索引口径，收益不值得。</p>
 */
@Component
@RequiredArgsConstructor
public class DecisionLedgerQueryAdapter implements DecisionLedgerQueryPort {

    /** 单次查询的游戏日跨度上限（防调用方传错区间把库扫穿） */
    private static final long MAX_DAYS = 400L;

    private final ActorDecisionLogRepository decisionLogRepository;

    @Override
    public List<DecisionLogView> logsBetweenGameDays(long projectId, long fromGameDay, long toGameDay) {
        List<DecisionLogView> out = new ArrayList<>();
        if (toGameDay < fromGameDay) {
            return out;
        }
        long from = Math.max(fromGameDay, toGameDay - MAX_DAYS + 1);
        for (long day = from; day <= toGameDay; day++) {
            for (ActorDecisionLog d : decisionLogRepository.findByProjectIdAndGameDayOrderByIdAsc(projectId, day)) {
                out.add(new DecisionLogView(d.getId(), d.getCharacterRef(), d.getCharacterId(),
                        d.getActionText(), d.getGameSecond(), d.getGameDay(), d.getResolvedJson()));
            }
        }
        return out;
    }
}
