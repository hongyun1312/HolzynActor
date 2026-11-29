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

package com.holzyn.actor.domain.map.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 地图模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>为什么它要认领四个包而不是一个</b>：地图域在是按「子域」搬进构件的——
 * {@code mapgen}（生成）、{@code worldmap}（世界地图数据）、{@code mapnav}（寻路/移动）、
 * {@code sandbox}（沙盘）。它们共享地形与坐标系，却没有任何一个共同父包（历史上就是这样平行的），
 * 所以只能逐个列出。{@code domain.map} 是 A1 新增的声明包，用来放这个类。</p>
 *
 * <p><b>为什么认领 {@code transition.sandbox} 与 {@code transition.map}</b>：沙盘 SSE 与地图查询
 * 的适配器都读地图域实体；它们是「地图对外说话的嘴」，认领后 R7 的搬迁清单才不会漏。</p>
 */
@Component
@ActorModule(
        id = "map",
        name = "地图与沙盘",
        order = 40,
        basePackages = {
                "com.holzyn.actor.domain.map",
                "com.holzyn.actor.domain.mapgen",
                "com.holzyn.actor.domain.mapnav",
                "com.holzyn.actor.domain.worldmap",
                "com.holzyn.actor.domain.sandbox"
        })
public class MapModuleDeclaration {
}
