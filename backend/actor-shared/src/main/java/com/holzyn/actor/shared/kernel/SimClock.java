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


import java.time.LocalDateTime;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界时间只读契约（设计文档 §5.1 P07 / §6.2）。
 *
 * <p><b>唯一权威</b>：{@code actor_world_clock.last_game_second}。「任何模块自己算时间」从此只允许
 * 通过本契约——这是把「两个时间源」（引擎位置 vs 真实流逝 × 速率）收敛成一个的唯一手段。</p>
 *
 * <p><b>为什么每个方法都带 projectId</b>：设计文档 §6.2 的示意签名是无参的 {@code gameSecond()}，
 * 那是单世界假设。本仓是多世界（一个进程装多个 projectId，各自一份时钟），无参签名只能靠
 * 「每个世界一个 Bean」实现——Spring 里等于给每个调用点塞一个作用域代理，测试与装配都会变脆。
 * 因此签名取「一个 Bean + projectId 参数」，与现状 1,000+ 处调用点一一对应，R3 迁移零适配成本。</p>
 *
 * <p><b>为什么读不到就抛，而不是返回 null / 0</b>：现状 {@code WorldClockService.currentGameHour()}
 * 读失败返回 {@code null}，调用点各写各的兜底（{@code now}、{@code 0}、上一条缓存），
 * 这就是「同一决策链里一半组件看引擎时钟、一半看流动时钟」的成因。契约层若继续允许静默空值，
 * 等于把已知的历史缺陷固化下来；返回 {@code 0} 更糟——0 是纪元起点，会被当成「世界刚开服」。
 * 调用点若确实需要「世界不存在也能跑」，必须在自己的边界显式 {@code try/catch} 并记录降级原因。</p>
 *
 * @see ClockSnapshot
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "只读包装 WorldClockService；R3（B5）后各模块只允许注入本契约，不得注入 WorldClockService")
public interface SimClock {

    /**
     * 当前世界时间的完整快照（诊断、断言、事件信封用）。
     *
     * @param projectId 项目 ID
     *
     * @return 快照（永不返回 {@code null}）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    ClockSnapshot snapshot(long projectId);

    /**
     * 当前游戏秒（引擎推进位置，权威列 {@code last_game_second}）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏秒（纪元起算，≥ 0）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    long gameSecond(long projectId);

    /**
     * 当前游戏小时（{@code floorDiv(gameSecond, 3600)}，与 {@link #gameSecond} 同源）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏小时（纪元起算，≥ 0）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    long gameHour(long projectId);

    /**
     * 把「真实时刻」换算成游戏秒（补：记忆 staleness 判定用）。
     *
     * <p><b>口径</b>：以「此刻真实时刻 ↔ 此刻权威世界时间」为基准点反推
     * （{@code gameSecondAt = gameSecond − (now − realTime) × rate}，负数收敛到 0，未来时刻返回当前位置）。
     * 为什么不用「锚点 × 速率」纯推算：那样与世界是否真的在运行无关，世界静止期间它继续虚跑，
     * 时间线会与引擎位置无限偏离（历史事故：恢复基线后相差约 120 游戏日）。</p>
     *
     * <p><b>为什么参数不可空</b>：legacy {@code gameSecondAt(projectId, null)} 返回 {@code null}，
     * 调用方于是把「没有时间戳」和「时钟读不到」混成同一个空值。契约要求调用方先判自己的数据是否为空，
     * 时钟这一层只对「世界时钟读不到」负责。</p>
     *
     * @param projectId 项目 ID
     *
     * @param realTime 真实时刻（非空）
     *
     * @return 该时刻对应的游戏秒（≥ 0）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    long gameSecondAt(long projectId, LocalDateTime realTime);

    /**
     * 把「真实时刻」换算成游戏小时（{@code gameSecondAt / 3600}，与 {@link #gameHour} 同源）。
     *
     * <p>单独成一个方法而不是让调用方自己除：记忆侧 6 处 staleness 判定都按游戏小时比较天数差，
     * 除法散在各处就会出现「整除方向不一致」的一天偏差（旧代码统一是截断除法，此处照搬）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param realTime 真实时刻（非空）
     *
     * @return 该时刻对应的游戏小时（≥ 0）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    long gameHourAt(long projectId, LocalDateTime realTime);

    /**
     * 游戏小时 → 项目世界历文本（到分，如「世界历 0003年05月12日 14时00分」）。
     *
     * <p><b>为什么参数是游戏小时而不是 {@code LocalDateTime}</b>：文本是「世界历」的渲染，
     * 与真实时刻无关；把换算（{@link #gameHourAt}）和渲染（本方法）拆开，调用方才能先把换算失败
     * 降级掉、再决定要不要渲染。</p>
     *
     * <p><b>为什么是 hour 而不是 second</b>：与 legacy {@code gameTimeTextOf(projectId, gameHour)}
     * 严格同口径（先 {@code ×3600} 再截到分）。若允许传秒，记忆链里那些「只有游戏小时」的调用点
     * 就得自己乘 3600，乘错一档是 1000 倍偏差且不报错。单位写进方法名是为了不让这类错误发生。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 游戏小时（纪元起算）
     *
     * @return 世界历文本（永远非空：历法名缺失时回落「世界历」）
     *
     * @throws WorldClockUnavailableException 该世界的历法配置读取失败
     */
    String gameTimeTextOfHour(long projectId, long gameHour);

    /**
     * 世界速率：1 真实小时对应的游戏小时数（{@code actor_world_clock.rate}，默认 24）。
     *
     * <p><b>为什么是 {@code int} 而不是设计文档示意的 {@code double}</b>：速率是数据库里的整数倍率
     * （24 = 一天一小时，1 = 实时），时间换算 {@code ΔgameSecond = ΔrealSecond × rate} 必须是整数运算；
     * 浮点只会让「1 游戏秒」出现小数，再被四舍五入吃掉——世界时间不允许有累积误差。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 速率（≥ 1）
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    int rate(long projectId);

    /**
     * 世界是否正在推进（{@code paused == 0}）。
     *
     * <p><b>不含全局总开关</b>：{@code holzyn.actor.world.sim-enabled=false} 是「整个进程不跑模拟」的
     * 运维开关，不是某个世界的状态；把它混进来会让「世界暂停」与「模拟被运维关掉」无法区分。
     * 需要判断「现在能不能推进一步」的调用方应同时看 {@code running()} 与自己的推进开关。</p>
     *
     * @param projectId 项目 ID
     *
     * @return true 表示该世界未暂停
     *
     * @throws WorldClockUnavailableException 该世界没有时钟行或读取失败
     */
    boolean running(long projectId);
}
