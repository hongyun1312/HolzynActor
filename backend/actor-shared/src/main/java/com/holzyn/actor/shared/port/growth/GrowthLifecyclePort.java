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


import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 成长生命周期调度契约（P123）。
 *
 * <p><b>它是什么</b>：世界引擎每小时/每日要推的那几件事——认知注意力量化 tick、认知档位刷新、
 * 婴儿行为状态机、发育阶段日检、人格演化周期检查、婚育日检。它们的共同点不是领域，而是
 * <b>调用形态</b>：都由引擎的时钟边界触发、都是「跑一遍、内部零阻断、失败隔离继续」的维护任务。</p>
 *
 * <p><b>为什么合成一个端口</b>：引擎侧原本为这六件事各注入一个 growth 服务（六个字段、六段
 * try/catch、六行日志）。合成之后调用方只看见「到点了，跑维护」，具体跑几步是成长域的事——
 * 加一件维护不该让引擎重编译。反过来，拆成六个端口则每个都只有一个调用方，等于把字段注入
 * 换个名字。</p>
 *
 * <p><b>为什么 {@link #refreshBrainTiers} 返回列表</b>：升档的角色要立刻重算空间
 * （{@code GrowthSpacePort.triggerRegenerate}）——「谁升档了」是调度的输入，不是可以吞掉的副作用。</p>
 *
 * <p><b>零阻断</b>：全部方法不抛异常。维护失败只记日志，绝不让世界停摆。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P123；B8 收尾替代 WorldEngine 直接持有 6 个 growth 维护服务")
public interface GrowthLifecyclePort {

    /**
     * 认知注意力量化 tick（批内跑判定层；异步，不阻塞引擎线程）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void tickAttentionAsync(long projectId, Long gameSecond);

    /**
     * 认知档位刷新（dormant/ambient/focus），返回本次升档的角色引用。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @return 升档角色引用（{@code npc:{id}}；无升档返回空列表，永不 {@code null}）
     */
    List<String> refreshBrainTiers(long projectId, Long gameSecond);

    /**
     * 婴儿行为状态机推进（需求衰减/啼哭刺激父母/位置跟随母亲）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void advanceInfants(long projectId, Long gameSecond);

    /**
     * 全生命周期日检（出生反推/年龄刷新/阶段跨越/机能系数刷新/死亡掷点；幂等）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void dailyStageMaintenance(long projectId, Long gameSecond);

    /**
     * 人格演化周期检查（游戏日达阈值 → 证据充分者异步评估 + 面具固化）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void cyclePersonalityShift(long projectId, Long gameSecond);

    /**
     * 婚育日检（心动/求婚/生育意愿/分娩四检查）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    void dailyMarriageCheck(long projectId, Long gameSecond);
}
