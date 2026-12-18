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
  title: '这件事，为什么会发生',
  close: '关闭',
  loading: '正在梳理因果…',
  retry: '重试',
  loadFailed: '因果链加载失败',
  importance: '重要度 {value}',
  untitled: '（无标题事件）',
  location: '地点：{value}',
  source: '来源：{value}',
  cycleAlert: '检测到因果环：这条链在某处绕回了自己，已停止继续回溯。',
  ancestors: {
    title: '前因',
    count: '{count} 层',
    empty: '没有更早的父事件（这是因果链的起点）。',
    truncated: '上游还有因果，但父事件已不在当前世界（或超过回溯上限）。'
  },
  children: {
    title: '直接后果',
    count: '{count} 条',
    empty: '这件事暂时没有直接引发其他事件。',
    truncated: '还有更多直接后果，未全部展开（单次最多显示 50 条）。'
  },
  foot: '因果来自事件总线：父链沿 causeEventId 回溯，子事件按 causeEventId 反查；点击任一条可继续展开。',
  kinds: {
    action: '行动',
    dialog: '对话',
    fact: '事实',
    worldFrame: '世界帧',
    weather: '天气',
    relation: '关系',
    roleplay: '角色扮演',
    event: '事件',
    world: '世界演化',
    birth: '出生',
    death: '死亡',
    evolution: '演化',
    crowd: '人群',
    memory: '记忆',
    fallback: '事件'
  }
}
