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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.dto.WorldClockDTO;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.service.MacroScheduler;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import com.holzyn.actor.shared.dto.world.ClockView;
import com.holzyn.actor.shared.port.world.WorldAdvancePort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;

/**
 * 世界推进运行时段口的实现（起源； 剩余次批整体迁入世界构件）。
 *
 * <p><b>为什么搬进世界构件</b>：时钟行是本构件的表，读/写/懒创建都是本构件的服务；
 * 唯一的外域动作是 {@code advanceTo}（跑一遍推进引擎）。把它留在 legacy 会让
 * 「world 的运行时端口实现住在 agent 域」这条入边永久存在——正好是本轮要清零的东西。</p>
 *
 * <p><b>为什么引擎走 {@link WorldAdvancePort} 而不是直接注入 {@code WorldEngine}</b>：
 * 引擎横跨 npc/growth/agent 三域， 之后才可能整体收口；本构件只能通过契约看见它。
 * 端口实现由 legacy 的 {@code WorldAdvancePortAdapter} 提供，缺席时 {@code advanceTo}
 * 退化为 {@code skipped}（极简部署没有引擎，绝不能因此把 500 抛给客户端）。</p>
 *
 * <p><b>为什么「读位置」与「刷倍率」都从 {@code requireClock} 取同一行</b>：外部时钟上报的
 * 三步（读位置 → 刷倍率 → 推进）必须看到<b>同一个持久化上下文里的同一行</b>。分成两次独立查询
 * 在同一事务里其实是同一实体（一级缓存），但跨适配器调用时若中间经过不同事务，就会读到旧值。
 * 这里保持 legacy 的调用形状：每次方法各自 {@code requireClock}，由调用方事务保证一致性。</p>
 *
 * <p><b>为什么倍率区间校验留在适配器</b>：{@code 1~8760} 是时钟列本身的约束（与既有校验一致），
 * 不是 Unity 的知识。放调用方，第二个上报方（未来的桌面端/其它客户端）就得再写一遍。</p>
 */
public class WorldRuntimePortAdapter implements WorldRuntimePort {

    /** 世界时钟服务（权威源：{@code actor_world_clock}） */
    private final WorldClockService worldClockService;

    /**
     * 世界推进引擎端口（按需取，不在构造期取）。
     *
     * <p>引擎的构造链会绕回 npc 状态服务 → 地图端口（移动/空间/沙盘）→ 本端口。构造期取实例
     * 就等于把「地图插件 ↔ 世界引擎」钉成一条硬环，真实启动报
     * 「Requested bean is currently in creation」。本端口只有 {@link #advanceTo} 用引擎，
     * 推迟到调用时取即可——装配期少一条回边，运行期语义完全不变。</p>
     */
    private final ObjectProvider<WorldAdvancePort> worldAdvancePortProvider;

    /**
     * 宏观调度器（按需取；只用于关库前排空在途 tick，D41）。
     *
     * <p>可空：单测与极简部署没有它，此时 {@code awaitAsyncIdle} 直接返回 true
     * （「没有在途任务」比「无法判断」更接近事实——没有调度器就没有异步 tick）。</p>
     */
    private final ObjectProvider<MacroScheduler> macroSchedulerProvider;

    /**
     * 世界引擎（按需取；D41 关库前等它的两个异步池排空）。
     *
     * <p><b>必须按需取</b>：{@code WorldEngine} 的构造器注入 {@code WorldRuntimePort}——即本适配器，
     * 构造期取值就是一条硬环（实测会报「Requested bean is currently in creation」）。
     * 排空只在关库时发生一次，那时容器早已就绪。</p>
     */
    private final ObjectProvider<com.holzyn.actor.domain.world.engine.WorldEngine> worldEngineProvider;

    /**
     * 构造器。
     *
     * @param worldClockService 世界时钟服务
     *
     * @param worldAdvancePortProvider 世界推进引擎端口（按需取；缺席时推进退化为 skipped）
     */
    public WorldRuntimePortAdapter(WorldClockService worldClockService,
                                   ObjectProvider<WorldAdvancePort> worldAdvancePortProvider) {
        this(worldClockService, worldAdvancePortProvider, null, null);
    }

    /**
     * 构造器（D41：可选接入宏观 tick 排出能力 + 引擎异步池排空能力）。
     *
     * <p><b>为什么要 {@code ObjectProvider}</b>：{@code MacroScheduler} 的依赖链（宏观状态/事件/模板）
     * 会在装配早期被拖起来，{@code WorldEngine} 更是直接依赖本端口——硬依赖就是两条构造期回边。
     * 只在关库时取一次实例，运行期语义不变。</p>
     *
     * @param worldClockService 世界时钟服务
     *
     * @param worldAdvancePortProvider 世界推进引擎端口（按需取；缺席时推进退化为 skipped）
     *
     * @param macroSchedulerProvider 宏观调度器（按需取；缺席时视为没有在途 tick）
     *
     * @param worldEngineProvider 世界引擎（按需取；缺席时视为没有在途扇出/跨日任务）
     */
    public WorldRuntimePortAdapter(WorldClockService worldClockService,
                                   ObjectProvider<WorldAdvancePort> worldAdvancePortProvider,
                                   ObjectProvider<MacroScheduler> macroSchedulerProvider,
                                   ObjectProvider<com.holzyn.actor.domain.world.engine.WorldEngine> worldEngineProvider) {
        this.worldClockService = worldClockService;
        this.worldAdvancePortProvider = worldAdvancePortProvider;
        this.macroSchedulerProvider = macroSchedulerProvider;
        this.worldEngineProvider = worldEngineProvider;
    }

    @Override
    public long currentGameSecond(long projectId) {
        ActorWorldClock clock = worldClockService.requireClock(projectId);
        return clock.getLastGameSecond() == null ? 0L : clock.getLastGameSecond();
    }

    @Override
    public boolean applyRate(long projectId, int rate) {
        if (rate <= 0 || rate > 8760) {
            return false;
        }
        ActorWorldClock clock = worldClockService.requireClock(projectId);
        Integer current = clock.getRate();
        if (current != null && current == rate) {
            return false;
        }
        clock.setRate(rate);
        return true;
    }

    @Override
    public String advanceTo(long projectId, long targetGameSecond) {
        WorldAdvancePort engine = worldAdvancePortProvider.getIfAvailable();
        if (engine == null) {
            // 引擎未装配（极简部署）：推进退化为「跳过了」，绝不因缺一个引擎抛异常给客户端
            return "skipped";
        }
        return engine.advanceProjectTo(projectId, targetGameSecond);
    }

    @Override
    public ClockView clockView(long projectId) {
        // 无时钟行时 requireClock 会懒创建（与 legacy 的 /sandbox/intervene/clock 同口径），
        // 因此这里不需要「查不到就返回空视图」的分支——空视图会让客户端把「第 0 秒」当真。
        return toClockView(worldClockService.requireClockView(projectId));
    }

    @Override
    public ClockView findClockView(long projectId) {
        WorldClockVO vo = worldClockService.findClockView(projectId);
        return vo == null ? null : toClockView(vo);
    }

    @Override
    public ClockView requireClockView(long projectId) {
        return toClockView(worldClockService.requireClockView(projectId));
    }

    /**
     * 一次性改写时钟行的三列（倍率 / 暂停 / 常驻运行）。
     *
     * <p><b>为什么直接透传可空参数</b>：{@code WorldClockDTO} 的「{@code null}=不动」语义与契约一致，
     * 这里不再做「默认值填充」——补默认值会把「没提交这一项」变成「显式设为 0/false」，
     * 与干预面板「只改填了的字段」冲突。</p>
     */
    @Override
    public ClockView applyClock(long projectId, long userId, Integer rate, Boolean paused, Integer worldRunning) {
        WorldClockVO vo = worldClockService.updateClock(projectId, userId,
                new WorldClockDTO(rate, paused, worldRunning, null, null));
        return toClockView(vo);
    }

    /**
     * 暂停/恢复世界推进。
     *
     * <p><b>为什么先比状态再调 {@code updateClock}</b>：{@code updateClock} 的暂停语义带锚点搬迁
     * （恢复时把 {@code world_start_at} 前移「暂停时长」、并重置引擎回补基准）。重复调用同一个目标态
     * 虽然被实现判成「无变化」，但每调一次都要过一次归属校验 + 懒建时钟行；更关键的是
     * <b>返回值语义</b>：调用方（冻结操作）必须知道「这次是不是我暂停的」，只有我暂停的才该由我恢复。</p>
     */
    @Override
    public boolean applyPaused(long projectId, long userId, boolean paused) {
        ActorWorldClock clock = worldClockService.requireClock(projectId);
        boolean wasPaused = clock.getPaused() != null && clock.getPaused() == 1;
        if (wasPaused == paused) {
            return false;
        }
        worldClockService.updateClock(projectId, userId, new WorldClockDTO(null, paused, null, null, null));
        return true;
    }

    @Override
    public String gameTimeTextOf(long projectId, Long gameHour) {
        return worldClockService.gameTimeTextOf(projectId, gameHour);
    }

    @Override
    public ClockView alignTo(long projectId, long gameSecond) {
        return toClockView(worldClockService.alignWorldTimeSeconds(projectId, gameSecond));
    }

    @Override
    public ClockView fastForward(long projectId, Long targetGameSecond, Long plusGameMinutes,
                                 Long plusGameHours, Long plusGameDays) {
        return toClockView(worldClockService.fastForward(projectId, targetGameSecond,
                plusGameMinutes, plusGameHours, plusGameDays));
    }

    @Override
    public void anchorEngineToNow(long projectId) {
        worldClockService.anchorEngineToNow(projectId);
    }

    @Override
    public void updateEngineBase(long projectId, LocalDateTime at) {
        worldClockService.updateEngineBase(projectId, at);
    }

    @Override
    public void updateEngineFrontier(long projectId, long frontierSecond, LocalDateTime at) {
        worldClockService.updateEngineFrontier(projectId, frontierSecond, at);
    }

    @Override
    public void updateEnginePosition(long projectId, long gameSecond, long gameHour, LocalDateTime at,
                                     long frontierSecond, long droppedGameSeconds, String summary) {
        worldClockService.updateEnginePosition(projectId, gameSecond, gameHour, at,
                frontierSecond, droppedGameSeconds, summary);
    }

    /**
     * 等待宏观 tick 排空（D41）。
     *
     * <p>关库前调用：{@code close} 会 {@code SHUTDOWN COMPACT} 并释放连接池，而在途的宏观 tick
     * 还在用这个池查 {@code wld.*} 表——实测日志 {@code Schema "wld" not found}，正是这个竞态。
     * 没有调度器（单测/极简装配）时返回 true：没有异步 tick 就没有在途任务。</p>
     *
     * @param projectId 项目 ID
     *
     * @param timeoutMs 最大等待毫秒
     *
     * @return true=已排空
     */
    @Override
    public boolean awaitAsyncIdle(long projectId, long timeoutMs) {
        boolean macroIdle = true;
        if (macroSchedulerProvider != null) {
            MacroScheduler scheduler = macroSchedulerProvider.getIfAvailable();
            if (scheduler != null) {
                scheduler.awaitIdle(timeoutMs);
                macroIdle = scheduler.inFlightCount() <= 0;
            }
        }
        // 引擎侧还有两个异步出口（角色决策扇出 / 跨日任务），它们同样读写世界库。
        // 实测关世界后 world-dispatch-* 仍在查 wld.* 并刷出 Schema "wld" not found。
        boolean engineIdle = true;
        if (worldEngineProvider != null) {
            com.holzyn.actor.domain.world.engine.WorldEngine engine = worldEngineProvider.getIfAvailable();
            if (engine != null) {
                engineIdle = engine.awaitAsyncIdle(Math.max(0L, timeoutMs));
            }
        }
        return macroIdle && engineIdle;
    }

    /**
     * 时钟 VO → 契约投影（{@code clockView} 与 {@code applyClock} 共用一份列序）。
     *
     * @param vo 时钟 VO
     *
     * @return 契约投影
     */
    private static ClockView toClockView(WorldClockVO vo) {
        return new ClockView(vo.getRate(), vo.getPaused(), vo.getWorldRunning(),
                vo.getLastGameSecond(), vo.getEngineGameSecond(), vo.getDay(), vo.getGameHour(),
                vo.getGameTimeText(), vo.getGameMinute(), vo.getGameDayMinute(), vo.getRefRealTime(),
                vo.getEngineRefRealTime(), vo.getEngineTickGameSeconds(),
                vo.getLastGameHour(), vo.getPeriodText(), vo.getLastSimTime(),
                vo.getLastEngineRunAt(), vo.getLastSummary(),
                vo.getWorldStartAt(), vo.getWorldStartGameHour(),
                vo.getAuthorizedTargetSecond(), vo.getDroppedGameSeconds());
    }
}
