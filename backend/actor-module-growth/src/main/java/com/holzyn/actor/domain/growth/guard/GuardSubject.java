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

package com.holzyn.actor.domain.growth.guard;

import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.util.NpcRefs;

/**
 * 护栏判定对象（入边批次；{@code GrowthGuardService} 的唯一入参形状）。
 *
 * <p><b>为什么只有三列</b>：四条护栏（阶段/空间/知识边界/面具）读的档案列只有
 * 「他是谁」（{@code id}）、「他现在处于哪一段」（{@code stage}）与「他的 ⑥ 维写了什么」
 * （{@code personaJson}）。把 27 列的诊断投影传进来，等于让护栏以后可以顺手读性别、地点、
 * 妊娠——而那些列与「这句话该不该被拦」无关。</p>
 *
 * <p><b>为什么不是直接传实体</b>：护栏的调用方在 {@code agent}（决策解析后 / 对话入口），
 * 它此刻还握着实体（agent → npc 是 第二批的收口范围）。给一个三列的值对象，
 * 调用方换实现时只改构造这一行；给实体则会把「实体长什么样」继续钉在 growth 的签名上。</p>
 *
 * @param characterId 角色 ID（{@code actor_profile.id}；可空=无法定位）
 *
 * @param stage 成长阶段码（可空=未定阶段，护栏按放行处理）
 *
 * @param personaJson 11 维档案 JSON 原文（可空=未建档，知识盲区判定放行）
 */
public record GuardSubject(Long characterId, String stage, String personaJson) {

    /**
     * 从诊断投影裁剪。
     *
     * @param view 角色诊断投影（可空）
     *
     * @return 护栏对象；{@code view == null} 时返回 {@code null}
     */
    public static GuardSubject of(NpcDiagnosticView view) {
        if (view == null) {
            return null;
        }
        return new GuardSubject(view.characterId(), view.stage(), view.personaJson());
    }

    /**
     * 角色引用（{@code npc:{id}}）。
     *
     * @return 引用；{@code characterId} 为空时返回 {@code null}
     */
    public String npcRef() {
        return characterId == null ? null : NpcRefs.of(characterId);
    }
}
