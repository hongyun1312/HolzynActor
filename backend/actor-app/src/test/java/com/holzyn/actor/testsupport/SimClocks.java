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

package com.holzyn.actor.testsupport;

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.kernel.ClockSnapshot;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import com.holzyn.actor.shared.util.WorldTimeText;

import java.time.LocalDateTime;

/**
 * 测试专用：把「世界时钟服务 mock」转成 {@link SimClock}（剩余次批）。
 *
 * <p><b>为什么需要它</b>：世界域收尾把 51 个 legacy 服务的时间依赖从
 * {@code WorldClockService}（世界域实体）改成了 {@link SimClock}（契约）。这些服务的单测原本
 * {@code mock(WorldClockService.class)} 并按旧方法名打桩——改名会一次性破坏 51 个测试类。
 * 本适配器把 {@code SimClock} 的 8 个方法<b>一对一映射回旧方法名</b>，于是测试只需把
 * 「构造参数」换成 {@code SimClocks.of(worldClockService)}，所有既有打桩继续生效。</p>
 *
 * <p><b>为什么 {@code gameHour} 带回退</b>：测试有两种打桩习惯——按秒（40 处
 * {@code currentEngineGameSecond}）或按小时（20 处 {@code currentGameHour}）。生产实现里
 * 两者同源（{@code floorDiv(last_game_second, 3600)}），但 mock 只会响应被显式打桩的那个。
 * 因此按「先用小时、小时为 0 再用秒折小时」取值：两边任一打桩都能得到预期值，
 * 且「未打桩」与「打了 0」在测试语义上本就等价（AGENTS §8.4.4：未打桩的包装类型返回 0）。</p>
 *
 * <p><b>为什么放在 legacy 测试源码而不是 shared</b>：它引用世界域实体类，只能住在
 * 「测试期仍看得见 world 构件」的地方——本批收尾时 {@code actor-legacy} 对
 * {@code actor-module-world} 的依赖降为 {@code test}，正好覆盖这里（与
 * {@code AiCallOutsideTransactionTest} 同一处理）。生产代码永远拿不到本类。</p>
 */
public final class SimClocks {

    private SimClocks() {
    }

    /**
     * 包装一个世界时钟服务（可为 {@code null}，此时返回「纪元 0、速率 24、运行中」的空时钟）。
     *
     * @param worldClockService 既有测试里的 mock（可空）
     *
     * @return 契约时钟
     */
    public static SimClock of(WorldClockService worldClockService) {
        return worldClockService == null ? new EmptyClock() : new ServiceBackedClock(worldClockService);
    }

    /** 空时钟：用于「服务根本不依赖时间」或测试显式传 null 的构造点。 */
    private static final class EmptyClock implements SimClock {

        @Override
        public ClockSnapshot snapshot(long projectId) {
            return new ClockSnapshot(projectId, 0L, 0L, WorldTimeText.DEFAULT_RATE, true);
        }

        @Override
        public long gameSecond(long projectId) {
            return 0L;
        }

        @Override
        public long gameHour(long projectId) {
            return 0L;
        }

        @Override
        public long gameSecondAt(long projectId, LocalDateTime realTime) {
            return 0L;
        }

        @Override
        public long gameHourAt(long projectId, LocalDateTime realTime) {
            return 0L;
        }

        @Override
        public String gameTimeTextOfHour(long projectId, long gameHour) {
            return WorldTimeText.formatGameTime(gameHour);
        }

        @Override
        public int rate(long projectId) {
            return WorldTimeText.DEFAULT_RATE;
        }

        @Override
        public boolean running(long projectId) {
            return true;
        }
    }

    /** 把契约方法逐条转发到既有 mock 的旧方法名。 */
    private static final class ServiceBackedClock implements SimClock {

        private final WorldClockService target;

        ServiceBackedClock(WorldClockService target) {
            this.target = target;
        }

        @Override
        public ClockSnapshot snapshot(long projectId) {
            long second = gameSecond(projectId);
            return new ClockSnapshot(projectId, second, second / 3600L, rate(projectId), running(projectId));
        }

        @Override
        public long gameSecond(long projectId) {
            Long second = target.currentEngineGameSecond(projectId);
            if (second != null && second != 0L) {
                return second;
            }
            Long hour = target.currentGameHour(projectId);
            return hour == null ? 0L : hour * 3600L;
        }

        @Override
        public long gameHour(long projectId) {
            Long hour = target.currentGameHour(projectId);
            if (hour != null && hour != 0L) {
                return hour;
            }
            Long second = target.currentEngineGameSecond(projectId);
            if (second != null && second != 0L) {
                return second / 3600L;
            }
            Long engineHour = target.currentEngineGameHour(projectId);
            return engineHour == null ? 0L : engineHour;
        }

        @Override
        public long gameSecondAt(long projectId, LocalDateTime realTime) {
            Long second = target.gameSecondAt(projectId, realTime);
            return second == null ? 0L : second;
        }

        @Override
        public long gameHourAt(long projectId, LocalDateTime realTime) {
            Long hour = target.gameHourAt(projectId, realTime);
            return hour == null ? 0L : hour;
        }

        @Override
        public String gameTimeTextOfHour(long projectId, long gameHour) {
            String text = target.gameTimeTextOf(projectId, gameHour);
            return text == null ? "" : text;
        }

        @Override
        public int rate(long projectId) {
            Integer rate = target.rateOf(projectId);
            return WorldTimeText.normalizeRate(rate);
        }

        @Override
        public boolean running(long projectId) {
            try {
                ActorWorldClock clock = target.requireClock(projectId);
                if (clock == null) {
                    return true;
                }
                return clock.getPaused() == null || clock.getPaused() == 0;
            } catch (RuntimeException e) {
                throw new WorldClockUnavailableException(projectId, "测试时钟不可用", e);
            }
        }
    }
}
