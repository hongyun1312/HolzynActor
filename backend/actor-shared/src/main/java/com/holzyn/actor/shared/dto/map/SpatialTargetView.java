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
 * 目标解析结果（P70 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code TargetResolver.resolve}）。<b>谁消费</b>：agent 的行动层
 * （把「去米行」解析成可落点的坐标）。</p>
 *
 * <p><b>{@code resolvedBy} 是诊断字段，不是逻辑字段</b>：它记录「靠要素编码/地点名/坐标兜底/就近可走点」
 * 哪条路命中。调用方只写日志，不据此分支——一旦调用方按它分支，就等于把解析策略复制到消费方。</p>
 *
 * @param targetRef 解析后的目标引用（要素编码或地点名）
 *
 * @param x 坐标 X（米）
 *
 * @param z 坐标 Z（米）
 *
 * @param featureCode 命中的要素编码（可空）
 *
 * @param resolvedBy 解析来源（{@code feature}/{@code location}/{@code npc}/{@code plaza}…）
 *
 * @param snapped 是否经过「就近可走点」吸附
 */
public record SpatialTargetView(
        String targetRef,
        double x,
        double z,
        String featureCode,
        String resolvedBy,
        boolean snapped
) {
}
