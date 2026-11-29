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

package com.holzyn.actor.ai.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * AI 网关模块声明（R4a；15 个 {@code @ActorModule} 之一，对应构件 {@code actor-infra-ai}）。
 *
 * <p><b>职责</b>：{@code AiGateway} 的实现（Spring AI / LangChain4j / 判定层自带 HTTP /
 * 场景路由）、模型目录探测、语义缓存、并发闸。它<b>不是</b>基础层而是插件——
 * 没有模型也能起世界，只是所有需要 AI 的决策会 fail-closed。</p>
 *
 * <p><b>为什么它的声明类放在 {@code com.holzyn.actor.ai.module}</b>：{@code ai} 下有四个平行业务子包
 * （{@code spring} / {@code langchain4j} / {@code judge} / {@code route}），没有任何一个适合当
 * 「模块门牌」——挂在 {@code ai.spring} 上会让「Spring AI 实现」看起来像整个网关。因此新起一个
 * 只放声明类的叶子包，四个子包各自认领。</p>
 *
 * <p><b>为什么认领 {@code transition.ai}</b>：{@code transition.ai} 下有 18 个适配器
 * （DocsRag / ModelProbe / P20–P25），它们读的是网关与模型目录的内部状态，
 * 是「AI 能力对外说话的嘴」，归本模块。</p>
 */
@Component
@ActorModule(
        id = "infra-ai",
        name = "AI 网关",
        order = 10,
        basePackages = {
                "com.holzyn.actor.ai.module",
                "com.holzyn.actor.ai.spring",
                "com.holzyn.actor.ai.langchain4j",
                "com.holzyn.actor.ai.judge",
                "com.holzyn.actor.ai.route",
                //：4 个网关适配器从 app.plugin.ai 下沉到 ai.plugin，必须显式认领，
                // 否则真实启动报 unassignedBeans=4（见 docs/验收报告/refactor-r8-m2.md §4）。
                "com.holzyn.actor.ai.plugin"
        })
public class InfraAiModuleDeclaration {
}
