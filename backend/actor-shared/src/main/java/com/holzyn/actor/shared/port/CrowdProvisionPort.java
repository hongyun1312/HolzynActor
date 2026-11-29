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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.FieldDictSummary;
import com.holzyn.actor.shared.dto.OrdinaryNpcDraft;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 普通居民供给契约（入边批次；P02 的居民面扩展）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code OrdinaryNpcService}，字段字典 + 居民草稿 + 批量入库）。
 * <b>谁消费</b>：project 的世界初始化第 ③ 步。</p>
 *
 * <p><b>为什么「拟」和「存」分开</b>：中间夹着调用方的编排语义——「一条都没拟出来就别入库」
 * 与「把每个人打进 SSE 控制台」。合成一个 {@code provisionResidents(projectId, count)} 会让
 * 这两件事变成提供方的内部行为，调用方再也说不清「为什么这次一个居民都没进来」。
 * 反过来把草稿定义成契约 record（{@link OrdinaryNpcDraft}）就足以让分批保持可组合。</p>
 *
 * <p><b>为什么字段字典是「拟 + 存」合一的</b>：与居民相反，字典草稿从来不被调用方读——
 * 它只出现在「生成 → 立刻入库」这一对调用里，且预览对象里三层 {@code Map} 无法进契约。
 * 合并之后调用方拿到的是「这次拟了几个」（{@link FieldDictSummary}），正好是日志要打的那行。</p>
 *
 * <p><b>为什么 {@code hasFieldDict} 不返回字典本身</b>：调用方只用它判「要不要重拟」。
 * 给字典本体等于让调用方开始读 race/affiliation 之外的分组——而「哪些字段算字典、缺哪个算没拟」
 * 是提供方的口径，不是调用方的。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 146 次；project 世界初始化第 ③ 步入边收口")
public interface CrowdProvisionPort {

    /**
     * 项目是否已有可用字段字典（{@code race} 与 {@code affiliation} 两组都非空）。
     *
     * @param projectId 项目 ID
     *
     * @return true=已拟定（可跳过重拟）
     */
    boolean hasFieldDict(long projectId);

    /**
     * AI 依据世界观拟定字段字典并立即入库。
     *
     * @param projectId 项目 ID
     *
     * @return 本次拟定的条目计数与主/次分类（供日志；不返回字典本体）
     */
    FieldDictSummary generateAndSaveFieldDict(long projectId);

    /**
     * AI 批量拟定居民草稿（<b>只拟不存</b>；每次产出经 {@code listener} 回调一次）。
     *
     * @param projectId 项目 ID
     *
     * @param count 目标数量（提供方自行分批）
     *
     * @param listener 逐条回调（可空=不需要进度）
     *
     * @return 已拟定并清洗的草稿列表（可能少于 {@code count}；永不 {@code null}）
     */
    List<OrdinaryNpcDraft> generateDrafts(long projectId, int count, CrowdProgressListener listener);

    /**
     * 批量入库居民草稿（幂等由提供方保证：同项目同名不重复建行）。
     *
     * @param projectId 项目 ID
     *
     * @param drafts 草稿列表（{@code null}/空返回 0）
     *
     * @return 实际入库条数
     */
    int saveDrafts(long projectId, List<OrdinaryNpcDraft> drafts);
}
