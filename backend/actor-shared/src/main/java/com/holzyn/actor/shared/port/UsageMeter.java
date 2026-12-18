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

import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 用量计量端口（P16 的 UsageMeter， 落地）。
 *
 * <p>语义约束（与 legacy {@code UsageLogService} 一致，实现方必须保持）：</p>
 * <ul>
 * <li>独立事务（{@code REQUIRES_NEW}）+ 内部 try/catch 只告警：<b>落账失败绝不影响 AI 调用成败</b>，
 * 否则一次已经付费成功的 AI 产出会因为「记不上账」被整段作废；</li>
 * <li>调用方事务回滚后用量行仍保留（token 确实花掉了，账要如实记）；</li>
 * <li>本方法不得抛异常。</li>
 * </ul>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface UsageMeter {

    /**
     * 记录一次 AI 调用用量。
     *
     * @param record 用量明细（各字段可空，由实现方归一化）
     */
    void record(AiUsageRecord record);
}
