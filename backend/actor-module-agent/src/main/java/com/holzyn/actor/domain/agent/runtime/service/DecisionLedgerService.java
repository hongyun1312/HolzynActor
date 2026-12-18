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

package com.holzyn.actor.domain.agent.runtime.service;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionLog;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.world.WorldEngineTickStatView;
import com.holzyn.actor.shared.port.world.WorldChroniclePort;
import com.holzyn.actor.shared.port.world.WorldEngineTickStatPort;
import com.holzyn.actor.shared.util.WorldTimeText;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.agent.runtime.ActorDecisionLogRepository;
import com.holzyn.actor.domain.agent.runtime.DecisionSource;
import com.holzyn.actor.domain.agent.runtime.DecisionSources;

/**
 * 决策台账服务（P0-03 决策源可追溯 · 度量基座；P0-02 诚实化止血的落库口）。
 * <p>职责三件：</p>
 * <ul>
 * <li><b>决策点台账</b>（{@code actor_decision_log}）：每个决策点一行（AI/兜底/预算降级/缺失），
 * 使「任意游戏日三类数量与占比之和 = 该日决策点总数」可精确统计（审计 P0-02 验收 1）；</li>
 * <li><b>决策缺失留痕</b>（{@code recordMissing}）：决策失败时编年史写显式「该时段无决策」记录，
 * current_activity 不伪造（审计 P0-02 止血 (a)）；</li>
 * <li><b>预算消耗持久化</b>（{@code persistTickStat}）：每轮推进的预算/已用/各来源决策数落
 * {@code actor_world_engine_tick_stat}，修「BudgetGuard 预算耗尽只在内存、endTick 即 remove」</li>
 * </ul>
 * <p><b>事务纪律</b>：各方法为轻量短事务（无 AI/网络调用），从非事务的引擎编排
 * （{@code WorldEngine.advanceProject}）与决策循环（{@code AgentRuntime.loop}）中安全调用——
 * 对齐「AI 调用在事务外、写阶段毫秒级短事务提交」的项目纪律。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DecisionLedgerService {

    /** 决策点台账仓库 */
    private final ActorDecisionLogRepository decisionLogRepository;

    /**
     * tick 预算统计契约（P2b：表归 world；setter 注入可缺失，测试可不装配）。
     */
    private WorldEngineTickStatPort tickStatPort;

    /**
     * 注入 tick 统计契约（可缺失）。
     *
     * @param tickStatPort tick 统计端口
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTickStatPort(WorldEngineTickStatPort tickStatPort) {
        this.tickStatPort = tickStatPort;
    }

    /** 编年史仓库（决策缺失记录） */
    private final WorldChroniclePort chroniclePort;

    /** 行动文本摘要上限（列宽） */
    private static final int ACTION_TEXT_MAX = 255;

    /** How many recent windows are re-derived; a window older than this keeps what it was told. */
    private static final int WINDOW_REFRESH_TICKS = 120;

    /** Wall clock horizon for re-deriving a window; the measured lag is under ten minutes. */
    private static final long WINDOW_REFRESH_MINUTES = 20L;

    /**
     * 回填「决策落点解析留痕」（V1.1.3-beta.1 三方对账 · F9）。
     *
     * <p><b>为什么要回填而不是一次写完</b>：AI 调用的台账行在**模型返回时**就落了，而落点解析
     * 发生在**行动执行时**（引用 → 要素/地点/角色 → 合法落点）。两者之间隔着一次执行，只能分两步写。</p>
     *
     * <p><b>为什么按「当天台账里该角色的最后一行」定位</b>：同一角色同一游戏秒可能有多条决策
     * （引擎 tick / 刺激 / 对话后），而真正被执行的是最后一条。按 id 取最后一行与执行语义一致；
     * 找不到就静默跳过——留痕是观测旁路，不能反过来阻断行动。</p>
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 统一角色引用（前缀不敏感：{@code npc:12} 与 {@code special:12} 视为同一角色）
     *
     * @param gameSecond   决策感知时刻（游戏秒，可空）
     *
     * @param resolvedJson 解析留痕 JSON
     */
    @Transactional
    public void attachResolved(Long projectId, String characterRef, Long gameSecond, String resolvedJson) {
        if (projectId == null || characterRef == null || resolvedJson == null) {
            return;
        }
        try {
            Long day = gameSecond == null ? null : Math.floorDiv(gameSecond, 86400L);
            if (day == null) {
                return;
            }
            List<ActorDecisionLog> rows =
                    decisionLogRepository.findByProjectIdAndGameDayOrderByIdAsc(projectId, day);
            ActorDecisionLog hit = null;
            for (ActorDecisionLog r : rows) {
                if (sameCharacter(characterRef, r.getCharacterRef())) {
                    hit = r;
                }
            }
            if (hit == null) {
                return;
            }
            hit.setResolvedJson(resolvedJson);
            decisionLogRepository.save(hit);
        } catch (Exception e) {
            log.warn("[决策台账] 落点留痕回填失败（隔离继续）: project={} ref={} : {}",
                    projectId, characterRef, e.getMessage());
        }
    }

    /** 角色引用比对：前缀（special:/crowd:/npc:）不敏感，只认尾部 id。 */
    private static boolean sameCharacter(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        return tailId(a).equals(tailId(b));
    }

    /** 取「:」之后的 id 片段（无前缀返回原串）。 */
    private static String tailId(String ref) {
        int at = ref.lastIndexOf(':');
        return at < 0 ? ref : ref.substring(at + 1);
    }

    /**
     * 落一个决策点台账行（AI/程序化兜底/预算耗尽降级/决策缺失 共用）。
     * <p>写入方：{@code AgentRuntime} 决策循环（engine_tick/manual/stimulus 等）与
     * {@code WorldEngine}（决策缺失）。轻量短事务；失败不阻断主流程（台账是观测旁路）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（可空=项目级决策）
     *
     * @param characterRef 统一角色引用（special:{id}/crowd:{id}，可空）
     *
     * @param gameSecond 决策感知时刻（游戏秒，可空=无时刻上下文）
     *
     * @param source 决策来源（AI/AI_RETRY/FALLBACK_PROGRAMMATIC/BUDGET_EXHAUSTED/DECISION_MISSING）
     *
     * @param actionText 决策行动文本摘要（可空）
     *
     * @param triggerType 触发源（engine_tick/manual/after_dialog/event/stimulus，可空）
     */
    @Transactional
    public void record(Long projectId, Long characterId, String characterRef, Long gameSecond,
                       DecisionSource source, String actionText, String triggerType) {
        if (projectId == null) {
            return;
        }
        // null 来源=旧路径未打标 → 视为 AI（台账完整性：三类之和 = 决策点总数，不因未打标漏行）
        DecisionSource effective = source == null ? DecisionSource.AI : source;
        try {
            ActorDecisionLog row = new ActorDecisionLog();
            row.setProjectId(projectId);
            row.setCharacterId(characterId);
            row.setCharacterRef(characterRef);
            row.setGameSecond(gameSecond);
            row.setGameDay(gameSecond == null ? null : Math.floorDiv(gameSecond, 86400L));
            row.setDecisionSource(effective.name());
            row.setActionText(truncate(cleanActionText(actionText), ACTION_TEXT_MAX));
            row.setTriggerType(triggerType);
            decisionLogRepository.save(row);
        } catch (Exception e) {
            log.warn("[决策台账] 决策点台账写入失败（隔离继续）: project={} ref={} : {}",
                    projectId, characterRef, e.getMessage());
        }
    }

    /**
     * 动作文本反 JSON 泄漏（V1.1 修 P1）。
     * <p>缺陷来源：V1.0 实测 120 条动作里有 1 条把整段 {@code {"action": "..."}} 当动作存下——
     * 模型返回嵌套结构时，{@code decision.get("action")} 拿到的是 Map/JSON 串，{@code String.valueOf}
     * 直接落库，台账与「意图可溯性」样本被污染。此处只做<b>清洗</b>不作语义判断：
     * 是 JSON 就抽 {@code action/description/summary/type} 里的第一个非空字符串；抽不到则丢弃
     * （宁可空串，也不把原始 JSON 当人类语言存进台账）。</p>
     *
     * @param raw 原始动作文本（可空）
     *
     * @return 可直接落库的动作文本（可能为空串）
     */
    public static String cleanActionText(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        // 规则收口（P1-4）：解包逻辑只有一份，见 com.holzyn.actor.shared.util.ActionTexts；
        // 本方法保留为台账侧入口（既有调用方/单测零改动）。
        return com.holzyn.actor.shared.util.ActionTexts.unwrap(raw);
    }

    /**
     * 决策缺失留痕（P0-02 止血 (a)）：决策失败时<b>不伪造</b>新活动文本（current_activity
     * 保持上一小时不变），落台账行（DECISION_MISSING）+ 编年史显式「该时段无决策」记录。
     * <p>由 {@code WorldEngine.dispatchOneCharacter} 的 catch 调用；轻量短事务，失败隔离。</p>
     *
     * @param projectId 项目 ID
     *
     * @param ch 角色实体（非空）
     *
     * @param gameSecond 决策感知时刻（游戏秒）
     *
     * @param reason 缺失原因（异常消息/中断/提交失败等）
     */
    @Transactional
    public void recordMissing(Long projectId, CharacterProfileView ch,
                              long gameSecond, String reason) {
        if (projectId == null || ch == null || ch.characterId() == null) {
            return;
        }
        String reasonText = reason == null || reason.isBlank() ? "AI 决策异常" : reason;
        record(projectId, ch.characterId(), NpcRefs.of(ch.characterId()), gameSecond,
                DecisionSource.DECISION_MISSING, "决策缺失（" + reasonText + "）", "engine_tick");
        try {
            chroniclePort.append(new com.holzyn.actor.shared.dto.world.WorldChronicleCommand(
                    projectId,
                    Math.floorDiv(gameSecond, 86400L),
                    Math.floorDiv(gameSecond, 3600L),
                    "决策缺失记录",
                    "游戏时刻 " + WorldTimeText.formatGameTime(gameSecond / 3600L)
                            + "：角色「" + (ch.name() == null ? ch.characterId() : ch.name())
                            + "」本时段无决策记录（原因：" + reasonText + "），当前活动保持上一时段不变。",
                    1,
                    "decision_missing",
                    DecisionSource.DECISION_MISSING.name(),
                    "[\"" + NpcRefs.of(ch.characterId()) + "\"]"));
        } catch (Exception e) {
            log.warn("[决策台账] 决策缺失编年史写入失败（隔离继续）: project={} char={} : {}",
                    projectId, ch.characterId(), e.getMessage());
        }
    }

    /**
     * Persists the budget statistics of the tick that just closed (P0-03 measure 2).
     *
     * <p>The decision counters are counted from {@code [fromSecond, toSecond)} and are usually
     * zero here: the hourly fan-out leaves decisions waiting on the model after the engine has
     * moved on. {@link #finalizeRecentWindows} re-derives the windows that are still receiving
     * rows, so the counters fill in later; the budget numbers written here are final.</p>
     *
     * @param projectId project id
     *
     * @param fromSecond window lower bound, inclusive
     *
     * @param toSecond game second the tick advanced to, exclusive window upper bound
     *
     * @param budgetTotal AI budget of this tick
     *
     * @param budgetUsed AI budget this tick actually spent
     */
    @Transactional
    public void persistTickStat(Long projectId, Long fromSecond, Long toSecond,
                                int budgetTotal, int budgetUsed) {
        if (projectId == null || toSecond == null) {
            return;
        }
        if (tickStatPort == null) {
            return;
        }
        try {
            long[] counts = breakdown(projectId, fromSecond, toSecond);
            tickStatPort.record(projectId, toSecond, budgetTotal, budgetUsed,
                    (int) counts[3], (int) counts[0], (int) counts[1], (int) counts[2]);
        } catch (Exception e) {
            log.warn("[决策台账] tick 预算统计持久化失败（隔离继续）: project={} : {}",
                    projectId, e.getMessage());
        }
        finalizeRecentWindows(projectId);
    }

    /**
     * 按窗口统计各来源决策数：[0]=AI+AI_RETRY，[1]=FALLBACK_PROGRAMMATIC，[2]=DECISION_MISSING，
     * [3]=BUDGET_EXHAUSTED。
     */
    private long[] breakdown(Long projectId, Long fromSecond, Long toSecond) {
        long[] out = new long[4];
        List<ActorDecisionLogRepository.SourceCount> rows =
                decisionLogRepository.countBySourceBetween(projectId, fromSecond, toSecond);
        for (ActorDecisionLogRepository.SourceCount sc : rows) {
            DecisionSource src = DecisionSources.parse(sc.getSource());
            long cnt = sc.getCnt() == null ? 0 : sc.getCnt();
            if (src == null) {
                continue;
            }
            switch (src) {
                case AI, AI_RETRY -> out[0] += cnt;
                case FALLBACK_PROGRAMMATIC -> out[1] += cnt;
                case DECISION_MISSING -> out[2] += cnt;
                case BUDGET_EXHAUSTED -> out[3] += cnt;
            }
        }
        return out;
    }

    /**
     * Re-derives the decision counters of the windows that are still receiving rows.
     *
     * <p>A window is not final when it closes. The hourly fan-out hands each decision to a
     * dispatch pool and the engine keeps advancing once the barrier gives up, so a decision still
     * waiting on the model writes its ledger row minutes after its tick was recorded. The count
     * taken at close therefore reads zero however many decisions ran: on a real run the window
     * ending at 41883205769 was recorded at 12:33 and its four decisions landed 12:38 to 12:40.</p>
     *
     * <p>The newest windows are re-counted on every tick until they age out of the horizon. Only
     * the four decision counters are rewritten; the budget columns belong to the tick that closed
     * the window. Cost is one grouped query plus one update per window that changed.</p>
     *
     * @param projectId project id
     */
    private void finalizeRecentWindows(Long projectId) {
        List<WorldEngineTickStatView> windows;
        try {
            windows = tickStatPort.recent(projectId, WINDOW_REFRESH_TICKS);
        } catch (Exception e) {
            log.warn("[决策台账] tick 统计窗口回填失败（隔离继续）: project={} : {}",
                    projectId, e.getMessage());
            return;
        }
        if (windows == null || windows.size() < 2) {
            return;
        }
        // Newest first. The oldest re-derivable window is the second to last: the lower bound of a
        // window is the game second of the row after it.
        LocalDateTime horizon = LocalDateTime.now().minusMinutes(WINDOW_REFRESH_MINUTES);
        int last = -1;
        for (int i = 0; i + 1 < windows.size(); i++) {
            LocalDateTime createdAt = windows.get(i).createdAt();
            if (createdAt != null && createdAt.isBefore(horizon)) {
                break;
            }
            last = i;
        }
        if (last < 0) {
            return;
        }
        int count = last + 1;
        long fromSecond = windows.get(count).gameSecond();
        long toSecond = windows.get(0).gameSecond();
        if (fromSecond >= toSecond) {
            return;
        }
        int[][] fresh;
        try {
            fresh = countsByWindow(projectId, windows, count, fromSecond, toSecond);
        } catch (Exception e) {
            log.warn("[决策台账] tick 统计窗口回填查询失败（隔离继续）: project={} : {}",
                    projectId, e.getMessage());
            return;
        }
        for (int j = 0; j < count; j++) {
            WorldEngineTickStatView view = windows.get(count - 1 - j);
            int[] counts = fresh[j];
            if (sameCounts(view, counts)) {
                continue;
            }
            try {
                tickStatPort.record(projectId, view.gameSecond(), value(view.budgetTotal()),
                        value(view.budgetUsed()), counts[3], counts[0], counts[1], counts[2]);
            } catch (Exception e) {
                log.warn("[决策台账] tick 统计窗口回填写入失败（隔离继续）: project={} : {}",
                        projectId, e.getMessage());
            }
        }
    }

    /**
     * Buckets the per-second ledger counts into the windows under re-derivation.
     *
     * <p>Window {@code j} of the result covers {@code [ends[j-1], ends[j])}, with the ends ascending
     * as the index grows and {@code ends[0]} being the oldest window's lower bound.</p>
     */
    private int[][] countsByWindow(Long projectId, List<WorldEngineTickStatView> windows, int count,
                                   long fromSecond, long toSecond) {
        long[] ends = new long[count];
        for (int j = 0; j < count; j++) {
            ends[j] = windows.get(count - 1 - j).gameSecond();
        }
        int[][] out = new int[count][4];
        for (ActorDecisionLogRepository.SecondSourceCount row
                : decisionLogRepository.countBySecondAndSource(projectId, fromSecond, toSecond)) {
            long gameSecond = row.getGameSecond() == null ? fromSecond : row.getGameSecond();
            int window = windowOf(ends, gameSecond);
            DecisionSource src = window < 0 ? null : DecisionSources.parse(row.getSource());
            if (src == null) {
                continue;
            }
            int cnt = row.getCnt() == null ? 0 : row.getCnt().intValue();
            switch (src) {
                case AI, AI_RETRY -> out[window][0] += cnt;
                case FALLBACK_PROGRAMMATIC -> out[window][1] += cnt;
                case DECISION_MISSING -> out[window][2] += cnt;
                case BUDGET_EXHAUSTED -> out[window][3] += cnt;
            }
        }
        return out;
    }

    /** Index of the window holding a game second: the first window end above it. */
    private static int windowOf(long[] ends, long gameSecond) {
        for (int j = 0; j < ends.length; j++) {
            if (gameSecond < ends[j]) {
                return j;
            }
        }
        return -1;
    }

    /** Whether a stored window already carries these counters. */
    private static boolean sameCounts(WorldEngineTickStatView view, int[] counts) {
        return value(view.aiDecisions()) == counts[0]
                && value(view.fallbackDecisions()) == counts[1]
                && value(view.missingDecisions()) == counts[2]
                && value(view.exhaustedDecisions()) == counts[3];
    }

    /** Null-safe read of a nullable counter column. */
    private static int value(Integer v) {
        return v == null ? 0 : v;
    }

    /**
     * 某游戏日的决策来源统计（AI/兜底/预算降级/缺失 各数量 + 总数 + 占比；审计 P0-02 验收 1）。
     *
     * @param projectId 项目 ID
     *
     * @param gameDay 游戏日（自纪元起）
     *
     * @return 统计 Map（projectId/gameDay/total/bySource/ai/fallback/missing/unit）
     */
    public Map<String, Object> dayStats(Long projectId, Long gameDay) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("gameDay", gameDay);
        long total = decisionLogRepository.countByProjectIdAndGameDay(projectId, gameDay);
        out.put("total", total);
        Map<String, Long> bySource = new LinkedHashMap<>();
        long ai = 0, fallback = 0, missing = 0;
        for (ActorDecisionLogRepository.SourceCount sc : decisionLogRepository.countBySource(projectId, gameDay)) {
            String name = sc.getSource();
            long cnt = sc.getCnt() == null ? 0 : sc.getCnt();
            bySource.put(name, cnt);
            DecisionSource src = DecisionSources.parse(name);
            if (src == null) {
                continue;
            }
            switch (src) {
                case AI, AI_RETRY -> ai += cnt;
                case FALLBACK_PROGRAMMATIC, BUDGET_EXHAUSTED -> fallback += cnt;
                case DECISION_MISSING -> missing += cnt;
            }
        }
        out.put("bySource", bySource);
        out.put("ai", ai);
        out.put("fallback", fallback);
        out.put("missing", missing);
        out.put("aiRatio", ratio(ai, total));
        out.put("fallbackRatio", ratio(fallback, total));
        out.put("missingRatio", ratio(missing, total));
        out.put("unit", "决策点");
        return out;
    }

    /**
     * 某项目最近 N 轮 tick 预算统计（最新在前）。
     *
     * @param projectId 项目 ID
     *
     * @param limit 条数上限
     *
     * @return 统计列表（Map 形式）
     */
    public List<Map<String, Object>> recentTickStats(Long projectId, int limit) {
        if (tickStatPort == null) {
            return List.of();
        }
        return tickStatPort.recent(projectId, limit).stream()
                .map(DecisionLedgerService::tickStatRow)
                .toList();
    }

    /** 视图 → 端点行（字段名与既有 JSON 完全一致）。 */
    private static Map<String, Object> tickStatRow(WorldEngineTickStatView s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gameSecond", s.gameSecond());
        m.put("budgetTotal", s.budgetTotal());
        m.put("budgetUsed", s.budgetUsed());
        m.put("exhaustedDecisions", s.exhaustedDecisions());
        m.put("aiDecisions", s.aiDecisions());
        m.put("fallbackDecisions", s.fallbackDecisions());
        m.put("missingDecisions", s.missingDecisions());
        m.put("createdAt", s.createdAt() == null ? null : s.createdAt().toString());
        return m;
    }

    /** 占比（百分数，一位小数；total=0 返回 0）。 */
    private static double ratio(long part, long total) {
        return total <= 0 ? 0d : Math.round(part * 1000d / total) / 10d;
    }

    /** 字符串截断（列宽保护）。 */
    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max);
    }
}
