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

package com.holzyn.actor.domain.companion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 陪伴作息，对应表 {@code cmp.companion_schedule}（一角色一行）。
 *
 * <p><b>入睡时刻看的是「第二天休不休」</b>：周五晚上按周末作息晚睡、周日晚上按工作日起早。
 * 这条判反了，她会在周日夜里精神抖擞、周一早上叫不醒——作息表本身一个字都没错，错的是拿哪一天去查。</p>
 *
 * <p><b>节假日是"调休也算"</b>：{@link #holidayAware} 为真时按内置节假日表（含调休上班日）判断，
 * 为假则只按周末判断。</p>
 */
@Data
@Entity
@DynamicUpdate
@Table(name = "companion_schedule", schema = "cmp")
public class CompanionSchedule {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID（一人一行） */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 工作日起床时刻（HH:mm） */
    @Column(name = "weekday_wake", nullable = false, length = 5)
    private String weekdayWake = "07:30";

    /** 工作日入睡时刻（HH:mm） */
    @Column(name = "weekday_sleep", nullable = false, length = 5)
    private String weekdaySleep = "23:30";

    /** 周末与节假日起床时刻（HH:mm） */
    @Column(name = "weekend_wake", nullable = false, length = 5)
    private String weekendWake = "09:00";

    /** 周末与节假日入睡时刻（HH:mm） */
    @Column(name = "weekend_sleep", nullable = false, length = 5)
    private String weekendSleep = "00:30";

    /** 是否按节假日（含调休）调整作息 */
    @Column(name = "holiday_aware", nullable = false)
    private boolean holidayAware = true;

    /** 睡着时被找的策略 */
    @Column(name = "sleep_policy", nullable = false, length = 16)
    private String sleepPolicy = "wake_groggy";
}
