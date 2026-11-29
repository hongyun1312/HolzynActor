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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.CompanionEventView;
import com.holzyn.actor.shared.dto.CompanionStatusView;

import java.util.List;

/**
 * 陪伴角色的「个人层」调度入口（P170）：心情回归、作息相位、日记跨日、主动搭话。
 *
 * <p><b>为什么它按真实时间驱动，而不是挂在世界 tick 上</b>：世界模式的推进由项目时钟决定
 * （可以被暂停、加速、重定基），而"她这一天过得怎么样"是真实发生的事。挂在世界 tick 上会得到
 * 两个荒谬结论：世界冻结 8 小时，她的心情一点没变；世界快进 3 天，她写了 3 篇日记。
 * 因此这一层的节拍来自 {@link PresenceClockPort}，与世界是否在跑无关——这也是「陪伴入场后
 * 个人层仍独立运行」的机制基础。</p>
 *
 * <p><b>为什么只有两个方法</b>：{@link #tick} 负责「现在该做什么」，{@link #settleOffline}
 * 负责「刚才错过了什么」。前者是常规节拍，后者是补偿——两者共用同一套幂等键与每日配额，
 * 拆成更多入口只会让「哪些事已经算过」出现第二份判断。</p>
 */
@FrozenApi(since = "1.2.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "所有时间入参为 Unix 毫秒；幂等键按角色存，跨实例不共享")
public interface CompanionLifePort {

    /**
     * 推进一次个人层节拍（幂等：同一个 {@code nowEpochMilli} 重复调用只生效一次）。
     *
     * <p>一次节拍内按固定顺序做四件事：先按真实流逝把心情基调与瞬态情绪回归，再按本地时刻推导
     * 作息相位并处理入睡/起床的跨相位动作，然后结算到点的惦记，最后在配额允许时评估要不要主动找。
     * 顺序不能交换——主动评估依赖前两步的结果（睡着不找、心情影响概率），先掷骰子就会在
     * 「刚睡着的那一刻」发出消息。</p>
     *
     * @param companionId 陪伴角色 ID
     *
     * @param nowEpochMilli 本次节拍的真实时刻（Unix 毫秒）
     *
     * @return 节拍后的状态（非空）
     *
     * @throws IllegalArgumentException 角色不存在或已软删
     */
    CompanionStatusView tick(long companionId, long nowEpochMilli);

    /**
     * 离线结算：把 {@code [from, to)} 之间没收到的节拍补算一遍，产出「她这段时间做了什么」。
     *
     * <p><b>为什么要限条数</b>：离线 8 小时与离线 8 天产生的事件量差两个数量级，而返回结果是要展示给
     * 用户的一段回顾。实现按时间正序处理，超过上限时<b>保留最早与最晚</b>（"她第一次想你""她最后一条
     * 消息"）并压缩中间，而不是简单截断——截断会把最有信息量的两端丢掉。</p>
     *
     * <p><b>为什么补偿不会重发消息</b>：结算期间产生的主动消息只落库为未读，不推送；下次打开界面时
     * 与历史消息一起出现。补偿路径与实时路径共用同一套每日上限，因此「离线一天回来收到 5 条」
     * 不会变成「离线一天回来收到 30 条」。</p>
     *
     * @param companionId 陪伴角色 ID
     *
     * @param fromEpochMilli 起始时刻（含，Unix 毫秒）
     *
     * @param toEpochMilli 结束时刻（不含，Unix 毫秒）
     *
     * @return 这段时间内发生的事件（非空；无事件时为空列表，按时间升序）
     *
     * @throws IllegalArgumentException 角色不存在，或 {@code from} 晚于 {@code to}
     */
    List<CompanionEventView> settleOffline(long companionId, long fromEpochMilli, long toEpochMilli);
}
