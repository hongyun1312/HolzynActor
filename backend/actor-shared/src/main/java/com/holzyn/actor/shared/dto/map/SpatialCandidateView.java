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

package com.holzyn.actor.shared.dto.map;

/**
 * 空间候选（P70 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code NpcSpatialView.candidates}）。<b>谁消费</b>：agent 的感知
 * （「附近有什么可去的地方」注入段）。</p>
 *
 * <p><b>为什么带 {@code straightLine}</b>：候选是「直线可达」还是「需要绕行」决定提示词里要不要写
 * 「沿路走」。这个判定要读路网（map 内部知识），消费方拿不到，因此由提供方算好。</p>
 *
 * @param ref 候选引用（要素编码/地点名）
 *
 * @param name 展示名
 *
 * @param kind 类别
 *
 * @param x 坐标 X（米）
 *
 * @param z 坐标 Z（米）
 *
 * @param distanceM 距离（米）
 *
 * @param bearing 方位文本（「东南」）
 *
 * @param straightLine 是否直线可达
 */
public record SpatialCandidateView(
        String ref,
        String name,
        String kind,
        double x,
        double z,
        double distanceM,
        String bearing,
        boolean straightLine
) {
}
