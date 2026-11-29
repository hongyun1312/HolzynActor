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
 * 玩家轻量背包实体，对应表 wld.player_item。
 *
 * <p>职责：只回答「我身上有什么、各几个」。它<b>不接完整物品域</b>——那套带品级/词条/磨损的
 * 系统默认关闭，玩家在世界里捡到一块石头不该把整套物品系统拉起来。</p>
 *
 * <p><b>为什么按 {@code def_key} 聚合成一行</b>：背包是清单而不是流水。每次捡取插一行，
 * 界面要自己去重求和，行数还会随捡取次数无限增长；聚合后「有没有、几个」是一次查询。</p>
 */
@Data
@Entity
@Table(name = "player_item", schema = "wld",
        uniqueConstraints = @UniqueConstraint(name = "uk_player_item_project_def",
                columnNames = {"project_id", "def_key"}))
public class PlayerItem {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属项目 ID（背包按世界隔离） */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 物品定义键（{@code (project_id, def_key)} 唯一） */
    @Column(name = "def_key", nullable = false, length = 64)
    private String defKey;

    /** 数量（>0；归零时整行删除，不留 qty=0 的行） */
    @Column(name = "qty", nullable = false)
    private int qty = 1;

    /** 备注（来历/成色等自由文本） */
    @Column(name = "note", length = 255)
    private String note;

    /** 最近一次变更的游戏秒 */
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
