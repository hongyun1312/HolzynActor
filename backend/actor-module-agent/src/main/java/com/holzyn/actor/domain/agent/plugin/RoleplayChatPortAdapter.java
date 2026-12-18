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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.shared.port.dialogue.RoleplayChatPort;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 角色扮演发言端口的过渡实现（写入； 随 agent 构件收口）。
 *
 * <p><b>为什么返回 JSON 文本</b>：{@code RoleplayService.sendMessage} 的返回值是
 * 「写入的消息 + 生成状态」的混合体（{@code Map<String,Object>}，字段随单聊/群聊模式变化）。
 * 搬成 record 等于把消息形状冻进契约，而它还会随对话模式演进。与 P38/P40/P56 同一条裁定：
 * <b>跨模块的混合载荷用 JSON 文本，形状的唯一定义留在提供方</b>。消费方
 * （{@code SandboxInterventionService.talk}）本来就把结果 {@code putAll} 进响应体，
 * 解析回来之后形状与迁移前逐字段一致。</p>
 *
 * <p><b>为什么 {@code characterId} 可空</b>：单聊由会话成员决定发言人；群聊/强制指定才传。
 * 这是 {@code sendMessage} 的既有语义，不在适配器里改成两个方法。</p>
 *
 * <p><b>为什么缺席时抛而不是返回空串</b>：沙盘插话是用户明确点下去的写操作，
 * 「静默成功」会让界面显示一条并不存在的消息。抛 {@code IllegalStateException} 由控制层
 * 转成 5xx，与「服务未装配」这种装配错误的真实语义一致（{@code appendManualEventJson} 同口径）。</p>
 *
 * <p><b>事务语义</b>：不开事务（§5.4 T2）。消息落库与流式回复由 {@code RoleplayService} 驱动，
 * 其内部已按「AI 调用不得跨事务」的既有约束组织；适配器包事务会把它重新拖回同一条事务里。</p>
 */
public class RoleplayChatPortAdapter implements RoleplayChatPort {

    /** 结果序列化（把界面响应 Map 变成契约允许的文本）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 角色扮演服务（agent；可空——裁剪装配下没有它，插话直接报「未装配」） */
    private final ObjectProvider<RoleplayService> roleplayServiceProvider;

    /**
     * 构造器。
     *
     * @param roleplayServiceProvider 角色扮演服务提供者（装配期不解析）
     */
    public RoleplayChatPortAdapter(ObjectProvider<RoleplayService> roleplayServiceProvider) {
        this.roleplayServiceProvider = roleplayServiceProvider;
    }

    @Override
    public String sendMessage(long conversationId, String content, Long characterId) {
        RoleplayService service = roleplayServiceProvider == null ? null : roleplayServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException("角色扮演服务未装配，沙盘插话不可用");
        }
        Map<String, Object> result = service.sendMessage(conversationId, content, characterId);
        return result == null ? null : MAPPER.writeValueAsString(result);
    }
}
