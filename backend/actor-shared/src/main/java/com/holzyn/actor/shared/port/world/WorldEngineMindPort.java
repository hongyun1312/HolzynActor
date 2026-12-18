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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * The mind hooks the world engine calls while advancing time.
 *
 * <p>The engine owns the clock and the order of phases; what happens to a character's mind at a
 * given boundary belongs to the agent artifact. This contract is that boundary: idle throttling,
 * initiative scanning, periodic consolidation, planning, solitude text and due wait plans.</p>
 *
 * <p>Why one contract instead of one per hook: six single-method interfaces with six adapters all
 * delegating to the same artifact meant six beans, six wiring points and six places to look when
 * the engine skipped a phase. They share an implementor, a consumer and a lifecycle, so they are
 * one conversation. Adding a new engine hook is a method here, not a new file, and the inventory
 * guard keeps the count from growing back.</p>
 *
 * <p>Implementations must tolerate being called with the world paused or a project without state;
 * the engine treats a missing hook as "no-op", never as an error.</p>
 */
@FrozenApi(since = "1.1.5", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "Merges WorldEngineIdle/Initiative/Learning/Planning/Solitude/WaitPlanPort")
public interface WorldEngineMindPort {

    /** Whether the periodic decision for this character can be skipped this round. */
    boolean shouldSkipPeriodic(long projectId, String npcRef, long gameSecond);

    /** Scans one round of character initiative (goals, relations, situation) and returns how many fired. */
    int scan(long projectId, long gameSecond);

    /** Schedules one periodic consolidation; the implementation decides whether it actually runs. */
    void scheduleConsolidation(long projectId, long gameHour);

    /** Clears expired goal lifecycles and returns how many were handled. */
    int sweepGoalLifecycle(long projectId, long gameSecond);

    /** Ensures the character has a plan for the current day, generating one when missing. */
    String ensurePlanDay(long projectId, String characterRef, long gameHour);

    /** Generates goals for a character that has none and returns how many were created. */
    int generateGoal(long projectId, String characterRef, long gameHour);

    /** Solitude segment prepended to the decision input; empty or null means there is none. */
    String solitudeSegment(long projectId, String npcRef);

    /** Runs the wait plans that are due at this moment. */
    void runDueWaitPlans(long projectId, long gameSecond);
}
