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

/**
 * Backend enumeration labels.
 *
 * The backend is not localized, so enumerations it sends back are mapped here for
 * display only. Values are flattened by normalizeBackendValue, which turns
 * `world.advance` and `world-running` into `world_advance` and `world_running`.
 *
 * A missing entry is not an error: tBackend falls back to the raw value, so an
 * unmapped enum shows as sent rather than as a key path.
 */
export default {
  worldStatus: {
    closed: 'Ready to resume',
    mounted: 'Running',
    broken: 'Damaged',
    missing: 'Directory missing',
    incompatible: 'Incompatible version'
  },
  worldMode: {
    daily: 'Daily',
    normal: 'Normal'
  },
  deviation: {
    paused: 'World unfrozen',
    world_running: 'Continuous run changed',
    realtime_decision: 'Realtime decisions changed'
  },
  capabilityState: {
    available: 'Available',
    switch_required: 'Switch required',
    unavailable: 'Unavailable'
  },
  capability: {
    world_advance: 'World advance',
    world_live_dialogue: 'Live dialogue in world',
    dialogue_frozen: 'Frozen dialogue',
    dialogue_group: 'Group dialogue',
    dialogue_worldbook: 'Worldbook and author notes',
    relation_multi_role: 'Multi-role relations',
    memory_tiered: 'Tiered memory',
    player_avatar: 'Player avatar'
  }
}
