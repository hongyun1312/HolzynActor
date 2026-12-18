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

package com.holzyn.actor.domain.dialogue.plugin;

import com.holzyn.actor.domain.conversation.service.ConversationContextService;
import com.holzyn.actor.shared.port.platform.PromptContextPort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * {@link PromptContextPort} 的过渡实现（P126， 随 dialogue 构件收口）。
 *
 * <p><b>为什么委托而不是把逻辑搬过来</b>：这段组装（记忆 + RAG + 人群环境）在 dialogue 侧还有
 * 第二个消费者（{@code DialogueContextAssembler} 的冻结快照组装）。把逻辑复制一份到适配器，
 * 就会出现「两处拼同一段 prompt」——改一处忘一处的经典事故。适配器只做委托。</p>
 *
 * <p><b>为什么走 {@link ObjectProvider}</b>：裁剪装配（单测上下文）里没有这个服务；
 * 缺席时返回空串，与每次调用方原来的 {@code if (x != null)} 口径一致。</p>
 */
public class PromptContextPortAdapter implements PromptContextPort {

    /** 对话上下文注入服务（可空：缺席时返回空串） */
    private final ConversationContextService conversationContextService;

    /**
     * 构造。
     *
     * @param conversationContextServiceProvider 上下文注入服务（可能不存在）
     */
    public PromptContextPortAdapter(ObjectProvider<ConversationContextService>
                                            conversationContextServiceProvider) {
        this.conversationContextService = conversationContextServiceProvider.getIfAvailable();
    }

    @Override
    public String promptContextOf(long userId, long projectId, Long characterId, String lastUserText,
                                  List<String> excludeTexts) {
        if (conversationContextService == null) {
            return "";
        }
        String context = excludeTexts == null || excludeTexts.isEmpty()
                ? conversationContextService.buildContext(userId, projectId, characterId, lastUserText)
                : conversationContextService.buildContext(userId, projectId, characterId, lastUserText,
                        excludeTexts);
        return context == null ? "" : context;
    }

    @Override
    public String promptContextByRef(long userId, long projectId, String characterRef, String lastUserText,
                                     List<String> excludeTexts) {
        if (conversationContextService == null) {
            return "";
        }
        String context = excludeTexts == null || excludeTexts.isEmpty()
                ? conversationContextService.buildContextByRef(userId, projectId, characterRef, lastUserText)
                : conversationContextService.buildContextByRef(userId, projectId, characterRef, lastUserText,
                        excludeTexts);
        return context == null ? "" : context;
    }
}
