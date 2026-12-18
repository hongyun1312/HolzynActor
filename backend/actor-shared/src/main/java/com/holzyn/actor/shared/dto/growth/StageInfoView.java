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
 * 发育阶段信息（P121 成长合规）。
 *
 * <p><b>它是什么</b>：阶段码 → 「中文名 + 一句话特征」的只读投影。提示词的
 * {@code stage_label}/{@code stage_summary} 占位符喂的就是这两项。</p>
 *
 * <p><b>为什么不让调用方自己映射</b>：阶段的中文名与特征文案是成长域的词汇
 * （{@code GrowthStage} 枚举上的一手数据）。在 agent 侧再抄一份，文案一改两边就不同步——
 * 而这份文案直接进提示词，漂移的表现是「同一个阶段，两个模型看到两种性格」。</p>
 *
 * @param code 阶段码（{@code INFANT} … {@code DECEASED}；恒非空）
 *
 * @param label 中文名（如「幼儿期」）
 *
 * @param summary 一句话阶段特征（提示词用）
 */
public record StageInfoView(String code, String label, String summary) {
}
