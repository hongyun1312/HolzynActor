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

import java.time.LocalDateTime;

/**
 * 陪伴角色的养成状态，对应表 {@code cmp.companion_bond}。
 *
 * <p><b>为什么单独一张表而不是塞回 {@code companion_state}</b>：那张表由个人层节拍整行保存
 * （心情、精力、作息相位每 60 秒更新一次），亲密度若也在同一行，两条写入路径会互相覆盖——
 * 涨上去的值会被下一拍用旧快照写回去，而症状是"她明明刚被夸，亲密度又掉回去了"。</p>
 *
 * <p><b>为什么阶段是列而不是每次算</b>：面板要按阶段取历史（"她在亲近阶段待了几天"），
 * 每次都从亲密度反推只能得到当前值；落列之后，{@code stage_after} 与流水一起构成可回看的轨迹。</p>
 *
 * <p><b>为什么记 {@code day_*} 两列</b>：单日上限是产品规则的一部分（一天最多涨多少），
 * 而不是判定逻辑的临时变量。它必须跨重启保留，否则重启一次就能再涨一轮。</p>
 */
@Data
@Entity
@Table(name = "companion_bond", schema = "cmp")
public class CompanionBond {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID（一人一行） */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 亲密度 0–100 */
    @Column(nullable = false)
    private Integer intimacy = 0;

    /** 默契 0–100 */
    @Column(nullable = false)
    private Integer rapport = 0;

    /** 关系阶段（由亲密度阈值推导，见 {@code CompanionBondStages}） */
    @Column(nullable = false, length = 16)
    private String stage = "初识";

    /** 已解锁里程碑 JSON 数组 */
    @Column(name = "milestones_json", columnDefinition = "text")
    private String milestonesJson;

    /** 日上限的计数日（她的本地日 yyyy-MM-dd） */
    @Column(name = "day_key", length = 10)
    private String dayKey;

    /** 当日已生效的亲密度增量 */
    @Column(name = "day_intimacy_gain", nullable = false)
    private Integer dayIntimacyGain = 0;

    /** 当日已生效的默契增量 */
    @Column(name = "day_rapport_gain", nullable = false)
    private Integer dayRapportGain = 0;

    /** 写入版本号（每次落库 +1） */
    @Column(nullable = false)
    private Integer version = 0;

    /** 上次判定时刻（Unix 毫秒） */
    @Column(name = "last_judged_epoch_ms", nullable = false)
    private Long lastJudgedEpochMs = 0L;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
