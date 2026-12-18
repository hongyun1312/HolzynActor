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

package com.holzyn.actor.shared.dto.world;

import java.util.List;

/**
 * 对话轮世界回写载荷（P46 的写侧入参）。
 *
 * <p><b>谁提供</b>：dialogue 模块（每轮对谈/群聊结束时组包）。<b>谁消费</b>：{@code world}
 * 插件（{@code DialogWorldService} 据此生成对话汇总事件、同步位置与时间消耗、批量抽取）。</p>
 *
 * <p><b>为什么是 record 而不是 world 的 {@code DialogRound} 实体类</b>：契约层不允许出现
 * 领域实体（§8.1.9）。legacy 的 {@code DialogRound} 是 {@code @Data @Builder} 可变类，被 world
 * 内部多处就地改写；把可变对象当契约传，调用方就能绕过 world 的写入口径直接改字段。
 * record 只表达「这一轮发生了什么」这一份不可变事实，字段名与 legacy builder 一一对应，
 * 适配器侧一次映射即可，世界侧零改动。</p>
 *
 * <p><b>为什么 {@code frozen} / {@code autonomous} 是布尔而不是枚举</b>：两者都是 legacy 既有
 * 布尔口径（{@code frozen}=本轮发生在冻结态、{@code autonomous}=无玩家自动轮），改成枚举会迫使
 * world 侧比较枚举而不是判断真假，收益只是「看起来更类型安全」，代价是两侧同时改。</p>
 *
 * <p><b>为什么保留 {@code channel} / {@code sessionKey}</b>：世界侧的事件 {@code source_key}
 * 用它们做幂等（同一会话同一轮只落一条事件）。这两个值是<b>提供方分配的标识</b>，
 * 调用方不能改名，否则幂等键漂移会导致重复事件。</p>
 *
 * @param channel 通道（{@code dialogue}）
 *
 * @param projectId 项目 ID
 *
 * @param userId 触发用户（自动轮可为 {@code null}）
 *
 * @param sessionId 会话 ID
 *
 * @param sessionKey 世界侧幂等键（{@code dialogue:{sessionId}}）
 *
 * @param locationId 会话所在地点 ID（可空：远程通讯/未归一时为 {@code null}）
 *
 * @param locationName 会话所在地点名（可空）
 *
 * @param participantRefs 参与者引用（{@code npc:{id}} / {@code char:{id}} 口径）
 *
 * @param playerRef 玩家引用（可空：无玩家自动轮为 {@code null}）
 *
 * @param summary 本轮摘要（提供方已截断，世界侧直接入事件正文）
 *
 * @param lastMessageId 本轮最后一条消息 ID（可空）
 *
 * @param roundIndex 轮次序号（可空）
 *
 * @param gameSecond 本轮游戏秒（可空：非冻结态取世界当前时刻）
 *
 * @param gameHour 本轮游戏小时（可空：由世界侧按时钟补）
 *
 * @param frozen 是否发生在冻结态
 *
 * @param autonomous 是否无玩家自动轮
 *
 * @param importance 重要度（可空：由世界侧按内容判定）
 *
 * @param hasNewMessage 是否含新消息（{@code false} 表示仅位置/时间同步，不产事件）
 */
public record WorldDialogRound(
        String channel,
        Long projectId,
        Long userId,
        Long sessionId,
        String sessionKey,
        Long locationId,
        String locationName,
        List<String> participantRefs,
        String playerRef,
        String summary,
        Long lastMessageId,
        Integer roundIndex,
        Long gameSecond,
        Long gameHour,
        boolean frozen,
        boolean autonomous,
        Integer importance,
        boolean hasNewMessage
) {

    /**
     * 无玩家自动轮的便捷构造（NPC 自发闲聊）。
     *
     * <p><b>为什么需要这个工厂</b>：自动轮固定 {@code frozen=false}、{@code autonomous=true}、
     * 无玩家 {@code playerRef=null}，但 18 个组件的位置参数写起来极易错位
     * （把 {@code summary} 写到 {@code playerRef} 位不会编译失败，只会让事件正文变成角色引用）。
     * 把「自动轮的语义固定项」收进工厂，调用点只需给出真正会变的字段。</p>
     *
     * @param channel 通道（{@code conversation}）
     *
     * @param projectId 项目 ID
     *
     * @param userId 归属用户 ID
     *
     * @param sessionId 会话 ID
     *
     * @param sessionKey 会话稳定键
     *
     * @param locationId 地点 ID（可空）
     *
     * @param locationName 地点名（可空）
     *
     * @param participantRefs 参与角色 ref 列表
     *
     * @param summary 本轮摘要
     *
     * @param roundIndex 轮次序号（可空）
     *
     * @param gameSecond 本轮游戏秒（可空）
     *
     * @param gameHour 本轮游戏小时（可空）
     *
     * @return 自动轮事实
     */
    public static WorldDialogRound autonomous(String channel, Long projectId, Long userId, Long sessionId,
                                              String sessionKey, Long locationId, String locationName,
                                              List<String> participantRefs, String summary,
                                              Integer roundIndex, Long gameSecond, Long gameHour) {
        return new WorldDialogRound(channel, projectId, userId, sessionId, sessionKey, locationId, locationName,
                participantRefs, null, summary, null, roundIndex, gameSecond, gameHour, false, true, null, true);
    }
}
