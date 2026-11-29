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

package com.holzyn.actor.life.memory.recall;

import com.holzyn.actor.life.memory.entity.LifeEpisode;

/**
 * 召回打分：一条情节在当前线索下值不值得被想起。
 *
 * <p><b>五个因子</b>（权重合计 1.0）：线索相关度 0.40、重要度 0.22、新鲜度 0.20、
 * 显著度 0.10、未完成加成 0.08。相关性给最高权重，是因为"被这句话勾起来"才是回忆的入口；
 * 若让新鲜度占主导，角色就只会翻最近的事，表现成没有长期记忆。</p>
 *
 * <p><b>为什么是线性加权而不是连乘</b>：连乘会让任一因子为 0 时整条记忆直接消失
 * （例如"没有关键词"就再也想不起任何旧事）。线性加权保留"没关键词也能靠重要度想起"的退路，
 * 这与人的回忆方式一致。</p>
 */
public final class LifeRecallScorer {

    /** 线索相关度权重。 */
    public static final double W_RELEVANCE = 0.40;

    /** 重要度权重。 */
    public static final double W_IMPORTANCE = 0.22;

    /** 新鲜度权重。 */
    public static final double W_RECENCY = 0.20;

    /** 显著度权重。 */
    public static final double W_SALIENCE = 0.10;

    /** 未完成加成权重。 */
    public static final double W_OPEN_LOOP = 0.08;

    /** 新鲜度半衰期（游戏日）。 */
    private static final double RECENCY_HALF_LIFE_DAYS = 7.0;

    private LifeRecallScorer() {
        // 纯静态工具
    }

    /**
     * 计算召回分。
     *
     * @param episode        候选情节
     *
     * @param matchedEntities 本次线索命中的实体数（0=无线索）
     *
     * @param placeMatched   线索地点与情节地点是否相同
     *
     * @param hasOpenLoop    该情节是否挂着未完成结构
     *
     * @param nowGameSecond  当前游戏秒
     *
     * @return 0~1 的分数
     */
    public static double score(LifeEpisode episode, int matchedEntities, boolean placeMatched,
                               boolean hasOpenLoop, long nowGameSecond) {
        double relevance = relevance(matchedEntities, placeMatched);
        double importance = normalizeImportance(episode.getImportance());
        double recency = recency(episode.getGameSecondEnd(), nowGameSecond);
        double salience = clamp(episode.getSalience() == null ? 0 : episode.getSalience());
        double open = hasOpenLoop ? 1.0 : 0.0;
        return W_RELEVANCE * relevance
                + W_IMPORTANCE * importance
                + W_RECENCY * recency
                + W_SALIENCE * salience
                + W_OPEN_LOOP * open;
    }

    /**
     * 线索相关度：命中一个实体 0.5，两个及以上 1.0；地点命中额外加 0.3，封顶 1.0。
     *
     * @param matchedEntities 命中实体数
     *
     * @param placeMatched    地点是否命中
     *
     * @return 0~1
     */
    public static double relevance(int matchedEntities, boolean placeMatched) {
        double value = Math.min(1.0, Math.max(0, matchedEntities) * 0.5);
        if (placeMatched) {
            value = Math.min(1.0, value + 0.3);
        }
        return value;
    }

    /**
     * 新鲜度：以 7 游戏日为半衰期的指数衰减。
     *
     * @param episodeEndSecond 情节结束时刻
     *
     * @param nowGameSecond    当前时刻
     *
     * @return 0~1
     */
    public static double recency(long episodeEndSecond, long nowGameSecond) {
        long ageSeconds = Math.max(0, nowGameSecond - episodeEndSecond);
        double ageDays = ageSeconds / 86400.0;
        return Math.pow(0.5, ageDays / RECENCY_HALF_LIFE_DAYS);
    }

    /**
     * 重要度归一化：1~5 → 0~1。
     *
     * @param importance 重要度（可空）
     *
     * @return 0~1
     */
    public static double normalizeImportance(Integer importance) {
        if (importance == null) {
            return 0.5;
        }
        return clamp((importance - 1) / 4.0);
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
