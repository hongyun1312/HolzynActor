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
    closed: '可继续',
    mounted: '运行中',
    broken: '已损坏',
    missing: '目录缺失',
    incompatible: '版本不兼容'
  },
  worldMode: {
    daily: '日常',
    normal: '正常'
  },
  deviation: {
    paused: '世界已解冻',
    world_running: '持续运行已改动',
    realtime_decision: '实时决策已改动'
  },
  capabilityState: {
    available: '可用',
    switch_required: '需切换模式',
    unavailable: '不可用'
  },
  capability: {
    world_advance: '世界推进',
    world_live_dialogue: '世界内实时对话',
    dialogue_frozen: '冻结对谈',
    dialogue_group: '群聊编排',
    dialogue_worldbook: '世界书与作者注释',
    relation_multi_role: '多角色关系',
    memory_tiered: '分层记忆',
    player_avatar: '玩家化身'
  }
}
