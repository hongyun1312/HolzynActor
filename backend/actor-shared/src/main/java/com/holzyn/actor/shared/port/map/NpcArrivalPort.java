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

package com.holzyn.actor.shared.port.map;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * NPC 到达通知契约（P79）。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（实时决策的「他角色靠近」刺激 + 主动性 NPC 的「来找你」回调）。
 * <b>谁消费</b>：map 的沙盘状态（{@code onNpcMoved} 落库后按到达事件通知 agent 侧）。</p>
 *
 * <p><b>为什么两个语义放一个端口</b>：它们由同一个事件（「某角色到达某地点」）触发、形状完全相同
 * （项目 + 角色 + 地点 + 时刻），差别只在 agent 侧谁来处理（实时决策 vs 主动性）。拆两个端口会让
 * map 多注入一次、多写一个适配器，而「到达」这件事在 map 侧只有一处调用点。名字按<b>触发源</b>取
 * （arrival），不按接收方取——接收方换了不该改 map 的代码。</p>
 *
 * <p><b>为什么都是 void + 可空参数</b>：这是<b>旁路通知</b>，不是命令。调用方不关心结果，
 * 也不允许因为「对方模块没装配」而中断自己的落库（沙盘位置更新是主流程）。实现方对
 * {@code null} 参数应直接返回，不得抛异常改变调用方语义。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；沙盘到达事件的 agent 侧旁路通知（实时决策刺激③ + 主动性到达回调）")
public interface NpcArrivalPort {

    /**
     * 「他角色靠近/到达」刺激：通知同地点其他特殊 NPC 即时决策（移动者自身不触发）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 到达者引用（{@code npc:{id}}）
     *
     * @param locationName 到达地点名（可空）
     *
     * @param gameSecond 到达时刻（游戏秒，可空）
     */
    void notifyApproach(long projectId, String npcRef, String locationName, Long gameSecond);

    /**
     * 主动性 NPC 真实到达回调：玩家可见的「来找你」事件（服务内部与权威路径去重）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 到达者引用（{@code npc:{id}}）
     *
     * @param locationName 到达地点名（可空）
     *
     * @param gameSecond 到达时刻（游戏秒，可空）
     */
    void notifyArrived(long projectId, String npcRef, String locationName, Long gameSecond);
}
