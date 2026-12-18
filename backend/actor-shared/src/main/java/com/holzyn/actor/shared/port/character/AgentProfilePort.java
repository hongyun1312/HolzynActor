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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.AgentProfileView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 智能体脑力配置契约（入边批次 · agent 段；P114）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_profile_brain} 表）。
 * <b>谁消费</b>：{@code agent} 的脑力配置服务与反思服务（决策准入 + 反思节奏计数）。</p>
 *
 * <p><b>为什么建行入参是「一组合法缺省值」而不是让提供方自己决定默认</b>：
 * 默认值（special→full/planning+reflection 开、ordinary→light/关）是<b>策略</b>，
 * 属于消费方（它才知道什么档位配什么脑子）；而「行怎么落、唯一键冲突怎么办」是<b>存储</b>，
 * 属于提供方。把策略搬进提供方，等于每次改默认档位都要动 npc 插件。</p>
 *
 * <p><b>为什么没有 {@code save(整行)}</b>：这张表的写面只有两处真实需求——建行、反思计数。
 * 开出整行保存，调用方就会开始顺手改 {@code brain_level}/{@code planning_enabled}，
 * 而这两个字段决定「这个角色花不花 AI」，改它们应当是一次显式的档位调整（另开动词），
 * 不是一次「保存对象」的副作用。</p>
 */
@FrozenApi(since = "1.3.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P114；agent 侧脑力配置与反思节奏的读写唯一入口")
public interface AgentProfilePort {

    /**
     * 查询脑力配置（只读；缺失返回 {@code null}，不自动建行）。
     *
     * @param agentType 智能体类型（{@code special}/{@code ordinary}）
     *
     * @param refId 智能体引用 ID
     *
     * @return 配置视图；不存在返回 {@code null}
     */
    AgentProfileView profileOf(String agentType, long refId);

    /**
     * 幂等建行：已有行直接返回，缺失按给定缺省值补行。
     *
     * @param agentType 智能体类型
     *
     * @param refId 智能体引用 ID
     *
     * @param brainLevel 缺省脑力档位
     *
     * @param modelTier 缺省模型档位
     *
     * @param decisionFrequency 缺省决策频率
     *
     * @param thinkingEnabled 缺省思考开关
     *
     * @param planningEnabled 缺省规划开关
     *
     * @param reflectionEnabled 缺省反思开关
     *
     * @return 配置视图（新建或已有）；入参非法返回 {@code null}
     */
    AgentProfileView ensureProfile(String agentType, long refId, String brainLevel, String modelTier,
                                   String decisionFrequency, int thinkingEnabled, int planningEnabled,
                                   int reflectionEnabled);

    /**
     * 写回反思节奏计数（{@code last_reflect_game_day} + {@code reflect_count_today}）。
     *
     * <p>这两列是同一件事的两半（「今天第几次」必须和「今天是哪天」一起成立），
     * 所以一个动词写完；拆成两个会出现「日期改了次数没改」的中间态，
     * 而反思节流正是按这两列判定的。</p>
     *
     * @param profileId 配置行 ID
     *
     * @param gameDay 本次反思所属游戏日
     *
     * @param count 当日累计次数（≥1）
     */
    void applyReflectCounter(long profileId, long gameDay, int count);
}
