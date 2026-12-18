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

package com.holzyn.actor.shared.dto.agent;

/**
 * 世界循环策略的只读投影（剩余次批：agent 的主动性调度不再直连 {@code WorldLoopProperties}）。
 *
 * <p><b>为什么要投影而不是共享配置类</b>：{@code WorldLoopProperties} 是
 * {@code @ConfigurationProperties}（Spring 注解 + 可变 setter），共享它等于把
 * 「配置键怎么绑定」变成跨模块契约，而契约层禁框架注解（§8.1.9）。这里只带
 * <b>消费方真正读的 6 个值</b>：总开关、主动性开关、最低紧迫度、每小时上限、缺席天数、到访通知。</p>
 *
 * <p><b>为什么值类型是原始类型而不是 {@code Integer}</b>：缺省值由提供方补齐（它知道配置默认值），
 * 消费方拿到的就是可用的数——不必在每个调用点再写一次 {@code == null ? 3 : ...}。</p>
 *
 * @param loopEnabled 世界循环总开关（{@code holzyn.actor.world-loop.enabled}）
 *
 * @param initiativeEnabled 主动性调度开关（{@code world-loop.initiative.enabled}）
 *
 * @param minUrgency 触发主动性调度的最低紧迫度
 *
 * @param maxPerHour 每游戏小时最多触发的主动性次数
 *
 * @param absenceDays 长期缺席判定的天数
 *
 * @param visitNotify 是否产出「到访」通知
 */
public record InitiativePolicy(
        boolean loopEnabled,
        boolean initiativeEnabled,
        int minUrgency,
        int maxPerHour,
        int absenceDays,
        boolean visitNotify
) {

    /**
     * 关闭态默认策略（提供方缺席时使用：一切主动性调度都不该启动）。
     *
     * @return 全关闭的默认策略
     */
    public static InitiativePolicy disabled() {
        return new InitiativePolicy(false, false, 3, 2, 3, true);
    }
}
