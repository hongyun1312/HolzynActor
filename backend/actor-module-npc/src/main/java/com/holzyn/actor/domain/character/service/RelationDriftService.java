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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.agent.AgentRelationPort;
import com.holzyn.actor.shared.port.world.FactDecayHook;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 关系冷淡漂移（每游戏日一次）：久不来往的两家人，情分会往回退一点。
 *
 * <p><b>为什么需要它</b>：关系表只有「互动就加」这一条通道时，任何一对相处得久的人都会一路涨到
 * 上限并停在那里——两个人明明三年没说过话，数据里却还是最亲密的那一档。真人不是这样：
 * 常来常往才热络，久不通音信就会淡。缺了回落，关系数值只能证明「他们曾经见过」，
 * 无法表达「现在还熟不熟」。</p>
 *
 * <p><b>怎么退</b>：只看「多久没来往」这一个量——关系行上的 {@code game_second} 是最近一次
 * 互动（对话/行动/事件/人工修改）的世界时刻；超过 {@code stale-after-days} 个游戏日没有变化，
 * 就好感与信任各向中性的方向退 1 点，负向关系同理（会从记恨慢慢回到无感）。
 * 每次只退 1 点、每天最多一次，因此不会出现「一天之间全村反目」。</p>
 *
 * <p><b>判定口径不复制</b>：状态标签一律问 {@link AgentRelationPort#stateOf}——关系状态在关系图、
 * 提示词、事件正文里必须是同一个词，本类不自己写阈值。</p>
 *
 * <p><b>时间口径</b>：只认游戏秒。世界暂停时日子不往前过，关系也就不会变淡；
 * {@code game_second} 缺失（0/空）的行一律跳过——那是「不知道多久没联系」，不是「很久没联系」。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RelationDriftService implements FactDecayHook {

    /** 状态变化时要补发的关系事件动作 */
    private static final String ACTION_UPDATE = "update";

    /** 每游戏日一次的结算标记（key=项目 ID） */
    private final ConcurrentHashMap<Long, Long> lastSettledDay = new ConcurrentHashMap<>();

    private final ActorCharacterRelationRepository relationRepository;

    /** 关系状态唯一口径 + 事件补发（agent 提供） */
    private final AgentRelationPort relationPort;

    /** 多久没来往算「淡了」（游戏日；0/负数=关闭漂移） */
    @Value("${holzyn.actor.learning.relations.drift.stale-after-days:3}")
    private int staleAfterDays = 3;

    /** 漂移开关 */
    @Value("${holzyn.actor.learning.relations.drift.enabled:true}")
    private boolean driftEnabled = true;

    /**
     * 每游戏小时回调；只在游戏日跨过时结算一次。
     *
     * @param projectId 项目/世界 ID
     *
     * @param gameSecond 当前游戏秒
     */
    @Override
    public void onHour(Long projectId, long gameSecond) {
        if (!driftEnabled || projectId == null || gameSecond <= 0 || staleAfterDays <= 0) {
            return;
        }
        long day = Math.floorDiv(gameSecond, 86_400L);
        Long previous = lastSettledDay.get(projectId);
        if (previous != null && previous == day) {
            return;
        }
        lastSettledDay.put(projectId, day);
        try {
            drift(projectId, gameSecond);
        } catch (RuntimeException e) {
            log.warn("[关系] 冷淡漂移失败（隔离继续）：project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 对「久未来往」的关系做一次回落（幂等：同一天同一行只退 1 点）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 本次发生回落的关系行数
     */
    public int drift(Long projectId, long gameSecond) {
        if (projectId == null || gameSecond <= 0) {
            return 0;
        }
        long threshold = gameSecond - (long) staleAfterDays * 86_400L;
        List<ActorCharacterRelation> rows;
        try {
            rows = relationRepository.findByProjectId(projectId);
        } catch (RuntimeException e) {
            log.debug("[关系] 读取关系失败（跳过漂移）：project={} : {}", projectId, e.getMessage());
            return 0;
        }
        int drifted = 0;
        for (ActorCharacterRelation row : rows) {
            if (row == null || row.getGameSecond() == null || row.getGameSecond() <= 0
                    || row.getGameSecond() > threshold) {
                continue;
            }
            try {
                if (decayOne(row)) {
                    drifted++;
                }
            } catch (RuntimeException e) {
                log.debug("[关系] 单行漂移失败（跳过）：project={} id={} : {}",
                        projectId, row.getId(), e.getMessage());
            }
        }
        if (drifted > 0) {
            log.info("[关系] 冷淡漂移：project={} {} 对久未来往的关系各回落 1 点（阈值 {} 游戏日）",
                    projectId, drifted, staleAfterDays);
        }
        return drifted;
    }

    /**
     * 单行回落（好感与信任各向 0 靠拢 1 点；状态重算，跨档时补发事件）。
     *
     * @param row 关系行
     *
     * @return true=确实发生了变化
     */
    private boolean decayOne(ActorCharacterRelation row) {
        int affinity = row.getAffinity() == null ? 0 : row.getAffinity();
        int trust = row.getTrust() == null ? 0 : row.getTrust();
        int nextAffinity = affinity > 0 ? affinity - 1 : (affinity < 0 ? affinity + 1 : 0);
        int nextTrust = trust > 0 ? trust - 1 : 0;
        if (nextAffinity == affinity && nextTrust == trust) {
            return false;
        }
        String beforeState = row.getRelationState();
        String nextState = relationPort == null ? beforeState : relationPort.stateOf(nextAffinity, nextTrust);
        row.setAffinity(nextAffinity);
        row.setTrust(nextTrust);
        row.setRelationState(nextState);
        ActorCharacterRelation saved = relationRepository.save(row);
        if (!Objects.equals(beforeState, nextState)) {
            publishStateChange(saved);
        }
        return true;
    }

    /** 状态跨档时补发一条关系事件（让关系图与时间线跟着变）。 */
    private void publishStateChange(ActorCharacterRelation row) {
        if (relationPort == null) {
            return;
        }
        try {
            CharacterRelationView view = new CharacterRelationView(
                    row.getFromCharacterId(), row.getToCharacterId(), row.getFromRef(), row.getToRef(),
                    row.getFromName(), row.getToName(), row.getRelationType(), row.getRelationState(),
                    row.getAffinity(), row.getId(), row.getTrust(), row.getDescription());
            relationPort.publishManualRelationEvent(row.getProjectId(), view, ACTION_UPDATE);
        } catch (RuntimeException e) {
            log.debug("[关系] 状态变化事件补发失败（忽略）：id={} : {}", row.getId(), e.getMessage());
        }
    }
}
