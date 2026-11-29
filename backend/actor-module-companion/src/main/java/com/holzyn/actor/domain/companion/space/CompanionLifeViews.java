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

/**
 * 陪伴生活相关接口的视图（心情曲线 / 日记 / 惦记 / 自己的时间）。
 *
 * <p><b>为什么全部是 record 且只带展示字段</b>：这些接口由界面直接渲染，返回实体会把
 * {@code row_version}、内部标记、别的角色的 ID 一起漏出去；而 record 让"加了字段要改契约"
 * 这件事显式可见。</p>
 *
 * <p><b>时间统一用 Unix 毫秒</b>：前端按浏览器时区渲染，后端只给一个绝对时刻。给"HH:mm"这类
 * 局部字符串会让"她在东京、我在北京"变成两个时间。</p>
 */
public final class CompanionLifeViews {

    private CompanionLifeViews() {
    }

    /**
     * 心情曲线上的一个点。
     *
     * @param atEpochMilli 记录时刻（Unix 毫秒）
     *
     * @param mood 变化后的基调（0–100）
     *
     * @param delta 本次变化
     *
     * @param reason 她心里的一句话（可空）
     *
     * @param source 来源（chat / event / manual）
     */
    public record MoodPoint(long atEpochMilli, int mood, int delta, String reason, String source) {
    }

    /**
     * 一篇日记。
     *
     * @param id 日记 ID
     *
     * @param localDate 本地日（YYYY-MM-DD）
     *
     * @param content 正文
     *
     * @param moodSummary 当天心情摘要
     *
     * @param createdAtEpochMilli 生成时刻（Unix 毫秒）
     */
    public record DiaryView(long id, String localDate, String content, String moodSummary,
                            long createdAtEpochMilli) {
    }

    /**
     * 一条惦记。
     *
     * @param id 惦记 ID
     *
     * @param kind owner / care
     *
     * @param content 要说的那件事
     *
     * @param dueAtEpochMilli 到点时刻（Unix 毫秒；没定时为空）
     *
     * @param status pending / done / cancelled
     *
     * @param postponeCount 被推迟的次数
     *
     * @param createdAtEpochMilli 创建时刻（Unix 毫秒）
     */
    public record CommitmentView(long id, String kind, String content, Long dueAtEpochMilli, String status,
                                 int postponeCount, long createdAtEpochMilli) {
    }

    /**
     * 新增惦记的请求。
     *
     * @param kind owner / care（缺省 care）
     *
     * @param content 要说的那件事
     *
     * @param dueAtEpochMilli 到点时刻（Unix 毫秒；可空）
     */
    public record CommitmentDraft(String kind, String content, Long dueAtEpochMilli) {
    }

    /**
     * 改惦记的请求（目前只支持取消）。
     *
     * @param status 目标状态（cancelled）
     */
    public record CommitmentPatch(String status) {
    }

    /**
     * 一条自己的时间。
     *
     * @param id 笔记 ID
     *
     * @param topic 主题（可空）
     *
     * @param summary 正文
     *
     * @param sourceKind knowledge / interest / memory
     *
     * @param shared 是否已经分享过
     *
     * @param createdAtEpochMilli 记录时刻（Unix 毫秒）
     */
    public record NoteView(long id, String topic, String summary, String sourceKind, boolean shared,
                           long createdAtEpochMilli) {
    }
}
