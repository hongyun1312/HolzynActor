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
import jakarta.persistence.Version;
import lombok.Data;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;

/**
 * 陪伴角色主档，对应表 {@code cmp.companion}。
 *
 * <p><b>为什么住在目录库</b>：她可以完全没有项目（陪伴空间），也可以跨世界入场。放进世界库会让
 * 「同一个角色在两个世界是两条记录」，记忆、日记、心情随之各自分叉——用户看到的就不再是"同一个她"。
 * {@link #projectId} 因此可空：空即陪伴空间。</p>
 *
 * <p><b>人设为什么是一段 JSON 文本</b>：人设与世界侧角色卡共用同一套维键（身份、性格、说话方式…），
 * 把每一维展开成列会让「档案加一维」变成一次库结构变更；契约只承诺"这是一份可解析的 JSON"，
 * 解析与校验在服务层。陪伴特有而世界侧没有的只有两维：{@code relationship}（她与对方的关系）与
 * {@code boundaries}（她不做的事）。</p>
 *
 * <p><b>删除是软删</b>：{@link #status} 置 0。消息、日记、记忆是用户已经发生过的经历，误删后无法重建。</p>
 */
@Data
@Entity
@DynamicUpdate
@Table(name = "companion", schema = "cmp")
public class CompanionProfile {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 跨设备稳定身份（创建时生成、永不改变）。
     *
     * <p>导出档案时写进包内，导入时据此判断"本机是否已有她"：主键 id 会随设备变化，
     * 名字会在改名/重名时失效，只有这个值能回答"这是不是同一个人"。</p>
     */
    @Column(name = "companion_uid", nullable = false, length = 36, unique = true)
    private String companionUid;

    /** 所属项目 ID（NULL=陪伴空间，不依赖任何世界） */
    @Column(name = "project_id")
    private Long projectId;

    /** 她的名字（用户设定） */
    @Column(nullable = false, length = 64)
    private String name;

    /** 她怎么称呼用户（空=模板默认称呼） */
    @Column(name = "call_sign", length = 32)
    private String callSign;

    /** 头像地址（本地路径/base64/URL） */
    @Column(name = "avatar_url", length = 512)
    private String avatarUrl;

    /** 人设模板键（决定默认人设与默认参数集） */
    @Column(name = "template_key", nullable = false, length = 32)
    private String templateKey;

    /** 人设档案 JSON（维键与世界侧角色卡同构，另含 relationship / boundaries 两维） */
    @Column(name = "persona_json", nullable = false, columnDefinition = "text")
    private String personaJson;

    /** 补充设定（附在设定卡末尾，与档案里的各维同等重要；空=不追加） */
    @Column(name = "system_prompt", columnDefinition = "text")
    private String systemPrompt;

    /** 她的本地时区 ID（作息与日记按此时区切日） */
    @Column(nullable = false, length = 64)
    private String timezone;

    /** 状态：1 在读 / 0 已软删 */
    @Column(nullable = false)
    private Integer status = 1;

    /** 创建时间 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 乐观锁版本号 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;
}
