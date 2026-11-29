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

import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.dto.CompanionView;

/**
 * 陪伴空间的接口视图（模块内部类型：只描述一次请求返回什么，不参与跨模块契约）。
 */
public final class CompanionSpaceViews {

    private CompanionSpaceViews() {
    }

    /**
     * 角色详情：主档 + 状态 + 当前线程。
     *
     * <p>三者一起返回，是因为界面进入陪伴空间的第一屏就要同时画"她是谁、她现在怎么样、
     * 接着哪段对话"。拆成三个请求会出现"状态条已经显示睡着了、对话还停在昨天的线程里"。</p>
     *
     * @param companion 主档
     *
     * @param status 当前状态
     *
     * @param threadId 当前线程 ID（从未对话时为空）
     *
     * @param memoryCount 长期记忆条数
     */
    public record Detail(CompanionView companion, CompanionStatusView status, Long threadId, long memoryCount) {
    }

    /**
     * 作息视图。
     *
     * @param weekdayWake 工作日起床（HH:mm）
     *
     * @param weekdaySleep 工作日入睡（HH:mm）
     *
     * @param weekendWake 周末起床（HH:mm）
     *
     * @param weekendSleep 周末入睡（HH:mm）
     *
     * @param holidayAware 是否按节假日调整
     *
     * @param sleepPolicy 睡着策略
     */
    public record Schedule(String weekdayWake, String weekdaySleep, String weekendWake, String weekendSleep,
                           boolean holidayAware, String sleepPolicy) {
    }

    /**
     * 个人时间线的一条。
     *
     * @param kind 类别：message 说过的话 / sleep 睡了 / wake 醒了 / offline 中间还有若干变化
     *
     * @param atEpochMilli 发生时刻（Unix 毫秒）
     *
     * @param summary 一句话摘要（界面直接展示）
     *
     * @param role 消息方向（仅 kind=message 时有值：user / companion）
     */
    public record TimelineEntry(String kind, long atEpochMilli, String summary, String role) {
    }

    /**
     * 作息更新请求。
     *
     * @param weekdayWake 工作日起床（HH:mm）
     *
     * @param weekdaySleep 工作日入睡（HH:mm）
     *
     * @param weekendWake 周末起床（HH:mm）
     *
     * @param weekendSleep 周末入睡（HH:mm）
     *
     * @param holidayAware 是否按节假日调整（缺省 true）
     *
     * @param sleepPolicy 睡着策略（缺省 wake_groggy）
     */
    public record ScheduleUpdate(String weekdayWake, String weekdaySleep, String weekendWake,
                                 String weekendSleep, Boolean holidayAware, String sleepPolicy) {
    }
}
