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

package com.holzyn.actor.shared.port.decision;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.project.WorldGatePort;


/**
 * 世界运行时激活契约（P27）：某个项目此刻是否在「运行」。
 *
 * <p><b>谁提供</b>：{@code agent} 插件（{@code RealtimeDecisionActivationService}）。
 * <b>谁消费</b>：memory（后台维护的第二个闸门：世界静止 = 数据静止）、unity（的连接/断连激活）。</p>
 *
 * <p><b>为什么与 {@link WorldGatePort} 分开</b>：两道闸门答的是不同问题，且<b>都可能单独关掉</b>。
 * {@code WorldGatePort} 问「世界数据源挂上了吗」（没有就一律跳过，防写错库）；
 * 本端口问「这个项目在跑吗」（挂上了但用户按了暂停，就不该为其做巩固/归档/记忆蒸馏）。
 * 合成一个「canRun」会让「世界暂停」被误判成「世界不存在」，日志与补偿路径都会错。</p>
 *
 * <p><b>为什么保留 {@code Long} 而不是 {@code long}</b>：真实实现在批量循环里会被传入可能为空的
 * 项目 ID（历史调用点 8 处），契约层收窄成 {@code long} 会把这些「空则跳过」的语义变成 NPE。
 * 这是少数「宽签名反而更安全」的场合：调用方确实持有可空的 key。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P27；实现仍是 agent.runtime.RealtimeDecisionActivationService，B7 随 agent 构件落地；"
                + "R3-B15 加宽四个激活态明细（ops 评估台状态面板要拆开显示「为什么现在算在跑」）")
public interface DecisionActivationPort {

    /**
     * 该项目此刻是否处于运行态（沙盘激活 / 手动开启 / 演化开启的并集，含世界引擎回补窗口）。
     *
     * @param projectId 项目 ID（可为 {@code null}，实现方按「未激活」处理）
     *
     * @return true=运行中
     */
    boolean isActive(Long projectId);

    /**
     * 用户是否手动开启了实时决策。
     *
     * <p><b>为什么四个激活态要拆开</b>：它们在实现里是四个独立记忆位，聚合出一个
     * {@link #isActive} 就再也拆不回去；而评估台要回答的正是「为什么现在算在跑」——
     * 是用户按了开关、是沙盘在推、还是演化模式自己跑。</p>
     *
     * @param projectId 项目 ID（可空，按 false 处理）
     *
     * @return true=手动开启
     */
    boolean isManualEnabled(Long projectId);

    /**
     * 手动常开开关（写）。
     *
     * <p><b>为什么写标记要进契约</b>：模式切换必须能保证「切到聊天模式后，页面再怎么打开也
     * 拉不起世界推进」，做法就是把手动常开置为关闭。而这份状态有两个副本——库里的
     * {@code actor_world_engine.realtime_decision_enabled} 与实现内的会话缓存。只写库会让缓存
     * 继续报「仍开启」，世界在模式闸门之外找到一条旁路；只改缓存则重启即失效。写入必须经实现，
     * 由它同时更新两份。</p>
     *
     * <p><b>为什么参数是 {@code long} 而不是 {@code Long}</b>：这是一次显式的用户/系统动作，
     * 没有「空 ID 跳过」的调用方（读方法保留可空是为了历史批量循环）。开和关都要有主语。</p>
     *
     * @param projectId 项目 ID
     *
     * @param enabled true=手动常开（世界持续推进，不依赖页面）；false=关闭
     */
    void setManual(long projectId, boolean enabled);

    /**
     * 沙盘干预是否处于激活态。
     *
     * @param projectId 项目 ID（可空，按 false 处理）
     *
     * @return true=沙盘激活
     */
    boolean isSandboxActive(Long projectId);

    /**
     * 演化模式是否处于激活态。
     *
     * @param projectId 项目 ID（可空，按 false 处理）
     *
     * @return true=演化激活
     */
    boolean isEvolutionActive(Long projectId);

    /**
     * Page level activation is gone because the page's own connection closed.
     *
     * <p>The explicit close never arrives when a tab is killed, the browser crashes or the machine
     * sleeps, and the world then keeps running with nobody watching. The page's transport is the
     * only signal left, so it reports the loss here.</p>
     *
     * <p>Only the page source named by {@code reason} is cleared: a manual switch stays on, and a
     * second open page of the same world keeps the world running.</p>
     *
     * @param projectId project ID
     *
     * @param reason page source to clear, such as {@code sandbox}
     */
    void markPageClosed(long projectId, String reason);

    /**
     * 该项目此刻是否有引擎（Unity）会话连接。
     *
     * <p><b>为什么与 {@link #isActive} 分开</b>：两者答的不是同一个问题——「引擎连上了」可能还没接管
     * 世界（{@code external-clock} 未激活），「世界在跑」也可能完全没有引擎（内部推进）。
     * 合并会让 {@code /unity/status} 无法分别展示 {@code unityActive} 与 {@code worldActive}。</p>
     *
     * @param projectId 项目 ID（可为 {@code null}，实现方按「未连接」处理）
     *
     * @return true=至少一条引擎会话在线
     */
    boolean isUnityConnected(Long projectId);

    /**
     * 标记「引擎已连接」（WS 握手/首次上行时调用）。
     *
     * <p><b>为什么写标记也进契约</b>：unity 通道上行时要告诉世界「引擎接管了」，而这份状态归 agent
     * 的激活服务所有。不把它放进契约，unity 就只能继续 import {@code RealtimeDecisionActivationService}，
     * 那样 unity 永远迁不出去。</p>
     *
     * @param projectId 项目 ID
     */
    void markUnityConnected(long projectId);

    /**
     * 标记「引擎已断开」（WS 关闭/心跳超时时调用）。
     *
     * @param projectId 项目 ID
     */
    void markUnityDisconnected(long projectId);
}
