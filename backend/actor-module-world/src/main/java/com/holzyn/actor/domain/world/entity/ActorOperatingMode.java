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
 * 项目运行模式实体，对应表 wld.operating_mode。
 *
 * <p>职责：每项目一行，记录「这一层在运行什么」（世界 / 聊天 / 陪伴），以及切换到该模式时
 * <b>落定</b>的那三个底层开关值。模式本身只是标签，真正被执行的是它写下去的开关——
 * 因此本行必须能在不读时钟与引擎表的前提下回答「用户有没有把开关掰离预设」。</p>
 *
 * <p><b>为什么预设快照是三个可空布尔而不是一段 JSON</b>：比对是读路径上每次都要做的事
 * （界面角标、拒绝理由都要），JSON 每次读都要解析，且「这一项不在预设里」与「这一项是 false」
 * 在 JSON 里只能靠缺键约定。三列可空布尔把这件事交给类型系统：{@code null}=不参与比对。</p>
 *
 * <p><b>为什么 {@code customized} 有列却是派生值</b>：读单个项目时现算（{@code viewOf}），
 * 只有列表/看板这类不便逐项比对的查询才读本列。列存在的意义是「聚合查询不解析快照」，
 * 而不是「唯一的真相」——写它只有一个入口（{@code refreshCustomized}）。</p>
 */
@Data
@Entity
@Table(name = "operating_mode", schema = "wld",
        uniqueConstraints = @UniqueConstraint(name = "uk_operating_mode_project", columnNames = {"project_id"}))
public class ActorOperatingMode {

    /** 主键（自增） */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属项目 ID（uk，每项目恰 1 行） */
    @Column(name = "project_id", nullable = false)
    private Long projectId;

    /** 运行模式取值：world / chat / companion（落库用 {@code OperatingMode.token()}） */
    @Column(name = "mode", nullable = false, length = 32)
    private String mode = "world";

    /** 底层开关是否已偏离预设（缓存列；未落库的读路径现算，不用本列） */
    @Column(name = "customized", nullable = false)
    private boolean customized;

    /** 预设快照·暂停位（{@code null}=该开关不参与比对） */
    @Column(name = "preset_paused")
    private Boolean presetPaused;

    /** 预设快照·世界持续运行（{@code null}=该开关不参与比对） */
    @Column(name = "preset_world_running")
    private Boolean presetWorldRunning;

    /** 预设快照·实时决策激活（{@code null}=该开关不参与比对） */
    @Column(name = "preset_realtime_decision")
    private Boolean presetRealtimeDecision;

    /** 最近一次切换的真实时刻（迁移/回填也记一次，用于「这一行是什么时候来的」） */
    @Column(name = "last_switch_at")
    private LocalDateTime lastSwitchAt;

    /** 最近一次切换的来源：manual / page / system（只用于审计与徽标，不参与判定） */
    @Column(name = "last_switch_src", length = 32)
    private String lastSwitchSrc;

    /** 世界时间轴（游戏秒）：由填充器统一写入，读不到时钟写 0 */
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
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (mode == null) mode = "world";
    }
}
