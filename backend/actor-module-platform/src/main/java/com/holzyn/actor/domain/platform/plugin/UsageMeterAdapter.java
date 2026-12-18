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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.usage.service.UsageLogService;

/**
 * {@link UsageMeter} 的过渡实现：转发到 legacy 的 {@code UsageLogService}（REQUIRES_NEW + 只告警）。
 *
 * <p>固定走 11 参重载（含 cacheHit/cacheMiss）。空值在这里就地归一化成 0，而不是指望下游：
 * legacy 的落库层确实会把 null 当 0 存，但**调用参数**仍是 null——对「记账口径」的断言
 * （单测 verify、以及未来任何按参数抓账的审计）看到的就是两套值。归一化放在唯一入口，
 * 「账目字段可空」这件事就只存在于契约记录的构造处，不外溢。</p>
 */
public class UsageMeterAdapter implements UsageMeter {

    private final UsageLogService usageLogService;

    /**
     * 构造。
     *
     * @param usageLogService 用量日志服务
     */
    public UsageMeterAdapter(UsageLogService usageLogService) {
        this.usageLogService = usageLogService;
    }

    @Override
    public void record(AiUsageRecord record) {
        if (record == null) {
            return;
        }
        usageLogService.record(record.userId(), record.projectId(), record.characterId(),
                record.providerId(), record.model(), record.scene(), orZero(record.tokenIn()),
                orZero(record.tokenOut()), orZero(record.cacheHitTokens()), orZero(record.cacheMissTokens()),
                orZero(record.durationMs()));
    }

    /**
     * null → 0（历史 11 参重载的调用方一直显式传 0）。
     *
     * @param value 可空整数
     *
     * @return 非空整数
     */
    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }
}
