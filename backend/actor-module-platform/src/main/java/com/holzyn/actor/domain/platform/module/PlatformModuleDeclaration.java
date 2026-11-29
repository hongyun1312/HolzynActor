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

package com.holzyn.actor.domain.platform.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 平台模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：账户、设置（模型供应商/密钥）、助手（{@code assistant}）、用量统计、加解密。
 * 它是「应用外壳」的领域侧对应物：桌面端与设置页读写的都是这里。</p>
 *
 * <p><b>为什么认领 {@code domain.usage} 而 ops 认领 {@code domain.ops.usage}</b>：
 * 用量统计是平台的功能（谁用了多少 token），而 {@code ops.usage} 是「长跑测试的计量」，
 * 属于运维设施。 把这条边界写进归属表， 把三个计量类落到 ops 自己的子包，
 * 两个包前缀不再重叠。</p>
 */
@Component
@ActorModule(
        id = "platform",
        name = "平台与设置",
        order = 130,
        basePackages = {
                "com.holzyn.actor.domain.platform",
                "com.holzyn.actor.domain.account",
                "com.holzyn.actor.domain.assistant",
                "com.holzyn.actor.domain.settings",
                "com.holzyn.actor.domain.usage"
        })
public class PlatformModuleDeclaration {
}
