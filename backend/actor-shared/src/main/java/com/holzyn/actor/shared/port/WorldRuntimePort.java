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

import com.holzyn.actor.shared.dto.ClockView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界推进运行时契约。
 *
 * <p><b>要解决什么</b>：外部时钟（Unity 上报）必须做三件事——读引擎位置、按上报倍率刷新时钟行、
 * 让引擎从旧位置推进到新位置。这三件事全在 world/agent 的领域里（{@code WorldClockService} +
 * {@code WorldEngine}），而 Unity 通道只该负责「收到上报、校验、调用」。</p>
 *
 * <p><b>为什么不是复用 {@link com.holzyn.actor.shared.kernel.SimClock}</b>：SimClock 是
 * <b>只读</b>时间口径（读当前游戏秒），它刻意不提供「推进世界」这种有副作用的动作——推进要跑
 * 感知/决策/记忆三周期，是一次昂贵的领域事务。把写动作塞进只读时钟，等于让每个读时钟的模块
 * 都能顺手推进世界。</p>
 *
 * <p><b>为什么 {@code advanceTo} 返回 {@code String} 状态</b>：引擎的状态是它自己的词汇
 * （{@code advanced} / {@code unity_clock} / {@code paused}…），且还在长。Unity 侧只做一件事——
 * 把它原样写进日志/回包。枚举化会迫使每次引擎加状态都改契约。</p>
 *
 * <p><b>事务边界</b>：{@code applyRate} 只改内存态（JPA 脏检查），<b>不开新事务</b>——它必须落在
 * 调用方（外部时钟上报）的事务里，否则「改倍率」与「推进世界」会分属两个事务，推进失败时倍率
 * 已经被单独提交（AGENTS §8.1.9：port 实现禁止自己开事务）。{@code advanceTo} 的事务边界在引擎
 * 方法内部（与迁移前一致）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "R3-B3；外部时钟上报驱动的世界推进面（读位置 / 刷倍率 / 推进到目标秒）")
public interface WorldRuntimePort {

    /**
     * 当前引擎位置（游戏秒）。
     *
     * @param projectId 项目 ID
     *
     * @return 引擎推进位置（{@code last_game_second}；无记录按 0）
     */
    long currentGameSecond(long projectId);

    /**
     * 刷新世界时钟倍率（仅当确实变化时才写；脏检查随调用方事务提交）。
     *
     * @param projectId 项目 ID
     *
     * @param rate 倍率（合法区间 1~8760；越界忽略）
     *
     * @return true=倍率确实被改写
     */
    boolean applyRate(long projectId, int rate);

    /**
     * 把世界推进到指定游戏秒（复用引擎 simulate 循环：感知/决策/记忆三周期照常触发）。
     *
     * @param projectId 项目 ID
     *
     * @param targetGameSecond 目标游戏秒
     *
     * @return 引擎状态（{@code advanced} / {@code unity_clock} / {@code paused}…；原样透传）
     */
    String advanceTo(long projectId, long targetGameSecond);

    /**
     * 世界时钟全貌（初始化/看板用的只读快照）。
     *
     * <p><b>为什么并入本端口而不是新开一个 {@code WorldClockViewPort}</b>：时钟的读与推进是同一份
     * 事实的两个面，且都只有 world 能提供；再开一个端口会让「时钟有几条入口」变成需要解释的问题。
     * 只读方法放这里不违反本端口的定位——它叫「运行时」，不只是「推进器」。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 时钟视图（字段可空，见 {@link ClockView}；永不 {@code null}）
     */
    ClockView clockView(long projectId);

    /**
     * 世界时钟全貌（只读；<b>不存在时返回 {@code null}，绝不懒创建</b>）。
     *
     * <p><b>为什么与 {@link #clockView} 并存</b>：两者只差一件事——是否允许「查到就建」。
     * 运维看板要统计「几个项目在跑/停/未初始化」，如果统计动作本身会给每个项目建一行时钟，
     * 那「未初始化」这一档会永远归零（实测口径）。而沙盘干预、Unity 初始化这类
     * 「用户明确要对这个世界动手」的入口，本来就该拿到一行可用时钟。</p>
     *
     * <p>这条不是 {@code clockView} 的便利重载，而是<b>语义相反</b>的一对：
     * 统计/诊断用本方法，控制/初始化用 {@code clockView}。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 时钟视图；无时钟行返回 {@code null}
     */
    ClockView findClockView(long projectId);

    /**
     * 暂停/恢复世界推进（补：冻结类操作需要在取证期间停住世界）。
     *
     * <p><b>为什么带 {@code userId}</b>：暂停/恢复是<b>用户发起的控制动作</b>，既有实现
     * （{@code WorldClockService#updateClock}）要按归属校验项目并记录暂停锚点；而
     * {@link #applyRate} 是机器上报（外部时钟），没有用户上下文。两者语义不同，签名也就不同——
     * 为了「看起来对称」把 userId 去掉，等于把归属校验藏进实现或干脆丢掉。</p>
     *
     * <p><b>为什么返回 boolean</b>：暂停锚点只在<b>状态真的翻转</b>时才允许改写
     * （恢复时要把锚点前移「暂停时长」，重复调用会把世界时间推歪）。返回 false 表示「本来就是
     * 这个状态、什么都没做」，调用方据此判断自己要不要在 finally 里恢复。</p>
     *
     * @param projectId 项目 ID
     *
     * @param userId 归属用户 ID（越权由实现校验）
     *
     * @param paused true=暂停，false=恢复
     *
     * @return true=状态确实被改写；false=原本已是目标状态
     */
    boolean applyPaused(long projectId, long userId, boolean paused);

    /**
     * 直接改写时钟行（沙盘干预的「时间控制」：倍率 / 暂停 / 常驻运行）。
     *
     * <p><b>为什么不是三个方法</b>：这三个字段在干预面板上是同一次提交（用户填完一起保存），
     * 拆成 {@code applyRate} + {@code applyPaused} + 一个 {@code applyRunning} 会让「填了两个字段」
     * 变成两次独立事务，中间失败就留下「倍率改了、暂停没改」的半状态（§5.4 的 T3 正是要防这个）。</p>
     *
     * <p><b>为什么参数可空</b>：{@code null} 表示「这一项不动」。用 0/false 表达「不动」会让
     * 「把倍率设为 0」与「不改倍率」不可区分——倍率 0 在语义上是暂停，但那是另一个字段的事。</p>
     *
     * <p><b>为什么带 {@code userId}</b>：与 {@link #applyPaused} 同源——这是用户发起且校验归属的动作。</p>
     *
     * @param projectId 项目 ID
     *
     * @param userId 归属用户 ID
     *
     * @param rate 倍率（可空=不改）
     *
     * @param paused 暂停（可空=不改）
     *
     * @param worldRunning 常驻运行（可空=不改）
     *
     * @return 改写后的时钟视图（永不 {@code null}）
     */
    ClockView applyClock(long projectId, long userId, Integer rate, Boolean paused, Integer worldRunning);

    /**
     * 游戏小时 → 项目世界时间文本（补；事件流展示口径）。
     *
     * <p><b>为什么这一条必须在契约里</b>：时间文本不是「随便格式化一下」——它要用项目的<b>纪年名</b>
     * （{@code calendarName}，世界设定的一部分）和世界历法换算（年/月/日/时/分）。沙盘 SSE 的
     * {@code scene:event} 要把它随事件一起下发，而这份换算法只有 world 有。让 map 自己格式化，
     * 就会长出第二套历法口径（同一个事件在沙盘流与事件查询端点显示两个日期）。</p>
     *
     * <p><b>为什么参数是 {@code gameHour} 而不是游戏秒</b>：事件表只存 {@code game_hour}（R2 口径：
     * 不另设秒级列），调用方拿到的事件快照里也只有这一列。传秒会迫使调用方自己乘 3600，
     * 那是把 world 的存储口径漏给消费方。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 游戏小时数（可空）
     *
     * @return 世界时间文本（如「世界历 0003年05月12日 14时00分」）；{@code gameHour} 为空返回 {@code null}
     */
    String gameTimeTextOf(long projectId, Long gameHour);

    /**
     * 把世界时间对齐到指定游戏秒（初始化/导入后「从某年某月某日开局」）。
     *
     * <p><b>为什么不能复用 {@link #advanceTo}</b>：推进是「跑一遍三周期、时间往前走」，
     * 对齐是「直接落锚点、不跑任何周期」——开局时角色还没播种，跑周期只会产生空事件。
     * 两者在生产上都真实存在，合成一个方法就必须带一个「跑不跑周期」的布尔开关。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 目标游戏秒（自纪元起）
     *
     * @return 对齐后的时钟视图（永不 {@code null}）
     */
    ClockView alignTo(long projectId, long gameSecond);

    /**
     * 快进世界时间（调试/评测/成长阶段：「推进 N 天」）。
     *
     * <p><b>为什么参数是四个增量而不是一个目标秒</b>：调用方给的是人类口语的「三天后」
     * 「两小时后」，换算成秒需要历法（一个月几天由世界历法决定），这个知识只在 world。
     * 让调用方自己乘 86400 会在「按世界历法月长推进」时算错。</p>
     *
     * @param projectId 项目 ID
     *
     * @param targetGameSecond 绝对目标秒（优先；可空）
     *
     * @param plusGameMinutes 追加分钟（可空）
     *
     * @param plusGameHours 追加减小时（可空）
     *
     * @param plusGameDays 追加天数（可空）
     *
     * @return 快进后的时钟视图（永不 {@code null}）
     */
    ClockView fastForward(long projectId, Long targetGameSecond, Long plusGameMinutes,
                          Long plusGameHours, Long plusGameDays);

    /**
     * 把引擎回补基准锚到「现在」（实时决策开启时防止补齐一整天）。
     *
     * <p><b>为什么是写动作</b>：它改的是 {@code last_sim_time} 基准列，不改游戏内时间；
     * 语义是「从现在开始算，不追讨历史」。放在只读时钟端口会让读方顺手改锚点。</p>
     *
     * @param projectId 项目 ID
     */
    void anchorEngineToNow(long projectId);

    // ==================== 引擎推进账目（剩余次批：WorldEngine 的时钟读写收口） ====================

    /**
     * 取时钟行（<b>无则懒创建</b>），返回视图。
     *
     * <p><b>与 {@link #findClockView} 的区别就是「懒创建」</b>：推进引擎每轮都要拿到可写的时钟行
     * （缺行意味着这个世界从未初始化过时钟，必须补一行才能推进）；而调试/展示类读取必须区分
     * 「没有时钟」与「时钟在 0 秒」，否则会把未初始化的世界显示成第 0 天。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 时钟视图（永不 {@code null}；缺行时已创建并落库）
     */
    ClockView requireClockView(long projectId);

    /**
     * 窄列更新：只刷新引擎生产者锚点 {@code last_engine_run_at}。
     *
     * <p><b>为什么必须是窄列更新</b>：整实体 {@code save} 会把 rate/paused/锚点等配置列按
     * <b>事务开始时的快照</b>回写，与配置侧并发写入互相覆盖（实测 rate 被打回旧值、日历投影偏移）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param at 新的生产者锚点（真实时刻）
     */
    void updateEngineBase(long projectId, java.time.LocalDateTime at);

    /**
     * 窄列更新：把队列前沿 {@code authorized_target_second} 与生产者锚点一起推进。
     *
     * @param projectId 项目 ID
     *
     * @param frontierSecond 队列前沿（游戏秒）
     *
     * @param at 新的生产者锚点（真实时刻）
     */
    void updateEngineFrontier(long projectId, long frontierSecond, java.time.LocalDateTime at);

    /**
     * 窄列更新：推进位置 + 队列前沿 + 丢弃秒数 + 摘要（引擎每次真正推进后的唯一落库点）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 新的引擎位置（游戏秒）
     *
     * @param gameHour 新的引擎位置（游戏小时）
     *
     * @param at 新的生产者锚点（真实时刻）
     *
     * @param frontierSecond 队列前沿（游戏秒）
     *
     * @param droppedGameSeconds 本轮丢弃的游戏秒（预算耗尽等）
     *
     * @param summary 推进摘要（可空）
     */
    void updateEnginePosition(long projectId, long gameSecond, long gameHour, java.time.LocalDateTime at,
                              long frontierSecond, long droppedGameSeconds, String summary);

    // ==================== 异步任务排空（D41：关库前的必要一步） ====================

    /**
     * 等待世界侧的异步任务排空（宏观日/旬/月 tick 等）。
     *
     * <p><b>为什么这条必须在契约里</b>：世界库是<b>按存档</b>打开和关闭的（{@code WorldSessionService}），
     * 而宏观 tick 是在虚拟线程里异步跑的。关闭世界时若还有 tick 在途，它持有的连接会指向一个
     * 已经 {@code SHUTDOWN COMPACT} 的库——实测日志签名
     * {@code Could not prepare statement … Schema "wld" not found}（D41），与更早的 D22 残余同源。
     * 关库方（存档模块）看不见 {@code MacroScheduler}，必须通过契约问「你忙完了吗」。</p>
     *
     * <p><b>为什么参数是超时而不是「无限等」</b>：关世界不能因为一个卡死的 AI 调用而永远挂住——
     * 调用方需要拿回控制权并如实告知「没排空就关了」。注意本方法<b>不抛异常</b>：
     * 排空失败只是一种状态，关库流程要照常走完（世界已经关掉比日志干净更重要）。</p>
     *
     * <p><b>为什么不开事务</b>：纯等待，没有任何写动作（AGENTS §8.1.9：port 实现禁止自己开事务）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param timeoutMs 最大等待毫秒（≤0 视为不等待，只报当前是否空闲）
     *
     * @return true=已排空；false=超时仍有在途任务
     */
    boolean awaitAsyncIdle(long projectId, long timeoutMs);
}
