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

package com.holzyn.actor.domain.companion.module;

import com.holzyn.actor.shared.spi.ActorModule;
import org.springframework.stereotype.Component;

/**
 * 陪伴模块声明（{@code @ActorModule}）。
 *
 * <p><b>它自述什么</b>：本构件叫 {@code companion}、拥有 {@code com.holzyn.actor.domain.companion}
 * 这个命名空间、可以被单独摘掉。容器只读这几个字段，不反射模块内部、不猜包名——一旦容器开始认识
 * 具体插件，插件化就退化成"把大单体切成小单体再耦合回去"。</p>
 *
 * <p><b>为什么 {@code requires} 为空</b>：本模块只依赖契约，不依赖任何别的模块"在场"。
 * 它的数据（陪伴角色）可以完全独立于世界存在，因此即使世界侧、对话侧、记忆侧全部缺席，
 * 本模块的 Bean 也能装配起来——把它们写成硬依赖，会让"不打开任何世界也能对话"这条能力无法成立。</p>
 *
 * <p><b>为什么命名空间只有一段</b>：{@code domain.companion} 下的子包（{@code life} / {@code rhythm} /
 * {@code chat} / {@code space} / {@code presence} / {@code plugin}）都是本模块的私有分层，
 * 由最长前缀匹配归到同一个主人；显式列出每个子包会让"新增一层分层"变成一次声明变更。</p>
 */
@Component
@ActorModule(
        id = "companion",
        name = "陪伴角色",
        order = 95,
        basePackages = "com.holzyn.actor.domain.companion")
public class CompanionModuleDeclaration {
}
