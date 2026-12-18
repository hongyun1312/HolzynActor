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

package com.holzyn.actor.shared.dto.map;

/**
 * 一条权威移动路径（P70 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code actor_npc_path}，米制坐标）。<b>谁消费</b>：ops 的时间审计
 * （到达判定、路径匹配）、agent 的感知（在途描述）。</p>
 *
 * <p><b>为什么是只读快照而不是实体</b>：{@code ActorNpcPath} 带 JPA 映射与 {@code version} 乐观锁列，
 * 跨模块传实体等于把「谁能改路径行」交给所有读方；而这两个消费方都只读
 * （审计要复算「他在 gs 时刻到没到」，感知要读「从哪来、到哪去、几点到」）。</p>
 *
 * <p><b>{@code pointsJson} 原样保留</b>：折线点列是 {@code mapnav} 的编码格式（{@code NavGridCodec} 的
 * 配套格式），消费方目前没有一处解析它——真正被读的是起终点与到达时刻。把点列结构化进契约，
 * 等于替客户端把编码格式钉死；透传字符串让格式演进只影响一个模块。</p>
 *
 * @param id 路径行 ID
 *
 * @param projectId 项目 ID
 *
 * @param mapId 所属地图 ID（可空）
 *
 * @param characterRef 角色引用
 *
 * @param pointsJson 折线点 JSON（编码格式归 map，消费方不解析）
 *
 * @param lengthM 路径长度（米）
 *
 * @param departGameSecond 出发游戏秒
 *
 * @param arriveGameSecond 预计到达游戏秒
 *
 * @param fromRef 起点要素/地点编码（可空）
 *
 * @param toRef 终点要素/地点编码（可空）
 *
 * @param reason 发起原因（{@code plan}/{@code decision}/{@code physio}/{@code home}/{@code sandbox}）
 *
 * @param status 路径状态（{@code walking}/{@code arrived}/{@code cancelled}）
 *
 * @param version 行版本
 */
public record MapPathView(
        Long id,
        Long projectId,
        Long mapId,
        String characterRef,
        String pointsJson,
        Double lengthM,
        Long departGameSecond,
        Long arriveGameSecond,
        String fromRef,
        String toRef,
        String reason,
        String status,
        Integer version
) {
}
