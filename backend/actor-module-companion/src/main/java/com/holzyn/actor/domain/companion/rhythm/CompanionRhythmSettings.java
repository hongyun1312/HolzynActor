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

package com.holzyn.actor.domain.companion.rhythm;

/**
 * 陪伴对话的节奏参数（打字时长、分段停顿、已读与合并窗口）。
 *
 * <p><b>为什么打字时长由字数反推</b>：真人发消息的「对方正在输入」时长和孩子写多少字强相关。
 * 固定延迟（不论长短都等 1.5 秒）在长回复上显得太快、在「嗯」上显得太慢——两种都露馅。
 * {@code typing-cps} 是每秒几个字，取 5 字/秒（约 200ms/字），与手打中文的速度同量级。</p>
 *
 * <p><b>为什么要有 {@code maxDelayMs}</b>：睡着时倍率是 8 倍，一段 60 字的回复会算到 90 秒以上。
 * 那是好的人设，却是差的连接——浏览器与代理会先把长连接当成挂死。上限只截断"这一条要等多久"，
 * 不改变"她睡着时明显更慢"这个观感。</p>
 *
 * <p><b>为什么参数是 record 而不是散落的 {@code @Value}</b>：节奏参数是一个整体（改打字速度不改
 * 分段停顿会得到"字打得很快、条与条之间像卡住"），把校验放在构造器里，非法组合在装配期就失败。</p>
 *
 * @param typingCps 打字速度（字/秒，&gt;0）
 *
 * @param typingMinMs 「正在输入」最短时长（毫秒）
 *
 * @param typingMaxMs 「正在输入」最长时长（毫秒）
 *
 * @param preSendJitterRatio 发送前的随机抖动比例（0–1，± 比例）
 *
 * @param segmentPauseMinMs 分段之间的最短停顿（毫秒）
 *
 * @param segmentPauseMaxMs 分段之间的最长停顿（毫秒）
 *
 * @param maxDelayMs 单条消息的等待上限（毫秒，含相位倍率）
 *
 * @param busyMultiplier 「在忙」时的倍率
 *
 * @param asleepMultiplier 睡着时对打字时长的倍率
 *
 * @param mergeWindowMs 连发合并窗口（毫秒）：她在生成时收到的下一条消息，等这一轮结束再一起看
 *
 * @param maxSegments 一次回复最多连发几条
 *
 * @param silentReplyEnabled 是否允许「（不回）」——她可以想你但没打扰你
 *
 * @param readMode 已读策略：on-seen（界面可见才标）/ immediate（收到即标）
 */
public record CompanionRhythmSettings(
        double typingCps,
        long typingMinMs,
        long typingMaxMs,
        double preSendJitterRatio,
        long segmentPauseMinMs,
        long segmentPauseMaxMs,
        long maxDelayMs,
        double busyMultiplier,
        double asleepMultiplier,
        long mergeWindowMs,
        int maxSegments,
        boolean silentReplyEnabled,
        String readMode) {

    /** 已读策略：前端可见才标。 */
    public static final String READ_ON_SEEN = "on-seen";

    /** 已读策略：收到即标。 */
    public static final String READ_IMMEDIATE = "immediate";

    public CompanionRhythmSettings {
        if (typingCps <= 0) {
            throw new IllegalArgumentException("holzyn.actor.companion.rhythm.typing-cps 必须大于 0，实际=" + typingCps);
        }
        if (typingMinMs <= 0 || typingMaxMs < typingMinMs) {
            throw new IllegalArgumentException("打字时长区间非法：min=" + typingMinMs + " max=" + typingMaxMs);
        }
        if (preSendJitterRatio < 0 || preSendJitterRatio > 1) {
            throw new IllegalArgumentException("抖动比例必须在 0–1 之间，实际=" + preSendJitterRatio);
        }
        if (segmentPauseMinMs < 0 || segmentPauseMaxMs < segmentPauseMinMs) {
            throw new IllegalArgumentException("分段停顿区间非法：min=" + segmentPauseMinMs + " max=" + segmentPauseMaxMs);
        }
        if (maxDelayMs < typingMinMs) {
            throw new IllegalArgumentException("等待上限不能小于最短打字时长：maxDelayMs=" + maxDelayMs);
        }
        if (busyMultiplier < 1 || asleepMultiplier < 1) {
            throw new IllegalArgumentException("倍率不能小于 1：busy=" + busyMultiplier + " asleep=" + asleepMultiplier);
        }
        if (mergeWindowMs < 0) {
            throw new IllegalArgumentException("合并窗口不能为负：" + mergeWindowMs);
        }
        if (maxSegments < 1) {
            throw new IllegalArgumentException("一次回复至少允许 1 条，实际=" + maxSegments);
        }
        if (!READ_ON_SEEN.equals(readMode) && !READ_IMMEDIATE.equals(readMode)) {
            throw new IllegalArgumentException("已读策略只支持 " + READ_ON_SEEN + " / " + READ_IMMEDIATE
                    + "，实际=" + readMode);
        }
    }
}
