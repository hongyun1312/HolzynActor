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

package com.holzyn.actor.domain.world.companion.entity;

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
 * 陪伴角色在世界内的影子实体，对应表 wld.companion_presence。
 *
 * <p>职责：记录「她此刻在这个世界的哪个位置、跟不跟着你、看不看得见」。它不参与角色系统：
 * 不进角色表、不占 NPC 名额、不参与人口与谱系、不产生角色生命周期事件，也不参与日程调度与 tick。
 * NPC 只在感知与对话里「看到她」。</p>
 *
 * <p><b>为什么每项目每人一行而不是每次入场一行</b>：影子是同一个她的同一副身体。重复入场若新建行，
 * NPC 的记忆里会出现两个同名的人，而用户看到的是「怎么多了一个她」。离场只写 {@code leaved_at}，
 * 再次进来复用本行并把位置拉回到玩家身边。</p>
 *
 * <p><b>为什么坐标可以空</b>：场景可以没有跑过地图落位（地点只有名字、没有米制中心）。
 * 那种世界里她照样在场、照样能被感知到——感知比的是地点名，不是坐标。坐标空只是地图画不出点，
 * 而「画不出点」不该等于「她不在」。</p>
 */
@Data
@Entity
@Table(name = "companion_presence", schema = "wld",
        uniqueConstraints = @UniqueConstraint(name = "uk_companion_presence_project",
                columnNames = {"project_id", "companion_id"}))
public class CompanionPresence {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属项目 ID */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 陪伴角色 ID（目录库主键，跨世界唯一） */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 在世界里显示的名字（入场时的主档名字快照） */
    @Column(name = "display_name", nullable = false, length = 64)
    private String displayName;

    /** 所在地点（世界地点名；为空表示世界还没有地点） */
    @Column(name = "location_key", length = 128)
    private String locationKey;

    /** 当前坐标 X（米，取自地点中心） */
    @Column(name = "x")
    private Double x;

    /** 当前坐标 Y（米，取自地点中心） */
    @Column(name = "y")
    private Double y;

    /** 是否跟随玩家化身移动 */
    @Column(name = "follow_avatar", nullable = false)
    private boolean followAvatar = true;

    /** 是否对 NPC 可见 */
    @Column(name = "visible", nullable = false)
    private boolean visible = true;

    /** 本次入场的真实时刻 */
    @Column(name = "entered_at")
    private LocalDateTime enteredAt;

    /** 离场的真实时刻（{@code null}=在场） */
    @Column(name = "leaved_at")
    private LocalDateTime leavedAt;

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
