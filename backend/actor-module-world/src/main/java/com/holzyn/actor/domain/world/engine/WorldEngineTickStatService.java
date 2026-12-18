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

package com.holzyn.actor.domain.world.engine;

import com.holzyn.actor.domain.world.engine.entity.ActorWorldEngineTickStat;
import com.holzyn.actor.shared.dto.world.WorldEngineTickStatView;
import com.holzyn.actor.shared.port.world.WorldEngineTickStatPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Tick statistics service: the only writer of {@code ops.world_engine_tick_stat} inside world.
 *
 * <p>A tick is recorded twice for the same window by design. The close of the window writes the
 * budget it spent (known only then), and the following ticks rewrite its decision counters because
 * those decisions can reach the ledger minutes later. The budget columns are never rewritten - they
 * are a property of the tick that closed the window, not of the decisions that landed afterwards.</p>
 */
@Service
@RequiredArgsConstructor
public class WorldEngineTickStatService implements WorldEngineTickStatPort {

    private final ActorWorldEngineTickStatRepository tickStatRepository;

    /**
     * Records one window, updating the decision counters when the window already exists.
     */
    @Override
    public void record(long projectId, long gameSecond, int budgetTotal, int budgetUsed,
                       int exhaustedDecisions, int aiDecisions, int fallbackDecisions, int missingDecisions) {
        ActorWorldEngineTickStat stat = tickStatRepository
                .findTopByProjectIdAndGameSecondOrderByIdDesc(projectId, gameSecond).orElse(null);
        if (stat == null) {
            stat = new ActorWorldEngineTickStat();
            stat.setProjectId(projectId);
            stat.setGameSecond(gameSecond);
            stat.setBudgetTotal(budgetTotal);
            stat.setBudgetUsed(budgetUsed);
        }
        stat.setExhaustedDecisions(exhaustedDecisions);
        stat.setAiDecisions(aiDecisions);
        stat.setFallbackDecisions(fallbackDecisions);
        stat.setMissingDecisions(missingDecisions);
        tickStatRepository.save(stat);
    }

    @Override
    public List<WorldEngineTickStatView> recent(long projectId, int limit) {
        return tickStatRepository.findByProjectIdOrderByGameSecondDesc(
                        projectId, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(s -> new WorldEngineTickStatView(s.getGameSecond(), s.getBudgetTotal(),
                        s.getBudgetUsed(), s.getExhaustedDecisions(), s.getAiDecisions(),
                        s.getFallbackDecisions(), s.getMissingDecisions(), s.getCreatedAt()))
                .toList();
    }
}
