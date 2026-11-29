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
 * 世界事实只读视图（剩余次批；P09 的读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_fact} 的读侧）。
 * <b>谁消费</b>：item（库存/设施事实）、craft（设施与制作事实）、equip（装备事实）、
 * market（货架事实）、agent（居民主动性的契约/传闻）、ops（调试与搜索）。</p>
 *
 * <p><b>为什么带 {@code status} 与 {@code authority}</b>：调用方判断「这条事实还算不算数」
 * （{@code expired} 与 {@code active} 的语义差别）与「谁写的」（brain 推理 / engine 结算）
 * 是两件不同的事，都必须在视图里，否则消费方只能靠猜。</p>
 *
 * @param id 事实 ID
 *
 * @param projectId 项目 ID
 *
 * @param factType 事实类型（{@code facility} / {@code stock} / {@code contract} …）
 *
 * @param factKey 稳定键（同项目内唯一）
 *
 * @param name 展示名
 *
 * @param stateText 一句话当前状态
 *
 * @param attributesJson 结构化属性 JSON（可空）
 *
 * @param locationId 地点 ID（可空）
 *
 * @param locationName 地点名快照（可空）
 *
 * @param visibility 可见性（{@code public} / {@code location} / {@code private}）
 *
 * @param authority 权威来源（{@code brain} / {@code engine}）
 *
 * @param version 乐观递增版本
 *
 * @param validFromGameSecond 生效起点（可空）
 *
 * @param validToGameSecond 失效终点（可空）
 *
 * @param status 状态（{@code active} / {@code expired} / {@code void}）
 *
 * @param sourceEventId 来源事件 ID（可空）
 */
public record WorldFactView(
        Long id,
        Long projectId,
        String factType,
        String factKey,
        String name,
        String stateText,
        String attributesJson,
        Long locationId,
        String locationName,
        String visibility,
        String authority,
        Integer version,
        Long validFromGameSecond,
        Long validToGameSecond,
        String status,
        Long sourceEventId
) {

    /**
     * 实体访问器兼容别名（剩余次批；R7 无调用方即删）。
     *
     * @return 事实 ID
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
     * @return 事实类型
     */
    public String getFactType() {
        return factType;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 稳定键
     */
    public String getFactKey() {
        return factKey;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 展示名
     */
    public String getName() {
        return name;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 当前状态文本
     */
    public String getStateText() {
        return stateText;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 属性 JSON
     */
    public String getAttributesJson() {
        return attributesJson;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 地点 ID
     */
    public Long getLocationId() {
        return locationId;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 地点名
     */
    public String getLocationName() {
        return locationName;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 可见性
     */
    public String getVisibility() {
        return visibility;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 权威来源
     */
    public String getAuthority() {
        return authority;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 版本
     */
    public Integer getVersion() {
        return version;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 生效起点
     */
    public Long getValidFromGameSecond() {
        return validFromGameSecond;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 失效终点
     */
    public Long getValidToGameSecond() {
        return validToGameSecond;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 来源事件 ID
     */
    public Long getSourceEventId() {
        return sourceEventId;
    }
}
