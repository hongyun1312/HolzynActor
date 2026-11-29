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
 * 惦记与提醒，对应表 {@code cmp.companion_commitment}。
 *
 * <p><b>两类为什么必须分开</b>：{@code owner} 是用户自己定的（「明早八点叫我」），到点必说，
 * 深夜也说，且不占她每天主动找人的额度；{@code care} 是她自己惦记的（「明天面试问问他」），
 * 到点只是进入候选，仍要过安静时段与每日上限，深夜则顺延到早上。把两者合成一张"定时任务"表，
 * 就必然要在触发处写一堆 {@code if (kind == ...)}，而这些分支的差异恰恰是产品语义本身。</p>
 *
 * <p><b>为什么用状态而不是删除</b>：用户需要能看见"她惦记着什么、什么时候说过了"。删除会让
 * 「这件事她到底有没有记住」变成无法回答的问题。</p>
 */
@Data
@Entity
@Table(name = "companion_commitment", schema = "cmp")
public class CompanionCommitment {

    /** 用户要求，到点必说。 */
    public static final String KIND_OWNER = "owner";

    /** 她自己惦记，受抑制清单约束。 */
    public static final String KIND_CARE = "care";

    /** 待触发。 */
    public static final String STATUS_PENDING = "pending";

    /** 已说。 */
    public static final String STATUS_DONE = "done";

    /** 已取消。 */
    public static final String STATUS_CANCELLED = "cancelled";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 类型：owner / care */
    @Column(nullable = false, length = 16)
    private String kind = KIND_CARE;

    /** 要说的那件事 */
    @Column(nullable = false, length = 512)
    private String content;

    /** 到点时刻（她的本地时间） */
    @Column(name = "due_at")
    private LocalDateTime dueAt;

    /** 状态 */
    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    /** 从哪条消息认出来的（可空） */
    @Column(name = "source_message_id")
    private Long sourceMessageId;

    /** care 类被安静时段推迟的次数 */
    @Column(name = "postpone_count", nullable = false)
    private Integer postponeCount = 0;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
