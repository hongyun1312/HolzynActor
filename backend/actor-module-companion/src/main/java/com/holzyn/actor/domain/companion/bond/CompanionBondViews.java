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

import java.util.List;

/**
 * 养成面板的视图（一次读全：当前值 + 里程碑 + 曲线 + 最近变化）。
 *
 * <p><b>为什么合成一个视图</b>：面板打开时四块内容必须来自同一时刻——分开取会出现
 * "曲线已经涨到 47、顶部数字还写着 44"的自我矛盾，而用户读到的就是"这系统在骗我"。</p>
 *
 * <p><b>为什么里程碑带未解锁项</b>：只给已解锁的会变成一张越来越长的成就表，
 * 而未解锁项连同判据一起给出，用户才知道"还差什么"，它也才像养成而不是抽奖。</p>
 */
public final class CompanionBondViews {

    private CompanionBondViews() {
    }

    /**
     * 养成总览。
     *
     * @param companionId 角色 ID
     *
     * @param stage       当前阶段
     *
     * @param intimacy    亲密度 0–100
     *
     * @param rapport     默契 0–100
     *
     * @param nextStage   下一阶段名（已在最高阶为空串）
     *
     * @param nextStageAt 下一阶段所需亲密度（最高阶为 100）
     *
     * @param daysKnown   认识第几天（从建档算起）
     *
     * @param milestones  里程碑（含未解锁）
     *
     * @param recent      最近变化（倒序，最多 20 条）
     *
     * @param curve       曲线点（正序）
     */
    public record BondView(
            long companionId,
            String stage,
            int intimacy,
            int rapport,
            String nextStage,
            int nextStageAt,
            long daysKnown,
            List<MilestoneView> milestones,
            List<ChangePoint> recent,
            List<CurvePoint> curve
    ) {
    }

    /**
     * 一个里程碑的当前状态。
     *
     * @param key       稳定键
     *
     * @param label     中文名
     *
     * @param unlocked  是否已解锁
     *
     * @param at        解锁时刻（她的本地时间文本，未解锁为空）
     *
     * @param note      当时的记录（可空）
     *
     * @param hint      解锁判据（未解锁时展示）
     */
    public record MilestoneView(String key, String label, boolean unlocked, String at, String note, String hint) {
    }

    /**
     * 一次变化。
     *
     * @param atEpochMs     判定时刻
     *
     * @param source        来源
     *
     * @param intimacyDelta 生效的亲密度变化
     *
     * @param rapportDelta  生效的默契变化
     *
     * @param intimacyAfter 变化后亲密度
     *
     * @param rapportAfter  变化后默契
     *
     * @param stageAfter    变化后阶段
     *
     * @param milestone     解锁的里程碑键（可空）
     *
     * @param reason        她心里的一句话（可空）
     *
     * @param truncated     是否被日上限截断
     *
     * @param proposedIntimacy 模型/规则给的原始亲密度提议（历史行为空，界面据此标注"被收敛"）
     *
     * @param proposedRapport  模型/规则给的原始默契提议（历史行为空）
     */
    public record ChangePoint(
            long atEpochMs,
            String source,
            int intimacyDelta,
            int rapportDelta,
            int intimacyAfter,
            int rapportAfter,
            String stageAfter,
            String milestone,
            String reason,
            boolean truncated,
            Integer proposedIntimacy,
            Integer proposedRapport
    ) {
    }

    /**
     * 曲线上的一个点（取变化之后的值）。
     *
     * @param atEpochMs 判定时刻
     *
     * @param intimacy  亲密度
     *
     * @param rapport   默契
     */
    public record CurvePoint(long atEpochMs, int intimacy, int rapport) {
    }
}
