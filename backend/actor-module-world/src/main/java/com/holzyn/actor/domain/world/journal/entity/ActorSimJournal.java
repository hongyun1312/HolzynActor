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

package com.holzyn.actor.domain.world.journal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Version;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模拟账本行，对应表 {@code actor_sim_journal}（R4a-A3；迁移 {@code V219}）。
 *
 * <p><b>与 {@code actor_event} 的分工</b>：那是「给人看的事件流」（幂等键 + 滚动淘汰 + 只有
 * {@code game_hour}），这是「可按秒回放的追加账本」。两者目的不同，本表不替代、不回填、
 * 不参与任何读路径（施工图 §6.1）。</p>
 *
 * <p><b>写入唯一入口</b>：只有 {@code EventJournalService#append} 调 {@code save}
 * （AGENTS §8.1.4 单一写入口）。仓储只做只读查询与保留删除，别处不得 {@code save}——
 * 否则「一次事实一行」立刻退化成「一次事实若干行，取决于谁写的」。</p>
 *
 * <p><b>为什么用 {@code @Data}</b>：world 构件现有 20+ 个实体全部是 {@code @Data} + 显式
 * {@code @Column}（{@link com.holzyn.actor.domain.world.entity.ActorEventArchive} 即同款）。
 * 新实体手写 getter/setter 只会在同一个包里出现两种风格，评审时反而要问「为什么它不一样」。</p>
 */
@Data
@Entity
@Table(name = "sim_journal", schema = "sct")
public class ActorSimJournal {

    /** 账本行主键（IDENTITY；回放排序的第二分量）。 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 项目（世界）ID。 */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 事件发生时的世界时刻（游戏秒；引擎推进位置的权威口径，不是真实时间）。 */
    @Column(name = "game_second", nullable = false)
    private Long gameSecond;

    /** 来源：{@code WORLD}（世界事件）/ {@code DOMAIN}（域事件旁路）。 */
    @Column(nullable = false, length = 16)
    private String source;

    /** 事件类型：世界事件取 {@code actor_event.kind}，域事件取 record 简单名。 */
    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    /** 聚合引用（{@code npc:12} / {@code plan:88}；无法确定时为 {@code null}）。 */
    @Column(name = "aggregate_ref", length = 64)
    private String aggregateRef;

    /** 因果链标识（世界事件透传 {@code actor_event.correlation_id}）。 */
    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    /** 载荷 JSON（世界事件=裁剪后的视图；域事件=record 分量展开；永不为空）。 */
    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;

    /** 来源引用（{@code WORLD} 为 {@code actor_event.id}；{@code DOMAIN} 为 {@code null}）。 */
    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    /** 去重键（库上 {@code unique (project_id, dedupe_key)}；一次事实一行）。 */
    @Column(name = "dedupe_key", nullable = false, length = 160)
    private String dedupeKey;

    /** 落账的真实时刻（保留策略按它滚动，不按游戏秒——游戏倍率会让「30 游戏日」长短不一）。 */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    /** 乐观锁版本号（R5 标准列）：JPA {@code @Version} 维护，每次更新 +1。 */
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

}
