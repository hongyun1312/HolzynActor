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
 * 世界初始化「生成地图结构图」这一步的结果摘要（{@code MapGenerationPort#generateForInit}）。
 *
 * <p><b>为什么不是 void</b>：初始化日志要写「来源=AI/机制，区域 N / 道路 N / 摆放 N / 住所 N（M 人入住）」，
 * 并且 {@code source="skipped"} 时要提前返回。这些判定属于调用方（初始化流程），
 * 让端口返回 {@code void} 等于把「这一步到底做了什么」从日志里抹掉。</p>
 *
 * <p><b>为什么只带 7 列</b>：完整 VO（{@code WorldMapGenerateVO}）含 AI 原始 JSON、逐条摆放与住所明细，
 * 那些是地图页的渲染数据，不是初始化要的。契约只保留「来源 + 计数」这层摘要。</p>
 *
 * @param source 来源（{@code ai}/{@code mech}/{@code skipped}）
 *
 * @param message 说明（{@code skipped} 时的原因；正常为空串）
 *
 * @param regionCount 区域数
 *
 * @param roadCount 道路数
 *
 * @param placementCount 摆放数
 *
 * @param homeCount 住所数
 *
 * @param memberCount 入住角色数
 */
public record MapGenerateBrief(
        String source,
        String message,
        int regionCount,
        int roadCount,
        int placementCount,
        int homeCount,
        int memberCount
) {
}
