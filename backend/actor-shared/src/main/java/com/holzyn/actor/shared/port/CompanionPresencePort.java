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
import com.holzyn.actor.shared.dto.CompanionPresenceView;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色在世界内的影子存在（P174）。
 *
 * <p><b>为什么需要一条契约</b>：影子住在世界库（{@code wld.companion_presence}），而她的主档、
 * 记忆、日记住在目录库（{@code cmp.*}）。两个库之间没有跨库事务，所以「她走进这个世界」这件事
 * 必须由两侧各自记账：世界侧记「她在哪、跟不跟着你」，目录库记「她此刻在哪个世界」。
 * 这条契约就是两侧中间那道窄门。</p>
 *
 * <p><b>为什么缺席不是错误</b>：{@link #presentOf} 用 {@link Optional} 表达「她不在这个世界」。
 * 抛异常会让调用方在「她还没进来」这个最普通的状态下去处理失败路径，
 * 而界面上那只是一句「带她进来」的按钮。</p>
 *
 * <p><b>为什么跟随由世界侧驱动</b>：跟随的触发点是玩家化身移动——那是世界侧的动作。
 * 让调用方在每次移动后自己算她的位置，等于把「她站在哪」的判定复制到每一个客户端；
 * 世界侧在移动的同一个事务里把她挪过去，才会出现「你到了，她也在」而不是「你到了，她还在上一站」。</p>
 *
 * <p><b>不写编年史</b>：她走进世界是「有人来了」，不是「世界发生了什么」。编年史记的是
 * 值得后人翻的大事；把入场写进去，会让一部编年史变成一份登录日志。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "同一项目同一角色只允许一副身体；离场后世界推进不受影响")
public interface CompanionPresencePort {

    /**
     * 列出当前在场的影子。
     *
     * @param projectId 项目 ID
     *
     * @return 在场影子（非空；无人在场时为空列表）
     */
    List<CompanionPresenceView> presentAt(long projectId);

    /**
     * 读某个角色在这个世界的影子。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 在场影子；不在场时为空
     */
    Optional<CompanionPresenceView> presentOf(long projectId, long companionId);

    /**
     * 入场（已在场时把位置拉回到玩家身边）。
     *
     * <p>她跟着你走，所以入场的落点是<b>玩家此刻所在的地点</b>：没有玩家就没有「跟随」这件事。
     * 位置由世界侧解析，调用方只给「谁进来了」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @param displayName 在世界里显示的名字（为空时沿用上一次的名字）
     *
     * @return 入场后的影子（非空）
     *
     * @throws IllegalArgumentException 项目不存在，或玩家不在场
     */
    CompanionPresenceView enter(long projectId, long companionId, String displayName);

    /**
     * 离场。
     *
     * <p>幂等：不在场时调用无副作用、不抛异常——离场是「关掉界面」这条路径上的收尾动作。</p>
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     */
    void leave(long projectId, long companionId);

    /**
     * 把跟随中的影子挪到指定地点（玩家移动的同一拍调用）。
     *
     * <p>没有跟随中的影子时是无操作：这条路径在每次移动时都会走一遍，不该为「没人在跟」
     * 付出一次写库代价。</p>
     *
     * @param projectId 项目 ID
     *
     * @param locationKey 目标地点键（为空时不移动）
     */
    void followTo(long projectId, String locationKey);
}
