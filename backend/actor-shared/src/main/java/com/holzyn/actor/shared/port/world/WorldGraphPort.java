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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.view.WorldGraphVO;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界图谱只读契约（剩余次批：assistant 的只读工具不再直连 {@code WorldGraphQueryService}）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（地点/角色/事件/派系/宏观的联表只读视图）。
 * <b>谁消费</b>：assistant 的对话上下文与只读工具（概览 / 时间 / 事件 / 地点视角 / 角色视角 /
 * 宏观物资 / 角色清单 / 地点清单）。</p>
 *
 * <p><b>为什么一个端口装下 8 个读法，而不是拆成 8 个端口</b>：它们共享同一批仓储与同一条
 * 「图谱视角」装配口径（同一个 projectId、同一批实体投影）；拆开后消费方要注入 8 个 Bean，
 * 而任何一个的装配失败都会让整段上下文消失——合并后「图谱可用/不可用」是一个可判定的状态。</p>
 *
 * <p><b>为什么返回 {@code shared.view.WorldGraphVO} 而不是 {@code dto} 里的 record</b>：
 * 图谱是<b>读模型</b>（15 个嵌套节点类型，按视角组合），不是命令/事件载荷；把它逐个改成
 * 契约 dto 会让「加一个展示字段」变成契约变更。字段名与语义仍然稳定，只是不做不可变承诺。</p>
 *
 * <p><b>失败语义</b>：全部为只读增强，实现内部失败按空列表/{@code null} 降级；
 * 端口不声明受检异常。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "assistant 只读工具的世界图谱读口；WorldGraphVO 同步上收到 shared.view")
public interface WorldGraphPort {

    /**
     * 地点清单。
     *
     * @param projectId 项目 ID
     *
     * @return 地点节点（无数据返回空列表）
     */
    List<WorldGraphVO.LocationNode> locations(long projectId);

    /**
     * 时间轴（当前游戏时刻/日期）。
     *
     * @param projectId 项目 ID
     *
     * @return 时间节点（未初始化返回 {@code null}）
     */
    WorldGraphVO.TimeNode time(long projectId);

    /**
     * 角色清单。
     *
     * @param projectId 项目 ID
     *
     * @param type 角色类型过滤（{@code null}=全部）
     *
     * @param locationId 所在地过滤（{@code null}=全部）
     *
     * @return 角色节点（无数据返回空列表）
     */
    List<WorldGraphVO.CharacterNode> characters(long projectId, String type, Long locationId);

    /**
     * 事件清单（按游戏时倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param kind 事件类别过滤（{@code null}=全部）
     *
     * @param characterId 角色过滤（{@code null}=全部）
     *
     * @param limit 条数上限（{@code null}=实现缺省）
     *
     * @return 事件节点（无数据返回空列表）
     */
    List<WorldGraphVO.EventNode> events(long projectId, String kind, Long characterId, Integer limit);

    /**
     * 宏观物资节点。
     *
     * @param projectId 项目 ID
     *
     * @return 宏观节点（未初始化返回 {@code null}）
     */
    WorldGraphVO.MacroNode macro(long projectId);

    /**
     * 角色视角（角色 + 关系 + 派系 + 相关事件）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 角色视角（角色不存在返回 {@code null}）
     */
    WorldGraphVO.CharacterView characterView(long projectId, long characterId);

    /**
     * 地点视角（地点 + 在场角色 + 事件）。
     *
     * @param projectId 项目 ID
     *
     * @param locationId 地点 ID
     *
     * @return 地点视角（地点不存在返回 {@code null}）
     */
    WorldGraphVO.LocationView locationView(long projectId, long locationId);

    /**
     * 全局概览（时间 + 计数 + 宏观 + 近期事件 + 近期编年史）。
     *
     * @param projectId 项目 ID
     *
     * @return 概览（未初始化返回 {@code null}）
     */
    WorldGraphVO.Overview overview(long projectId);
}
