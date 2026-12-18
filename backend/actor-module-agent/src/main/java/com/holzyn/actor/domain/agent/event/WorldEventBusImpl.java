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

import com.holzyn.actor.domain.agent.runtime.DecisionSources;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.util.WorldEventCommands;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 世界事件总线门面的实现（剩余次批：全部业务逻辑已下沉世界域，本类只做翻译）。
 *
 * <p><b>翻译的三件事</b>：<ol>
 * <li>{@link EventSpec} → {@code WorldEventCommand}（17 字段 builder，空值不填——空值语义是
 * 「调用方没表达」，让实现侧取缺省，与旧总线一致）；</li>
 * <li>{@link EventQuery} → {@code WorldEventQuery}（字段一一对应）；</li>
 * <li>决策来源白名单校验：{@code DecisionSources.parse} 住在 agent 决策域，shared 不引它，
 * 因此<b>在调用方侧完成</b>——非法值归一为 {@code null}（不落脏枚举），合法值原样透传。</li></ol></p>
 *
 * <p><b>为什么不再有 {@code @Transactional}</b>：事务边界属于唯一写入口
 * （世界域的 {@code WorldEventService}），门面自己开事务只会让「事件写入失败」把调用方
 * 的业务写入一起回滚——这正是端口契约里 {@code publish} 明确禁止的。</p>
 */
@Service
@RequiredArgsConstructor
public class WorldEventBusImpl implements WorldEventBus {

    /** 事件写端口（世界域实现） */
    private final WorldEventPublishPort worldEventPublishPort;

    /** 事件读端口（世界域实现） */
    private final WorldEventQueryPort worldEventQueryPort;

    @Override
    public WorldEventView publish(Long userId, Long projectId, EventSpec spec) {
        if (projectId == null || spec == null) {
            return null;
        }
        WorldEventCommands.Builder builder = WorldEventCommands.builder()
                .kind(spec.getKind())
                .source(spec.getSource())
                .title(spec.getTitle())
                .content(spec.getContent())
                .importance(spec.getImportance())
                .gameHour(spec.getGameHour())
                .sourceKey(spec.getSourceKey())
                .characterId(spec.getCharacterId())
                .characterRefs(spec.getCharacterRefs())
                .sceneId(spec.getSceneId())
                .evolutionId(spec.getEvolutionId())
                .locationId(spec.getLocationId())
                .locationName(spec.getLocationName())
                .payloadJson(spec.getPayloadJson())
                .causeEventId(spec.getCauseEventId())
                .decisionSource(normalizeDecisionSource(spec.getDecisionSource()));
        if (spec.getVisibility() != null) {
            builder.visibility(spec.getVisibility());
        }
        return worldEventPublishPort.publish(userId, projectId, builder.build());
    }

    @Override
    public List<WorldEventView> query(Long projectId, EventQuery query) {
        if (projectId == null) {
            return List.of();
        }
        EventQuery q = query == null ? EventQuery.recent(100) : query;
        return worldEventQueryPort.query(projectId, new WorldEventQuery(q.kind(), q.source(),
                q.locationId(), q.characterRef(), q.fromGameHour(), q.toGameHour(), q.limit()));
    }

    @Override
    public void subscribe(WorldEventListener subscriber) {
        worldEventPublishPort.subscribe(subscriber);
    }

    /**
     * 决策来源归一化（P0-03）：空白/非法回退 null（非决策来源事件不标记）；
     * 合法枚举名（AI/AI_RETRY/FALLBACK_PROGRAMMATIC/BUDGET_EXHAUSTED/DECISION_MISSING）原样保留。
     *
     * @param decisionSource 原始决策来源
     *
     * @return 归一后的枚举名；非法返回 {@code null}
     */
    static String normalizeDecisionSource(String decisionSource) {
        if (decisionSource == null || decisionSource.isBlank()) {
            return null;
        }
        String s = decisionSource.trim();
        return DecisionSources.parse(s) == null ? null : s;
    }
}
