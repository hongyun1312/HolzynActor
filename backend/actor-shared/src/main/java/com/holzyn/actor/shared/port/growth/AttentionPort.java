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

package com.holzyn.actor.shared.port.growth;

import com.holzyn.actor.shared.dto.growth.AttentionState;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 认知注意力只读契约。
 *
 * <p><b>要解决什么</b>：记忆检索的注意力加权需要「这个角色此刻有多被关注」——成长侧用
 * {@code AttentionLevelProvider}（focus/ambient/dormant）+ 两张 tier→配额 配置表回答它。
 * 记忆构件不能 import 成长领域服务，也不能 import 它的 {@code @ConfigurationProperties}
 * （那是配置结构，不是契约）。</p>
 *
 * <p><b>为什么是一个方法 + 一个快照 DTO</b>：三个消费点（档位读取、档位修正、条数配额）
 * 读的是同一份事实的四个字段。拆成三个方法就会让「档位」被查三遍（每次都走一遍成长侧缓存），
 * 而快照保证同一次检索内看到的档位与配额是**同一时刻**的——这在高频 tick 里不是洁癖：
 * 三次查询之间角色可能刚好跨档，于是「按 focus 拿了 8 条、按 dormant 只留 3 条」。</p>
 *
 * <p><b>为什么 fail-open 语义写在这里</b>：实现必须是「读不到就给 {@link AttentionState#NONE}」，
 * 不抛异常。注意力是检索的**调节项**，它挂了不该让整个注入链挂掉——这是 legacy 三个调用点
 * 一致的既有语义（try/catch 后按「无信号」处理）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；记忆检索注意力加权的只读事实面（档位 + 配额 + 两个开关）")
public interface AttentionPort {

    /** 参与度统计种类：成功发言（权重 1）。 */
    String PARTICIPATION_SPOKE = "spoke";

    /** 参与度统计种类：在场参与（权重 0.5）。 */
    String PARTICIPATION_ATTENDED = "attended";

    /** 认知 LOD 档位：焦点（与 {@code BrainTierService.TIER_FOCUS} 同值）。 */
    String TIER_FOCUS = "focus";

    /**
     * 角色当前的注意力快照。
     *
     * @param projectId 项目 ID（可空 → 返回 {@link AttentionState#NONE}）
     *
     * @param characterRef 角色引用（{@code npc:{id}}；可空 → 无档位）
     *
     * @return 快照（永不 {@code null}；无信号返回 {@link AttentionState#NONE}）
     */
    AttentionState attentionOf(Long projectId, String characterRef);

    /**
 * 记录一次群聊参与（加宽：群聊发言欲望的输入）。
     *
     * <p>滑动窗口内的加权计数是内存态、零副作用；实现必须容错（开关关/参数非法静默跳过）——
     * 参与度只是「谁更想说话」的调节项，记不上不该影响这一轮对话。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param kind 参加种类（{@link #PARTICIPATION_SPOKE} / {@link #PARTICIPATION_ATTENDED}）
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void recordParticipation(Long projectId, String characterRef, String kind, Long gameSecond);

    /**
     * 认知 LOD 档位（{@code dormant}/{@code ambient}/{@code focus}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 档位；无实现/异常返回 {@code null}（消费方按「无信号」处理）
     */
    String tierOf(Long projectId, String characterRef);

    /**
     * 群聊参与度档位（0~3；0=无参与度信号）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 档位 0~3
     */
    int participationLevel(Long projectId, String characterRef);
}
