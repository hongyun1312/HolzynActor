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

package com.holzyn.actor.archfixture.companion;

import com.holzyn.actor.ai.spring.AiSpringChatGateway;

/**
 * 反例：陪伴域直接注入网关实现类。
 *
 * <p>这个类<b>不应该存在</b>，它在这里的唯一用途是证明 C02 规则真的会失败。业务侧正确的写法是
 * 注入 {@code shared.port.AiGateway}——实现类一旦被业务模块 import，AI 接入层就再也没法整体替换。</p>
 */
public class FakeCompanionGatewayBypass {

    private final AiSpringChatGateway gateway;

    /**
     * 构造。
     *
     * @param gateway 网关实现（反例依赖）
     */
    public FakeCompanionGatewayBypass(AiSpringChatGateway gateway) {
        this.gateway = gateway;
    }

    /**
     * 错误示范：绕过契约直接拿实现。
     *
     * @return 网关实现
     */
    public AiSpringChatGateway rawGateway() {
        return gateway;
    }
}
