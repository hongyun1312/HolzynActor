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

package com.holzyn.actor.shared.dto.world;

/**
 * 环境极值阈值（剩余次批：决策侧的「暴雪/深夜/严寒」约束判据）。
 *
 * <p><b>为什么阈值要跨模块</b>：阈值本身是世界配置（{@code holzyn.actor.environment.*}），
 * 但用阈值做判断的是 agent 的提示词约束段（「今日天气恶劣→不宜远行」「夜已深且疲惫→回家」
 * 「寒冷刺骨→户外降权」）。把判断留在 world 就只能返回一段固定文本，agent 再也无法结合
 * 角色自身的能量值/性格做取舍；把阈值传过来，判断留在需要它的地方。</p>
 *
 * <p><b>为什么是 record 而不是 Map</b>：四个阈值是稳定语义（不是动态键集），
 * record 让「新增一个阈值」在编译期暴露全部消费点，而不是在运行期读到一个 {@code null}。</p>
 *
 * @param stormTravelFeelslike 恶劣天气出行降权的体感阈值（℃）
 *
 * @param deepNightHour 深夜判定起点（小时，0-23）
 *
 * @param deepNightFatigueEnergy 深夜强制休息的能量阈值
 *
 * @param extremeColdC 极端低温户外降权的体感阈值（℃）
 */
public record EnvironmentThresholds(
        double stormTravelFeelslike,
        int deepNightHour,
        int deepNightFatigueEnergy,
        double extremeColdC
) {
}
