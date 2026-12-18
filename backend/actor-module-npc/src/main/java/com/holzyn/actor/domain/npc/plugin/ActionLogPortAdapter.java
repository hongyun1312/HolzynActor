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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.action.entity.ActorActionLog;
import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.port.character.ActionLogPort;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link ActionLogPort} 的过渡实现。
 *
 * <p><b>为什么不做时间窗过滤</b>：时间线的时间窗是「用户选了什么区间」的语义，
 * 落在消费方（它还要把事件/记忆/编年史按同一区间合并）。提供方只按角色批量给流水。</p>
 */
public class ActionLogPortAdapter implements ActionLogPort {

    /**
     * 判重窗口（墙钟秒）。取 20 秒：一次 tick 内重复登记在毫秒~秒级；跨 tick 的真重复
     * （同一句话又做一遍）通常间隔一个决策周期（数十秒以上），不该被吞。
     */
    static final int DEDUPE_WINDOW_SECONDS = 20;

    private final ActorActionLogRepository logRepository;

    /**
     * 构造。
     *
     * @param logRepository 行动日志仓储
     */
    public ActionLogPortAdapter(ActorActionLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    @Override
    public List<ActionLogView> logsOfCharacters(List<Long> characterIds) {
        if (characterIds == null || characterIds.isEmpty()) {
            return List.of();
        }
        List<ActionLogView> out = new ArrayList<>();
        for (ActorActionLog l : logRepository.findByCharacterIdInOrderByLogTimeDesc(characterIds)) {
            out.add(toView(l));
        }
        return out;
    }

    @Override
    public List<ActionLogView> logsOfCharacter(long characterId) {
        List<ActionLogView> out = new ArrayList<>();
        for (ActorActionLog l : logRepository.findByCharacterIdOrderByLogTimeDesc(characterId)) {
            out.add(toView(l));
        }
        return out;
    }

    @Override
    public List<ActionLogView> logsOfCharacterAndPlan(long characterId, long planId) {
        List<ActionLogView> out = new ArrayList<>();
        for (ActorActionLog l : logRepository.findByCharacterIdAndPlanIdOrderByLogTimeDesc(characterId, planId)) {
            out.add(toView(l));
        }
        return out;
    }

    @Override
    public Long recordActionLog(long characterId, Long planId, String summary, String detail,
                                String decisionSource, LocalDateTime logTime) {
        ActorActionLog entry = new ActorActionLog();
        entry.setCharacterId(characterId);
        entry.setPlanId(planId);
        entry.setSummary(summary);
        entry.setDetail(detail);
        entry.setDecisionSource(decisionSource);
        LocalDateTime at = logTime == null ? LocalDateTime.now() : logTime;
        entry.setLogTime(at);
        // D25：同一角色在极短窗口内被写两次同一句话，是「同一次尝试被重复登记」，
        // 不是做过两件事。重复行会让时间线看起来像复读机，也让行动计数虚高
        // （实测 1157 条里 464 条落在同角色同秒的重复组里）。
        Long repeated = repeatedLogId(characterId, summary, at);
        if (repeated != null) {
            return repeated;
        }
        return logRepository.save(entry).getId();
    }

    /**
     * 判重：同角色最近几条里有没有「同一句话且时间差在窗口内」的日志。
     *
     * <p><b>为什么按墙钟而不是游戏秒</b>：{@code game_second} 由 {@code WorldTimeListener}
     * 在落库时统一填充，写入口拿不到；而重复登记发生在同一个 tick 的连续调用里，
     * 墙钟差恒在秒级。窗口取 {@value #DEDUPE_WINDOW_SECONDS} 秒——比一次 AI 决策的
     * 真实耗时短一个量级，正常「先说一句、隔几分钟再说一句」不会被吞。</p>
     *
     * <p>查询失败一律放行（判重是降噪，不是正确性前提）。</p>
     *
     * @param characterId 角色 ID
     *
     * @param summary 本次行动摘要
     *
     * @param at 本次日志时间
     *
     * @return 命中的既有日志 ID；未命中返回 {@code null}
     */
    private Long repeatedLogId(long characterId, String summary, LocalDateTime at) {
        String text = normalize(summary);
        if (text.isEmpty()) {
            return null;
        }
        try {
            for (ActorActionLog prev : logRepository.findTop5ByCharacterIdOrderByIdDesc(characterId)) {
                if (!text.equals(normalize(prev.getSummary()))) {
                    continue;
                }
                LocalDateTime prevAt = prev.getLogTime();
                if (prevAt == null) {
                    continue;
                }
                long gap = java.time.Duration.between(prevAt, at).getSeconds();
                if (gap >= 0 && gap <= DEDUPE_WINDOW_SECONDS) {
                    return prev.getId();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    /** 摘要归一（去空白：AI 同一句话常带不同的首尾空格）。 */
    private static String normalize(String text) {
        return text == null ? "" : text.replaceAll("\\s+", "").trim();
    }

    /** 实体 → 视图（只搬契约声明的列）。 */
    private static ActionLogView toView(ActorActionLog l) {
        return new ActionLogView(l.getId(), l.getCharacterId(), l.getLogTime(),
                l.getSummary(), l.getDetail(), l.getPlanId(), l.getDecisionSource(), l.getCreatedAt());
    }
}
