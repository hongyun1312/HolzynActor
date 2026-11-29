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

package com.holzyn.actor.domain.dialogue.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 群聊配置实体，对应表 actor_dialogue_config（九模块规范化重构 原 actor_group_chat_config，对话模块）。
 * <p>职责：承载用户级群聊参数（当前为每轮回复上限），供前端修改并持久化，
 * 群聊编排时读取该配置决定每轮最多连续回复数。</p>
 */
@Data
@Entity
@Table(name = "dialogue_config", schema = "soc",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_id", columnNames = "user_id"))
public class ActorGroupChatConfig {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 归属用户 ID（每个用户一条，唯一） */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 每轮最多连续回复的角色数（默认 12，可 1~20） */
    @Column(name = "max_replies", nullable = false)
    private Integer maxReplies = 12;

    /** 时间 */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** 插入前回调：填充时间与默认值 */
    /** 世界时间轴（游戏秒）：R5 起由 {@code WorldTimeListener} 统一填充，读不到时钟写 0 并告警。 */
    @Column(name = "game_second")
    private Long gameSecond;

    /** 乐观锁版本号（R5 标准列）：JPA {@code @Version} 维护，每次更新 +1。 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @PrePersist
    void prePersist() {
        if (updatedAt == null) updatedAt = LocalDateTime.now();
        if (maxReplies == null) maxReplies = 12;
    }

    /** 前回调：刷新时间 */
    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}