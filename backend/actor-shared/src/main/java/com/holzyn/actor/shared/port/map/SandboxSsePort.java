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
 * 沙盘广播（SSE）旁路契约。
 *
 * <p><b>要解决什么</b>：Unity 下行通道是沙盘 SSE 的<b>旁路监听者</b>——沙盘每广播一个事件
 * （NPC 移动/到达/状态/心声/对话/进出、场景事件、时钟、天气…），Unity 侧就要按项目映射成自己的
 * envelope 推给客户端。这条链路的两个动作（订阅、发布）原来直连 sandbox 的 SSE 中心。</p>
 *
 * <p><b>为什么载荷是 JSON 字符串而不是 {@code Map}</b>：事件总线上的载荷<b>本来就是 JSON 形状</b>
 * （前端 SSE 收到的是同构数据），只是 Java 侧恰好用 {@code Map} 承载。把 {@code Map<String,Object>}
 * 写进契约既踩了「契约禁 Map」的红线，又会把「载荷里有哪些键」这层隐形契约永久固化。
 * 字符串让「谁定义载荷、谁只是搬运」界线清楚：沙盘定义，Unity 搬运。</p>
 *
 * <p><b>为什么事件名常量放在这里</b>：它们是 Unity 下行映射表的<b>键</b>，消费方必须按名字匹配；
 * 让消费方为一个字符串常量去 import sandbox 的实现类，等于把整条 import 边拖回 3 行代码里。
 * 这与 {@code ActorMemoryTypes.ITEM_SHORT_TERM} 是同一类处理（词汇 vs 实现）。</p>
 *
 * <p><b>为什么订阅是「旁路监听」而不是「独占」</b>：沙盘 SSE 的主通道服务前端；Unity 只是多一个
 * 监听者。契约里没有「移除监听」，因为消费方是单例组件、生命周期与进程一致——
 * 为一次性的注销需求造一对方法，只会让实现里多一个必须维护的弱引用表。</p>
 *
 * <p><b> 补 {@code subscriberCount}</b>：ops 的调试总览要显示通道订阅数；这是本端口唯一
 * 的只读诊断面，不改变发布语义。</p>
 */
@FrozenApi(since = "1.2.0", owner = "sandbox", status = FrozenApi.Status.DRAFT,
        note = "R3-B3；沙盘广播的发布/旁路订阅面（Unity 下行通道的唯一数据源）")
public interface SandboxSsePort {

    /** 沙盘初始化完成。 */
    String EVENT_INIT = "sandbox:init";
    /** NPC 移动（带起点/终点/时长）。 */
    String EVENT_NPC_MOVED = "npc:moved";
    /** NPC 行进中（插值中间态）。 */
    String EVENT_NPC_WALKING = "npc:walking";
    /** NPC 到达。 */
    String EVENT_NPC_ARRIVED = "npc:arrived";
    /** NPC 状态切换（动作/状态文本）。 */
    String EVENT_NPC_STATE = "npc:state";
    /** NPC 心声。 */
    String EVENT_NPC_THOUGHT = "npc:thought";
    /** NPC 对话。 */
    String EVENT_NPC_TALK = "npc:talk";
    /** NPC 进入场景。 */
    String EVENT_NPC_JOIN = "npc:join";
    /** NPC 离开场景。 */
    String EVENT_NPC_LEAVE = "npc:leave";
    /** 场景事件（世界事件投影）。 */
    String EVENT_SCENE_EVENT = "scene:event";
    /** 时钟推进/暂停态变化。 */
    String EVENT_CLOCK = "clock";
    /** 天气变化。 */
    String EVENT_WEATHER = "weather";
    /** NPC 人格漂移。 */
    String EVENT_NPC_PERSONALITY_SHIFT = "npc:personality_shift";
    /** NPC 社会面具变化。 */
    String EVENT_NPC_MASK_CHANGE = "npc:mask_context_change";
    /** NPC 出生。 */
    String EVENT_NPC_BIRTH = "npc:birth";
    /** NPC 阶段跃迁。 */
    String EVENT_NPC_STAGE_TRANSITION = "npc:stage_transition";
    /** NPC 死亡。 */
    String EVENT_NPC_DEATH = "npc:death";

    /**
     * 沙盘事件监听器（旁路）。
     *
     * <p>它是契约的一部分（{@link #subscribe} 的入参类型），因此同样带 {@code @FrozenApi}——
 * 契约守卫按类型逐个检查，嵌套接口漏标会和漏登清单一样在 后续批次里变成隐形依赖。</p>
     */
    @FunctionalInterface
    @FrozenApi(since = "1.2.0", owner = "sandbox", status = FrozenApi.Status.DRAFT,
            note = "R3-B3；沙盘广播的旁路回调形状")
    interface SandboxEventListener {

        /**
         * 收到一条沙盘广播。
         *
         * @param projectId 项目 ID
         *
         * @param event 事件名（{@code EVENT_*}）
         *
         * @param payloadJson 载荷 JSON（{@code {…}}；实现保证非空，空载荷为 {@code "{}"}）
         */
        void onEvent(Long projectId, String event, String payloadJson);
    }

    /**
     * 发布一条沙盘广播（前端 SSE 与所有旁路监听者同时收到）。
     *
     * @param projectId 项目 ID
     *
     * @param event 事件名（{@code EVENT_*}）
     *
     * @param payloadJson 载荷 JSON（必须是一个 JSON 对象；{@code null}/空串按 {@code "{}"}）
     */
    void publish(long projectId, String event, String payloadJson);

    /**
     * 发布一条时钟广播（{@code EVENT_CLOCK}，载荷由提供方按时钟行组装）。
     *
     * <p><b>为什么单独一个方法而不是让调用方拼 JSON</b>：时钟载荷有 11 个字段
     * （{@code gameDay}/{@code gameSecond}/{@code gameMinute}/{@code gameDayMinute}/{@code refRealTime}/
     * {@code engineGameSecond}/{@code engineRefRealTime}/{@code paused}/{@code rate}/{@code worldRunning}/
     * {@code gameTimeText}），并且要用「暂停态覆盖」合并行上的值。让每个推进时钟的调用方各拼一份，
     * 前端时钟条就会在不同链路下缺不同字段——这正是历史上「暂停后时钟条还在跳」的成因。</p>
     *
     * <p><b>失败口径</b>：推送失败由实现隔离（只记日志），不向调用方抛异常——时钟推进不能因为
     * 「前端连不上」而回滚。</p>
     *
     * @param projectId 项目 ID
     *
     * @param paused 暂停态覆盖（{@code 0}/{@code 1}；{@code null}=读时钟当前值）
     */
    void publishClock(long projectId, Integer paused);

    /**
     * 发布一条 NPC 状态广播（{@code EVENT_NPC_STATE}，载荷含沙盘字段 + 内部状态全字段）。
     *
     * <p><b>为什么单独一个方法而不是让调用方拼 JSON</b>：{@code npc:state} 的载荷是「沙盘字段 +
     * 需求条 + 情绪气泡」的组合，字段名与取舍归沙盘；而生产这条数据的是 npc 的状态服务
     * （{@code actor_npc_state}）。让 npc 自己拼 13 个字段的 JSON，等于把客户端字段名抄进 npc 模块，
 * 且下一次沙盘加一个字段就要改两个模块（补：npc→map 的最后一条入边就卡在这里）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param moveState 移动状态（可空）
     *
     * @param actionText 动作描述（可空）
     *
     * @param statusText 状态摘要（可空）
     *
     * @param gameSecond 游戏秒（可空）
     *
     * @param state 内部状态投影（可空=只发沙盘字段）
     */
    void publishNpcState(long projectId, String npcRef, String moveState, String actionText,
                         String statusText, Long gameSecond, com.holzyn.actor.shared.dto.character.NpcInnerStateView state);

    /**
     * 注册旁路监听器。
     *
     * @param listener 监听器（非空）
     */
    void subscribe(SandboxEventListener listener);

    /**
     * 当前 SSE 订阅者数量（诊断用）。
     *
     * <p><b>为什么在契约里</b>：ops 的调试总览要显示「沙盘通道有没有人在听」——这个数只有
     * 广播中心自己知道。让调试页直连 {@code WorldSandboxSseHub} 等于把 map 的内部计数变成
     * 调试面的一部分；给一个只读计数，调试页与业务侧都不必认识实现。</p>
     *
     * @return 订阅者数（未装配时为 0）
     */
    int subscriberCount();
}
