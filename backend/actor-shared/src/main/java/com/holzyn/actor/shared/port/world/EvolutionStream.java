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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 演化会话的流式事件出口（AI 编排不再持有 Spring MVC 的 {@code SseEmitter}）。
 *
 * <p><b>为什么要有这个接口</b>：演化的逐拍生成在提供方（角色扮演组件）内部，但「往哪条连接推」
 * 是调用方（世界演化的播放循环）的资源。把 {@code SseEmitter} 传进提供方，等于让 AI 编排层
 * 依赖 Servlet 容器——契约层更是连 Spring 类型都不能出现（{@code ContractGuardTest} 的
 * 依赖纯净性会直接拦下）。这里把「推送」抽象成最小的四个动作，方向就正过来了：
 * 调用方持有连接，提供方只负责产生内容。</p>
 *
 * <p><b>为什么事件载荷是 JSON 文本</b>：载荷本来就是给前端的 JSON（token 增量、消息开始/结束、
 * 错误）。SSE 在协议上传输的也永远是文本——Spring 把 Map 序列化成 JSON 文本后写出，
 * 这里只是把「序列化」从框架挪到提供方，线上字节完全一致。</p>
 *
 * <p><b>{@link #alive()} 为什么要暴露</b>：流式生成要能及时停（连接断了继续跑等于白烧 AI 配额）。
 * 提供方每收到一个 delta 都问一次，是这条链路唯一的止损点。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：RoleplayService 演化逐拍不再依赖 SseEmitter")
public interface EvolutionStream {

    /**
     * 推送一个命名事件。
     *
     * @param name        事件名（{@code message-start} / {@code done} / {@code finished} …）
     *
     * @param payloadJson 载荷 JSON 文本
     */
    void pushEvent(String name, String payloadJson);

    /**
     * 推送一段流式文本增量。
     *
     * @param delta       文本增量（非空）
     *
     * @param characterId 说话/行动的角色 ID
     */
    void pushToken(String delta, long characterId);

    /**
     * 推送错误事件。
     *
     * @param message 面向用户的错误说明
     */
    void pushError(String message);

    /**
     * 连接是否仍然可写。
     *
     * @return true=可以继续推送
     */
    boolean alive();
}
