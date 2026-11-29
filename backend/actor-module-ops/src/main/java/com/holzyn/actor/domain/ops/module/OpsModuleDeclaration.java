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

package com.holzyn.actor.domain.ops.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 运维模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：调试（{@code debug}）、开发控制台（{@code dev}）、评估（{@code evaluation}）、
 * 可观测（{@code observability}）、长跑计量（{@code ops.usage}）。A3 起它还拥有账本回放
 * 的只读端点；B3 起 {@code AiCallContext} 在这里退化为兼容门面。</p>
 *
 * <p><b>为什么它是「唯一允许读一切」的模块</b>：运维面要能看见全系统的状态，必然要跨模块读。
 * 但方向不能反过来——没有任何业务模块可以依赖 ops。R4 新增的 ArchUnit R19 就是把这条纪律
 * 钉死：新代码不得 import {@code AiCallContext}，否则 ops 会成为事实上的公共库。</p>
 */
@Component
@ActorModule(
        id = "ops",
        name = "运维与评估",
        order = 150,
        basePackages = {
                "com.holzyn.actor.domain.ops",
                "com.holzyn.actor.domain.debug",
                "com.holzyn.actor.domain.dev",
                "com.holzyn.actor.domain.evaluation",
                "com.holzyn.actor.domain.observability"
        })
public class OpsModuleDeclaration {
}
