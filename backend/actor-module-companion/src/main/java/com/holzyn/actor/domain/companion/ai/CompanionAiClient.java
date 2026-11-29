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

package com.holzyn.actor.domain.companion.ai;

import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 陪伴域旁路模型调用（心情判定、日记、自己的时间）。
 *
 * <p><b>为什么单独一层</b>：这三处都是"顺带做的事"——模型不可用、超时、返回空，都只该让这一件小事
 * 降级，绝不能把对话或节拍一起拖垮。把降级语义收在一处，降级行为就不会一处返回空串、一处抛异常。
 * 对话本身不走这里：它要的是"模型失败时明确告诉用户她没回上来"，那是另一套语义。</p>
 *
 * <p><b>为什么返回空串而不是 {@code Optional}</b>：调用方要做的事只有一件——空串就走规则化分支。
 * 用 {@code Optional} 会让每个调用点再展开一次，而展开之后仍然是"空就走规则化"。</p>
 *
 * <p><b>为什么不加 {@code @Transactional}</b>：模型调用时长不可控，跨调用的写事务会长时间持有行锁
 * （H2 上表现为别处的写请求超时）。本类只做调用，不碰库。</p>
 */
@Service
public class CompanionAiClient {

    private static final Logger log = LoggerFactory.getLogger(CompanionAiClient.class);

    /** 对话消息的角色：系统。 */
    private static final String ROLE_SYSTEM = "system";

    /** 对话消息的角色：用户。 */
    private static final String ROLE_USER = "user";

    private final ObjectProvider<AiGateway> gateway;
    private final PromptCatalog promptCatalog;
    private final TraceContextPort traceContext;
    private final UsageMeter usageMeter;
    private final IdentityPort identity;

    public CompanionAiClient(ObjectProvider<AiGateway> gateway,
                             PromptCatalog promptCatalog,
                             TraceContextPort traceContext,
                             UsageMeter usageMeter,
                             IdentityPort identity) {
        this.gateway = gateway;
        this.promptCatalog = promptCatalog;
        this.traceContext = traceContext;
        this.usageMeter = usageMeter;
        this.identity = identity;
    }

    /**
     * 是否装配了模型网关。
     *
     * @return true=可以调模型
     */
    public boolean available() {
        return gateway.getIfAvailable() != null;
    }

    /**
     * 调一次旁路模型。
     *
     * @param profile 角色主档（非空；用量记账要用它的项目与用户）
     *
     * @param scene 场景码（须已在 {@code PromptSpecRegistry} 登记）
     *
     * @param system 系统提示词
     *
     * @param user 用户提示词
     *
     * @return 回复文本（已去空白）；不可用或失败时为空串
     */
    public String complete(CompanionProfile profile, String scene, String system, String user) {
        AiGateway current = gateway.getIfAvailable();
        if (current == null) {
            return "";
        }
        if (system == null || system.isBlank() || user == null || user.isBlank()) {
            return "";
        }
        List<AiChatRequest.ChatMessage> messages = List.of(
                new AiChatRequest.ChatMessage(ROLE_SYSTEM, system),
                new AiChatRequest.ChatMessage(ROLE_USER, user));
        AiChatRequest request = new AiChatRequest(null, messages,
                promptCatalog.temperatureOf(scene), promptCatalog.maxOutputTokensOf(scene), false);
        AiChatResult result;
        try {
            Long userId = identity.currentUserId();
            result = traceContext.traceAiCall(scene, profile.getId(),
                    () -> current.chatCompletion(userId, profile.getProjectId(), null, request));
        } catch (AiCallException e) {
            log.warn("[companion] 模型调用失败（{}）：companion={} : {}", scene, profile.getId(), e.getMessage());
            return "";
        } catch (RuntimeException e) {
            log.warn("[companion] 模型调用异常（{}）：companion={} : {}", scene, profile.getId(), e.getMessage());
            return "";
        }
        recordUsage(profile, scene, result);
        if (result == null || result.content() == null) {
            return "";
        }
        return result.content().trim();
    }

    /** 用量记账（失败只告警：记账不该让一件小事整体失败）。 */
    private void recordUsage(CompanionProfile profile, String scene, AiChatResult result) {
        if (result == null) {
            return;
        }
        try {
            usageMeter.record(new AiUsageRecord(identity.currentUserId(), profile.getProjectId(), null,
                    result.providerId(), result.model(), scene, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), null));
        } catch (RuntimeException e) {
            log.warn("[companion] 用量记账失败（忽略）：{}", e.getMessage());
        }
    }
}
