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

package com.holzyn.actor.shared.port.dialogue;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 角色扮演发言契约（P73）。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（{@code RoleplayService.sendMessage}）。
 * <b>谁消费</b>：map 的沙盘干预（玩家从沙盘上直接对某个 NPC 说一句话）。</p>
 *
 * <p><b>为什么返回 JSON 文本</b>：{@code sendMessage} 的返回值是「写入的消息 + 生成状态」的混合体
 * （{@code Map<String,Object>}，字段随对话模式变化）。搬成 record 等于把消息形状冻进契约，
 * 而它还会随群聊/单聊演进。与 P38/P40/P56 的裁定同源：<b>跨端/跨模块的混合载荷用 JSON 文本，
 * 形状的唯一定义留在提供方</b>。</p>
 *
 * <p><b>为什么 {@code characterId} 可空</b>：单聊由会话成员决定发言人（{@code null}），
 * 群聊/强制指定时才传。这是既有语义，不在这里改成两个方法。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；沙盘插话的发言入口（消息落库 + 流式回复由实现侧驱动）")
public interface RoleplayChatPort {

    /**
     * 以玩家身份向会话发送一条消息（回复经 SSE 流式推送）。
     *
     * @param conversationId 会话 ID
     *
     * @param content 消息内容
     *
     * @param characterId 强制发言人角色 ID（可空=由会话决定）
     *
     * @return 结果 JSON（{@code {messageId, role, content, ...}}）
     */
    String sendMessage(long conversationId, String content, Long characterId);
}
