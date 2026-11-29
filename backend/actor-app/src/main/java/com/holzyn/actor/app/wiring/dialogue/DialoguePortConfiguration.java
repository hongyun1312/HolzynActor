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

package com.holzyn.actor.app.wiring.dialogue;

import com.holzyn.actor.domain.agent.plugin.ConversationLivePortAdapter;
import com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter;
import com.holzyn.actor.domain.dialogue.plugin.DialoguePortAdapter;
import com.holzyn.actor.domain.dialogue.plugin.PromptContextPortAdapter;

import com.holzyn.actor.domain.agent.event.ConversationLiveSseHub;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.dialogue.repository.ActorTalkGroupMemberRepository;
import com.holzyn.actor.domain.dialogue.service.DialogueMessageService;
import com.holzyn.actor.domain.dialogue.service.PlayerProfileService;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.ConversationLivePort;
import com.holzyn.actor.shared.port.ConversationPort;
import com.holzyn.actor.shared.port.DialoguePort;
import com.holzyn.actor.shared.port.PromptContextPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * dialogue 侧端口（P54）的过渡装配。
 *
 * <p><b>为什么单独一个配置类</b>：{@link DialoguePort} 由对话构件最终提供，装配在这里而不是塞进
 * {@code WorldPortConfiguration}——端口归属决定装配位置，否则「world 配置里为什么装着对话的服务」
 * 这类问题在 R7 迁移时会原样带到插件侧。</p>
 *
 * <p><b>为什么三个服务走 {@link ObjectProvider}</b>：对话抽取只是「增强」链路，纯对谈上下文（只装
 * {@code DialogueMessageService}）与纯时间线上下文（只装旧对话仓储）都要能起来；用位置参数声明
 * 必需依赖会让这些上下文启动失败。缺席时读方法返回空、写方法 no-op——与 legacy 调用方原来的
 * {@code if (x != null)} 口径一致。</p>
 */
@Configuration
public class DialoguePortConfiguration {

    /**
     * 对话域端口。
     *
     * @param dialogueMessageServiceProvider 新对谈消息服务（可能不存在）
     *
     * @param messageRepositoryProvider 旧对话消息仓储（可能不存在）
     *
     * @param conversationRepositoryProvider 旧对话会话仓储（可能不存在）
     *
     * @param playerProfileServiceProvider 玩家档案服务（可能不存在）
     *
     * @param characterQueryPortProvider 角色查询契约（可能不存在）
     *
     * @param memberRepositoryProvider 会话成员仓储（可能不存在： 单聊「找或建」）
     *
     * @param conversationServiceProvider 会话服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(DialoguePort.class)
    public DialoguePort dialoguePort(ObjectProvider<DialogueMessageService> dialogueMessageServiceProvider,
                                     ObjectProvider<ActorMessageRepository> messageRepositoryProvider,
                                     ObjectProvider<ActorConversationRepository> conversationRepositoryProvider,
                                     ObjectProvider<PlayerProfileService> playerProfileServiceProvider,
                                     ObjectProvider<com.holzyn.actor.shared.port.CharacterQueryPort>
                                             characterQueryPortProvider,
                                     ObjectProvider<ActorConversationMemberRepository> memberRepositoryProvider,
                                     ObjectProvider<ConversationService> conversationServiceProvider,
                                     ObjectProvider<ActorTalkGroupMemberRepository> talkGroupMemberRepositoryProvider,
                                     ObjectProvider<com.holzyn.actor.domain.dialogue.service.DialogueSessionService>
                                             dialogueSessionServiceProvider) {
        return new DialoguePortAdapter(dialogueMessageServiceProvider.getIfAvailable(),
                messageRepositoryProvider.getIfAvailable(),
                conversationRepositoryProvider.getIfAvailable(),
                playerProfileServiceProvider.getIfAvailable(),
                characterQueryPortProvider.getIfAvailable(),
                memberRepositoryProvider.getIfAvailable(),
                conversationServiceProvider.getIfAvailable(),
                talkGroupMemberRepositoryProvider.getIfAvailable(),
                dialogueSessionServiceProvider.getIfAvailable());
    }

    /**
     * 对话实时消息订阅端口（P74/P75，）。
     *
     * <p>消费方是 map 的沙盘 SSE 中心（NPC 发言 → {@code npc:talk} 气泡）。广播中心
     * {@link ConversationLiveSseHub} 本身是叶子 Bean，但仍用 {@link ObjectProvider} 传递：
     * 沙盘 SSE 中心的装配链已经很长（{@code → WorldEngine → npc 状态 → 移动/沙盘端口}），
     * 不该因为「注册一个监听器」再多一条启动顺序约束。</p>
     *
     * @param conversationLiveHubProvider 会话实时广播中心（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ConversationLivePort.class)
    public ConversationLivePort conversationLivePort(ObjectProvider<ConversationLiveSseHub>
                                                             conversationLiveHubProvider) {
        return new ConversationLivePortAdapter(conversationLiveHubProvider);
    }

    /**
     * 旧对话会话读写端口（P125，）。
     *
     * <p>三个仓储都走 {@link ObjectProvider}：裁剪装配（单测、只跑评估台的上下文）里它们不必同时存在，
     * 缺席时端口按契约退化为空值/no-op，而不是让整个上下文起不来。</p>
     *
     * @param conversationRepositoryProvider 会话仓储（可能不存在）
     *
     * @param messageRepositoryProvider 消息仓储（可能不存在）
     *
     * @param memberRepositoryProvider 成员仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ConversationPort.class)
    public ConversationPort conversationPort(
            ObjectProvider<ActorConversationRepository> conversationRepositoryProvider,
            ObjectProvider<ActorMessageRepository> messageRepositoryProvider,
            ObjectProvider<ActorConversationMemberRepository> memberRepositoryProvider,
            ObjectProvider<com.holzyn.actor.domain.conversation.service.GroupChatConfigService>
                    groupChatConfigServiceProvider) {
        return new ConversationPortAdapter(conversationRepositoryProvider, messageRepositoryProvider,
                memberRepositoryProvider, groupChatConfigServiceProvider);
    }

    /**
     * 对话 prompt 上下文片段端口（P126，）。
     *
     * <p>装配成 bean 而不是让调用方自己 new：这个端口在单聊与群聊两条路径上各调一次，
     * 门控（记忆开关/RAG 开关）全在实现里，装配点必须唯一。</p>
     *
     * @param conversationContextServiceProvider 上下文注入服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PromptContextPort.class)
    public PromptContextPort promptContextPort(ObjectProvider<com.holzyn.actor.domain.conversation.service
            .ConversationContextService> conversationContextServiceProvider) {
        return new PromptContextPortAdapter(conversationContextServiceProvider);
    }
}
