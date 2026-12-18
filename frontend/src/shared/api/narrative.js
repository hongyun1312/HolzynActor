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

// Narrative director read surface.
//
// Hand-written transport on the shared client: these three endpoints are read-only views over
// what the director already wrote at the day boundary, so they stay outside the generated
// OpenAPI client until the contract is published there.
import http from './http'

/** Base path of the narrative endpoints of one project. */
const base = (projectId) => `/api/worlds/${projectId}/narrative`

/** Today's story card: current day, the story of the day that just ended, and the open hooks. */
export const fetchNarrativeToday = (projectId) => http.get(`${base(projectId)}/today`)

/**
 * Lines of the project with their beats.
 *
 * @param {number} projectId project id
 * @param {object} [params] optional `status` filter (open / escalating / turning / closed / stalled)
 * @returns {Promise<Array>} thread views
 */
export const fetchNarrativeThreads = (projectId, params) => http.get(`${base(projectId)}/threads`, { params })

/**
 * Daily narrative metrics, oldest first.
 *
 * @param {number} projectId project id
 * @param {object} [params] optional `fromDay` / `toDay` game-day range
 * @returns {Promise<Array>} metric rows
 */
export const fetchNarrativeHealth = (projectId, params) => http.get(`${base(projectId)}/health`, { params })
