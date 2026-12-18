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

package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.genetic.OffspringGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 孕期服务。
 * <p><b>状态模型</b>（{@code actor_state} 孕期三列 + 冷却列）：</p>
 * <ul>
 * <li>{@code pregnancy_from_ref} = 胎儿父亲；{@code pregnancy_start_game_second} = 受孕时刻；
 * {@code pregnancy_due_game_second} = start + 280 游戏日；</li>
 * <li>{@code last_birth_game_second} = 最近分娩时刻（生育冷却 180 游戏日基准）；</li>
 * </ul>
 * <p><b>门控（调用方 MarriageService 执行，本类只落状态）</b>：母方适龄（YOUTH~MIDDLE）、
 * 双方已婚、未怀孕、冷却已过、人口未满。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PregnancyService {

    private final NpcDiagnosticsPort npcDiagnosticsPort;
    private final NpcStatePort npcStatePort;
    private final CharacterQueryPort characterQueryPort;
    private final GrowthProperties growthProperties;
    private final OffspringGenerator offspringGenerator;

    /**
     * 启动孕期（门控由调用方执行；本方法幂等：已怀孕/参数非法跳过）。
     *
     * @param projectId 项目 ID
     *
     * @param motherRef 母亲 npcRef
     *
     * @param fatherRef 胎儿父亲 npcRef（可空）
     *
     * @param gameSecond 当前世界时刻
     *
     * @return true=已启动
     */
    public boolean startPregnancy(Long projectId, String motherRef, String fatherRef, Long gameSecond) {
        if (projectId == null || motherRef == null || gameSecond == null) {
            return false;
        }
        // 性别是受孕的前置事实，不能只由调用方保证：婚配/族谱/档案补齐三条路都可能把配偶行写成同性，
        // 一旦落库就会出现「男性角色有了身孕」这类玩家可见的硬错乱（两个模式都实测到过）。
        NpcDiagnosticView mother = characterOf(motherRef);
        if (mother == null || !"女".equals(mother.gender())) {
            log.warn("[孕期] 母方不是女性，拒绝受孕：motherRef={} 性别={}", motherRef,
                    mother == null ? "（查无此人）" : mother.gender());
            return false;
        }
        NpcDiagnosticView father = fatherRef == null ? null : characterOf(fatherRef);
        if (father != null && !"男".equals(father.gender())) {
            log.warn("[孕期] 父方不是男性，拒绝受孕：fatherRef={} 性别={}", fatherRef, father.gender());
            return false;
        }
        NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(projectId, motherRef);
        if (state == null) {
            return false;
        }
        if (state.pregnancyFromRef() != null) {
            log.info("[孕期] 已怀孕，忽略重复启动：motherRef={}", motherRef);
            return false;
        }
        long pregnancyDays = growthProperties.getReproduction().getPregnancyGameDays();
        npcStatePort.beginPregnancy(projectId, motherRef, fatherRef, gameSecond, gameSecond + pregnancyDays * 86400L);
        log.info("[孕期] 受孕：{} 怀上{}的孩子（预产期 +{} 游戏日）", motherRef,
                fatherRef == null ? "（未知）" : fatherRef, pregnancyDays);
        return true;
    }

    /**
     * 日检分娩：全部怀孕且到预产期的女性 → OffspringGenerator 分娩。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前世界时刻
     *
     * @return 本次出生数
     */
    public int checkBirths(Long projectId, Long gameSecond) {
        if (projectId == null || gameSecond == null
                || !growthProperties.getReproduction().isEnabled()) {
            return 0;
        }
        int births = 0;
        for (NpcStateDiagnosticView state : npcDiagnosticsPort.statesOfProject(projectId)) {
            try {
                if (state.pregnancyFromRef() == null || state.pregnancyDueGameSecond() == null) {
                    continue;
                }
                if (state.pregnancyDueGameSecond() > gameSecond) {
                    continue;
                }
                // V1.2 （§7.2）：玩家不参与 NPC 自主生育链路（玩家死亡/重伤走 Q2 方案，不在此处）
                Long motherId = NpcRefs.idOf(state.npcRef());
                CharacterProfileView mother = motherId == null ? null
                        : characterQueryPort.profileInProject(motherId, projectId);
                if (mother != null && mother.player()) {
                    continue;
                }
                // 存量数据的止血：历史库里可能已经落了「男性在孕」的行，分娩前再按性别筛一次，
                // 避免把错乱继续放大成「他生了个孩子」。
                if (mother != null && !"女".equals(mother.gender())) {
                    log.warn("[孕期] 分娩跳过：母方不是女性（存量错乱）ref={} 性别={}", state.npcRef(),
                            mother.gender());
                    continue;
                }
                if (offspringGenerator.createOffspring(projectId, state.npcRef(),
                        state.pregnancyFromRef(), gameSecond) != null) {
                    births++;
                }
            } catch (Exception e) {
                log.warn("[孕期] 分娩异常（隔离继续）: {} 原因={}", state.npcRef(), e.getMessage());
            }
        }
        if (births > 0) {
            log.info("[孕期] 日检分娩完成：projectId={} 出生 {} 人", projectId, births);
        }
        return births;
    }

    /** 是否怀孕（孕期状态非空）。 */
    public boolean isPregnant(Long projectId, String npcRef) {
        NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(projectId, npcRef);
        return state != null && state.pregnancyFromRef() != null;
    }

    /** 角色诊断投影（ref 为空或解析不出 id → null，调用方按「查无此人」处理）。 */
    private NpcDiagnosticView characterOf(String ref) {
        Long id = NpcRefs.idOf(ref);
        return id == null ? null : npcDiagnosticsPort.characterOf(id);
    }
}
