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

package com.holzyn.actor.domain.agent.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 智体模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：{@code WorldEngine}（推进/决策/感知）、行动计划、{@code WorldEventBus}
 * （业务事件构造）、知识桥、角色扮演。它是整个系统里最大的模块（117 个类），也是最该被
 * 容器「照看」的那个——但照看的是<b>装配</b>，不是逻辑：{@code WorldEngine} 在 R4a 一个字都不改。</p>
 *
 * <p><b>为什么认领 {@code domain.action}</b>：它是行动计划的两张表与控制层，由智体域驱动、
 * R3 时随 agent 一起搬走。原先还认领 {@code domain.conversation.controller/event} 两个精确子包
 * （「对话结束后触发智体反应」的入边）； 把这两个子包整体并入
 * {@code domain.agent.conversation} 后，它们由 {@code domain.agent} 这一行覆盖——
 * {@code domain.conversation} 的其余子包唯一属于对话模块。</p>
 *
 * <p><b>为什么知识桥（{@code domain.knowledge}）也归本模块</b>：知识检索是智体决策的输入侧，
 * 它的调用方只有智体与设置页； 按「谁驱动它」而不是「它叫什么」划的边界。</p>
 */
@Component
@ActorModule(
        id = "agent",
        name = "智体运行时",
        order = 60,
        basePackages = {
                "com.holzyn.actor.domain.agent",
                "com.holzyn.actor.domain.action",
                "com.holzyn.actor.domain.knowledge"
        })
public class AgentModuleDeclaration {
}
