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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.combat.model.CombatRequest;
import com.holzyn.actor.domain.combat.model.CombatResult;
import com.holzyn.actor.domain.combat.service.CombatService;
import com.holzyn.actor.shared.dto.character.CombatStrikeResult;
import com.holzyn.actor.shared.port.character.CombatPort;

/**
 * {@link CombatPort} 的过渡实现。
 *
 * <p><b>为什么只搬五个分量</b>：{@code CombatResult} 的其余分量是战斗域自己的叙事
 * （武器名/护甲名/是否顺带拔出/血量前后），世界侧的效果结算一条都不用。
 * 少搬一个分量，就少一处「世界侧依赖战斗内部结构」的耦合。</p>
 */
public class CombatPortAdapter implements CombatPort {

    private final CombatService combatService;

    /**
     * 构造。
     *
     * @param combatService 战斗服务（可能为 null=未装配）
     */
    public CombatPortAdapter(CombatService combatService) {
        this.combatService = combatService;
    }

    @Override
    public boolean enabled() {
        return combatService != null && combatService.enabled();
    }

    @Override
    public CombatStrikeResult strike(Long projectId, String attackerRef, String targetRef,
                                     String weaponItemKey, long gameSecond, Long eventId,
                                     String idempotencyKey) {
        if (combatService == null) {
            return new CombatStrikeResult(0, CombatService.REASON_BAD_REQUEST, null, -1, -1);
        }
        CombatResult r = combatService.strike(new CombatRequest(projectId, attackerRef, targetRef,
                weaponItemKey, gameSecond, eventId, idempotencyKey));
        return new CombatStrikeResult(r.damage(), r.reason(), r.weaponItemKey(),
                r.durabilityBefore(), r.durabilityAfter());
    }
}
