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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.contract.FrozenApi;

import java.util.Locale;
import java.util.Optional;

/**
 * 项目运行模式（世界 / 聊天 / 陪伴）。
 *
 * <p><b>它回答的问题</b>：这一层「在运行什么」。三个取值的<b>作用域不同</b>——世界模式属于项目
 * （{@code projectId}）、聊天模式属于会话、陪伴模式属于角色，因此它们可以同时存在于同一份数据里，
 * 不是三选一的状态机。判断「某个能力现在能不能用」不读本枚举，走
 * {@link com.holzyn.actor.shared.port.OperatingModePort#capabilityOf(long, String)}：
 * 模式是主语，能力是谓语，两件事分开才能表达「世界跑着、另有一个会话冻结着、陪伴跟着你走」。</p>
 *
 * <p><b>与 {@code run_mode} 正交</b>：{@code run_mode}（minimal/standard/ultimate）是引擎节奏档，
 * 管每 tick 的预算与自动能力；本枚举只管「跑不跑、按哪个时钟跑、往哪里写」。切换模式<b>不改</b>
 * {@code run_mode} 与 {@code ai_intensity}——否则「切模式」会隐含「省钱」，两条语义就缠在一起了。</p>
 *
 * <p><b>为什么放在 {@code shared.util} 而不是 {@code shared.dto}</b>：契约层的包形状是硬约束
 * （{@code dto} 只允许 record、{@code port} 只允许接口、{@code kernel} 只允许接口/record/异常），
 * 枚举放哪里都不合形状规则；{@code shared.util} 是全仓既有枚举的家（{@code EquipmentSlot} /
 * {@code CraftOutputKind} / {@code WorldTone}），且它能被任意构件依赖而不产生耦合边。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "取值写在 {@code wld.operating_mode.mode} 列；新增取值必须同时给能力矩阵与预设快照补行")
public enum OperatingMode {

    /** 世界模式：世界按 {@code SimClock} 推进，角色是世界里的人。 */
    WORLD("world"),

    /** 聊天模式：世界冻结，只有用户与角色之间的对话。 */
    CHAT("chat"),

    /** 陪伴模式：没有世界，角色按真实时间生活。 */
    COMPANION("companion");

    /** 落库与接口上的取值（小写，与 {@code operating_mode} 列的存储值一致）。 */
    private final String token;

    OperatingMode(String token) {
        this.token = token;
    }

    /**
     * 落库与接口上的取值。
     *
     * @return 小写取值（{@code world} / {@code chat} / {@code companion}）
     */
    public String token() {
        return token;
    }

    /**
     * 按落库取值反查枚举。
     *
     * <p>大小写与首尾空白都容忍：数据库列、环境变量、前端入参三处写法历史上不一致，
     * 反查处统一归一，比要求每个调用方自己 {@code trim().toLowerCase()} 更可靠。</p>
     *
     * @param token 落库取值（可空、可含空白）
     *
     * @return 枚举；无法识别时为空（由调用方决定是"回落默认"还是"报错"）
     */
    public static Optional<OperatingMode> fromToken(String token) {
        if (token == null) {
            return Optional.empty();
        }
        String normalized = token.trim().toLowerCase(Locale.ROOT);
        for (OperatingMode mode : values()) {
            if (mode.token.equals(normalized)) {
                return Optional.of(mode);
            }
        }
        return Optional.empty();
    }
}
