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

package com.holzyn.actor.domain.worldgen.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 世界生成模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：建世界时的一次性生成链——世界观、势力、聚落、编年史初稿、地图机制。
 * 它只在「新建世界」与「重生成」时被调用，正常情况下一个世界里跑一次就结束了，
 * 因此它没有过渡适配器（{@code transitionPackages} 为空是事实，不是遗漏）。</p>
 *
 * <p><b>为什么它不需要 tick</b>：世界生成是<b>用户的动作</b>，不是时间的函数；把它塞进调度器
 * 会让「新世界建得慢」变成「所有世界的 tick 被拖慢」。</p>
 */
@Component
@ActorModule(
        id = "worldgen",
        name = "世界生成",
        order = 100,
        basePackages = {
                "com.holzyn.actor.domain.worldgen"
        })
public class WorldgenModuleDeclaration {
}
