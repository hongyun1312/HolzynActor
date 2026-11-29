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

package com.holzyn.actor.shared.kernel;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 世界时间快照（{@link SimClock#snapshot(long)} 的返回）。
 *
 * <p><b>为什么把五个字段一起返回</b>：分别调用 {@code gameSecond()} / {@code rate()} 之间有竞态——
 * 时钟推进线程可能刚好在两次调用之间改了速率，于是「秒数 × 速率」算出来的东西谁也不认。
 * 快照是一次读、一起用。</p>
 *
 * <p><b>刻意不含真实时间</b>：真实时间只进日志层（AGENTS.md §8.5.6）。一旦快照里带
 * {@code Instant now}，一定会有人拿它算「真实流逝」，第二个时间源就复活了。</p>
 *
 * <p><b>R4a 补标 {@code @FrozenApi} 的原因</b>：它是内核契约的<b>返回类型</b>，字段形状与
 * {@link SimClock} 的签名同一份约定；R2 时只给接口打了冻结标记，record 漏了。
 * {@code ContractGuardTest} 从「只扫 kernel 接口」扩到「接口 + record」后立即暴露了这个缺口
 * ——这正是把规则扩到数据契约的意义：漏标的东西不会自己冒出来。</p>
 *
 * @param projectId 项目 ID
 * @param gameSecond 游戏秒（权威列 {@code actor_world_clock.last_game_second}）
 * @param gameHour 游戏小时（{@code floorDiv(gameSecond, 3600)}）
 * @param rate 世界速率（1 真实小时 = rate 游戏小时）
 * @param running 该世界是否未暂停
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "R4a 补标：SimClock.snapshot 的返回类型，字段只增不改")
public record ClockSnapshot(
        long projectId,
        long gameSecond,
        long gameHour,
        int rate,
        boolean running) {
}
