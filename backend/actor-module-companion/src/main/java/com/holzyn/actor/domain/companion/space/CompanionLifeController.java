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

package com.holzyn.actor.domain.companion.space;

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.bond.CompanionBondViews;
import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import com.holzyn.actor.domain.companion.entity.CompanionDiary;
import com.holzyn.actor.domain.companion.entity.CompanionMoodLog;
import com.holzyn.actor.domain.companion.entity.CompanionNote;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.life.CompanionCommitmentService;
import com.holzyn.actor.domain.companion.life.CompanionDiaryService;
import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.life.CompanionMoodLogService;
import com.holzyn.actor.domain.companion.life.CompanionNoteService;
import com.holzyn.actor.domain.companion.life.CompanionProactiveService;
import com.holzyn.actor.domain.companion.plugin.CompanionAvailability;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 陪伴生活接口：心情曲线、日记、惦记、自己的时间，以及一次手动主动评估。
 *
 * <p><b>为什么这些读写都在一个控制器里</b>：它们共用同一个前缀与同一套"角色必须存在"的校验，
 * 拆成四个控制器会让重复的前置校验变成四份，而其中一份漏掉就会让软删的角色还能读到日记。</p>
 *
 * <p><b>为什么主动评估是 POST 而不是定时器专用</b>：定时器自己会跑；这个端点存在的意义是让用户
 * （和验收）能立刻看到"她现在会不会找我"。它同样过抑制清单与概率——调试端点不该绕过产品规则，
 * 否则验收看到的行为与真实行为不是一回事。</p>
 */
@RestController
@RequestMapping("/api/companions/{companionId}")
public class CompanionLifeController {

    /** 心情曲线默认取多少天。 */
    private static final int DEFAULT_MOOD_DAYS = 7;

    /** 每天大约取几个点（节拍是分钟级，曲线不需要比这更密）。 */
    private static final int POINTS_PER_DAY = 12;

    /** 日记列表默认条数。 */
    private static final int DEFAULT_DIARY_LIMIT = 30;

    /** 笔记列表默认条数。 */
    private static final int DEFAULT_NOTE_LIMIT = 30;

    private final CompanionAvailability availability;
    private final CompanionProfileService profiles;
    private final CompanionLifeService life;
    private final CompanionMoodLogService moodLogs;
    private final CompanionDiaryService diaries;
    private final CompanionCommitmentService commitments;
    private final CompanionNoteService notes;
    private final CompanionProactiveService proactive;
    private final CompanionBondService bonds;

    public CompanionLifeController(CompanionAvailability availability,
                                   CompanionProfileService profiles,
                                   CompanionLifeService life,
                                   CompanionMoodLogService moodLogs,
                                   CompanionDiaryService diaries,
                                   CompanionCommitmentService commitments,
                                   CompanionNoteService notes,
                                   CompanionProactiveService proactive,
                                   CompanionBondService bonds) {
        this.availability = availability;
        this.profiles = profiles;
        this.life = life;
        this.moodLogs = moodLogs;
        this.diaries = diaries;
        this.commitments = commitments;
        this.notes = notes;
        this.proactive = proactive;
        this.bonds = bonds;
    }

    /**
     * 养成总览（阶段 / 双轴 / 里程碑 / 曲线 / 最近变化）。
     *
     * @param companionId 角色 ID
     *
     * @param days 曲线回看天数（1–30，默认 7）
     *
     * @return 总览
     */
    @GetMapping("/bond")
    public R<CompanionBondViews.BondView> bond(@PathVariable Long companionId,
                                               @RequestParam(required = false) Integer days) {
        availability.requireEnabled();
        profiles.require(companionId);
        int span = days == null ? DEFAULT_MOOD_DAYS : Math.max(1, Math.min(30, days));
        return R.ok(bonds.view(companionId, span));
    }

    /**
     * 心情曲线（按时间正序）。
     *
     * @param companionId 角色 ID
     *
     * @param days 取最近几天（1–30，默认 7）
     *
     * @return 曲线点
     */
    @GetMapping("/mood")
    public R<List<CompanionLifeViews.MoodPoint>> mood(@PathVariable Long companionId,
                                                      @RequestParam(required = false) Integer days) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        int span = days == null ? DEFAULT_MOOD_DAYS : Math.max(1, Math.min(30, days));
        List<CompanionLifeViews.MoodPoint> points = new ArrayList<>();
        for (CompanionMoodLog row : moodLogs.curve(companionId, span * POINTS_PER_DAY)) {
            points.add(new CompanionLifeViews.MoodPoint(epochOf(profile, row.getCreatedAt()),
                    row.getMood(), row.getDelta(), row.getReason(), row.getSource()));
        }
        return R.ok(points);
    }

    /**
     * 日记列表（按日期倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限（1–60，默认 30）
     *
     * @return 日记列表
     */
    @GetMapping("/diary")
    public R<List<CompanionLifeViews.DiaryView>> diary(@PathVariable Long companionId,
                                                       @RequestParam(required = false) Integer limit) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        int size = limit == null ? DEFAULT_DIARY_LIMIT : Math.max(1, Math.min(60, limit));
        List<CompanionLifeViews.DiaryView> views = new ArrayList<>();
        for (CompanionDiary row : diaries.recent(companionId, size)) {
            views.add(toView(profile, row));
        }
        return R.ok(views);
    }

    /**
     * 手动写今天的日记（已经写过时返回那一篇）。
     *
     * @param companionId 角色 ID
     *
     * @param date 可选：要补的日期（YYYY-MM-DD，缺省为她的今天）
     *
     * @return 日记
     */
    @PostMapping("/diary")
    public R<CompanionLifeViews.DiaryView> writeDiary(@PathVariable Long companionId,
                                                      @RequestParam(required = false) String date) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        LocalDate day;
        if (date == null || date.isBlank()) {
            day = life.localDayOf(profile, nowMs);
        } else {
            try {
                day = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new BizException(400, "日期格式必须是 YYYY-MM-DD，实际=" + date);
            }
        }
        CompanionDiary row = diaries.write(profile, day, nowMs);
        return R.ok(toView(profile, row));
    }

    /**
     * 惦记列表（按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @return 惦记列表
     */
    @GetMapping("/commitments")
    public R<List<CompanionLifeViews.CommitmentView>> commitments(@PathVariable Long companionId) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        List<CompanionLifeViews.CommitmentView> views = new ArrayList<>();
        for (CompanionCommitment row : commitments.all(companionId)) {
            views.add(toView(profile, row));
        }
        return R.ok(views);
    }

    /**
     * 新增一条惦记（用户手动记下"到点提醒我"）。
     *
     * @param companionId 角色 ID
     *
     * @param body 惦记内容
     *
     * @return 落库后的惦记
     */
    @PostMapping("/commitments")
    public R<CompanionLifeViews.CommitmentView> addCommitment(@PathVariable Long companionId,
                                                              @RequestBody(required = false)
                                                              CompanionLifeViews.CommitmentDraft body) {
        availability.requireEnabled();
        if (body == null || body.content() == null || body.content().isBlank()) {
            throw new BizException(400, "惦记的内容不能为空");
        }
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        LocalDateTime now = localOf(profile, nowMs);
        LocalDateTime dueAt = body.dueAtEpochMilli() == null
                ? null : localOf(profile, body.dueAtEpochMilli());
        CompanionCommitment row = commitments.add(companionId,
                body.kind() == null ? CompanionCommitment.KIND_CARE : body.kind(),
                body.content(), dueAt, now, null);
        return R.ok(toView(profile, row));
    }

    /**
     * 取消一条惦记（只允许 pending → cancelled）。
     *
     * @param companionId 角色 ID
     *
     * @param commitmentId 惦记 ID
     *
     * @param body 目标状态
     *
     * @return 取消后的惦记
     */
    @PutMapping("/commitments/{commitmentId}")
    public R<CompanionLifeViews.CommitmentView> updateCommitment(@PathVariable Long companionId,
                                                                 @PathVariable Long commitmentId,
                                                                 @RequestBody(required = false)
                                                                 CompanionLifeViews.CommitmentPatch body) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        String status = body == null || body.status() == null ? "" : body.status().trim();
        if (!CompanionCommitment.STATUS_CANCELLED.equals(status)) {
            throw new BizException(400, "只支持把惦记改成 cancelled（到点触发由她自己处理）");
        }
        CompanionCommitment row = commitments.cancel(commitmentId, localOf(profile, life.now()));
        if (row == null) {
            throw new BizException(404, "没有这条待触发的惦记");
        }
        return R.ok(toView(profile, row));
    }

    /**
     * 自己的时间（笔记流，不含没说出口的独白）。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限（1–60，默认 30）
     *
     * @return 笔记列表
     */
    @GetMapping("/notes")
    public R<List<CompanionLifeViews.NoteView>> notes(@PathVariable Long companionId,
                                                      @RequestParam(required = false) Integer limit) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        int size = limit == null ? DEFAULT_NOTE_LIMIT : Math.max(1, Math.min(60, limit));
        List<CompanionLifeViews.NoteView> views = new ArrayList<>();
        for (CompanionNote row : notes.recent(companionId, size)) {
            views.add(new CompanionLifeViews.NoteView(row.getId(), row.getTopic(), row.getSummary(),
                    row.getSourceKind(), row.isShared(), epochOf(profile, row.getCreatedAt())));
        }
        return R.ok(views);
    }

    /**
     * 立刻评估一次主动（受抑制清单与概率约束；抖中且说出话才产生消息）。
     *
     * @param companionId 角色 ID
     *
     * @return 评估结果（命中与否、概率、是否真的说了话）
     */
    @PostMapping("/proactive/trigger")
    public R<Map<String, Object>> triggerProactive(@PathVariable Long companionId) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        var outcome = proactive.trigger(profile, nowMs);
        if (outcome.isEmpty()) {
            return R.ok(Map.of("fired", false, "spoken", false,
                    "note", "被抑制或没掷中（她可以想你但没打扰你）"));
        }
        var value = outcome.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fired", true);
        body.put("spoken", value.spoken());
        body.put("kind", value.kind());
        body.put("probability", value.probability());
        body.put("messageId", value.messageId() == null ? 0L : value.messageId());
        if (!value.spoken()) {
            body.put("note", value.degraded()
                    ? "她想说，但这轮没能说出口（模型或网关不可用）"
                    : "她想说，这次忍住了（只留了独白）");
        }
        return R.ok(body);
    }

    private CompanionLifeViews.DiaryView toView(CompanionProfile profile, CompanionDiary row) {
        return new CompanionLifeViews.DiaryView(row.getId(),
                row.getLocalDate() == null ? "" : row.getLocalDate().toString(),
                row.getContent(), row.getMoodSummary(), epochOf(profile, row.getCreatedAt()));
    }

    private CompanionLifeViews.CommitmentView toView(CompanionProfile profile, CompanionCommitment row) {
        return new CompanionLifeViews.CommitmentView(row.getId(), row.getKind(), row.getContent(),
                row.getDueAt() == null ? null : epochOf(profile, row.getDueAt()),
                row.getStatus(), row.getPostponeCount() == null ? 0 : row.getPostponeCount(),
                epochOf(profile, row.getCreatedAt()));
    }

    private static long epochOf(CompanionProfile profile, LocalDateTime time) {
        if (time == null) {
            return 0L;
        }
        return time.atZone(ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone()))
                .toInstant().toEpochMilli();
    }

    private static LocalDateTime localOf(CompanionProfile profile, long epochMilli) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli),
                ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone()));
    }
}
