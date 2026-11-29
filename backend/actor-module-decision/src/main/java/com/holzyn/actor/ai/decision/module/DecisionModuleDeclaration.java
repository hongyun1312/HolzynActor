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

package com.holzyn.actor.ai.decision.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 判定模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>它是唯一一个根包在 {@code ai} 下的业务模块</b>（{@code com.holzyn.actor.ai.decision} +
 * {@code ai.guard}）——判定层历史上就是按「AI 能力」而不是「领域」组织的， 保持原样搬家。
 * 容器只按声明的包前缀判归属，不假设「业务一定在 domain 下」。</p>
 *
 * <p><b>职责</b>：行动判定、意图分类、决策取样/闸门、护栏（{@code guard}）、A/B 批次。
 * 注意：{@code AiGateway} 的实现不在这里（在 {@code actor-infra-ai}），这里只有「怎么用判定结果」。</p>
 *
 * <p><b>没有过渡适配器</b>：判定域的端口实现（P22 DecisionGatePort 等）住在
 * {@code transition.gate}，而那个包归 project 认领（世界闸门语义）。判定模块自己直接实现
 * {@code TestGatePort}/{@code JudgePort}，因此这里为空。</p>
 */
@Component
@ActorModule(
        id = "decision",
        name = "行动判定",
        order = 120,
        basePackages = {
                "com.holzyn.actor.ai.decision",
                "com.holzyn.actor.ai.guard"
        })
public class DecisionModuleDeclaration {
}
