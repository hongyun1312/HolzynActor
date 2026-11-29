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

package com.holzyn.actor.domain.project.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 项目/存档模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>它负责什么</b>：项目（存档）元数据与世界库的挂载/卸载——{@code WorldPaths} 派生目录库
 * 与世界库位置、{@code WorldDataSourceFactory} 跑世界库 Flyway、{@code actor_world_clock}
 * 这张「唯一时间权威」表。R4a 之后世界库迁移文件（{@code V200–V219}）也归本模块的 classpath。</p>
 *
 * <p><b>为什么认领 {@code transition.gate}</b>：世界闸门（{@code WorldGatePortAdapter}）读的是
 * 项目侧的世界状态（是否挂载、是否暂停），语义上属于「谁能开这个世界」，因此跟 project 走，
 * 而不是跟 world 走——world 的 tick 触发必须能被闸门拦住，闸门却由项目状态决定。</p>
 */
@Component
@ActorModule(
        id = "project",
        name = "项目与世界存档",
        order = 30,
        basePackages = {
                "com.holzyn.actor.domain.project",
                "com.holzyn.actor.domain.worldstore"
        })
public class ProjectModuleDeclaration {
}
