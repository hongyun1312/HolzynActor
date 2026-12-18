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

package com.holzyn.actor.shared.port.project;

import com.holzyn.actor.shared.dto.project.WorldInitResult;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.world.WorkflowProgress;

/**
 * World lifecycle contract (the second half of P17).
 *
 * Provided by the project module ({@code WorldInitService} and the registry index);
 * consumed by worldgen, which runs the world pipeline and then the six init steps.
 *
 * Kept apart from {@link ProjectPort} because that one is read-only (does the project exist, whose
 * is it, which ones are there) and is injected by read-only consumers such as memory and unity.
 * Merging the two would make "memory maintenance" look able to create a world, and force read-only
 * fixtures to mock an implementation that writes.
 *
 * Transactions: the implementation manages its own (six short steps, no long transaction across
 * steps), and AI calls must stay outside any transaction. Callers must not wrap these methods in
 * their own transaction - init takes minutes, and a H2 row lock would time out and throw away AI
 * output that has already been paid for.
 *
 * Failures: a failed step does not roll back the steps that already succeeded (init is re-runnable),
 * and the error propagates as a runtime exception so the caller can stop the pipeline and ask for a
 * manual re-run.
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P17 后半；建世界/初始化是写侧，与只读 ProjectPort 分离")
public interface WorldLifecyclePort {

    /**
     * Runs the six world initialization steps (archive, ordinary NPCs, relation topology, world
     * clock, knowledge vectors and so on).
     *
     * @param userId owner id, passed explicitly because async threads have no request context
     *
     * @param projectId project id
     *
     * @param rebuild whether to rebuild when the world already exists ({@code false} = resumable
     *                two-phase run)
     *
     * @param progress progress callback ({@code null} = do not push)
     *
     * @return counts and elapsed time
     */
    WorldInitResult runInit(long userId, long projectId, boolean rebuild, WorkflowProgress progress);

    /**
     * Records the gallery classification snapshot (genre and world mode) of one world.
     *
     * The snapshot is what lets the gallery label a card without mounting the world. A worldgen
     * confirm writes the setting through the world-side port, which cannot reach the registry: without
     * this call a world created through the wizard carries no genre until its first init run or a
     * settings save, so the card and the genre filter show nothing.
     *
     * @param projectId project id
     *
     * @param genre category code or Chinese label; the implementation normalises it to the stored
     *              label, and {@code null} keeps the current value
     *
     * @param worldMode mode code (daily/normal); {@code null} keeps the current value
     */
    void recordClassification(long projectId, String genre, String worldMode);
}
