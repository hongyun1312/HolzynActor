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

export default {
  title: 'Why did this happen',
  close: 'Close',
  loading: 'Tracing the causal chain…',
  retry: 'Retry',
  loadFailed: 'Failed to load the causal chain',
  importance: 'Importance {value}',
  untitled: '(Untitled event)',
  location: 'Location: {value}',
  source: 'Source: {value}',
  cycleAlert: 'Causal cycle detected: the chain loops back to itself, so tracing stopped.',
  ancestors: {
    title: 'Causes',
    count: '{count} levels',
    empty: 'There are no earlier parent events; this is the start of the chain.',
    truncated: 'More causes exist upstream, but the parent event is no longer in this world or exceeds the trail limit.'
  },
  children: {
    title: 'Direct consequences',
    count: '{count} entries',
    empty: 'This event has not directly caused other events yet.',
    truncated: 'More direct consequences exist; at most 50 are shown at a time.'
  },
  foot: 'Causality comes from the event bus: causes are traced by causeEventId and consequences looked up the same way; click any entry to expand further.',
  kinds: {
    action: 'Action',
    dialog: 'Dialogue',
    fact: 'Fact',
    worldFrame: 'World frame',
    weather: 'Weather',
    relation: 'Relationship',
    roleplay: 'Roleplay',
    event: 'Event',
    world: 'World evolution',
    birth: 'Birth',
    death: 'Death',
    evolution: 'Evolution',
    crowd: 'Crowd',
    memory: 'Memory',
    fallback: 'Event'
  }
}
