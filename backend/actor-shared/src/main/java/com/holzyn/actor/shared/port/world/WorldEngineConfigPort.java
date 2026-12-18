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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.world.WorldEngineConfigView;

/**
 * 世界引擎配置读写契约（P2b；{@code actor_world_engine} 的唯一跨构件入口）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（P2b 后实体与仓库归 world）。
 * <b>谁消费</b>：agent 的 AI 强度闸门、实时决策激活、规划/反思回退、管理面板，
 * 以及 world 自己的引擎。</p>
 *
 * <p>这张表是<b>世界事实</b>（世界怎么跑、预算多少、AI 多密），不是角色心智；
 * 因此 P2b 把它从 agent 迁到 world。agent 只保留判定与缓存，读写一律走本契约。</p>
 */
@FrozenApi(since = "1.3.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P2b；替代 agent 直接注入 ActorWorldEngineRepository")
public interface WorldEngineConfigPort {

    /**
     * 项目运行模式（无配置行按 standard）。
     *
     * @param projectId 项目 ID
     *
     * @return minimal/standard/ultimate
     */
    String runModeOf(long projectId);

    /**
     * 读完整配置（无配置行返回 {@code null}）。
     *
     * @param projectId 项目 ID
     *
     * @return 配置视图或 {@code null}
     */
    WorldEngineConfigView viewOf(long projectId);

    /**
     * 项目 AI 强度档（无配置行按 full）。
     *
     * @param projectId 项目 ID
     *
     * @return programmatic/light/full/max
     */
    String intensityOf(long projectId);

    /**
     * 是否已有配置行。
     *
     * @param projectId 项目 ID
     *
     * @return true=已有
     */
    boolean exists(long projectId);

    /**
     * 写 AI 强度档（无配置行时懒创建）。
     *
     * @param projectId 项目 ID
     *
     * @param level programmatic/light/full/max
     */
    void setIntensity(long projectId, String level);

    /**
     * 写运行模式（无配置行时懒创建）。
     *
     * @param projectId 项目 ID
     *
     * @param runMode minimal/standard/ultimate
     */
    void setRunMode(long projectId, String runMode);

    /**
     * 读「手动常开」标记（无配置行按 false）。
     *
     * @param projectId 项目 ID
     *
     * @return true=手动常开
     */
    boolean realtimeDecisionEnabled(long projectId);

    /**
     * 写「手动常开」标记（无配置行时懒创建）。
     *
     * @param projectId 项目 ID
     *
     * @param enabled true=常开
     */
    void setRealtimeDecisionEnabled(long projectId, boolean enabled);
}
