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
 * 沙盘干预契约（P39）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（沙盘干预编排服务）。<b>谁消费</b>：unity 通道
 * （{@code /unity/intervene/*} 与 {@code /unity/weather} 的薄代理）。</p>
 *
 * <p><b>要解决什么</b>：Unity 门面此前直接持有 {@code SandboxController} 并调用它的四个
 * {@code intervene*} 方法——<b>控制器调控制器</b>。这种形态有两个硬伤：一是控制器不是领域入口，
 * 它的方法签名带 {@code R<>} 与 {@code Map}（HTTP 形状），任何复用都会把 HTTP 结构拖进调用方；
 * 二是干预的真实编排（会话定位、特殊角色判定、行动触发、事件写入、时钟推进、天气切换）
 * 散落在控制器里，谁第二个消费就得抄一遍。</p>
 *
 * <p><b>为什么是「kind + payloadJson」而不是五个方法</b>：五个干预动作的参数形状完全不同
 * （插话是 {@code npcRef+content}，行动是 {@code npcRef+reason}，事件是 {@code title+content+kind}，
 * 时钟是 {@code rate/paused/worldRunning/advance}，天气是 {@code condition}）。拆成五个方法，
 * 契约面要新增 5 个 command record 且每个都只服务一个 HTTP body；而它们的<b>共同点</b>是
 * 「一次带 JSON 载荷的干预 → JSON 结果」。这与 {@link SandboxSsePort} 的载荷口径一致：
 * 载荷由沙盘定义、unity 只搬运。</p>
 *
 * <p><b>结果为什么是 JSON 字符串</b>：五个动作的结果形状同样不同（插话返回会话 ID + 消息、
 * 行动返回计划、事件返回事件视图、时钟返回时钟 VO、天气返回天气 VO），且这些形状是 Unity
 * 客户端已发布的 HTTP 契约。用 JSON 字符串透传可以做到<b>响应体零变化</b>；换成 record 则每加
 * 一个字段都要改契约，且两边字段名一漂移就是客户端解析失败。</p>
 *
 * <p><b>异常语义</b>：参数非法 → {@link com.holzyn.actor.shared.error.BizException}（4xx，原样冒泡）；
 * 依赖不可用 → 运行时异常由调用方按 500 处理。本契约不把业务异常改写成另一种类型。</p>
 */
@FrozenApi(since = "1.2.0", owner = "map", status = FrozenApi.Status.DRAFT,
        note = "P39；控制器编排下沉为服务后，unity 门面不再直接依赖 SandboxController")
public interface SandboxInterventionPort {

    /** 干预-插话：向指定 NPC 说一句话（无会话则创建）。载荷 {@code {npcRef, content}}。 */
    String TALK = "talk";

    /** 干预-触发行动：仅特殊角色，载荷 {@code {npcRef, reason?}}。 */
    String ACTION = "action";

    /** 干预-手动事件：载荷 {@code {title?, content, kind?}}。 */
    String EVENT = "event";

    /** 干预-时间控制：载荷 {@code {rate?, paused?, worldRunning?, advance?}}。 */
    String CLOCK = "clock";

    /** 干预-天气切换：载荷 {@code {condition}}。 */
    String WEATHER = "weather";

    /**
     * 执行一次沙盘干预。
     *
     * @param projectId 项目 ID
     *
     * @param kind 干预类型（取本接口的 {@code TALK}/{@code ACTION}/{@code EVENT}/{@code CLOCK}/{@code WEATHER}）
     *
     * @param payloadJson 载荷 JSON（可为 {@code null} 或空串，按「无参」处理；解析失败 400）
     *
     * @return 结果的 JSON 文本（与原 HTTP 响应体 {@code data} 段同构，永不为 {@code null}）
     */
    String intervene(long projectId, String kind, String payloadJson);
}
