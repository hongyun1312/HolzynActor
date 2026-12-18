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

import com.holzyn.actor.shared.dto.world.WorldDialogRound;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 对话世界回写端口（P46）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code DialogWorldService}：对话汇总事件、位置同步、
 * 冻结态时间成本、会话结束批量抽取）。<b>谁消费</b>：dialogue（每轮对谈/群聊结束、会话关闭）。</p>
 *
 * <p><b>要解决什么</b>：dialogue 的 4 个服务此前直接持有 {@code DialogWorldService} 与
 * {@code DialogRound}——一个 world 的<b>内部编排服务</b>和一个 {@code @Data @Builder} 可变类。
 * 这让「对话回写世界」这条链路的写入口径（何时产事件、幂等键怎么拼、冻结态扣多少时间）
 * 全暴露在 dialogue 侧，dialogue 只要多写一行就能改世界账本。</p>
 *
 * <p><b>为什么 {@code enabled()} 在端口上</b>：它是 world 侧开关（{@code holzyn.actor.dialog-world.enabled}）
 * 的只读投影。调用方需要<b>先问再组包</b>——开关关时连 {@link WorldDialogRound} 都不该构造，
 * 否则每轮多一次无用对象分配与摘要截断；但「开关默认值」的解释权必须留在 world，
 * 不能让 dialogue 各读一份 {@code @Value}（历史事故：两处默认值不同 → 一半会话回写、一半不回写）。</p>
 *
 * <p><b>为什么只有三个方法</b>：{@code onAutonomousRound} / {@code onAutonomousEpisodeEnd}
 * 的调用方是 world 自己的自动轮编排（同一模块内直接调用），跨模块没有消费方——契约里出现它们
 * 等于给 dialogue 开一条「替世界跑自动轮」的旁路。</p>
 *
 * <p><b>事务边界</b>：实现<b>不开事务</b>（§5.4 T2），由调用方事务兜住；实现内部若触发异步抽取，
 * 必须挂 after-commit（既有实现如此）。</p>
 *
 * <p><b>失败语义</b>：调用方一律 fail-open（回写失败不影响本轮回复），因此端口不声明受检异常；
 * 实现抛运行时异常由调用方 try/catch 记 warn。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P46；dialogue 回写世界的唯一入口（轮次 / 会话关闭）")
public interface WorldDialogPort {

    /**
     * 对话世界回写是否开启（world 侧开关的只读投影）。
     *
     * @return 开启返回 {@code true}
     */
    boolean enabled();

    /**
     * 回写一轮有玩家的对话（产/合并汇总事件 + 位置与时间同步）。
     *
     * @param round 本轮事实（见 {@link WorldDialogRound}）
     */
    void onPlayerRound(WorldDialogRound round);

    /**
     * 回写一次会话关闭（补推冻结态时间成本 + 最后一次批量抽取）。
     *
     * @param projectId 项目 ID
     *
     * @param channel 通道（{@code dialogue}）
     *
     * @param sessionId 会话 ID
     *
     * @param userId 会话所属用户（可空）
     *
     * @param frozen 会话是否结束在冻结态
     */
    void onSessionClosed(Long projectId, String channel, Long sessionId, Long userId, boolean frozen);

    /**
     * 对话现场补充情境（「刚才那场对话里发生过什么」的短摘要）。
     *
     * <p><b>为什么在对话回写端口上</b>：它与 {@link #onPlayerRound} 是同一份<b>对话现场缓冲</b>
     * 的写端与读端——写端在每轮对话结束时把摘要塞进缓冲，读端在紧接着的「对话后决策」里取出。
     * 拆成两个端口会让缓冲归属说不清：谁负责在无缓存时返回空、谁负责在会话切换时失效。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code char:{id}} 口径）
     *
     * @param conversationId 会话 ID（可空）
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 情境摘要；无缓冲/不适用时 {@code null}
     */
    String situationFor(long projectId, String characterRef, Long conversationId, Long gameSecond);

    /**
     * 回写一轮<b>无玩家</b>的自动群聊（NPC 自发闲聊）。
     *
     * <p><b>为什么与 {@link #onPlayerRound} 分开</b>：自动轮没有玩家参与者、没有冻结态时间成本，
     * 但要走同一条「产/合并汇总事件」的写入口径。迁移前 agent 的
     * {@code AutonomousChatService} 直接构造 world 的 {@code DialogRound} 并调
     * {@code onAutonomousRound}——那是跨模块直连 world 内部编排服务；补进端口后
     * 「自动轮也是对话回写」这条语义才在契约里成立。</p>
     *
     * @param round 本轮事实（{@code autonomous=true}）
     */
    void onAutonomousRound(WorldDialogRound round);

    /**
     * 回写一次自动群聊剧集收尾（最后一次批量抽取 claims/记忆）。
     *
     * @param round 收尾轮次事实（{@code autonomous=true}）
     */
    void onAutonomousEpisodeEnd(WorldDialogRound round);
}
