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

package com.holzyn.actor.shared.dto;


/**
 * 世界观设定视图（P44 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_setting} 最新版本）。
 * <b>谁消费</b>：worldgen（角色生成锚定文本、故事规划输入、落库前的前置校验）。</p>
 *
 * <p><b>为什么只带文本分节，不带 {@code commonKnowledge} / {@code status}</b>：那两列是
 * 「常识向量化」与「发布状态」的运行时账本，worldgen 既不读也不写（向量化由世界初始化第 6 步做）。
 * 契约里出现它们，等于让 worldgen 有权解释「什么样的设定算已发布」。</p>
 *
 * <p><b>{@code tone} 为什么不在</b>：落库命令里有（那是编辑态字段），但读侧没有消费方——
 * 角色锚定文本与故事规划都不拼 tone。少一个字段就少一次契约变更。</p>
 *
 * @param projectId 项目 ID
 *
 * @param version 版本号（越大越新）
 *
 * @param name 世界名
 *
 * @param genre 题材（固定八类之一，可空）
 *
 * @param era 时代背景（可空）
 *
 * @param geography 地理设定（可空）
 *
 * @param factions 势力阵营（可空）
 *
 * @param magicSystem 规则体系（可空）
 *
 * @param culture 文化风俗（可空）
 *
 * @param history 历史背景（可空）
 *
 * @param freeText 自由文本（可空）
 */
public record WorldSettingView(
        Long id,
        long projectId,
        Integer version,
        String name,
        String genre,
        String tone,
        String era,
        String geography,
        String factions,
        String magicSystem,
        String culture,
        String history,
        String freeText,
        String commonKnowledge,
        java.time.LocalDateTime commonKnowledgeAt,
        Integer status,
        Long worldgenTaskId,
        java.time.LocalDateTime createdAt,
        java.time.LocalDateTime updatedAt
) {

    /**
     * 实体访问器兼容别名（剩余次批）。
     *
     * <p><b>为什么补一层 getXxx</b>：14 个 legacy 文件原本直接读 {@code ActorWorldSetting} 实体，
     * 调用点写的是 {@code getName()/getGeography()/getFreeText()}。收口只换类型、不改调用点，
     * 才能把「这一次改动」限制在依赖方向本身；逐点改 record 访问器会把同一件事改三遍
     * （主源码、测试夹具、Prompt 文本拼装），评审无法分辨哪处是行为变化。</p>
     *
     * <p><b>删除条件</b>：R7 删空 legacy 后无调用方即删；新代码用 record 访问器。</p>
     *
     * @return 设定行 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 项目 ID
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 版本号
     */
    public Integer getVersion() {
        return version;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 世界名
     */
    public String getName() {
        return name;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 题材
     */
    public String getGenre() {
        return genre;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 世界程度
     */
    public String getTone() {
        return tone;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 时代背景
     */
    public String getEra() {
        return era;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 地理设定
     */
    public String getGeography() {
        return geography;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 势力阵营
     */
    public String getFactions() {
        return factions;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 规则体系
     */
    public String getMagicSystem() {
        return magicSystem;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 文化风俗
     */
    public String getCulture() {
        return culture;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 历史背景
     */
    public String getHistory() {
        return history;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 自由文本
     */
    public String getFreeText() {
        return freeText;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 世界常识文本
     */
    public String getCommonKnowledge() {
        return commonKnowledge;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 常识生成时刻
     */
    public java.time.LocalDateTime getCommonKnowledgeAt() {
        return commonKnowledgeAt;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 发布状态
     */
    public Integer getStatus() {
        return status;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return worldgen 任务 ID
     */
    public Long getWorldgenTaskId() {
        return worldgenTaskId;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 创建时间
     */
    public java.time.LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 更新时间
     */
    public java.time.LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
