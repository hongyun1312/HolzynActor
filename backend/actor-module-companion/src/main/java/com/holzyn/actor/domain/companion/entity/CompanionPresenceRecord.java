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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 陪伴角色与世界的入场关系，对应表 {@code cmp.companion_world_link}。
 *
 * <p>职责：回答「她此刻在哪个世界」——一个跨世界的属性，所以住在目录库。真正在世界里被看见的
 * 那副身体（位置、跟随、可见性）在世界库的 {@code wld.companion_presence}，由世界侧维护；
 * 两边各自记账，因为跨库没有事务。</p>
 *
 * <p><b>为什么表名不叫 companion_presence</b>：世界库里已经有一张同名的表（那副身体）。
 * 两张表同名不同库，写在代码里要来回看 schema 才能分清，写在表所有权台账里更是同一行被两个模块
 * 抢（{@code TableOwnershipTest} 按裸表名记账）。这里叫「关系」，那边叫「存在」——名字本身就是
 * 两侧分工的说明。</p>
 *
 * <p><b>为什么一行而不是每次入场一行</b>：这张表要回答的是「现在在不在」，不是「一共进过几次」。
 * 每次入场插一行的写法会让历史无限增长，而所有查询都要先按时间取最后一条——把「最新状态」
 * 藏进一叠历史里，是每个读到它的人都要重学一遍的坑。入场时间与离场时间都在同一行上覆盖。</p>
 */
@Data
@Entity
@Table(name = "companion_world_link", schema = "cmp",
        uniqueConstraints = @UniqueConstraint(name = "uk_companion_world_link_pair",
                columnNames = {"companion_id", "project_id"}))
public class CompanionPresenceRecord {

    /** 在场 */
    public static final String STATUS_PRESENT = "present";

    /** 已离场 */
    public static final String STATUS_LEFT = "left";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 项目（世界）ID */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 状态（{@link #STATUS_PRESENT} / {@link #STATUS_LEFT}） */
    @Column(name = "status", nullable = false, length = 16)
    private String status = STATUS_LEFT;

    /** 最近一次入场的真实时刻 */
    @Column(name = "entered_at", nullable = false)
    private LocalDateTime enteredAt;

    /** 最近一次离场的真实时刻（在场时为空） */
    @Column(name = "left_at")
    private LocalDateTime leftAt;

    /** 更新时间（真实时间） */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 插入前回调：补齐时间字段。 */
    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (enteredAt == null) {
            enteredAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    /** 是否在场。 */
    public boolean present() {
        return STATUS_PRESENT.equals(status);
    }
}
