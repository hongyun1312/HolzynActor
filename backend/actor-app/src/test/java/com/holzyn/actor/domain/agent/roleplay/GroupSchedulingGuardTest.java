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

package com.holzyn.actor.domain.agent.roleplay;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupSchedulingGuardTest {

    @Test
    void sameStateInFlightCallRunsOnceAndCompletedResultIsReused() {
        GroupSchedulingGuard guard = new GroupSchedulingGuard(60_000L, 64);
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = pool.submit(() -> guard.execute("key-1", () -> {
                calls.incrementAndGet();
                entered.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return "chosen";
            }).orElse("none"));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            Future<String> second = pool.submit(() -> guard.execute("key-1", () -> {
                calls.incrementAndGet();
                return "second";
            }).orElse("none"));
            Thread.sleep(100);
            release.countDown();
            assertEquals("chosen", first.get(2, TimeUnit.SECONDS));
            assertEquals("chosen", second.get(2, TimeUnit.SECONDS));
            assertEquals(1, calls.get(), "in-flight and completed result share one call");
            assertEquals("chosen", guard.execute("key-1", () -> {
                calls.incrementAndGet();
                return "again";
            }).orElse("none"));
            assertEquals(1, calls.get());
            assertEquals("fresh", guard.execute("key-2", () -> {
                calls.incrementAndGet();
                return "fresh";
            }).orElse("none"));
            assertEquals(2, calls.get());
        } catch (Exception e) {
            throw new AssertionError(e);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void nullDecisionIsAlsoReusedForSameState() {
        GroupSchedulingGuard guard = new GroupSchedulingGuard(60_000L, 64);
        AtomicInteger calls = new AtomicInteger();

        Optional<String> first = guard.execute("null-key", () -> {
            calls.incrementAndGet();
            return null;
        });
        Optional<String> second = guard.execute("null-key", () -> {
            calls.incrementAndGet();
            return "should-not-run";
        });

        assertTrue(first.isEmpty());
        assertTrue(second.isEmpty());
        assertEquals(1, calls.get());
    }

    @Test
    void keyIncludesHistoryExcludedSetAndNote() {
        String base = GroupSchedulingGuard.key(7L, 9L, List.of("npc:2", "npc:1"), "h1",
                List.of("npc:3"), null);
        String sameDifferentOrder = GroupSchedulingGuard.key(7L, 9L, List.of("npc:1", "npc:2"), "h1",
                List.of("npc:3"), null);
        assertEquals(base, sameDifferentOrder);
        assertNotEquals(base, GroupSchedulingGuard.key(7L, 9L, List.of("npc:1", "npc:2"), "h2",
                List.of("npc:3"), null));
        assertNotEquals(base, GroupSchedulingGuard.key(7L, 9L, List.of("npc:1", "npc:2"), "h1",
                List.of(), null));
        assertFalse(base.equals(GroupSchedulingGuard.key(7L, 9L, List.of("npc:1", "npc:2"), "h1",
                List.of("npc:3"), "avoid note")));
    }
}
