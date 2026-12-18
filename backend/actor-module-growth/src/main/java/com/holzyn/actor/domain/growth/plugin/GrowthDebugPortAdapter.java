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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.genetic.OffspringGenerator;
import com.holzyn.actor.domain.growth.legacy.LegacyService;
import com.holzyn.actor.domain.growth.romance.MarriageService;
import com.holzyn.actor.shared.dto.growth.OffspringBrief;
import com.holzyn.actor.shared.port.growth.GrowthDebugPort;
import com.holzyn.actor.shared.util.NpcRefs;

/**
 * 成长域调试契约（P109）的过渡实现（入边批次）。
 *
 * <p><b>适配器做的唯一一件事</b>：把 {@code npc:{id}} 引用翻译成成长服务仍然需要的
 * {@code ActorCharacter}，再把结果翻译回契约。三个真实业务入口
 * （{@code MarriageService#performWedding} / {@code LegacyService#transferOnDeath} /
 * {@code OffspringGenerator#createOffspring}）一个字节都没动——它们内部还要用到实体上的
 * {@code stage}/{@code birthGameSecond}/{@code personaJson} 等列，那属于成长域自己的入边清理，
 * 与本批「把调试台的 npc 依赖清零」是两件事。</p>
 *
 * <p><b>为什么按 {@code findById} 找人而不是 {@code findByIdAndProjectId}</b>：与改造前的
 * 控制台逐字一致——它原先也是 {@code findById} 后只判空（项目归属由数据库行本身保证）。
 * 顺手加严格校验会把「历史库里 cross-project 的脏数据」从「能跑」变成「404」，
 * 那不是本次重构的意图。</p>
 *
 * <p><b>为什么抛 {@link IllegalArgumentException} 而不是 BizException</b>：控制台原先抛的就是它
 * （{@code GlobalExceptionHandler} 映射成 400 + 原话），换成 BizException 会改掉既有状态码与文案。
 * 契约只规定「人找不到要拒绝」，具体异常类型是提供方的实现细节。</p>
 *
 * <p><b> 迁移</b>：本类随 growth 主源码搬进 {@code actor-module-growth} 的 {@code plugin/}，
 * 届时三个门面的参数若已改成引用/ID，这里可以退化成直接委托。</p>
 */
public class GrowthDebugPortAdapter implements GrowthDebugPort {

    private final MarriageService marriageService;
    private final LegacyService legacyService;
    private final OffspringGenerator offspringGenerator;
    /** 档案投影只读面（起婚礼入口传视图，不再传实体） */
    private final com.holzyn.actor.shared.port.character.NpcDiagnosticsPort diagnosticsPort;

    /**
     * 构造适配器。
     *
     * @param marriageService 婚姻（婚礼全链路）服务
     *
     * @param legacyService 身故遗产转移服务
     *
     * @param offspringGenerator 新生儿生成器
     *
     * @param diagnosticsPort 角色档案投影（按引用寻人）
     */
    public GrowthDebugPortAdapter(MarriageService marriageService,
                                  LegacyService legacyService,
                                  OffspringGenerator offspringGenerator,
                                  com.holzyn.actor.shared.port.character.NpcDiagnosticsPort diagnosticsPort) {
        this.marriageService = marriageService;
        this.legacyService = legacyService;
        this.offspringGenerator = offspringGenerator;
        this.diagnosticsPort = diagnosticsPort;
    }

    @Override
    public void performWedding(long projectId, String firstRef, String secondRef, Long gameSecond) {
        // performWedding 只认档案投影（npc 侧视图），适配层负责「引用 → 行 → 视图」的换算
        com.holzyn.actor.shared.dto.character.NpcDiagnosticView first = requireView(firstRef);
        com.holzyn.actor.shared.dto.character.NpcDiagnosticView second = requireView(secondRef);
        marriageService.performWedding(projectId, first, second, gameSecond);
    }

    @Override
    public void transferLegacyOnDeath(long projectId, String npcRef, Long gameSecond) {
        legacyService.transferOnDeath(projectId, npcRef, gameSecond);
    }

    @Override
    public OffspringBrief createOffspring(long projectId, String motherRef, String fatherRef, Long gameSecond) {
        com.holzyn.actor.shared.dto.character.NpcDiagnosticView child =
                offspringGenerator.createOffspring(projectId, motherRef, fatherRef, gameSecond);
        return child == null ? null
                : new OffspringBrief(NpcRefs.of(child.characterId()), child.name());
    }

    /** 按引用取档案投影（不存在则拒绝）。 */
    private com.holzyn.actor.shared.dto.character.NpcDiagnosticView requireView(String ref) {
        Long id = NpcRefs.parseLenient(ref);
        com.holzyn.actor.shared.dto.character.NpcDiagnosticView view =
                id == null ? null : diagnosticsPort.characterOf(id);
        if (view == null) {
            throw new IllegalArgumentException("角色不存在或不属于该项目：" + ref);
        }
        return view;
    }
}
