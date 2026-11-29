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

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.kernel.ClockSnapshot;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * {@link SimClock} 的过渡期适配器：把 {@code actor_world_clock} 这一行读成契约快照（设计文档 §6.3 R2）。
 *
 * <p><b>为什么不用 {@code WorldClockService.currentGameHour()} / {@code rateOf()}</b>：
 * 那两个方法「读失败返回 null」，而契约要求「读不到就抛」。更关键的是它们各自读一次库：
 * 先取秒、再取速率，中间可能被推进线程插一脚（速率刚被配置接口改掉），
 * 于是快照里 {@code gameSecond} 和 {@code rate} 属于两个不同的瞬间。
 * 本适配器<b>一次查询、一次组装</b>，快照内部自洽。</p>
 *
 * <p><b>为什么不用 {@code requireClock()}</b>：它会懒创建时钟行（还带 {@code @Transactional}）。
 * 一个只读契约如果顺手建行，就成了「读接口有写副作用」——R3 之后任何模块读一次时间都可能
 * 在别的世界里造出一个时钟，排查起来是灾难。这里只读，没有行就抛。</p>
 *
 * <p><b>为什么适配器直接碰 Repository</b>：适配器的职责就是「把存储细节翻译成契约」。
 * 真正的禁区是让 <b>消费者</b>碰实体与仓储；适配器是唯一允许看两边的地方。
 * B5 迁移世界模块时，它随 {@code WorldClockService} 一起进入 {@code actor-module-world}
 * 的 {@code plugin} 层，那时仓储本来就属于那个模块。</p>
 */
@Component
public class WorldClockSimClockAdapter implements SimClock {

    private static final long SECONDS_PER_HOUR = 3600L;

    private final ActorWorldClockRepository clockRepository;
    private final WorldClockService worldClockService;

    /**
     * 构造。
     *
     * @param clockRepository 世界时钟仓储（只读使用）
     *
     * @param worldClockService 世界时钟服务（仅借用 {@code calendarNameOf} 这一条「历法名」口径）
     */
    public WorldClockSimClockAdapter(ActorWorldClockRepository clockRepository, WorldClockService worldClockService) {
        this.clockRepository = clockRepository;
        this.worldClockService = worldClockService;
    }

    @Override
    public ClockSnapshot snapshot(long projectId) {
        ActorWorldClock clock;
        try {
            clock = clockRepository.findByProjectId(projectId).orElse(null);
        } catch (RuntimeException e) {
            throw new WorldClockUnavailableException(projectId, "读取 actor_world_clock 失败：" + e.getMessage(), e);
        }
        if (clock == null) {
            throw new WorldClockUnavailableException(projectId, "该世界没有时钟行", null);
        }
        long gameSecond = resolveGameSecond(projectId, clock);
        return new ClockSnapshot(
                projectId,
                gameSecond,
                Math.floorDiv(gameSecond, SECONDS_PER_HOUR),
                WorldClockService.normalizeRate(clock.getRate()),
                isRunning(clock));
    }

    @Override
    public long gameSecond(long projectId) {
        return snapshot(projectId).gameSecond();
    }

    @Override
    public long gameHour(long projectId) {
        return snapshot(projectId).gameHour();
    }

    @Override
    public int rate(long projectId) {
        return snapshot(projectId).rate();
    }

    @Override
    public boolean running(long projectId) {
        return snapshot(projectId).running();
    }

    /**
     * {@inheritDoc}
     *
     * <p><b>只读</b>：沿用与 {@link #snapshot} 相同的单次查询，不调 {@code requireClock()}——
     * 那条路径会懒创建时钟行，把「查一个历史时刻的时间」变成写库。</p>
     *
     * <p><b>与 legacy 逐字同口径</b>：{@code elapsed <= 0} 直接返回引擎位置，
     * {@code rate} 走 {@link WorldClockService#normalizeRate}，乘积后 clamp 到 0。
     * 这三条只要有一条不同口径，「同一时刻」在 staleness 判定与提示词里就会差一天。</p>
     */
    @Override
    public long gameSecondAt(long projectId, LocalDateTime realTime) {
        if (realTime == null) {
            throw new IllegalArgumentException("realTime 不可空：调用方应先判自己的时间戳，而不是把空值当成「时钟读不到」");
        }
        ActorWorldClock clock;
        try {
            clock = clockRepository.findByProjectId(projectId).orElse(null);
        } catch (RuntimeException e) {
            throw new WorldClockUnavailableException(projectId, "读取 actor_world_clock 失败：" + e.getMessage(), e);
        }
        if (clock == null) {
            throw new WorldClockUnavailableException(projectId, "该世界没有时钟行", null);
        }
        long engine = resolveGameSecond(projectId, clock);
        long elapsed = Duration.between(realTime, LocalDateTime.now()).getSeconds();
        if (elapsed <= 0) {
            return engine;
        }
        int rate = Math.max(0, WorldClockService.normalizeRate(clock.getRate()));
        return Math.max(0L, engine - elapsed * rate);
    }

    @Override
    public long gameHourAt(long projectId, LocalDateTime realTime) {
        return gameSecondAt(projectId, realTime) / SECONDS_PER_HOUR;
    }

    @Override
    public String gameTimeTextOfHour(long projectId, long gameHour) {
        String calendar;
        try {
            calendar = worldClockService.calendarNameOf(projectId);
        } catch (RuntimeException e) {
            throw new WorldClockUnavailableException(projectId, "读取世界历法名失败：" + e.getMessage(), e);
        }
        // 与 legacy gameTimeTextOf 完全一致：先把小时还原成秒，再截到分
        return WorldClockService.formatWorldTimeMinute(gameHour * SECONDS_PER_HOUR, calendar);
    }

    /**
     * 权威游戏秒：优先 {@code last_game_second}，为空时按 {@code last_game_hour × 3600} 派生。
     *
     * <p>与 {@code WorldClockService.requireClock()} 的惰性初始化口径一致（存量行该列可能为 NULL），
     * 区别是本适配器<b>不把补算结果写回库</b>——只读契约不承担迁移责任。</p>
     */
    private long resolveGameSecond(long projectId, ActorWorldClock clock) {
        Long lastGameSecond = clock.getLastGameSecond();
        if (lastGameSecond != null) {
            if (lastGameSecond < 0) {
                throw new WorldClockUnavailableException(projectId,
                        "last_game_second 为负：" + lastGameSecond, null);
            }
            return lastGameSecond;
        }
        Long lastGameHour = clock.getLastGameHour();
        if (lastGameHour == null) {
            throw new WorldClockUnavailableException(projectId,
                    "last_game_second 与 last_game_hour 同时为空，无法确定世界时间", null);
        }
        if (lastGameHour < 0) {
            throw new WorldClockUnavailableException(projectId,
                    "last_game_hour 为负：" + lastGameHour, null);
        }
        return lastGameHour * SECONDS_PER_HOUR;
    }

    /** 该世界是否未暂停（{@code paused} 为 NULL 视为未暂停，与前端/推进任务的判定一致）。 */
    private boolean isRunning(ActorWorldClock clock) {
        return clock.getPaused() == null || clock.getPaused() == 0;
    }
}
