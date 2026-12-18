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
  header: {
    title: '玩家档案',
    descProject:
      '对谈模式以「玩家档案」身份与你对话：与特殊 NPC 档案同构（身份/背景/性格/说话风格/目标/能力）但无记忆、无状态、无自主行动；并可为本项目角色设定「与我的关系」（过往/身份关系/他对你的态度）与好感/信任/阶段基线。',
    descGlobal:
      '全局（用户级）玩家档案：编辑你的 persona 六维（注入对谈上下文）。每角色的「与我的关系」与好感/信任/阶段需进入对应项目空间 → 对谈 → 玩家档案 配置。'
  },
  relations: {
    title: '与角色的关系',
    descLead: '每角色的「与我的关系」设定（过往/身份关系/他对你的态度）与好感/信任/阶段基线按角色配置，需在',
    insideProject: '项目内',
    descAfterProject: '编辑（进入任意项目 → 对谈 → 玩家档案）。已有 ',
    descAfterCount: ' 个角色的设定将按现状注入对谈上下文。',
    tag: '按角色 · 项目内',
    projectDesc:
      '「与我的关系」设定（过往/身份关系/他对你的态度）注入对谈上下文的关系段；好感/信任/阶段/备注为关系基线（好感信任 0~100），沉淀（M6）前由你设定，沉淀后 AI 在其上演进。',
    empty: '本项目暂无角色；对谈将按缺省关系（陌生 / 0 / 0）进行，可先到「NPC 角色」建档。',
    past: '过往（你们之间发生过什么）',
    pastPlaceholder: '例如：幼时在村中相识',
    identity: '身份关系（你们是什么关系）',
    identityPlaceholder: '例如：青梅竹马 / 旅伴 / 债主',
    attitude: '他对你的态度（基线）',
    attitudePlaceholder: '例如：亲近而克制，愿意为你破例',
    affinity: '好感',
    trust: '信任',
    stage: '关系阶段',
    note: '备注',
    notePlaceholder: '选填',
    recent: '近况：{value}',
    save: '保存该角色关系',
    hint: '设定存于玩家档案，关系基线存于本项目'
  },
  persona: {
    title: '玩家 persona',
    tag: '注入对谈上下文 · 无记忆/状态/行动',
    desc: '对谈时角色会以这些信息认识你（「关于{你}」段）；与特殊 NPC 档案同构但裁剪——只留身份/背景/性格/说话风格/目标/能力。所有字段选填。',
    nameLabel: '玩家名（角色在对话中如何称呼你）',
    namePlaceholder: '例如：阿岚',
    identityLabel: '身份',
    identityPlaceholder: '例如：旅行编辑',
    voiceLabel: '说话风格',
    voicePlaceholder: '例如：慢条斯理、爱引经据典',
    personalityLabel: '性格',
    personalityPlaceholder: '例如：温和、慢热',
    goalsLabel: '目标',
    goalsPlaceholder: '例如：收集九州民间故事',
    abilityLabel: '能力',
    abilityPlaceholder: '例如：善写、善辨音',
    backgroundLabel: '背景',
    backgroundPlaceholder: '你的经历与来处…',
    save: '保存玩家档案'
  },
  stages: {
    stranger: '陌生',
    acquainted: '相识',
    familiar: '相熟',
    close: '熟络',
    intimate: '亲密',
    confidant: '知己'
  },
  messages: {
    loadFailed: '玩家档案加载失败：{message}',
    unknownError: '未知错误',
    saved: '玩家档案已保存',
    saveFailed: '保存失败，请稍后重试',
    relationSaved: '已保存与「{name}」的关系'
  }
}
