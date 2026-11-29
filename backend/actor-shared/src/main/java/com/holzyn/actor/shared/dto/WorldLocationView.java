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
 * 世界地点视图（/；P44 的只读投影， 起也是 P10 的唯一形状）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_location} 的领域服务）。
 * <b>谁消费</b>：unity（初始化地点清单）、worldgen（落库前按名去重、故事规划地点重要度）、
 * 以及 B5 起按 P10 读地点清单的全部模块（agent / npc / item / map / growth / project）。</p>
 *
 * <p><b>为什么 补进 4 个地图列</b>：本视图最初只带名字/类型/重要度/排序，并写明「几何列不进契约，
 * 免得 world 替 map 决定坐标系」。B5 实测推翻了这个边界的一小半：{@code centerX/centerZ/radius/
 * regionDesc} 的<b>读侧</b>有 20+ 处跨域调用（移动目标解析、对话位置同步、地图查询、感知口语描述），
 * 它们要的是「这一行的坐标事实」，不是「坐标系的定义权」。所以口径改成：<b>列原样进视图，
 * 坐标系口径仍归 map</b>——view 不做换算、不做默认值（{@code null} 就是「地图还没生成」）。</p>
 *
 * <p><b>为什么没有 project_id</b>：所有查询入口都按项目过滤，拿到视图的调用方必已知道项目；
 * 多带一列只会让「视图能不能跨项目复述」变成需要解释的问题。</p>
 *
 * @param id 地点 ID
 *
 * @param name 归一后的地点名（写入时已经过 {@code normalizeLocationName}）
 *
 * @param type 地点类型（可空）
 *
 * @param intro 简介（可空）
 *
 * @param importance 重要度 1~5（可空=未评级）
 *
 * @param sortOrder 展示排序（可空=0）
 *
 * @param centerX 区域中心 X（地图层事实，0..scene_size；未生成地图前 {@code null}）
 *
 * @param centerZ 区域中心 Z（同上）
 *
 * @param radius 区域半径（格=米；未生成地图前 {@code null}）
 *
 * @param regionDesc 区域口语描述（「村西口」「河畔」，感知/对话素材；可空）
 */
public record WorldLocationView(
        Long id,
        String name,
        String type,
        String intro,
        Integer importance,
        Integer sortOrder,
        Double centerX,
        Double centerZ,
        Double radius,
        String regionDesc
) {

    /**
     * 实体访问器兼容别名（剩余次批）。
     *
     * <p><b>为什么保留 getXxx</b>：37 个 legacy 调用点原本持有 {@code ActorWorldLocation} 实体，
     * 读的全是 {@code getName()/getType()/…}。收口时若逐点改成 record 访问器，改动量是本视图
     * 字段数的数倍，且每一处都必须重读上下文判断「这个 {@code getName()} 是不是别的东西」。
     * 别名让「换类型」成为唯一必要改动，也把 R7 删除清单收在一处。</p>
     *
     * <p><b>删除条件</b>：R7 删空 legacy 后，若这些方法已无调用方，随视图一起删；
     * 新代码一律用 record 访问器（{@code name()} 等）。</p>
     *
     * @return 地点 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 地点名
     */
    public String getName() {
        return name;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 地点类型
     */
    public String getType() {
        return type;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 简介
     */
    public String getIntro() {
        return intro;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 重要度
     */
    public Integer getImportance() {
        return importance;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 展示排序
     */
    public Integer getSortOrder() {
        return sortOrder;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 区域中心 X
     */
    public Double getCenterX() {
        return centerX;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 区域中心 Z
     */
    public Double getCenterZ() {
        return centerZ;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 区域半径
     */
    public Double getRadius() {
        return radius;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 区域口语描述
     */
    public String getRegionDesc() {
        return regionDesc;
    }
}
