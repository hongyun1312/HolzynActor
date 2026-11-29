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

package com.holzyn.actor.domain.unity.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * Unity 通道模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：与 Unity 客户端的实时通道——协议编解码、会话注册、坐标换算、WS 下行中心、
 * 外部时钟、感知上报。它是「世界被外部驱动」的入口：Unity 主导实时推进时，时间由
 * {@code actor_world_clock} 统一记录，而不是由 Unity 自己算一份。</p>
 *
 * <p><b>为什么它比别的模块小却单独成型</b>：通道的故障模式与业务完全不同（断线重连、
 * 半包、版本不匹配），混进 world 会让「世界推进慢」与「WS 卡了」在同一堆日志里分不开。</p>
 */
@Component
@ActorModule(
        id = "unity",
        name = "Unity 实时通道",
        order = 140,
        basePackages = {
                "com.holzyn.actor.domain.unity"
        })
public class UnityModuleDeclaration {
}
