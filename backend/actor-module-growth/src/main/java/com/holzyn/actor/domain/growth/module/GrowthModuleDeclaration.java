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

package com.holzyn.actor.domain.growth.module;

import org.springframework.stereotype.Component;
import com.holzyn.actor.shared.spi.ActorModule;

/**
 * 成长模块声明（R4a；15 个 {@code @ActorModule} 之一）。
 *
 * <p><b>职责</b>：发展阶段、人格（{@code persona}）、遗传、血缘（{@code lineage}）、空间决策、
 * 恋爱婚姻、面具（{@code mask}）、里程碑、婴儿期。它拥有成长域 11 张表。</p>
 *
 * <p><b>为什么它是 R4b 随机源改造的重灾区</b>：{@code DevelopmentalStageService}、
 * {@code OffspringGenerator}、{@code SpaceDecisionServiceUtils} 等 8 处无种子随机都在这里
 * （施工图 §6.9）。本批只登记模块，不改随机——确定性改造是 B2，且必须按模块单独提交，
 * 否则「成长行为变了」与「别的模块变了」会混在一次 diff 里无法归因。</p>
 */
@Component
@ActorModule(
        id = "growth",
        name = "成长与遗传",
        order = 70,
        basePackages = {
                "com.holzyn.actor.domain.growth"
        })
public class GrowthModuleDeclaration {
}
