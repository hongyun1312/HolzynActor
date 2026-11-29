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
 * 自己的时间：她看到的、想到的笔记，对应表 {@code cmp.companion_note}。
 *
 * <p><b>为什么不出网</b>：真要联网就要处理抓取频率、内容合规与凭据，那是独立插件的边界。
 * 这里做的是"她有自己的精神生活"这件事的最小可信版本：主题来自项目知识、人设兴趣或聊过的话题，
 * 成文由模型写成第一人称。</p>
 *
 * <p><b>为什么独白也放这张表</b>：主动想找人时她可能决定不打扰（回「（不回）」）。独白与笔记
 * 是同一种东西——她脑子里的记录，只是没有对外发送。分成两张表会让"她这段时间在想什么"要查两处，
 * 而两处的字段又几乎一样。</p>
 */
@Data
@Entity
@Table(name = "companion_note", schema = "cmp")
public class CompanionNote {

    /** 来源：项目知识。 */
    public static final String KIND_KNOWLEDGE = "knowledge";

    /** 来源：人设兴趣。 */
    public static final String KIND_INTEREST = "interest";

    /** 来源：记忆里的话题。 */
    public static final String KIND_MEMORY = "memory";

    /** 来源：没说出口的内心独白。 */
    public static final String KIND_MONOLOGUE = "monologue";

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 陪伴角色 ID */
    @Column(name = "companion_id", nullable = false)
    private Long companionId;

    /** 主题（可空） */
    @Column(length = 128)
    private String topic;

    /** 第一人称正文 */
    @Column(nullable = false, columnDefinition = "text")
    private String summary;

    /** 来源 */
    @Column(name = "source_kind", nullable = false, length = 32)
    private String sourceKind = KIND_INTEREST;

    /** 是否已经主动分享过 */
    @Column(nullable = false)
    private boolean shared;

    /** 记录时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
