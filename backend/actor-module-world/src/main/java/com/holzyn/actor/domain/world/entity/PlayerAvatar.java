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

package com.holzyn.actor.domain.world.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 玩家化身实体，对应表 wld.player_avatar。
 *
 * <p>职责：记录「用户此刻在这个世界的哪个位置」——一个名字、一份设定、一个地点与坐标，
 * 外加一条在场时间轴（进入 / 离场 / 心跳）。它不参与角色系统：不进角色表、不占 NPC 名额、
 * 不产生角色生命周期事件，也<b>不参与日程调度与 tick</b>。NPC 只在感知与对话里「看到他」。</p>
 *
 * <p><b>为什么每项目一行而不是每次进入一行</b>：化身是同一个人的同一副身体。重复进入若新建行，
 * NPC 的记忆里会出现两个同名的人（「他来过」变成「有两个人来过」），而背包按
 * {@code project_id} 聚合又会被拆到两处——用户看到的是自己的东西没了。离场只写
 * {@code leaved_at}，再次进入复用本行。</p>
 *
 * <p><b>为什么在场与否看心跳而不是看页面</b>：页面关掉、浏览器休眠、断网，前端都不会发一次「我走了」。
 * 心跳超时是唯一能自动收尾的信号；把「离线即离场」落在这里，世界推进就不必再关心谁开着界面。</p>
 */
@Data
@Entity
@Table(name = "player_avatar", schema = "wld",
        uniqueConstraints = @UniqueConstraint(name = "uk_player_avatar_project", columnNames = {"project_id"}))
public class PlayerAvatar {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属项目 ID（uk，每项目恰 1 行） */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 化身名（界面上显示的「你」） */
    @Column(name = "name", nullable = false, length = 64)
    private String name;

    /** 化身设定 JSON（自我介绍/来历，供感知与对话引用） */
    @Column(name = "persona_json", columnDefinition = "TEXT")
    private String personaJson;

    /** 所在地点（世界地点名；为空表示还没落过地） */
    @Column(name = "location_key", length = 128)
    private String locationKey;

    /** 当前坐标 X（米，取自地点中心） */
    @Column(name = "x")
    private Double x;

    /** 当前坐标 Y（米，取自地点中心） */
    @Column(name = "y")
    private Double y;

    /** 本次进入的真实时刻 */
    @Column(name = "entered_at")
    private LocalDateTime enteredAt;

    /** 离场真实时刻（{@code null}=在场） */
    @Column(name = "leaved_at")
    private LocalDateTime leavedAt;

    /** 最近一次心跳的真实时刻（超时视为离线） */
    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    /** 最近一次变更的游戏秒（世界唯一时间轴） */
    @Column(name = "game_second")
    private Long gameSecond;

    /** 创建时间（真实时间） */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间（真实时间） */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 乐观锁版本号（R5 标准列）：JPA {@code @Version} 维护，每次更新 +1 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    /** 插入前回调：填充时间与默认值。 */
    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (gameSecond == null) {
            gameSecond = 0L;
        }
    }
}
