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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 对话实时消息订阅契约（P74）。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（{@code ConversationLiveSseHub}，消息落库后的进程内广播）。
 * <b>谁消费</b>：map 的沙盘 SSE 中心（把 NPC 发言实时转成沙盘气泡 {@code npc:talk}）。</p>
 *
 * <p><b>为什么监听器是三个标量而不是 {@code Map}</b>：原广播载荷是
 * {@code Map<String,Object>}（messageId/characterId/role/type/content/gameTimeText），
 * 消费方只读两个键（{@code characterId}/{@code content}）。把 Map 写进契约既踩「禁 Map」红线，
 * 又让「载荷里有哪些键」成为隐形契约；窄成三个标量后，多一个字段只影响提供方。</p>
 *
 * <p><b>为什么没有取消订阅</b>：沙盘 SSE 中心与应用同生命周期（单例），不存在「用完要摘」的场景。
 * 开一个 {@code removeListener} 只会诱使调用方在请求级对象上注册/注销，制造泄漏点。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；对话消息的进程内实时订阅（沙盘气泡 npc:talk 的唯一来源）")
public interface ConversationLivePort {

    /**
     * 注册一个实时消息监听器。
     *
     * @param listener 监听器（非空）
     */
    void addListener(ConversationLiveListener listener);
}
