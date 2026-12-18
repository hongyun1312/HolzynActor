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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.fact.entity.ActorWorldFactKnowledge;
import com.holzyn.actor.domain.world.fact.model.FactAuthority;
import com.holzyn.actor.domain.world.fact.model.FactCommand;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactKnowledgeRepository;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactRepository;
import com.holzyn.actor.domain.world.fact.service.FactSweepService;
import com.holzyn.actor.domain.world.fact.service.WorldFactQuery;
import com.holzyn.actor.domain.world.fact.service.WorldFactService;
import com.holzyn.actor.domain.world.fact.service.WorldFactViews;
import com.holzyn.actor.shared.dto.world.WorldFactCommand;
import com.holzyn.actor.shared.dto.world.WorldFactKnowledgeView;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.world.WorldFactPort;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link WorldFactPort} 的 world 侧实现（剩余次批）。
 *
 * <p><b>为什么住在 {@code domain.world.plugin}</b>：它把「事实表的存储细节」翻译成契约。
 * 宿主模块（item / craft / equip / market / agent）从此只见 {@link WorldFactView}，
 * 不再 import {@code ActorWorldFact} 与四个仓储——这正是 收尾要消掉的那条边。</p>
 *
 * <p><b>为什么 {@code authority} 在边界上转一次</b>：契约用字符串（不把世界域枚举变成跨模块常量），
 * world 内部仍用 {@link FactAuthority} 强类型。转换只发生在这一处，非法值回落 {@code BRAIN}
 * ——与既有 {@code FactCommand} 的缺省语义一致，不因拼错一个字符串就丢事实。</p>
 */
@Component
public class WorldFactPortAdapter implements WorldFactPort {

    /** 缺省返回条数（与既有查询口径一致）。 */
    private static final int DEFAULT_LIMIT = 100;

    private final WorldFactQuery factQuery;
    private final WorldFactService factService;
    private final FactSweepService sweepService;
    private final ActorWorldFactRepository factRepository;
    private final ActorWorldFactKnowledgeRepository knowledgeRepository;

    /** 决策信号（可空：脑策略让路判定） */
    private final com.holzyn.actor.domain.world.fact.service.WorldFactDecisionSignal factDecisionSignal;

    /**
     * 构造。
     *
     * @param factQuery 事实查询
     *
     * @param factService 事实写入
     *
     * @param sweepService 小时巡检
     *
     * @param factRepository 事实仓储（按 ID 直取）
     *
     * @param knowledgeRepository 知悉仓储
     *
     * @param factDecisionSignal 决策信号（可空）
     */
    public WorldFactPortAdapter(WorldFactQuery factQuery,
                                WorldFactService factService,
                                FactSweepService sweepService,
                                ActorWorldFactRepository factRepository,
                                ActorWorldFactKnowledgeRepository knowledgeRepository,
                                com.holzyn.actor.domain.world.fact.service.WorldFactDecisionSignal factDecisionSignal) {
        this.factQuery = factQuery;
        this.factService = factService;
        this.sweepService = sweepService;
        this.factRepository = factRepository;
        this.knowledgeRepository = knowledgeRepository;
        this.factDecisionSignal = factDecisionSignal;
    }

    @Override
    public boolean hasActionableFact(long projectId, String characterRef, Long gameSecond) {
        if (factDecisionSignal == null || characterRef == null) {
            return false;
        }
        return factDecisionSignal.hasActionableFact(projectId, characterRef, gameSecond);
    }

    @Override
    public WorldFactView nearestDueFact(long projectId, String characterRef, Long gameSecond) {
        if (factDecisionSignal == null || characterRef == null) {
            return null;
        }
        return factDecisionSignal.nearestDueFact(projectId, characterRef, gameSecond);
    }

    @Override
    public WorldFactView byKey(long projectId, String factKey) {
        return factQuery.byKey(projectId, factKey).map(WorldFactPortAdapter::toView).orElse(null);
    }

    @Override
    public WorldFactView byId(long factId) {
        return factRepository.findById(factId).map(WorldFactPortAdapter::toView).orElse(null);
    }

    @Override
    public List<WorldFactView> byType(long projectId, String factType, String status, int limit) {
        int cap = limit <= 0 ? DEFAULT_LIMIT : limit;
        List<WorldFactView> out = new ArrayList<>();
        for (ActorWorldFact fact : factQuery.byType(projectId, factType, status, cap)) {
            if (fact != null) {
                out.add(toView(fact));
            }
        }
        return out;
    }

    @Override
    public void upsert(WorldFactCommand command) {
        factService.upsert(toCommand(command));
    }

    @Override
    public void expire(WorldFactCommand command, String reason) {
        factService.expire(toCommand(command), reason);
    }

    @Override
    public boolean knows(long projectId, String factKey, String ref) {
        return factQuery.knows(projectId, factKey, ref);
    }

    @Override
    public List<WorldFactKnowledgeView> knowledgeOf(long projectId, String knowerRef, int limit) {
        int cap = limit <= 0 ? DEFAULT_LIMIT : limit;
        List<ActorWorldFactKnowledge> rows = knowledgeRepository
                .findByProjectIdAndKnowerRefOrderByLearnedGameSecondDescIdDesc(
                        projectId, knowerRef, PageRequest.of(0, cap));
        List<WorldFactKnowledgeView> out = new ArrayList<>(rows.size());
        for (ActorWorldFactKnowledge row : rows) {
            if (row == null) {
                continue;
            }
            out.add(new WorldFactKnowledgeView(row.getId(), row.getProjectId(), row.getFactId(),
                    row.getKnowerRef(), row.getLearnedGameSecond(), row.getSourceRef(),
                    row.getSourceType(), row.getDistortionJson()));
        }
        return out;
    }

    @Override
    public String digestForPrompt(long projectId, String characterRef, long gameSecond, int maxLines) {
        return factQuery.digestForPrompt(projectId, characterRef, gameSecond, maxLines);
    }

    @Override
    public String stateVersion(long projectId, long gameSecond) {
        return factQuery.stateVersion(projectId, gameSecond);
    }

    @Override
    public void sweepHourly(long projectId, long gameSecond) {
        sweepService.hourly(projectId, gameSecond);
    }

    /**
     * 契约命令 → 世界域命令（{@code authority} 字符串转枚举）。
     *
     * @param command 契约命令
     *
     * @return 世界域命令
     */
    private static FactCommand toCommand(WorldFactCommand command) {
        FactAuthority authority;
        try {
            authority = command.authority() == null || command.authority().isBlank()
                    ? FactAuthority.BRAIN
                    : FactAuthority.valueOf(command.authority().trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            authority = FactAuthority.BRAIN;
        }
        return new FactCommand(command.projectId(), command.factType(), command.factKey(), command.name(),
                command.stateText(), command.attributesJson(), command.locationId(), command.locationName(),
                command.visibility(), authority, command.validFromGameSecond(), command.validToGameSecond(),
                command.gameSecond(), command.actorRef(), command.sourceEventId(), command.importance(),
                command.idempotencyKey());
    }

    /**
     * 实体 → 视图。
     *
     * @param fact 事实实体
     *
     * @return 视图
     */
    private static WorldFactView toView(ActorWorldFact fact) {
        return WorldFactViews.toView(fact);
    }
}
