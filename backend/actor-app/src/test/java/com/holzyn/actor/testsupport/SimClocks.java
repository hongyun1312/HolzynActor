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
 * Test-only helper that turns a mocked world clock service into a SimClock (remaining sub-batch).
 *
 * It exists because the world domain wrap-up moved the time dependency of 51 legacy services from
 * WorldClockService, a world-domain entity, to the SimClock contract. The unit tests of those services used to call
 * mock(WorldClockService.class) and stub the old method names, and renaming them would have broken all 51 test classes
 * at once. This adapter maps the eight SimClock methods back onto the old method names one to one, so a test only
 * replaces its construction argument with SimClocks.of(worldClockService) and every existing stub keeps working.
 *
 * The gameHour fallback exists because the tests follow two stubbing habits: by second, through
 * currentEngineGameSecond in 40 places, or by hour, through currentGameHour in 20. The production implementation
 * derives both from the same source, floorDiv(last_game_second, 3600), but a mock answers only what was explicitly
 * stubbed. The value is therefore taken from the hour first and, when that is 0, from the seconds folded into hours, so
 * either stub yields the expected value, and an unstubbed call is equivalent to a stubbed 0 in test semantics, as noted
 * in the project rule that an unstubbed wrapper type returns 0.
 *
 * The class lives in the legacy test sources rather than in shared because it references world-domain entities and can
 * only sit where the world artifact is still visible during tests. In this batch actor-legacy depends on
 * actor-module-world only in test scope, which covers exactly this case, with the same treatment as
 * AiCallOutsideTransactionTest. Production code never sees this class.
 */
public final class SimClocks {

    private SimClocks() {
    }

    /**
     * Wraps a world clock service, which may be null and then yields an empty clock at epoch 0 with rate 24 while
     * running. The parameter is the mock of the existing tests and the result is the contract clock.
     */
    public static SimClock of(WorldClockService worldClockService) {
        return worldClockService == null ? new EmptyClock() : new ServiceBackedClock(worldClockService);
    }

    /** The empty clock, used where a service does not depend on time at all or where a test passes null explicitly. */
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

    /** Forwards each contract method to the matching old method name of the existing mock. */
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
