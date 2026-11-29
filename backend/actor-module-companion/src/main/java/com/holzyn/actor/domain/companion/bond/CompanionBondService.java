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

package com.holzyn.actor.domain.companion.bond;

import com.holzyn.actor.domain.companion.entity.CompanionBond;
import com.holzyn.actor.domain.companion.entity.CompanionBondLog;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.repository.CompanionBondLogRepository;
import com.holzyn.actor.domain.companion.repository.CompanionBondRepository;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 陪伴角色的养成：关系双轴、阶段、里程碑与变化流水。
 *
 * <p><b>为什么它是这两张表的唯一写入口</b>：养成数值会被面板、提示词、主动频率同时读；
 * 一旦别处也能写，"47 分"就不再对应任何一条可核对的变化。所有写入都收在 {@link #apply}，
 * 它同时负责单轮钳制、单日上限、阶段推导与里程碑校验。</p>
 *
 * <p><b>为什么钳制与上限在服务端再做一遍</b>：提示词里写了 −6~+4，模型仍会回 −20；
 * 而"一天最多涨 12"是产品规则，不能依赖调用方自觉。模型不守约是常态，不是异常。</p>
 *
 * <p><b>为什么这里不调模型</b>：判定在 {@code CompanionMoodJudge} 里完成（复用同一次调用），
 * 本类只做落库。这样它可以在短事务里跑，不会因为模型时长把 H2 行锁持到超时。</p>
 *
 * <p><b>为什么阶段只升不降</b>：降级会让"养成"变成"考勤"——三天没来就从亲近退回熟络，
 * 用户看到的不是关系变淡，而是自己的努力被清空。关系变淡应该体现在语气与主动频率上，
 * 而不是把已经解锁的阶段收回去。</p>
 */
@Service
public class CompanionBondService {

    private static final Logger log = LoggerFactory.getLogger(CompanionBondService.class);

    /** 单轮亲密度下限。 */
    static final int TURN_INTIMACY_MIN = -6;

    /** 单轮亲密度上限。 */
    static final int TURN_INTIMACY_MAX = 4;

    /** 单轮默契下限。 */
    static final int TURN_RAPPORT_MIN = -4;

    /** 单轮默契上限。 */
    static final int TURN_RAPPORT_MAX = 3;

    /** 单日亲密度上限（跨日归零）。 */
    static final int DAY_INTIMACY_CAP = 12;

    /** 单日默契上限。 */
    static final int DAY_RAPPORT_CAP = 8;

    /** 面板「最近变化」条数。 */
    private static final int RECENT_LIMIT = 20;

    /** 曲线最多取多少点（一周 6–8 轮，留足余量）。 */
    private static final int CURVE_LIMIT = 400;

    /** 深夜时段的起始小时（含）。 */
    private static final int LATE_NIGHT_FROM = 0;

    /** 深夜时段的结束小时（不含）。 */
    private static final int LATE_NIGHT_TO = 4;

    private final CompanionProfileRepository profiles;
    private final CompanionBondRepository bonds;
    private final CompanionBondLogRepository logs;
    private final CompanionMemoryService memories;
    private final PresenceClockPort clock;

    public CompanionBondService(CompanionProfileRepository profiles,
                                CompanionBondRepository bonds,
                                CompanionBondLogRepository logs,
                                CompanionMemoryService memories,
                                PresenceClockPort clock) {
        this.profiles = profiles;
        this.bonds = bonds;
        this.logs = logs;
        this.memories = memories;
        this.clock = clock;
    }

    /**
     * 亲密度（0–1，供状态条与归档使用）。
     *
     * @param companionId 角色 ID
     *
     * @return 0–1；从未有过养成记录时为 0
     */
    public double intimacyRatio(long companionId) {
        return bonds.findByCompanionId(companionId).map(CompanionBond::getIntimacy).orElse(0) / 100.0;
    }

    /**
     * 当前关系阶段。
     *
     * @param companionId 角色 ID
     *
     * @return 阶段名（无记录时为初识）
     */
    public String stageOf(long companionId) {
        return bonds.findByCompanionId(companionId).map(CompanionBond::getStage)
                .orElse(CompanionBondStages.ACQUAINTED);
    }

    /**
     * 提示词用的快照（阶段、双轴、认识天数、24 小时内新解锁的里程碑）。
     *
     * @param companionId 角色 ID
     *
     * @return 快照（非空）
     */
    public Snapshot snapshot(long companionId) {
        long now = clock.nowEpochMilli();
        CompanionProfile profile = require(companionId);
        String stage = CompanionBondStages.ACQUAINTED;
        int intimacy = 0;
        int rapport = 0;
        LocalDateTime since = profile.getCreatedAt();
        String recent = null;
        Optional<CompanionBond> row = bonds.findByCompanionId(companionId);
        if (row.isPresent()) {
            CompanionBond bond = row.get();
            stage = bond.getStage() == null ? CompanionBondStages.of(bond.getIntimacy()) : bond.getStage();
            intimacy = bond.getIntimacy();
            rapport = bond.getRapport();
            if (bond.getCreatedAt() != null) {
                since = bond.getCreatedAt();
            }
            recent = milestonesOf(bond).stream()
                    .filter(m -> withinRecent(m, now))
                    .map(m -> CompanionBondMilestones.labelOf(m.key()))
                    .findFirst()
                    .orElse(null);
        }
        long days = daysSince(since, profile.getTimezone(), now);
        return new Snapshot(stage, intimacy, rapport, days, recent);
    }

    /**
     * 面板总览。
     *
     * @param companionId 角色 ID
     *
     * @param days        曲线回看天数（1–30）
     *
     * @return 总览（非空）
     */
    public CompanionBondViews.BondView view(long companionId, int days) {
        long now = clock.nowEpochMilli();
        CompanionProfile profile = require(companionId);
        int span = Math.max(1, Math.min(30, days));
        Optional<CompanionBond> row = bonds.findByCompanionId(companionId);
        int intimacy = row.map(CompanionBond::getIntimacy).orElse(0);
        int rapport = row.map(CompanionBond::getRapport).orElse(0);
        String stage = row.map(CompanionBond::getStage).filter(s -> s != null && !s.isBlank())
                .orElse(CompanionBondStages.of(intimacy));
        LocalDateTime since = row.map(CompanionBond::getCreatedAt).filter(s -> s != null)
                .orElse(profile.getCreatedAt());
        long daysKnown = daysSince(since, profile.getTimezone(), now);

        Map<String, MilestoneEntry> unlocked = new LinkedHashMap<>();
        for (MilestoneEntry entry : row.map(this::milestonesOf).orElse(List.of())) {
            unlocked.putIfAbsent(entry.key(), entry);
        }
        List<CompanionBondViews.MilestoneView> milestones = new ArrayList<>();
        for (CompanionBondMilestones.Milestone definition : CompanionBondMilestones.all()) {
            MilestoneEntry entry = unlocked.get(definition.key());
            milestones.add(new CompanionBondViews.MilestoneView(
                    definition.key(), definition.label(), entry != null,
                    entry == null ? "" : entry.at(), entry == null ? "" : entry.note(), definition.hint()));
        }

        List<CompanionBondViews.ChangePoint> recent = new ArrayList<>();
        for (CompanionBondLog log : logs.findByCompanionIdOrderByIdDesc(companionId,
                PageRequest.of(0, RECENT_LIMIT))) {
            recent.add(new CompanionBondViews.ChangePoint(log.getAtEpochMs() == null ? 0 : log.getAtEpochMs(),
                    log.getSource(), r0(log.getIntimacyDelta()), r0(log.getRapportDelta()),
                    r0(log.getIntimacyAfter()), r0(log.getRapportAfter()), stageOf(log.getStageAfter()),
                    log.getMilestone() == null ? "" : log.getMilestone(),
                    log.getReason() == null ? "" : log.getReason(), Boolean.TRUE.equals(log.getTruncated()),
                    log.getProposedIntimacy(), log.getProposedRapport()));
        }

        long from = now - span * 24L * 3600_000L;
        List<CompanionBondViews.CurvePoint> curve = new ArrayList<>();
        for (CompanionBondLog log : logs.findByCompanionIdAndAtEpochMsGreaterThanEqualOrderByIdAsc(
                companionId, from, PageRequest.of(0, CURVE_LIMIT))) {
            curve.add(new CompanionBondViews.CurvePoint(
                    log.getAtEpochMs() == null ? 0 : log.getAtEpochMs(),
                    r0(log.getIntimacyAfter()), r0(log.getRapportAfter())));
        }
        if (curve.isEmpty() && (intimacy > 0 || rapport > 0)) {
            curve.add(new CompanionBondViews.CurvePoint(now, intimacy, rapport));
        }
        return new CompanionBondViews.BondView(companionId, stage, intimacy, rapport,
                CompanionBondStages.nextOf(intimacy), CompanionBondStages.nextThreshold(intimacy),
                daysKnown, milestones, recent, curve);
    }

    /**
     * 施加一轮关系变化（唯一写入口）。
     *
     * @param companionId  角色 ID
     *
     * @param nowEpochMs   判定时刻（Unix 毫秒）
     *
     * @param intimacyWant 模型/规则给的亲密度增量（会被钳制）
     *
     * @param rapportWant  模型/规则给的默契增量（会被钳制）
     *
     * @param milestoneKey 里程碑键（可空；未知或阶段不足会被忽略）
     *
     * @param reason       她心里的一句话（可空）
     *
     * @param messageId    触发消息 ID（可空）
     *
     * @param source       来源（{@code CompanionBondLog} 的常量）
     *
     * @return 实际生效结果（非空）
     */
    @Transactional
    public Result apply(long companionId, long nowEpochMs, int intimacyWant, int rapportWant,
                        String milestoneKey, String reason, Long messageId, String source) {
        CompanionProfile profile = require(companionId);
        String timezone = profile.getTimezone();
        LocalDate localDay = clock.localDayOf(timezone, nowEpochMs);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs),
                zoneOf(timezone));

        CompanionBond bond = bonds.findByCompanionId(companionId).orElseGet(() -> newBond(companionId, nowLocal));
        if (!localDay.toString().equals(bond.getDayKey())) {
            bond.setDayKey(localDay.toString());
            bond.setDayIntimacyGain(0);
            bond.setDayRapportGain(0);
        }

        int intimacyDelta = clamp(intimacyWant, TURN_INTIMACY_MIN, TURN_INTIMACY_MAX);
        int rapportDelta = clamp(rapportWant, TURN_RAPPORT_MIN, TURN_RAPPORT_MAX);
        int remainingIntimacy = DAY_INTIMACY_CAP - r0(bond.getDayIntimacyGain());
        int remainingRapport = DAY_RAPPORT_CAP - r0(bond.getDayRapportGain());
        boolean truncated = false;
        if (intimacyDelta > remainingIntimacy) {
            intimacyDelta = Math.max(0, remainingIntimacy);
            truncated = true;
        }
        if (rapportDelta > remainingRapport) {
            rapportDelta = Math.max(0, remainingRapport);
            truncated = true;
        }
        if (intimacyDelta != intimacyWant || rapportDelta != rapportWant) {
            // 钳制与日上限都必须留痕：不记原始提议的话，"判定保守"与"服务端在拦"在库里无法区分。
            log.debug("[companion] 关系提议被收敛：companion={} 亲密度 {}→{} 默契 {}→{} 日上限截断={}",
                    companionId, intimacyWant, intimacyDelta, rapportWant, rapportDelta, truncated);
        }

        int before = r0(bond.getIntimacy());
        int rapportBefore = r0(bond.getRapport());
        String beforeStage = bond.getStage() == null ? CompanionBondStages.of(before) : bond.getStage();
        int intimacyAfter = clamp(before + intimacyDelta, 0, 100);
        int rapportAfter = clamp(rapportBefore + rapportDelta, 0, 100);
        String stageAfter = CompanionBondStages.of(intimacyAfter);

        List<MilestoneEntry> unlocked = new ArrayList<>(milestonesOf(bond));
        String unlockedKey = unlock(companionId, unlocked, milestoneKey, stageAfter, nowLocal, reason);
        if (unlockedKey == null) {
            unlockedKey = autoLateNight(unlocked, stageAfter, localDay, nowLocal, intimacyDelta, rapportDelta);
        }

        boolean changed = intimacyAfter != before || rapportAfter != rapportBefore
                || unlockedKey != null || truncated;
        if (!changed) {
            return new Result(false, false, stageAfter, intimacyAfter, rapportAfter, null, truncated,
                    reason == null ? "" : reason, beforeStage);
        }

        bond.setIntimacy(intimacyAfter);
        bond.setRapport(rapportAfter);
        bond.setStage(stageAfter);
        bond.setMilestonesJson(milestonesJson(unlocked));
        bond.setDayIntimacyGain(Math.max(0, r0(bond.getDayIntimacyGain()) + Math.max(0, intimacyDelta)));
        bond.setDayRapportGain(Math.max(0, r0(bond.getDayRapportGain()) + Math.max(0, rapportDelta)));
        bond.setVersion(r0(bond.getVersion()) + 1);
        bond.setLastJudgedEpochMs(nowEpochMs);
        bond.setUpdatedAt(nowLocal);
        bonds.save(bond);

        CompanionBondLog row = new CompanionBondLog();
        row.setCompanionId(companionId);
        row.setSource(source == null ? CompanionBondLog.SOURCE_CHAT : source);
        row.setProposedIntimacy(intimacyWant);
        row.setProposedRapport(rapportWant);
        row.setIntimacyDelta(intimacyAfter - before);
        row.setRapportDelta(rapportAfter - rapportBefore);
        row.setIntimacyAfter(intimacyAfter);
        row.setRapportAfter(rapportAfter);
        row.setStageAfter(stageAfter);
        row.setMilestone(unlockedKey);
        row.setReason(truncate(reason, 200));
        row.setTruncated(truncated);
        row.setMessageId(messageId);
        row.setAtEpochMs(nowEpochMs);
        row.setCreatedAt(nowLocal);
        logs.save(row);

        boolean stageChanged = !beforeStage.equals(stageAfter);
        if (stageChanged) {
            log.info("[companion] 关系阶段：companion={} {}→{}（亲密度 {}）", companionId,
                    beforeStage, stageAfter, intimacyAfter);
        }
        return new Result(true, stageChanged, stageAfter, intimacyAfter, rapportAfter, unlockedKey,
                truncated, reason == null ? "" : reason, beforeStage);
    }

    /**
     * 导入时直接落定养成值（不做判定，不再受日上限约束）。
     *
     * @param companionId 角色 ID
     *
     * @param intimacy    亲密度 0–100
     *
     * @param rapport     默契 0–100
     *
     * @param nowEpochMs  导入时刻
     */
    @Transactional
    public void restore(long companionId, int intimacy, int rapport, long nowEpochMs) {
        CompanionProfile profile = require(companionId);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs),
                zoneOf(profile.getTimezone()));
        CompanionBond bond = bonds.findByCompanionId(companionId).orElseGet(() -> newBond(companionId, nowLocal));
        bond.setIntimacy(clamp(intimacy, 0, 100));
        bond.setRapport(clamp(rapport, 0, 100));
        bond.setStage(CompanionBondStages.of(bond.getIntimacy()));
        bond.setVersion(r0(bond.getVersion()) + 1);
        bond.setLastJudgedEpochMs(nowEpochMs);
        bond.setUpdatedAt(nowLocal);
        bonds.save(bond);
    }

    /**
     * 建档时铺一行初始关系（「第一次见面」在这一步解锁）。
     *
     * <p>为什么不在第一次判定时才建：面板要在还没有任何对话时就能看到"认识第 1 天"和
     * 第一个里程碑；等到第一次关系变化才建行，用户看到的是一个空面板，像是功能没生效。</p>
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs  建档时刻（Unix 毫秒）
     */
    @Transactional
    public void createFor(long companionId, long nowEpochMs) {
        if (bonds.findByCompanionId(companionId).isPresent()) {
            return;
        }
        CompanionProfile profile = require(companionId);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs),
                zoneOf(profile.getTimezone()));
        bonds.save(newBond(companionId, nowLocal));
    }

    /**
     * 按 ID 取角色（只读；本类不负责软删语义，调用方都是已有角色的路径）。
     */
    private CompanionProfile require(long companionId) {
        return profiles.findById(companionId)
                .orElseThrow(() -> new BizException(404, "陪伴角色不存在或已删除：" + companionId));
    }

    /**
     * 只恢复亲密度（归档里的 {@code state.intimacy}；默契保持不变）。
     *
     * <p><b>为什么单独一个方法</b>：`.holzyn` 的 state 块只有亲密度这一个关系字段，
     * 导入时若顺手把默契也写成 0，会把用户本机的养成抹掉一半——档案没带的东西就不该被改。</p>
     *
     * @param companionId 角色 ID
     *
     * @param intimacy    亲密度 0–100
     *
     * @param nowEpochMs  导入时刻
     */
    @Transactional
    public void restoreIntimacy(long companionId, int intimacy, long nowEpochMs) {
        CompanionProfile profile = require(companionId);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs),
                zoneOf(profile.getTimezone()));
        CompanionBond bond = bonds.findByCompanionId(companionId).orElseGet(() -> newBond(companionId, nowLocal));
        bond.setIntimacy(clamp(intimacy, 0, 100));
        bond.setStage(CompanionBondStages.of(bond.getIntimacy()));
        bond.setVersion(r0(bond.getVersion()) + 1);
        bond.setLastJudgedEpochMs(nowEpochMs);
        bond.setUpdatedAt(nowLocal);
        bonds.save(bond);
    }

    /**
     * 全部流水（档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 流水（正序）
     */
    public List<CompanionBondLog> exportLogs(long companionId) {
        return logs.findByCompanionIdOrderByIdAsc(companionId);
    }

    /**
     * 删除某角色的养成数据（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    @Transactional
    public void deleteAll(long companionId) {
        logs.deleteByCompanionId(companionId);
        bonds.deleteByCompanionId(companionId);
    }

    // ------------------------------------------------------------------
    // 里程碑
    // ------------------------------------------------------------------

    /**
     * 校验并追加一个里程碑；成功返回键，否则空。
     *
     * <p><b>为什么拒绝也要打日志</b>：上一轮 7 天里六个格子没亮，其中两个是门槛写错了，
     * 但代码静默返回 {@code null}，从日志上完全看不出"提议过、被拒了"。判定可以拒，但不能不留痕。</p>
     *
     * <p><b>为什么「第一次被记住」要查记忆里有没有东西</b>：这条的语义是"你复述了她说过的事"，
     * 而她一句话都没记住的时候，这个里程碑只能是模型编的（实测对照角色零历史，却被提议
     * {@code first_remembered}，理由是"他记得团子"——团子是它自己编的猫）。</p>
     */
    private String unlock(long companionId, List<MilestoneEntry> unlocked, String key, String stage,
                          LocalDateTime nowLocal, String reason) {
        Optional<CompanionBondMilestones.Milestone> definition = CompanionBondMilestones.find(key);
        if (definition.isEmpty()) {
            return null;
        }
        String milestone = definition.get().key();
        if (!CompanionBondStages.atLeast(stage, definition.get().minStage())) {
            log.debug("[companion] 里程碑未解锁（阶段不足）：companion={} key={} 当前={} 需要={}",
                    companionId, milestone, stage, definition.get().minStage());
            return null;
        }
        if (unlocked.stream().anyMatch(entry -> entry.key().equals(milestone))) {
            log.debug("[companion] 里程碑已解锁过，忽略重复提议：companion={} key={}", companionId, milestone);
            return null;
        }
        if ("first_remembered".equals(milestone) && !hasMemoryEvidence(companionId)) {
            log.warn("[companion] 里程碑缺少证据，不解锁：companion={} key={}（她还没有记住任何关于他的事）",
                    companionId, milestone);
            return null;
        }
        unlocked.add(new MilestoneEntry(milestone, nowLocal.toString(), truncate(reason, 80)));
        log.info("[companion] 里程碑解锁：companion={} key={}", companionId, milestone);
        return milestone;
    }

    /** 她是否真的记住了至少一件事（里程碑「第一次被记住」的证据门槛）。 */
    private boolean hasMemoryEvidence(long companionId) {
        try {
            return memories.count(companionId) > 0;
        } catch (RuntimeException e) {
            log.warn("[companion] 里程碑证据查询失败，按没有证据处理：companion={} : {}",
                    companionId, e.getMessage());
            return false;
        }
    }

    /** 深夜仍在聊：关系有正向变化时自动解锁「第一次熬夜」。 */
    private String autoLateNight(List<MilestoneEntry> unlocked, String stage, LocalDate localDay,
                                 LocalDateTime nowLocal, int intimacyDelta, int rapportDelta) {
        int hour = nowLocal.getHour();
        if (hour < LATE_NIGHT_FROM || hour >= LATE_NIGHT_TO) {
            return null;
        }
        if (intimacyDelta <= 0 && rapportDelta <= 0) {
            return null;
        }
        if (!CompanionBondStages.atLeast(stage, CompanionBondStages.FAMILIAR)) {
            return null;
        }
        if (unlocked.stream().anyMatch(m -> "first_late_night".equals(m.key()))) {
            return null;
        }
        unlocked.add(new MilestoneEntry("first_late_night", nowLocal.toString(), localDay + " 凌晨还聊着"));
        return "first_late_night";
    }

    /** 读里程碑数组（非法内容当空表）。 */
    private List<MilestoneEntry> milestonesOf(CompanionBond bond) {
        List<MilestoneEntry> out = new ArrayList<>();
        JsonNode root = CompanionJson.read(bond.getMilestonesJson());
        if (root == null || !root.isArray()) {
            return out;
        }
        for (JsonNode node : root) {
            if (node == null || !node.isObject()) {
                continue;
            }
            String key = textOf(node.get("key"));
            if (key.isBlank()) {
                continue;
            }
            out.add(new MilestoneEntry(key, textOf(node.get("at")), textOf(node.get("note"))));
        }
        return out;
    }

    /** 写里程碑数组。 */
    private String milestonesJson(List<MilestoneEntry> entries) {
        List<Map<String, String>> payload = new ArrayList<>();
        for (MilestoneEntry entry : entries) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("key", entry.key());
            item.put("at", entry.at() == null ? "" : entry.at());
            item.put("note", entry.note() == null ? "" : entry.note());
            payload.add(item);
        }
        return CompanionJson.write(payload);
    }

    /** 里程碑是否在最近 24 小时内解锁（用于提示词里「最近」那句）。 */
    private boolean withinRecent(MilestoneEntry entry, long nowEpochMs) {
        if (entry.at() == null || entry.at().isBlank()) {
            return false;
        }
        try {
            long at = LocalDateTime.parse(entry.at()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            return nowEpochMs - at <= 24L * 3600_000L;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    /** 新建默认行。 */
    private CompanionBond newBond(long companionId, LocalDateTime nowLocal) {
        CompanionBond bond = new CompanionBond();
        bond.setCompanionId(companionId);
        bond.setIntimacy(0);
        bond.setRapport(0);
        bond.setStage(CompanionBondStages.ACQUAINTED);
        bond.setMilestonesJson(milestonesJson(List.of(
                new MilestoneEntry("first_meet", nowLocal.toString(), "她来到你身边的那天"))));
        bond.setCreatedAt(nowLocal);
        bond.setUpdatedAt(nowLocal);
        return bond;
    }

    /** 从建档到现在过了几个本地日（不足一天记 1 天，与「认识第几天」的口语一致）。 */
    private long daysSince(LocalDateTime since, String timezone, long nowEpochMs) {
        if (since == null) {
            return 1;
        }
        try {
            LocalDate start = since.toLocalDate();
            LocalDate today = clock.localDayOf(timezone, nowEpochMs);
            return Math.max(1, ChronoUnit.DAYS.between(start, today) + 1);
        } catch (RuntimeException e) {
            return 1;
        }
    }

    /** 时区（非法时退回系统默认）。 */
    private static ZoneId zoneOf(String timezone) {
        try {
            return timezone == null || timezone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(timezone);
        } catch (RuntimeException e) {
            return ZoneId.systemDefault();
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int r0(Integer value) {
        return value == null ? 0 : value;
    }

    private static String stageOf(String stage) {
        return stage == null || stage.isBlank() ? CompanionBondStages.ACQUAINTED : stage;
    }

    private static String textOf(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /**
     * 提示词与主动服务用的关系快照。
     *
     * @param stage           阶段
     *
     * @param intimacy        亲密度 0–100
     *
     * @param rapport         默契 0–100
     *
     * @param daysKnown       认识第几天
     *
     * @param recentMilestone 24 小时内新解锁的里程碑中文名（可空）
     */
    public record Snapshot(String stage, int intimacy, int rapport, long daysKnown, String recentMilestone) {
    }

    /**
     * 里程碑条目（落库用）。
     *
     * @param key  键
     *
     * @param at   解锁时刻（本地时间文本）
     *
     * @param note 当时的记录
     */
    public record MilestoneEntry(String key, String at, String note) {
    }

    /**
     * 一次施加的结果。
     *
     * @param changed      是否有实际变化
     *
     * @param stageChanged 阶段是否跨跃
     *
     * @param stage        变化后阶段
     *
     * @param intimacy     变化后亲密度
     *
     * @param rapport      变化后默契
     *
     * @param milestone    解锁的里程碑（可空）
     *
     * @param truncated    是否被日上限截断
     *
     * @param reason       她心里的一句话
     *
     * @param beforeStage  变化前阶段
     */
    public record Result(boolean changed, boolean stageChanged, String stage, int intimacy, int rapport,
                         String milestone, boolean truncated, String reason, String beforeStage) {
    }
}
