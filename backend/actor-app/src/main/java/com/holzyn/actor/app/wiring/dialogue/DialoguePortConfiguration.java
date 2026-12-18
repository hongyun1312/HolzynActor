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
import com.holzyn.actor.shared.port.dialogue.ConversationLivePort;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.port.platform.PromptContextPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the dialogue side ports (P54).
 *
 * A separate configuration class exists because DialoguePort is ultimately provided by the dialogue artifact, so it is
 * assembled here rather than added to WorldPortConfiguration. The owning module decides the assembly location,
 * otherwise questions such as why the world configuration holds a dialogue service would travel unchanged into the
 * plugin side.
 *
 * The three services are resolved through ObjectProviders because dialogue extraction is only an enhancement path: a
 * pure conversation context that assembles only DialogueMessageService and a pure timeline context that assembles only
 * the legacy dialogue repositories must both start, and declaring those dependencies as required positional parameters
 * would break them. When a dependency is absent the read methods return nothing and the write methods are no-ops,
 * matching the if (x != null) checks the legacy callers used to perform.
 */
@Configuration
public class DialoguePortConfiguration {

    /**
     * Dialogue domain port.
     *
     * The providers supply the new dialogue message service, the legacy message repository, the legacy conversation
     * repository, the player profile service, the character query contract, the conversation member repository used by
 * the single-chat find-or-create of, the conversation service, the talk group member repository, and the
     * dialogue session service. Each of them may be absent.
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
 * Live dialogue message subscription port (P74 and P75), consumed by the sandbox SSE hub of map so that an
     * NPC utterance becomes an npc:talk bubble.
     *
     * The broadcast hub ConversationLiveSseHub is a leaf bean but is still passed through an ObjectProvider, because the
     * assembly chain of the sandbox SSE hub is already long, running through WorldEngine and the npc state into the
     * movement and sandbox ports, and registering one listener should not add another startup ordering constraint.
     */
    @Bean
    @ConditionalOnMissingBean(ConversationLivePort.class)
    public ConversationLivePort conversationLivePort(ObjectProvider<ConversationLiveSseHub>
                                                             conversationLiveHubProvider) {
        return new ConversationLivePortAdapter(conversationLiveHubProvider);
    }

    /**
 * Read and write port for the legacy dialogue conversations (P125).
     *
     * The three repositories come through ObjectProviders because trimmed assemblies, such as unit tests and a context
     * that only runs the evaluation console, do not provide them together. When one is absent the port degrades to
     * empty values and no-ops as its contract allows, instead of preventing the context from starting.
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
 * Prompt context segment port of the dialogue (P126).
     *
     * It is assembled as a bean rather than created by each caller because the port is called once on the single-chat
     * path and once on the group-chat path, and the gating for the memory switch and the RAG switch lives entirely in
     * the implementation, so the assembly point has to be unique.
     */
    @Bean
    @ConditionalOnMissingBean(PromptContextPort.class)
    public PromptContextPort promptContextPort(ObjectProvider<com.holzyn.actor.domain.conversation.service
            .ConversationContextService> conversationContextServiceProvider) {
        return new PromptContextPortAdapter(conversationContextServiceProvider);
    }
}
