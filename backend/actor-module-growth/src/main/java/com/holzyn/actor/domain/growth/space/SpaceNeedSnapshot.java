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

package com.holzyn.actor.domain.growth.space;

import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;

/**
 * 空间判定用的需求快照（入边批次；growth 侧的<b>裁剪投影</b>）。
 *
 * <p><b>为什么不用 {@code NpcStateDiagnosticView} 直接传</b>：那是 41 列的「按数据库列原样摊开」
 * 诊断面，空间判定只读七列（见下）。把整张表带进空间链路，等于让「空间生成还能顺手读妊娠列」
 * 这件事在类型上成立——而空间从不关心谁怀孕。载荷形状按读者裁剪，是本仓既定的投影口径
 * （{@code NpcStateView} 4 列 / {@code NpcInnerStateView} 15 列同源）。</p>
 *
 * <p><b>为什么七列放一个 record 而不是逐参数传</b>：这七列在 {@link ProgrammaticSpaceFactory}
 * （饿/累/孤单/病）、{@link SpacePreconditionEvaluator}（精力/饥饿/口渴/心情）、
 * {@link SpaceDecisionCandidates}（疲惫改写「歇一歇」）三处被交叉使用；逐参数传会让
 * 「顺序 + 语义」在两处调用里各写一遍，改一个阈值就要动三处签名。</p>
 *
 * <p><b>为什么全部可空</b>：历史行确实没有这些数值，而 {@code null}（未评估）与 {@code 0}
 * （真的饿到零）在判定上不同——空值走「不触发驱动项」，不做 0 兜底。</p>
 *
 * @param hunger 饥饿度 0~100（可空）
 *
 * @param thirst 口渴度 0~100（可空）
 *
 * @param energy 精力 0~100（可空）
 *
 * @param social 社交需求 0~100（可空）
 *
 * @param mood 心情 0~100（可空）
 *
 * @param health 健康 0~100（可空）
 *
 * @param urgencyText 紧急描述文本（可空；直接作为空间「身体感受」）
 */
public record SpaceNeedSnapshot(
        Integer hunger,
        Integer thirst,
        Integer energy,
        Integer social,
        Integer mood,
        Integer health,
        String urgencyText
) {

    /**
     * 从状态诊断投影裁剪（{@code null} 视图返回 {@code null}=无状态行）。
     *
     * @param view 状态诊断投影（可空）
     *
     * @return 需求快照；{@code view == null} 时返回 {@code null}
     */
    public static SpaceNeedSnapshot of(NpcStateDiagnosticView view) {
        if (view == null) {
            return null;
        }
        return new SpaceNeedSnapshot(view.hunger(), view.thirst(), view.energy(), view.social(),
                view.mood(), view.health(), view.urgencyText());
    }
}
