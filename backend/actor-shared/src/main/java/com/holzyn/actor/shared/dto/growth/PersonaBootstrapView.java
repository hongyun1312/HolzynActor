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

package com.holzyn.actor.shared.dto.growth;

/**
 * 两段式建档的结果摘要（{@link com.holzyn.actor.shared.port.growth.PersonaPort#bootstrap}）。
 *
 * <p><b>为什么不返回档案本体</b>：调用方（角色卡生成、居民入库）真正用到的只有「有没有产出」
 * 与「产出的版本号」——它写日志、决定是否继续打状态位。返回 {@code PersonaProfile} 等于把
 * growth 的可变模型暴露成 npc 的公共返回值。</p>
 *
 * @param generated 是否产出了有效档案
 *
 * @param version 落库后的版本号（{@code generated=false} 时为 {@code null}）
 */
public record PersonaBootstrapView(
        boolean generated,
        Integer version) {

    /** 未产出档案（零阻断路径的统一返回值）。 */
    public static PersonaBootstrapView skipped() {
        return new PersonaBootstrapView(false, null);
    }
}
