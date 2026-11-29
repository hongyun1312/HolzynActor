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

package com.holzyn.actor.domain.companion.plugin;

import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.life.CompanionLifeTicker;
import com.holzyn.actor.shared.dto.CompanionEventView;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.port.CompanionLifePort;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * {@link CompanionLifePort} 的提供方实现：把个人层节拍与离线结算暴露给其它模块。
 *
 * <p><b>为什么参数是 Unix 毫秒而不是 {@code Instant}</b>：跨模块的时间入参若带时区信息，
 * 调用方就会开始讨论"按谁的时区"，而这件事的答案只有一个——她的主档里写着的那个。
 * 契约只收瞬时点，时区换算留在提供方。</p>
 *
 * <p><b>为什么 {@code tick} 的幂等键对外不可见</b>：调用方只该知道"推进一次"，不该知道
 * "同一个毫秒推两次会怎样"。这条规则属于实现细节，写进契约只会诱使调用方自己判重。</p>
 */
@Component
public class CompanionLifePortAdapter implements CompanionLifePort {

    private final CompanionLifeTicker ticker;
    private final CompanionLifeService life;

    public CompanionLifePortAdapter(CompanionLifeTicker ticker, CompanionLifeService life) {
        this.ticker = ticker;
        this.life = life;
    }

    @Override
    public CompanionStatusView tick(long companionId, long nowEpochMilli) {
        // 契约承诺的是"一次节拍做四件事"，因此这里进编排而不是只推状态。
        ticker.tick(companionId, nowEpochMilli);
        return life.status(companionId, nowEpochMilli);
    }

    @Override
    public List<CompanionEventView> settleOffline(long companionId, long fromEpochMilli, long toEpochMilli) {
        return life.settleOffline(companionId, fromEpochMilli, toEpochMilli);
    }
}
