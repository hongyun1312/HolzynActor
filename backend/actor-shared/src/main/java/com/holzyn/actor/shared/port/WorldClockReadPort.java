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


import java.time.LocalDateTime;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界时钟<b>只读视图</b>的过渡端口（剩余次批；R7 删除）。
 *
 * <p><b>它解决什么问题</b>：世界域收尾前，51 个 legacy 服务直接 import
 * {@code domain.world.service.WorldClockService} 读时间——这让「agent/growth/item/project」
 * 等 6 个模块为了读一个秒数把世界域的服务类钉进编译期依赖。本端口把这些读法原样搬到
 * {@code shared}，世界域只保留一个实现类。</p>
 *
 * <p><b>为什么方法名与 legacy 一模一样、还返回可空</b>：这 51 个调用点里有一半靠
 * 「读不到返回 {@code null}」做降级（上下文注入、调试页、初始化进度）。换成
 * {@link com.holzyn.actor.shared.kernel.SimClock} 的「读不到就抛」会在世界尚未装配完成时
 * 把「跳过这一段」变成「整条链路 500」。因此本端口<b>逐字保留</b>旧签名与可空语义，
 * 迁移零行为变化；新代码一律用 {@code SimClock}（它是唯一权威口径，且强制调用方处理不可用）。</p>
 *
 * <p><b>为什么不是第二个时间源</b>：实现只有一个（{@code WorldClockService}），读的也只有一个列
 * （{@code actor_world_clock.last_game_second}）。本端口不引入任何新的换算、缓存或时钟，
 * 因此不构成 AGENTS §8.1.10 说的「两个时间源」——它只是同一个权威的<b>可空视图</b>。</p>
 *
 * <p><b>删除计划（R7）</b>：legacy 删空后本端口没有消费方，随 {@code actor-legacy} 一起删除；
 * 在那之前，新增代码禁止使用本端口（{@code SimClock} 是唯一入口），
 * 每次改动只需保证本端口不新增方法。</p>
 *
 * <p><b>事务与异常</b>：只读、不开事务；实现内部吞掉读库异常并返回 {@code null}
 * （与 legacy 同口径），调用方自行决定降级。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "过渡别名端口：legacy 51 处时间读取的收口，签名/可空语义与 WorldClockService 一致；R7 删除，新代码只用 SimClock")
public interface WorldClockReadPort {

    /**
     * 当前游戏小时（= 引擎推进位置 {@code floorDiv(last_game_second, 3600)}）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏小时；读不到返回 {@code null}
     */
    Long currentGameHour(Long projectId);

    /**
     * 当前引擎推进位置（小时）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏小时；读不到返回 {@code null}
     */
    Long currentEngineGameHour(Long projectId);

    /**
     * 当前引擎推进位置（秒，权威列 {@code last_game_second}）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏秒；读不到返回 {@code null}
     */
    Long currentEngineGameSecond(Long projectId);

    /**
     * 真实时刻 → 游戏秒（以引擎位置为基准点反推；见 {@code WorldClockService#gameSecondAt}）。
     *
     * @param projectId 项目 ID
     *
     * @param at 真实时刻（可空）
     *
     * @return 游戏秒；无法换算返回 {@code null}
     */
    Long gameSecondAt(Long projectId, LocalDateTime at);

    /**
     * 真实时刻 → 游戏小时。
     *
     * @param projectId 项目 ID
     *
     * @param at 真实时刻（可空）
     *
     * @return 游戏小时；无法换算返回 {@code null}
     */
    Long gameHourAt(Long projectId, LocalDateTime at);

    /**
     * 游戏小时 → 世界历文本（到分）。
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 游戏小时（可空）
     *
     * @return 世界历文本；入参/历法不可用返回 {@code null}
     */
    String gameTimeTextOf(Long projectId, Long gameHour);

    /**
     * 世界速率（1 真实小时 = rate 游戏小时；不做懒创建）。
     *
     * @param projectId 项目 ID
     *
     * @return 速率；无时钟行返回 {@code null}
     */
    Integer rateOf(Long projectId);
}
