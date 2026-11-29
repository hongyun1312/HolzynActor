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

package com.holzyn.actor.domain.agent.context;

import com.holzyn.actor.shared.port.TraceContextPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 装配期的追踪端口绑定器：把 {@link TraceContextPort} 固定进 {@link AgentCallContext}。
 *
 * <p><b>为什么单独一个 Bean</b>：绑定必须发生在任何决策链路跑起来之前，又不能把
 * {@link AgentCallContext} 变成 Spring 组件（它是静态门面，不参与注入）。构造注入 + 构造函数里
 * 绑定，是「装配顺序」最省事也最不会漏的写法。</p>
 *
 * <p><b>为什么吃 {@link ObjectProvider}</b>：裁剪装配（单测、离线确定性上下文）里追踪端口可能
 * 整个缺席；位置参数直接注入会让「没有追踪」变成「应用起不来」。取不到就绑定 {@code null}，
 * 所有调用退化为空操作——与旧 {@code AiCallContext} 未注册 sink 时的行为一致。</p>
 */
@Component
public class AgentTraceBinder {

    /**
     * 构造并绑定。
     *
     * @param traceContextProvider 追踪端口（可能不存在）
     */
    public AgentTraceBinder(ObjectProvider<TraceContextPort> traceContextProvider) {
        AgentCallContext.bind(traceContextProvider.getIfAvailable());
    }
}
