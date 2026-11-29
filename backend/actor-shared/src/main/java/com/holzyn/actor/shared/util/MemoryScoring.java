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

package com.holzyn.actor.shared.util;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 记忆时效与召回打分口径（下沉 shared，纯 JDK）。
 *
 * <p><b>为什么在 shared</b>：这四个函数是「记忆是什么、怎么算新旧」的定义，调用方分布在
 * 记忆构件（写/注入）、agent（反思取证）、ops（时间性审计复算曲线）三处。留在任何一侧都会让
 * 另外两侧为了两行算术去依赖一个服务类，而「两处各写一份」正是这条口径最容易被改歪的地方
 * （实测：审计曲线与生产曲线不可比，就是因为半衰期各写了一遍）。</p>
 *
 * <p><b>为什么 {@code basis} 是字符串</b>：它是配置项 {@code holzyn.actor.memory.recency-basis}，
 * Spring 松散绑定给出来的就是字符串；枚举化会把「配置写错」从「静默回退 event」变成「启动失败」，
 * 这里刻意保留宽松口径。</p>
 */
public final class MemoryScoring {

    /** recency 基准=最近检索命中时间（{@code access}）；其余取值一律按事件时间。 */
    private static final String BASIS_ACCESS = "access";

    private MemoryScoring() {
    }

    /**
     * recency 的时间基准：{@code event}=事件发生时间（created_at，默认）；{@code access}=最近检索命中时间。
     *
     * <p>{@code last_access_at} 的语义是「上次被检索」，不是「上次发生」——用它做衰减会把旧事
     * 反复刷新成新事。</p>
     *
     * @param basis 基准口径（{@code event} / {@code access}；可空 → 按 event）
     *
     * @param createdAt 创建时间（事件发生时间）
     *
     * @param lastAccessAt 最近检索命中时间（可空）
     *
     * @return 衰减基准时刻
     */
    public static LocalDateTime recencyBase(String basis, LocalDateTime createdAt, LocalDateTime lastAccessAt) {
        if (BASIS_ACCESS.equalsIgnoreCase(basis == null ? "" : basis.trim())) {
            return lastAccessAt != null ? lastAccessAt : createdAt;
        }
        return createdAt;
    }

    /**
     * staleness 纯逻辑：是否超 {@code afterDays} 个游戏日未复核。
     *
     * @param baseGameDay 上次复核所在游戏日编号（{@code floorDiv(gameHour, 24)}）
     *
     * @param nowGameDay 当前游戏日编号
     *
     * @param afterDays 超期阈值（游戏日）
     *
     * @return true 表示超期
     */
    public static boolean staleByGameDays(long baseGameDay, long nowGameDay, int afterDays) {
        return nowGameDay - baseGameDay >= afterDays;
    }

    /**
     * recency 指数衰减分（0~1）：距基准时刻越近越高，衰减半程 {@code decayHours} 小时。
     *
     * @param base 衰减基准时刻（可空 → 0）
     *
     * @param now 当前时刻（可空 → 0）
     *
     * @param decayHours 衰减半程小时数（{@code <=0} 按 1）
     *
     * @return 0~1 的时效分
     */
    public static double recencyScore(LocalDateTime base, LocalDateTime now, int decayHours) {
        if (base == null || now == null) {
            return 0;
        }
        long ageSeconds = Duration.between(base, now).getSeconds();
        if (ageSeconds <= 0) {
            return 1;
        }
        double decaySeconds = Math.max(1, decayHours) * 3600.0;
        return Math.exp(-ageSeconds / decaySeconds);
    }

    /**
     * Smallville 检索总评分 = 2×重要度 + 3×recency + 2×relevance。
     *
     * @param importance 重要度（1~5）
     *
     * @param recency 时效分（0~1）
     *
     * @param relevance 相关度分（0~1）
     *
     * @return 总评分
     */
    public static double retrievalScore(int importance, double recency, double relevance) {
        return 2.0 * importance + 3.0 * recency + 2.0 * relevance;
    }
}
