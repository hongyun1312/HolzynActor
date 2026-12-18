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

package com.holzyn.actor.shared.dto.decision;

/**
 * 社交意愿门控的判定结果（新增；P19 {@code DecisionGatePort} 的返回）。
 *
 * <p><b>为什么带 {@code source} 与 {@code disposition}</b>：调用方要区分三种「愿意」——
 * 模型判的愿意、升级重问判的愿意、以及<b>失败兜底的愿意</b>（门控没跑起来）。
 * 三者对用户的可见行为一样，对审计与调参完全不同：把后两种混成 {@code true}，
 * 「门控一致率」这条指标就永久虚高。</p>
 *
 * <p><b>为什么 {@code key} 可空</b>：单个判定没有键；批量判定（群聊/自主对话每轮一次前向）
 * 需要把结果对回调用方的成员引用，所以同一条记录兼两用——多一个可空字段，
 * 省掉一个几乎相同的 DTO 与一次列表-字典互转。</p>
 *
 * @param key 批量判定时的调用方键（单次判定为 {@code null}）
 *
 * @param willing 是否愿意回应/接话
 *
 * @param source 判定来源（{@code decision} / {@code qwen_escalation} / {@code fail_open}）
 *
 * @param disposition 判定层处置码（{@code adopted} / {@code escalated} / {@code failed} / {@code disabled}）
 *
 * @param top1Prob 模型置信度（可空＝未记录）
 *
 * @param entropy 分布熵（可空＝未记录）
 *
 * @param latencyMs 判定耗时（毫秒；未跑判定时为 0）
 */
public record SocialWillingnessView(
        String key,
        boolean willing,
        String source,
        String disposition,
        Double top1Prob,
        Double entropy,
        long latencyMs) {
}
