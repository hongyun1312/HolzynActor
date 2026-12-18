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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/**
 * Process-local single-flight and short-lived result reuse for group speaker scheduling.
 *
 * <p>The key is the full scheduling state, so a changed member list, history watermark, excluded
 * set or avoidance note naturally starts a new evaluation. No state is written to the database and
 * no server-side cache is assumed.</p>
 */
public final class GroupSchedulingGuard {

    private static final long DEFAULT_TTL_MS = 60_000L;
    private static final int DEFAULT_MAX_ENTRIES = 2048;

    private final long ttlMs;
    private final int maxEntries;
    private final ConcurrentHashMap<String, CompletableFuture<Optional<Object>>> inflight =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Cached> completed = new ConcurrentHashMap<>();

    public GroupSchedulingGuard() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_ENTRIES);
    }

    public GroupSchedulingGuard(long ttlMs, int maxEntries) {
        this.ttlMs = Math.max(1L, ttlMs);
        this.maxEntries = Math.max(1, maxEntries);
    }

    /**
     * Runs the supplier once for a key, sharing an in-flight result or a recent completed result.
     *
     * @param key scheduling state key
     * @param supplier AI evaluation
     * @param <T> result type
     * @return the result, empty when the evaluation returned null
     */
    public <T> Optional<T> execute(String key, Supplier<T> supplier) {
        String normalized = key == null ? "" : key;
        CompletableFuture<Optional<Object>> mine = new CompletableFuture<>();
        CompletableFuture<Optional<Object>> running = inflight.putIfAbsent(normalized, mine);
        if (running != null) {
            return await(running);
        }
        try {
            long now = System.currentTimeMillis();
            Cached cached = completed.get(normalized);
            if (cached != null && now - cached.atMs() < ttlMs) {
                mine.complete(cached.value());
                return cast(cached.value());
            }
            Optional<Object> value = Optional.ofNullable((Object) supplier.get());
            completed.put(normalized, new Cached(value, now));
            if (completed.size() > maxEntries) {
                purge(now);
            }
            mine.complete(value);
            return cast(value);
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            inflight.remove(normalized, mine);
        }
    }

    /** Clears completed and in-flight state (tests and controlled shutdown). */
    public void clear() {
        completed.clear();
        inflight.clear();
    }

    /**
     * Builds a stable key from the scheduling inputs.
     *
     * @param projectId project id
     * @param conversationId conversation id
     * @param memberRefs candidate member refs
     * @param historyWatermark history watermark
     * @param excludedRefs failed/excluded member refs
     * @param avoidNote avoidance note
     * @return stable key
     */
    public static String key(Long projectId, Long conversationId, Collection<String> memberRefs,
                             String historyWatermark, Collection<String> excludedRefs, String avoidNote) {
        List<String> members = sorted(memberRefs);
        List<String> excluded = sorted(excludedRefs);
        return projectId + ":" + conversationId + ":" + String.join(",", members) + ":"
                + (historyWatermark == null ? "" : historyWatermark) + ":"
                + String.join(",", excluded) + ":" + Objects.hashCode(avoidNote);
    }

    private static List<String> sorted(Collection<String> refs) {
        if (refs == null || refs.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String ref : refs) {
            if (ref != null && !ref.isBlank()) {
                out.add(ref);
            }
        }
        Collections.sort(out);
        return out;
    }

    private void purge(long now) {
        completed.entrySet().removeIf(e -> now - e.getValue().atMs() >= ttlMs);
        if (completed.size() > maxEntries) {
            completed.clear();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<T> cast(Optional<Object> value) {
        return (Optional<T>) value;
    }

    private static <T> Optional<T> await(CompletableFuture<Optional<Object>> running) {
        try {
            return cast(running.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            return Optional.empty();
        }
    }

    private record Cached(Optional<Object> value, long atMs) {
    }
}
