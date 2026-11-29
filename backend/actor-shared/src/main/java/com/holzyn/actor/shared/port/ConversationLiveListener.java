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
 * 对话实时消息监听器（P75）。
 *
 * <p><b>谁实现</b>：消费方模块（map 的沙盘 SSE 中心）。<b>谁调用</b>：{@code agent} 的对话广播中心。</p>
 *
 * <p><b>为什么是函数式接口</b>：一个方法、无状态、由提供方在消息落库后回调。给它加
 * {@code onClosed}/{@code onError} 只会让消费方多写两个空实现——进程内广播没有连接生命周期，
 * 断线是 SSE 传输层的事。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；ConversationLivePort 的回调面（只有 NPC 发言会被回调）")
@FunctionalInterface
public interface ConversationLiveListener {

    /**
     * 一条 NPC 消息落库后回调（系统叙述的 {@code characterId} 为空，提供方已过滤）。
     *
     * @param conversationId 会话 ID
     *
     * @param characterId 发言角色 ID
     *
     * @param content 消息文本（非空）
     */
    void onMessage(long conversationId, long characterId, String content);
}
