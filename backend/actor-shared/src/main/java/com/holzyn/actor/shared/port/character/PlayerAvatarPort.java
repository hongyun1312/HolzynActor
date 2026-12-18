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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.character.AvatarDraft;
import com.holzyn.actor.shared.dto.character.AvatarView;

import java.util.Optional;

/**
 * 玩家化身在世界内的存在与移动（P171）。
 *
 * <p><b>化身不是 NPC</b>：它不进 {@code act.character}、不占 NPC 名额、不参与人口与谱系、
 * 不产生 {@code NpcDied} / {@code MarriageChanged} 这类角色生命周期事件。它是一个「用户此刻在世界的
 * 哪个位置」的轻量实体：有位置、能移动、能被感知到。把它塞进角色表会让所有按角色统计的地方
 * （人口、家族树、关系网）凭空多出一个人，而这些数字是全仓多处共用的口径。</p>
 *
 * <p><b>离线即离场</b>：没有「离开但仍站在那儿」的中间态。用户关掉界面，世界继续跑，但 NPC 不会
 * 再遇到"站着的他"——他们只记得「他来过」。这条规则让「世界推进」与「谁在线」彻底解耦：
 * 否则心跳超时、断线重连、后台标签页都会变成影响世界状态的事件源。</p>
 *
 * <p><b>为什么移动只收地点而不收坐标</b>：世界地图的坐标口径、可达性判定、路径规划都在世界侧
 * （米制与格制两套坐标同时存在）。契约只表达「他要去的那个地方」，坐标由提供方算——
 * 让调用方传坐标，等于把两套坐标系的换算义务分发给每一个客户端。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "同一项目同时只允许一个在场化身；离场后世界推进不受影响")
public interface PlayerAvatarPort {

    /**
     * 读取当前在场的化身。
     *
     * @param projectId 项目 ID
     *
     * @return 在场化身；不在场（从未进入、已离场、心跳超时被清场）时为空
     */
    Optional<AvatarView> presentOf(long projectId);

    /**
     * 进入世界（不存在则创建，存在且已离场则复用同一身份恢复在场）。
     *
     * <p>复用而不是新建：用户「出去一趟再回来」不应该变成另一个角色——否则 NPC 的记忆里会出现
     * 两个同名的人，而用户看到的是自己的背包被清空了。</p>
     *
     * @param projectId 项目 ID
     *
     * @param draft 进入时的初始设定（{@code name} 必填；{@code locationKey} 为空时落在地图默认出生点）
     *
     * @return 在场化身（非空）
     *
     * @throws IllegalArgumentException 项目不存在或已归档
     */
    AvatarView enter(long projectId, AvatarDraft draft);

    /**
     * 离场。
     *
     * <p>幂等：不在场时调用无副作用、不抛异常——离场是「关闭界面」这条路径上的收尾动作，
     * 它失败或报错只会让用户卡在一个关不掉的页面上。</p>
     *
     * @param projectId 项目 ID
     */
    void leave(long projectId);

    /**
     * 移动到场地的某个地点。
     *
     * @param projectId 项目 ID
     *
     * @param locationKey 目标地点键（世界侧的地点标识，不是展示名）
     *
     * @return 移动后的化身视图（非空）
     *
     * @throws IllegalArgumentException 地点不存在，或从当前位置不可达
     * @throws IllegalStateException 当前不在场
     */
    AvatarView move(long projectId, String locationKey);
}
