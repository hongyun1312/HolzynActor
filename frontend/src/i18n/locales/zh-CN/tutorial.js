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
  shell: {
    brandLabel: '新手教程',
    breadcrumb: '开局教程'
  },
  header: {
    title: '新手上手教程',
    desc: '按章节上手这个世界',
    replayTour: '重看界面导览',
    replayGuide: '重看新手引导',
    resetProgress: '重置进度'
  },
  progress: {
    text: '已完成 {done} / {total} 章',
    allDone: '全部完成，祝你玩得开心。',
    done: '已完成',
    markDone: '标记完成',
    undoChip: '取消完成'
  },
  chapters: {
    concept: {
      title: '它到底是什么',
      desc: '不是「和 AI 聊天」，而是「让一群 AI 角色在一个持续运行的世界里生活」。',
      step1: '世界有自己的时钟：你关掉页面它也会继续走（真实流逝 × 倍率）。',
      step2: '每个角色有自己的记忆、情绪、生理需求、关系网与长期目标。',
      step3: 'AI 成本不是本项目的约束——调用的多少只用来看「世界是否在真实地运转」。',
      actionGallery: '看世界画廊'
    },
    start: {
      title: '三步把世界跑起来',
      desc: '新项目 → 世界初始化 → 恢复时钟，之后世界会自己运转。',
      step1: '新建项目：可以手填世界观，也可以上传小说/设定文件让 AI 解析成结构化世界。',
      step2: '世界初始化：生成地点、角色卡、关系网与初始事件（进度可在页面里实时看到）。',
      step3: '时钟默认是「暂停」的，进入项目后按顶部「开始推进」世界才开始跑。',
      actionNew: '新建项目',
      actionDemoSkip: '用演示项目跳过这步'
    },
    domains: {
      title: '六个域分别管什么',
      desc: '左侧导航按「你此刻想干什么」分区，而不是按代码模块分区。',
      step1: '世界：详情 / 演化 / 沙盘 / 时间线——世界本身在发生什么。',
      step2: '角色：NPC 角色卡 / 普通人群 / 关系拓扑 / 家族谱系——人是谁、和谁有关系。',
      step3: '心智：项目记忆 / 记忆归档 / 知识库——世界与角色的「脑子里」有什么。',
      step4: '观测：项目仪表盘 / AI 用量——世界跑得健不健康。',
      step5: '设置：通用 / API 配置 / Prompt 模板 / 界面与布局。',
      step6: '置顶的「世界地图」「对话」是最高频入口，任何页面一键可达。',
      actionWorld: '去世界详情',
      actionCharacters: '去角色列表'
    },
    interact: {
      title: '怎么和世界互动',
      desc: '三种玩法：看、说、出手干预。',
      step1: '看：世界地图里看角色此刻在哪、在做什么；时间线里回看已经发生的事。',
      step2: '说：进入对话页，私聊某个角色或开群聊；角色会带着记忆、情绪与生理状态回复你。',
      step3: '干预：在世界演化 / 仪表盘里推进时间、注入事件，或直接改写世界设定。',
      actionChat: '和村民对话',
      actionMap: '看世界地图'
    },
    observe: {
      title: '看它是不是真的在跑',
      desc: '顶栏「AI 运行状态」是主观测口；要查单次调用细节去调试台。',
      step1: '顶栏活动点/运行状态抽屉：近 30 分钟的调用数、Token、缓存命中、均值与 P95 时延、场景分布。',
      step2: '失败调用不会让世界停摆：决策链在 AI 失败时回退程序化路径（fail-open）。',
      step3: '调试台（/debug/）是排查用的独立前端：AI Trace 全文、DB 浏览、实时日志、事件流。',
      actionUsage: '打开 AI 用量',
      actionDebug: '打开调试台'
    },
    keys: {
      title: '快捷键与界面偏好',
      desc: '页面多、功能深，这几个键能省掉大量来回点击。',
      step1: 'Ctrl+K：命令面板，同时全局搜索角色 / 地点 / 事件 / 知识（回车直达）。',
      step2: 'Ctrl+B：收起/展开侧栏；Ctrl+Shift+L：切换深浅主题。',
      step3: 'Ctrl+Shift+T：重看界面导览；Alt+1~5：快速切到第 1~5 个功能域。',
      step4: '侧栏宽度可拖拽、「界面与布局」里可改信息密度（三档）、可固定常用面板。',
      actionAppearance: '打开界面与布局设置',
      actionShortcuts: '看全部快捷键'
    }
  },
  demo: {
    label: '演示项目：',
    name: '浮生小镇 · 青屿镇',
    descLead: '不想从零建世界？项目 ID ',
    descAfterCode:
      ' 是随库内置的演示小镇（治愈系小岛生活模拟，12 名角色、真实感世界地图与完整关系网）。下面的入口直接打开它，怎么点都不会把数据弄坏——它本来就是给你试的。',
    openDashboard: '打开演示项目仪表盘',
    chat: '和村民对话',
    map: '看世界地图',
    timeline: '翻时间线'
  },
  note: {
    whyTitle: '这套界面为什么长这样：',
    whyBody:
      '左侧是「按功能域分区」的常驻导航（世界 / 角色 / 心智 / 观测 / 设置），顶部一排图标是随时可开的抽屉（沙盘、对话、命令面板、AI 运行状态、帮助）。参考的是 SillyTavern（酒馆）的操作肌肉记忆：常用入口永远在同一个位置，页面内部再分层标签，不靠回退来换页。',
    tavernBody:
      '如果你习惯了酒馆：本项目没有自由拖动面板、也不做无前缀的单键快捷键（避免与输入框冲突），但保留了全部旧链接——老收藏夹里的地址不会 404。'
  }
}
