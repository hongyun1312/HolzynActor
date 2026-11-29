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

import java.time.LocalDateTime;

/**
 * 陪伴状态，对应表 {@code cmp.companion_state}（一角色一行）。
 *
 * <p><b>两层心情</b>：{@link #mood} 是一个 0–100 的慢变量（"她这阵子过得怎么样"），按半衰期回到基线；
 * {@link #dimsJson} 是若干会很快散掉的短情绪（开心、想念、吃醋…）。只留基调会丢掉"刚才那句让她有点害羞"，
 * 只留瞬态则看不出她总体好不好。</p>
 *
 * <p><b>回归在读取时计算，不写盘</b>：如果每次读都写库，"看一眼状态"就变成一次写事务；
 * 因此只有真正发生变化（对话、节拍跨相位）时才落库，其余时刻用 {@link #lastDecayEpochMs} 现算。</p>
 *
 * <p><b>相位不是第五种"在忙"</b>：{@link #phase} 只有 asleep/waking/awake/sleepy 四态；
 * 「在忙」（写笔记、整理记忆）是独立标志，可与任意相位同时成立。</p>
 */
@Data
@Entity
@DynamicUpdate
@Table(name = "companion_state", schema = "cmp")
public class CompanionState {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID（一人一行） */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 心情基调 0–100 */
    @Column(nullable = false)
    private Integer mood = 65;

    /** 瞬态情绪 JSON（11 维，各 0–100） */
    @Column(name = "dims_json", columnDefinition = "text")
    private String dimsJson;

    /** 精力 0–1 */
    @Column(nullable = false)
    private double energy = 0.7;

    /** 作息相位落库值 */
    @Column(nullable = false, length = 16)
    private String phase = "awake";

    /** 最近一次被吵醒的时刻 */
    @Column(name = "woken_at")
    private LocalDateTime wokenAt;

    /** 上次个人层节拍的真实时刻（Unix 毫秒，幂等键） */
    @Column(name = "last_tick_epoch_ms", nullable = false)
    private long lastTickEpochMs;

    /** 上次心情回归计算的时刻（Unix 毫秒） */
    @Column(name = "last_decay_epoch_ms", nullable = false)
    private long lastDecayEpochMs;

    /** 更新时间 */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
