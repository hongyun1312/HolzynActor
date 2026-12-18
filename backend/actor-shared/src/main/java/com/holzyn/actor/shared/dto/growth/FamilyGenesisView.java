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
 * 家族与基因建档结果（P96 扩展）。
 *
 * <p><b>为什么需要这个视图</b>：世界初始化流程要往 SSE 日志里写「补档案 N 人 / N 簇 /
 * 婚姻边 N 条 / 亲子边 N 条 / 基因档案 N 份」，而初始化属于 project 构件、建档属于 growth 构件。
 * 把 {@code FamilyGenesisService.Result}（growth 内部类型）直接搬过去，等于让 project 依赖
 * growth 的领域模型；只回五个计数，则两边都只认识这个扁平的契约。</p>
 *
 * <p><b>为什么五个字段全是 int 而不是 {@code Optional}/{@code null}</b>：跳过与失败都记 0，
 * 调用方只做展示，不需要区分「没做」和「做了但没成果」——那种区分应该出现在提供方的日志里。</p>
 *
 * @param profilesFixed 补齐成长档案的人数
 *
 * @param families 聚出的家族簇数
 *
 * @param marriages 落下的婚姻边数
 *
 * @param parentEdges 落下的亲子边数
 *
 * @param genomes 建立的基因档案份数
 */
public record FamilyGenesisView(int profilesFixed, int families, int marriages, int parentEdges, int genomes) {

    /** 空结果（服务未装配 / 无角色 / 失败降级）。 */
    public static final FamilyGenesisView EMPTY = new FamilyGenesisView(0, 0, 0, 0, 0);
}
