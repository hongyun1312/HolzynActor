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
 * 天气切换结果（`world -> map` 收口用）。
 *
 * <p><b>谁提供</b>：world（{@code WeatherSwitchService} 把干预写入世界帧 weather JSON 后回读）。
 * <b>谁消费</b>：map（沙盘干预接口 {@code POST .../sandbox/weather} 原样返回给前端）。</p>
 *
 * <p><b>为什么形状照抄原 {@code WeatherVO}</b>：这份字段表<b>已经是前端天气条的既有 JSON 契约</b>
 * （{@code region} / {@code condition} / {@code temperature} / {@code feelsLikeC} / {@code sunrise}
 * 等逐字段绑定）。换名字或合并字段都是破坏性改动；record 组件名与 VO 属性名一一对应，Jackson
 * 序列化结果与旧 VO 逐字段同构。</p>
 *
 * <p><b>为什么从 map 的 vo 包搬到 shared</b>：这个对象的<b>生产者是 world</b>（它算季节/时刻/体感/
 * 日出日落），生产者却要 import 消费方的 vo 包，等于把依赖方向倒过来——world 为了返回一个结果
 * 类，被迫依赖整个 map 模块。放在 shared 后，两个模块各自只依赖契约层。</p>
 *
 * @param projectId 项目 ID
 *
 * @param region 生效区域
 *
 * @param condition 天气（晴/雨/雪/阴）
 *
 * @param temperature 气温（℃；可空）
 *
 * @param wind 风（文本）
 *
 * @param switchedAtGameSecond 切换时刻（游戏秒）
 *
 * @param message 展示文案
 *
 * @param season 季节码
 *
 * @param seasonName 季节显示名
 *
 * @param month 游戏月
 *
 * @param phase 时刻阶段码（dawn/day/dusk/night）
 *
 * @param phaseName 时刻阶段显示名
 *
 * @param sunrise 日出时刻文本
 *
 * @param sunset 日落时刻文本
 *
 * @param feelsLikeC 体感气温（℃；气温缺失时为 {@code null}）
 */
public record WeatherView(
        Long projectId,
        String region,
        String condition,
        Double temperature,
        String wind,
        Long switchedAtGameSecond,
        String message,
        String season,
        String seasonName,
        Integer month,
        String phase,
        String phaseName,
        String sunrise,
        String sunset,
        Double feelsLikeC
) {
}
