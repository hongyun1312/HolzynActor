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

package com.holzyn.actor.domain.memory.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 记忆模块声明（15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>它是插件化的第一条验收对象</b>：{@code MemoryPort} 有两个实现（{@code legacy} 落库 /
 * {@code ephemeral} 进程内），由 {@code holzyn.actor.plugins.memory.implementation} 二选一装配。
 * 「换实现，其他模块零改动」这句话在 已经被 21 个调用点验证过；A1 起它还要在
 * {@code /actuator/modules} 的 {@code bindings} 里可见——同一条事实，两个独立证据。</p>
 *
 * <p><b>为什么只有一个包前缀</b>：{@code domain.memory} 收拢了服务、实体、仓储与 {@code plugin/}
 * 下的两套实现。记忆能力只有一个模块边界，换的是实现而不是模块；再分出一个记忆构件会让
 * 「一个能力两个模块」变成新的架构债。</p>
 *
 * <p><b> 收掉了寄生前缀</b>：{@code domain.npc.memory}（按表归属判给记忆域，但包名一直是
 * npc 的）里 12 个实体与仓储已搬进 {@code domain.memory.{entity,repository}}——记忆域在包名上
 * 第一次完整，守卫的「命名空间唯一归属」也因此少一个共犯。</p>
 */
@Component
@ActorModule(
        id = "memory",
        name = "记忆分层",
        order = 80,
        basePackages = {
                "com.holzyn.actor.domain.memory"
        })
public class MemoryModuleDeclaration {
}
