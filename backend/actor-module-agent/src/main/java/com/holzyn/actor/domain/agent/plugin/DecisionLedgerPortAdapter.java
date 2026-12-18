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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.decision.DecisionLedgerPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 决策台账端口的过渡实现（P153； 随 agent 构件收口）。
 *
 * <p><b>为什么服务走 {@link ObjectProvider}</b>：{@code WorldEngine} 原本就是
 * {@code @Autowired(required=false)} 字段注入——台账是观测旁路，裁剪装配/单测下可以缺席，
 * 缺了仍要推进世界。适配器必须能回答同一个语义（no-op），而不是让世界起不来。</p>
 *
 * <p><b>为什么不开事务</b>：事务在 {@link DecisionLedgerService} 的方法上（轻量短事务）；
 * 适配器只做外部调用，Spring 代理正常生效。适配器自己再开一层只会让「AI 调用在事务外」
 * 的边界更难看清。</p>
 */
public class DecisionLedgerPortAdapter implements DecisionLedgerPort {

    private final ObjectProvider<DecisionLedgerService> ledgerProvider;

    /**
     * 构造器。
     *
     * @param ledgerProvider 决策台账服务（可能不存在）
     */
    public DecisionLedgerPortAdapter(ObjectProvider<DecisionLedgerService> ledgerProvider) {
        this.ledgerProvider = ledgerProvider;
    }

    @Override
    public void persistTickStat(long projectId, Long fromSecond, Long toSecond,
                                int budgetTotal, int budgetUsed) {
        DecisionLedgerService service = ledgerProvider.getIfAvailable();
        if (service != null) {
            service.persistTickStat(projectId, fromSecond, toSecond, budgetTotal, budgetUsed);
        }
    }

    @Override
    public void recordMissing(long projectId, CharacterProfileView character,
                              long gameSecond, String reason) {
        DecisionLedgerService service = ledgerProvider.getIfAvailable();
        if (service != null) {
            service.recordMissing(projectId, character, gameSecond, reason);
        }
    }
}
