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

package com.holzyn.actor.shared.dto.world;

/**
 * 世界事实写入命令（剩余次批；P09 的写侧入参）。
 *
 * <p><b>与旧 {@code FactCommand} 的唯一差别是 {@code authority} 用字符串</b>：契约层禁
 * 携带业务枚举（{@code FactAuthority} 属于世界域的模型），字符串取值 {@code brain} / {@code engine}，
 * 空=实现缺省 {@code brain}。用枚举会把「world 的枚举常量名」变成跨模块的编译期常量——
 * 与「契约层不搬实体」是同一条理由。</p>
 *
 * <p><b>幂等</b>：{@code idempotencyKey} 非空时，同项目内重复命令返回既有事实、不重复写日志；
 * 空=每次都写。这条语义属于实现，契约只表达「调用方是否愿意幂等」。</p>
 *
 * @param projectId 项目 ID
 *
 * @param factType 事实类型（闭集，见 world 的 {@code FactTypes}）
 *
 * @param factKey 稳定键
 *
 * @param name 展示名
 *
 * @param stateText 一句话当前状态
 *
 * @param attributesJson 结构化属性 JSON（可空）
 *
 * @param locationId 地点 ID（可空）
 *
 * @param locationName 地点名（可空）
 *
 * @param visibility 可见性（{@code public} / {@code location} / {@code private}；空=按类型缺省）
 *
 * @param authority 权威来源（{@code brain} / {@code engine}；空={@code brain}）
 *
 * @param validFromGameSecond 生效起点（可空）
 *
 * @param validToGameSecond 失效终点（可空）
 *
 * @param gameSecond 本次变更的游戏秒
 *
 * @param actorRef 触发变更的角色 ref（可空）
 *
 * @param sourceEventId 来源事件 ID（可空）
 *
 * @param importance 重要度 1~5（可空；供事件/记忆沉淀，事实表不存）
 *
 * @param idempotencyKey 幂等键（可空）
 */
public record WorldFactCommand(
        long projectId,
        String factType,
        String factKey,
        String name,
        String stateText,
        String attributesJson,
        Long locationId,
        String locationName,
        String visibility,
        String authority,
        Long validFromGameSecond,
        Long validToGameSecond,
        Long gameSecond,
        String actorRef,
        Long sourceEventId,
        Integer importance,
        String idempotencyKey
) {
}
