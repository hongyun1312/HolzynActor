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

package com.holzyn.actor.domain.world.narrative.model;

/**
 * A candidate plus the score it got and why.
 *
 * <p>The reason string is written into the log and the health diagnostics. Without it the
 * director's choice looks arbitrary the moment two lines score close together, and the only
 * way to argue about the choice is to re-read the code.</p>
 *
 * @param candidate the candidate
 * @param score final score

 * @param reason human readable breakdown
 */
public record ScoredCandidate(NarrativeCandidate candidate, int score, String reason) {
}
