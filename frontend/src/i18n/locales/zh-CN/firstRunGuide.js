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
  ariaLabel: '新用户引导',
  skip: '跳过引导',
  prev: '上一步',
  next: '下一步',
  finish: '开始使用',
  defaultName: '这个世界',
  steps: {
    welcome: {
      title: '先建一个世界',
      desc: '每个世界有自己的世界观、角色与时间，互不干扰。'
    },
    enter: {
      title: '进入世界',
      descLoading: '正在读取你的世界…',
      descEmpty: '画廊里还没有世界，先用「新建世界」建一个。',
      descReady: '点「{name}」的卡片进入。',
      ctaCreate: '去新建世界 →',
      ctaEnter: '进入「{name}」→'
    },
    clock: {
      title: '世界默认静止',
      desc: '开「世界运行」它才会自己走；「推进一轮」只走一个游戏小时。'
    },
    talk: {
      title: '和角色说话',
      desc: '点侧栏「对话」找人说话；对话时世界停在此刻。',
      cta: '去对话 →'
    },
    done: {
      title: '可以开始了',
      desc: '随时按 Ctrl + K 找页面或命令。'
    }
  }
}
