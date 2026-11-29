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

package com.holzyn.actor.domain.npc.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * NPC 模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>它的包前缀为什么必须和 memory / dialogue 争</b>：{@code domain.npc} 下同时住着
 * 三个构件的东西——{@code npc.state}/{@code npc.profile}/{@code npc.relation} 等属本模块，
 * {@code npc.memory} 属记忆模块，{@code npc.dialogue} 属对话模块。包名是 R3 迁移时按文件搬、
 * 刻意保持原样的结果，容器只能靠<b>最长前缀</b>判定归属（{@code PluginDescriptor#owns} 的包边界
 * 判断就是为这件事存在的）。</p>
 *
 * <p><b>职责</b>：角色卡、状态、关系、活动状态、生理需求、战斗、平民 NPC、玩家档案。
 * 调度与 tick 不在这里——世界推进与到期计划的定时触发由容器
 * {@code com.holzyn.actor.runtime.tick.WorldTickScheduler} 承担（R4a-A2 已交付）。</p>
 */
@Component
@ActorModule(
        id = "npc",
        name = "角色与状态",
        order = 50,
        basePackages = {
                "com.holzyn.actor.domain.npc",
                "com.holzyn.actor.domain.character",
                "com.holzyn.actor.domain.crowd",
                "com.holzyn.actor.domain.combat"
        })
public class NpcModuleDeclaration {
}
