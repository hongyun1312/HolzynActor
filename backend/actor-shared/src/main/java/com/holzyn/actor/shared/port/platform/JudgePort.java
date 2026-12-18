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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.platform.JudgeScore;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * Judge 评分契约（P136）。
 *
 * <p><b>谁提供</b>：{@code ops}（评估域；实现是 {@code JudgeChatClient} + {@code JudgeScoreParse}）。
 * <b>谁消费</b>：{@code decision} 的 A/B 批跑（对每个样本做四维合理性评分）。</p>
 *
 * <p><b>为什么要有这个端口</b>：A/B 实验是判定层的设施，而「调 judge 模型 + 解析评分」
 * 两件事都住在评估域（judge 有自己的模型、自己的 rubric、自己的解析口径）。若让 decision
 * 直接引用 {@code JudgeScorer} 与 {@code JudgeScoreParse}，就等于为了打分把整个评估域
 * 拖进判定插件的编译面（{@code decision -> ops} 的一条真实边）。</p>
 *
 * <p><b>为什么一次调用同时返回解析结果</b>：judge 的输出是自由文本，解析规则（分数钳制 1–5、
 * 缺失维不回填、去掉代码围栏）是评分口径的一部分。拆成「取原文」+「调用方解析」两个动词，
 * 等于把口径复制到每个消费方——第二份实现出现的那天，两份报告就不可比了。</p>
 *
 * <p><b>异常语义</b>：模型不可用/超时/返回非法一律抛运行时异常（{@code AiCallException}），
 * 由调用方决定「该样本评分为空、批次继续」。本契约不返回 {@code null}——空结果用
 * {@link JudgeScore#EMPTY} 表达，避免调用方写两套判空。</p>
 */
@FrozenApi(since = "1.2.0", owner = "ops", status = FrozenApi.Status.DRAFT,
        note = "P136；B14 把 A/B 的评分调用从 JudgeScorer/JudgeScoreParse 直连改成契约")
public interface JudgePort {

    /**
     * 调用 judge 模型给一个样本打分，并解析成结构化结果。
     *
     * <p><b>事务铁律</b>（AGENTS.md §8.1.1）：本方法是一次 AI 调用（秒级网络等待），
     * <b>不得</b>在事务内调用。</p>
     *
     * @param systemPrompt 评分员系统提示（rubric 与偏见规避协议）
     *
     * @param userPrompt 样本输入（角色／刺激／上下文／输出）
     *
     * @return 解析后的评分（模型输出不可解析时返回 {@link JudgeScore#EMPTY}，不抛异常）
     *
     * @throws com.holzyn.actor.shared.error.AiCallException judge 模型不可用／超时／返回非法
     */
    JudgeScore score(String systemPrompt, String userPrompt);

    /**
     * 实际 judge 模型名（批次记录／报告展示用）。
     *
     * @return 模型名；未配置时返回空串（不返回 {@code null}，调用方直接落库即可）
     */
    String modelName();
}
