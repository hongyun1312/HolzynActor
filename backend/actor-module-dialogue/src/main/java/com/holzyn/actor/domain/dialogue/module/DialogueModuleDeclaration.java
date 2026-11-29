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

package com.holzyn.actor.domain.dialogue.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 对话模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：对话域 42 个类 + 会话（{@code conversation}）的 dto/rest/service/vo +
 * {@code npc.dialogue} 的 8 个角色对话实体与仓储。它对外只经契约说话（P54 {@code DialoguePort}），
 * 其余模块（agent 的角色扮演、ops 的调试台、platform 的助手干预）不再直连它的服务。</p>
 *
 * <p><b>为什么 {@code domain.conversation} 只认领五个子包</b>：{@code conversation.controller}
 * 与 {@code conversation.event} 属智体模块（对话结束后触发智体反应），其余属本模块。
 * 这正是「包名保持原样 + 最长前缀归属」要解决的现实：同一个父包下住着两个构件。
 * 谁要动这条声明，先看 {@code AgentModuleDeclaration} 的对应两行——它们是成对的。
 * 其中 {@code conversation.app} 是 R7 T1 事务归位后的落点（原 {@code conversation.service}
 * 里的写事务方法），漏登记会让 {@code ConversationService} 变成「无主 Bean」。</p>
 */
@Component
@ActorModule(
        id = "dialogue",
        name = "对话与会话",
        order = 90,
        basePackages = {
                "com.holzyn.actor.domain.dialogue",
                "com.holzyn.actor.domain.conversation.app",
                "com.holzyn.actor.domain.conversation.dto",
                "com.holzyn.actor.domain.conversation.rest",
                "com.holzyn.actor.domain.conversation.service",
                "com.holzyn.actor.domain.conversation.vo"
        })
public class DialogueModuleDeclaration {
}
