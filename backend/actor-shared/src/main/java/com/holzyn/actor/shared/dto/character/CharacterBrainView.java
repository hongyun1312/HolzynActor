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

package com.holzyn.actor.shared.dto.character;

/**
 * 角色脑力档位视图（来自 {@code actor_agent_profile}）。
 *
 * @param brainLevel 脑力档位（可空=full）
 *
 * @param modelTier 模型档位（可空=auto）
 *
 * @param planningEnabled 是否允许跨日规划（{@code actor_profile_brain.planning_enabled=1}；
 * 加宽：世界引擎的「跨日规划」门控要它，原先读的是 npc 实体，
 *        而为一行布尔值再开一个窄视图不划算）
 *
 * @param decisionFrequency 决策频率档（{@code actor_profile_brain.decision_frequency}；可空）
 *
 * @param thinkingEnabled 是否开启「多思」（{@code thinking_enabled=1}）
 */
public record CharacterBrainView(String brainLevel, String modelTier, boolean planningEnabled,
                                 String decisionFrequency, boolean thinkingEnabled) {

    /**
     * 2 列兼容构造（后三列缺省）。
     *
     * <p>与 {@code CharacterProfileView} 同一条裁定：尾部加列 + 兼容构造，让既有构造点
     * 保持原义，不必把「补一个 false」的 diff 混进一次加列。</p>
     *
     * @param brainLevel 脑力档位
     *
     * @param modelTier 模型档位
     */
    public CharacterBrainView(String brainLevel, String modelTier) {
        this(brainLevel, modelTier, false, null, false);
    }

    /**
 * 3 列兼容构造（那版；决策频率与「多思」缺省）。
     *
     * @param brainLevel 脑力档位
     *
     * @param modelTier 模型档位
     *
     * @param planningEnabled 是否允许跨日规划
     */
    public CharacterBrainView(String brainLevel, String modelTier, boolean planningEnabled) {
        this(brainLevel, modelTier, planningEnabled, null, false);
    }
}
