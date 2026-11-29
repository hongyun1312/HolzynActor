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

package com.holzyn.actor.domain.npc.goal.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 行动决策实体，对应表 actor_plan（九模块规范化重构 原 actor_action_plan，归目标计划模块）。
 * <p>职责：存储行动引擎生成的行动决策（action_decision JSON，设计文档 §十一 Schema），
 * 记录触发源（manual/after_dialog/scheduled/event）、状态（planned/executing/done/cancelled）
 * 与计划执行时间；scheduled 触发源由定时任务按 planned_time 到期执行。</p>
 */
@Data
@Entity
@Table(name = "plan", schema = "act")
public class ActorActionPlan {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 角色 ID（关联 actor_character.id） */
    @Column(name = "character_id", nullable = false)
    private Long characterId;

    /** 触发会话 ID（对话/事件触发时关联 actor_conversation.id，可空） */
    @Column(name = "conversation_id")
    private Long conversationId;

    /** 行动决策 JSON（action_decision，设计文档 §11.1 Schema） */
    @Column(name = "action_json", columnDefinition = "JSON")
    private String actionJson;

    /** 触发源：after_dialog / scheduled / event / manual */
    @Column(name = "trigger_type", nullable = false, length = 20)
    private String triggerType = "manual";

    /** 状态：planned / executing / done / cancelled */
    @Column(nullable = false, length = 20)
    private String status = "planned";

    /** 计划执行时间（scheduled 触发源使用；空表示立即执行） */
    @Column(name = "planned_time")
    private LocalDateTime plannedTime;

    /**
     * 计划执行游戏时刻：
     * 游戏时间口径的「等到 X 时再去做」——由引擎按推进位置（gameSecond）到点触发
     * {@code WaitPlanService.runDueWaitPlans} 重新决策；与 planned_time（真实时间定时）并存，
     * 两者皆空=立即执行； 前存量行该列为 NULL 不影响既有行为
     */
    @Column(name = "planned_game_second")
    private Long plannedGameSecond;

    /** 实际执行时间 */
    @Column(name = "executed_at")
    private LocalDateTime executedAt;

    /** 裁决结论：success / partial / fail（V1.2 M2；空=未裁决，保持旧行为） */
    @Column(length = 12)
    private String verdict;

    /** 裁决原因码（如 ROUTE_BLOCKED / AI_PARSE_FALLBACK） */
    @Column(name = "reason_code", length = 40)
    private String reasonCode;

    /** 效果草稿 JSON（M2 只落草稿，M3 应用） */
    @Column(name = "effects_json", columnDefinition = "TEXT")
    private String effectsJson;

    /** 行动结果事件 ID（actor_event.id） */
    @Column(name = "event_id")
    private Long eventId;

    /** 创建时间 */
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 时间 */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * 插入前回调：填充时间与默认值。
     */
    /** 世界时间轴（游戏秒）：R5 起由 {@code WorldTimeListener} 统一填充，读不到时钟写 0 并告警。 */
    @Column(name = "game_second")
    private Long gameSecond;

    /** 乐观锁版本号（R5 标准列）：JPA {@code @Version} 维护，每次更新 +1。 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (triggerType == null) triggerType = "manual";
        if (status == null) status = "planned";
    }

    /**
     * 前回调：刷新更新时间。
     */
    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}