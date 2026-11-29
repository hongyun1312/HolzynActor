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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 陪伴日记，对应表 {@code cmp.companion_diary}。
 *
 * <p><b>一个本地日一篇</b>：唯一约束落在 {@code (companion_id, local_date)} 上。日记是"那一天过去了"
 * 的产物，同一天写第二篇会让回顾出现两个版本，而用户没有办法判断哪个是真的。</p>
 *
 * <p><b>为什么过去的日记不可改</b>：它是她说过的话。今天想法变了，就在今天的日记里补一句
 * "昨天那件事我记错了"——这与人类写日记的规则一致，也避免"补写历史"把时间线擦干净。</p>
 *
 * <p><b>为什么还要 {@code memory_written}</b>：日记正文与长期记忆是两件事（日粒度摘要 / 事实条目）。
 * 写记忆是一次独立动作，可能因为模型不可用失败；有这一列就能重试而不重复写入。</p>
 */
@Data
@Entity
@Table(name = "companion_diary", schema = "cmp")
public class CompanionDiary {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 这一篇写的是哪一天（她的本地日） */
    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    /** 第一人称正文 */
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /** 当天心情摘要 */
    @Column(name = "mood_summary", length = 64)
    private String moodSummary;

    /** 是否已写进长期记忆 */
    @Column(name = "memory_written", nullable = false)
    private boolean memoryWritten;

    /** 生成时间（她的本地时间） */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
