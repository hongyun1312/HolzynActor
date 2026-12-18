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
 * 沙盘状态编排契约（P68）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code WorldSandboxStateService}）。<b>谁消费</b>：agent
 * （{@code WorldEngine} 推进后同步、{@code ReflectionService} 反思前同步、思考链的念头广播）、
 * npc（状态重算后的沙盘对齐与人群同步）、growth（出生/人格漂移/面具变更的沙盘下行）。</p>
 *
 * <p><b>为什么是「动作」而不是「状态」</b>：这些方法全部有副作用（写 {@code actor_sandbox_state}、
 * 推 SSE），且每个动作背后是一段编排（场景解析、人群过滤、载荷组装）。只开一个
 * {@code updateState(...)} 会把编排责任推回给每个调用方，最终出现三份「什么时候同步」的实现。</p>
 *
 * <p><b>为什么 {@code publish*} 也在这里</b>：广播的载荷形状（{@code npc:thought} /
 * {@code npc:join} / {@code npc:leave}）是沙盘对客户端的契约，只有沙盘知道字段怎么排。
 * 让调用方自己拼 JSON 再调通用 {@code publish}，等于把客户端字段名抄到三个模块里。</p>
 *
 * <p><b>事务边界</b>：实现不开新事务（§5.4 T2）；同步动作与调用方同事务，SSE 推送在事务提交后
 * 由总线/推送侧自行保证（与迁移前一致）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；沙盘状态编排与下行（原 WorldSandboxStateService 的跨模块面）")
public interface SandboxStatePort {

    /** 同步项目全量沙盘状态（新建世界/重生成地图后）。 */
    void syncProjectStates(long projectId);

    /** 同步特殊角色（{@code actor_profile}）的沙盘行。 */
    void syncSpecialStates(long projectId);

    /**
     * 同步人群（{@code actor_crowd_runtime}）的沙盘行。
     *
     * @param projectId 项目 ID
     * @param gameSecond 游戏秒（可空=用当前时钟）
     */
    void syncCrowdStates(long projectId, Long gameSecond);

    /**
     * 设置移动状态（{@code idle}/{@code walking}…）。
     *
     * @param projectId 项目 ID
     * @param npcRef 角色引用
     * @param state 移动状态
     */
    void setMoveState(long projectId, String npcRef, String state);

    /**
     * 角色被移动到某地点后对齐沙盘行（位置/朝向/活动）。
     *
     * @param projectId 项目 ID
     * @param npcRef 角色引用
     * @param npcType 角色类型（{@code special}/{@code common}）
     * @param locationName 地点名
     * @param actionText 行动文本（可空）
     * @param gameSecond 游戏秒（可空=用当前时钟）
     */
    void onNpcMoved(long projectId, String npcRef, String npcType, String locationName,
                    String actionText, Long gameSecond);

    /**
     * 广播一条角色念头（{@code npc:thought}）。
     *
     * @param projectId 项目 ID
     * @param npcRef 角色引用
     * @param text 念头文本
     * @param source 念头来源（{@code social_denial}/{@code reflection}…）
     * @param gameSecond 游戏秒（可空）
     */
    void publishThought(long projectId, String npcRef, String text, String source, Long gameSecond);

    /**
     * 广播角色加入沙盘（{@code npc:join}）。
     *
     * @param projectId 项目 ID
     * @param npcRef 角色引用
     * @param npcType 角色类型
     * @param name 展示名
     */
    void publishJoin(long projectId, String npcRef, String npcType, String name);

    /**
     * 广播角色离开沙盘（{@code npc:leave}）。
     *
     * @param projectId 项目 ID
     * @param npcRef 角色引用
     * @param npcType 角色类型
     * @param name 展示名
     */
    void publishLeave(long projectId, String npcRef, String npcType, String name);

    /**
     * 广播一条时钟事件（{@code EVENT_CLOCK}）。
     *
     * <p><b>为什么时钟也在这里</b>：{@code WorldEngine} 的沙盘依赖只有「推进后同步 + 时钟下行」这一件事，
     * 它已经持有本端口；再给它一个 {@code SandboxSsePort} 就是为一次广播多一条跨模块依赖。两个端口最终
     * 都落到同一个 {@code WorldSandboxSseHub#publishClock}，载荷组装只有一份。</p>
     *
     * @param projectId 项目 ID
     *
     * @param paused 暂停态覆盖（{@code 0}/{@code 1}；{@code null}=读时钟当前值）
     */
    void publishClock(long projectId, Integer paused);
}
