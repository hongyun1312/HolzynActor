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

import com.holzyn.actor.shared.dto.OrdinaryNpcDraft;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 居民批量生成的进度回调（入边批次；{@link CrowdProvisionPort#generateDrafts} 的第三个参数）。
 *
 * <p><b>谁提供实现</b>：调用方（世界初始化把每一行写进 SSE 控制台）。<b>谁调用</b>：{@code npc}
 * 插件的居民生成流程（逐条草稿产出时）。</p>
 *
 * <p><b>为什么是回调而不是返回全部</b>：一次生成 5~30 人是分钟级 AI 调用，调用方要的是
 * 「进行到第几个了」而不是「结束后的一整批」；返回列表只能等全部结束，
 * 用户会在初始化页盯着一个不动的进度条。</p>
 *
 * <p><b>为什么三个方法各有默认实现、只有 {@code onDraft} 是抽象的</b>：与提供方原有的
 * {@code OrdinaryNpcService.GenerateProgress} 保持同一形状——只要「每条草稿」是必须消费的，
 * 开始/结束的统计行属于可选日志（实现的空体比强制实现三个空方法更不容易写错）。</p>
 *
 * <p><b>线程语义</b>：提供方保证同一批次内串行回调；实现可以假设不会并发重入。
 * 实现抛异常时提供方必须吞掉并继续（进度推送失败不该让居民生成中断）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 146 次；居民生成进度回调（与 WorkflowProgress 同形，只是载荷是草稿）")
public interface CrowdProgressListener {

    /**
     * 任务开始。
     *
     * @param total 目标生成数量
     *
     * @param batchSize 每批大小
     */
    default void onStart(int total, int batchSize) {
    }

    /**
     * 每生成一条居民回调一次。
     *
     * @param draft 已生成并清洗的草稿
     *
     * @param index 当前累计序号（从 1 开始）
     */
    void onDraft(OrdinaryNpcDraft draft, int index);

    /**
     * 全部结束。
     *
     * @param total 目标生成数量
     *
     * @param generated 实际生成数量
     *
     * @param failedBatches 失败的批次数
     */
    default void onDone(int total, int generated, int failedBatches) {
    }
}
