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

package com.holzyn.actor.domain.world.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 世界模块声明（R4a；施工图 §5.4 的 15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>为什么单独一个空类</b>：模块自述必须有一个<b>唯一</b>落点。挂在任意一个业务服务上
 * （例如 {@code WorldEngine}）会让「世界模块」与「世界引擎」这两件事绑死——引擎换实现时
 * 模块声明跟着变，容器读到的自述就变了。空声明类没有行为，因此不会腐化。</p>
 *
 * <p><b>为什么 {@code transition.clock} 归世界</b>：{@code SimClock} 的唯一实现是
 * {@code WorldClockSimClockAdapter}（世界时钟的只读包装），它住在过渡包里但语义属于世界；
 * 认领之后 {@code /actuator/modules} 的 {@code transitionBeans} 才是真实台账。</p>
 *
 * <p><b>边界</b>：本模块负责世界时钟、世界事件落库、世界事实、编年史、账本存储；
 * tick 触发已交给容器（A2），域事件总线在容器里（A4），AI 调用一律经 {@code AiGateway}。</p>
 */
@Component
@ActorModule(
        id = "world",
        name = "世界运行时",
        order = 20,
        basePackages = {
                "com.holzyn.actor.domain.world"
        })
public class WorldModuleDeclaration {
}
