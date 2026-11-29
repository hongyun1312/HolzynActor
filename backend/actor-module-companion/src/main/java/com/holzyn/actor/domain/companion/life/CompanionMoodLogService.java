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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.entity.CompanionMoodLog;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.repository.CompanionMoodLogRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 心情变化记录的唯一写入口（心情曲线的数据源）。
 *
 * <p><b>写不写是这里判的，不是调用方判的</b>：落库门槛（基调 |delta|≥6 或某项瞬态 |变化|≥20）如果
 * 分散在对话、事件、手动修正三处，迟早会出现一处写了、一处没写，曲线于是变成"有时候有节点"的
 * 断线。门槛收在这里，调用方只管把"这次变了多少"交上来。</p>
 *
 * <p><b>为什么读出来要倒序再翻回来</b>：曲线按时间正序展示，而最近 N 条必须按倒序取——正序取到的
 * 是"最早的 N 条"，画出来永远停在很久以前。</p>
 */
@Service
public class CompanionMoodLogService {

    /** 落库门槛：基调变化至少这么大。 */
    static final int MOOD_THRESHOLD = 6;

    /** 落库门槛：任一项瞬态变化至少这么大。 */
    static final int DIM_THRESHOLD = 20;

    /** 相对上一个采样点的累计漂移：够这么大也记一个点（慢慢变也是变）。 */
    static final int DRIFT_THRESHOLD = 6;

    /** 两个采样点之间最长允许间隔（小时）：到了就补一个点，曲线才不会只剩"大起大落"的那几天。 */
    static final long MAX_GAP_HOURS = 4;

    /** 曲线一次最多取多少点（再多的点在一张折线图上没有信息量，只会更慢）。 */
    private static final int MAX_POINTS = 240;

    private final CompanionMoodLogRepository logs;

    public CompanionMoodLogService(CompanionMoodLogRepository logs) {
        this.logs = logs;
    }

    /**
     * 记一次心情变化（未过门槛时静默丢弃）。
     *
     * <p><b>为什么门槛不只看"这一次变了多少"</b>：实测 49 次判定、基调从 65 漂到 78，曲线却是空白——
     * 因为单次变化最大只有 5（聊天来源还要减半），永远够不到"一次动 6 分"。曲线要的是"她这阵子怎么样"，
     * 那就必须同时认三种信号：一次明显的起伏、相对上一个点的累计漂移、以及距上个点够久。
     * 只认第一种，画出来的不是曲线，是"几次吵架"。</p>
     *
     * @param profile 角色（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @param moodAfter 变化后的基调
     *
     * @param delta 本次基调变化（已含来源系数）
     *
     * @param dims 本次瞬态变化
     *
     * @param reason 她心里的一句话
     *
     * @param source 来源
     *
     * @param confidence 置信度（规则化判定传空）
     *
     * @return 是否落库
     */
    @Transactional
    public boolean record(CompanionProfile profile, long nowEpochMs, int moodAfter, int delta,
                          Map<String, Integer> dims, String reason, String source, Integer confidence) {
        Optional<CompanionMoodLog> last = logs.findFirstByCompanionIdOrderByIdDesc(profile.getId());
        LocalDateTime at = localOf(profile, nowEpochMs);
        if (!worthPoint(last.orElse(null), at, moodAfter, delta, dims)) {
            return false;
        }
        CompanionMoodLog row = new CompanionMoodLog();
        row.setCompanionId(profile.getId());
        row.setMood(moodAfter);
        row.setDelta(delta);
        row.setDimsJson(CompanionJson.write(dims == null ? Map.of() : dims));
        row.setReason(reason == null || reason.isBlank() ? null : clip(reason, 200));
        row.setSource(source == null ? CompanionMoodLog.SOURCE_EVENT : source);
        row.setConfidence(confidence);
        row.setCreatedAt(at);
        logs.save(row);
        return true;
    }

    /**
     * 这一次够不够记一个点（显著变化 / 累计漂移 / 距上个点够久）。
     *
     * @param last 上一个点（可空＝还没有任何记录）
     *
     * @param at 本次时刻（她的本地时间）
     *
     * @param moodAfter 变化后的基调
     *
     * @param delta 本次变化
     *
     * @param dims 本次瞬态变化
     *
     * @return true=该记
     */
    static boolean worthPoint(CompanionMoodLog last, LocalDateTime at, int moodAfter, int delta,
                              Map<String, Integer> dims) {
        if (worthRecording(delta, dims)) {
            return true;
        }
        if (last == null) {
            // 第一个点无论如何都要有：没有起点，后面的曲线只是"两次变化之间的连线"
            return true;
        }
        if (Math.abs(moodAfter - (last.getMood() == null ? moodAfter : last.getMood())) >= DRIFT_THRESHOLD) {
            return true;
        }
        LocalDateTime previous = last.getCreatedAt();
        return previous == null || at == null || Duration.between(previous, at).toHours() >= MAX_GAP_HOURS;
    }

    /**
     * 心情曲线（按时间正序）。
     *
     * @param companionId 角色 ID
     *
     * @param maxPoints 取点数（1–240）
     *
     * @return 点列表（正序；没有记录时为空）
     */
    public List<CompanionMoodLog> curve(long companionId, int maxPoints) {
        int size = Math.max(1, Math.min(MAX_POINTS, maxPoints));
        List<CompanionMoodLog> desc = logs.findByCompanionIdOrderByIdDesc(companionId, PageRequest.of(0, size));
        List<CompanionMoodLog> ordered = new ArrayList<>(desc);
        Collections.reverse(ordered);
        return ordered;
    }

    /**
     * 某角色的记录条数（诊断用）。
     *
     * @param companionId 角色 ID
     *
     * @return 条数
     */
    public long count(long companionId) {
        return logs.countByCompanionId(companionId);
    }

    /**
     * 是否够格落库。
     *
     * @param delta 基调变化
     *
     * @param dims 瞬态变化
     *
     * @return true=值得记一行
     */
    static boolean worthRecording(int delta, Map<String, Integer> dims) {
        if (Math.abs(delta) >= MOOD_THRESHOLD) {
            return true;
        }
        if (dims == null) {
            return false;
        }
        for (Map.Entry<String, Integer> entry : new LinkedHashMap<>(dims).entrySet()) {
            Integer value = entry.getValue();
            if (value != null && Math.abs(value) >= DIM_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private static LocalDateTime localOf(CompanionProfile profile, long nowEpochMs) {
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zone);
    }

    private static String clip(String text, int max) {
        String value = text == null ? "" : text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }
}
