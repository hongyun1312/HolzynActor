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
 * 陪伴长期记忆，对应表 {@code cmp.companion_memory}。
 *
 * <p><b>为什么陪伴记忆单独一张表，而不是直接写世界的记忆库</b>：世界记忆库（{@code mnd.memory}）
 * 住在<b>世界库</b>，写入契约 {@code MemoryPort} 的入参是必填的 {@code projectId}。陪伴空间没有项目，
 * 传 0 会被路由到"当前挂载的那个世界"——等于把她的记忆写进别人家。记忆只有一份、归属清楚，
 * 比"复用同一张表"重要；入场（她走进某个世界）时再按 {@code scope=world:{id}} 打标签，那才是跨域同步该发生的时刻。</p>
 *
 * <p><b>为什么不是日记</b>：日记是"日粒度摘要"，一天一篇；这张表是"事实条目"，一条一句话，
 * 按重要度参与上下文注入。两者不互相替代。</p>
 */
@Data
@Entity
@Table(name = "companion_memory", schema = "cmp")
public class CompanionMemory {

    /** 关于用户（他的喜好、近况、约定） */
    public static final String KIND_ABOUT_USER = "about_user";

    /** 关于她自己（她的变化、她在意的事） */
    public static final String KIND_ABOUT_SELF = "about_self";

    /** 话题（聊过什么、共同经历） */
    public static final String KIND_TOPIC = "topic";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 记忆类别 */
    @Column(nullable = false, length = 16)
    private String kind;

    /** 记忆正文（一句事实） */
    @Column(nullable = false, length = 512)
    private String content;

    /** 重要度 1–5 */
    @Column(nullable = false)
    private Integer importance = 3;

    /** 来源标记：chat 对话 / manual 用户填写 / diary 日记 */
    @Column(nullable = false, length = 32)
    private String source = "chat";

    /**
     * 记忆分域标签：空=陪伴空间（世界之外），{@code world:{projectId}}=某个世界内。
     *
     * <p>记忆只有一份，标签只回答「这条是在哪儿发生的」。注入时按作用域取舍：
     * 她在世界里经历的事，回到陪伴空间也应该记得——只是那份记忆带着「发生在某个世界」的由来。</p>
     */
    @Column(length = 64)
    private String scope;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
