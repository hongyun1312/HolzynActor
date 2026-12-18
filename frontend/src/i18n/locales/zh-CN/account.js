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
 * Account and first-run wizard vocabulary.
 *
 * The field labels are shared by the wizard and the standalone account form, since both
 * edit the same record. Wizard-only wording stays under `firstRun`, and form-only
 * wording under `form`.
 */
export default {
  field: {
    nickname: '昵称（显示名）',
    nicknamePlaceholder: '例如：林晚',
    avatar: '头像',
    avatarPlaceholder: '头像图片地址（可留空）',
    signature: '个性签名',
    signaturePlaceholder: '一句话介绍自己（选填）',
    identity: '身份',
    identityPlaceholder: '例如：大学生 / 旅行者 / 编辑',
    occupation: '职业',
    occupationPlaceholder: '例如：自由撰稿人',
    hobbies: '喜好',
    hobbiesPlaceholder: '例如：咖啡、悬疑小说、深夜散步',
    taboos: '禁忌（角色应避免冒犯）',
    taboosPlaceholder: '例如：不喜欢被问年龄',
    profileText: '个人档案（自由描述）',
    profileTextPlaceholder: '你的背景、经历、性格、近期状态……角色会把它当作「对你的了解」来对话（选填）',
    personaIdentityPlaceholder: '例如：旅行编辑',
    voice: '说话风格',
    voicePlaceholder: '例如：慢条斯理、爱引经据典',
    personality: '性格',
    personalityPlaceholder: '例如：温和、慢热',
    goals: '目标',
    goalsPlaceholder: '例如：收集九州民间故事',
    ability: '能力',
    abilityPlaceholder: '例如：善写、善辨音',
    background: '背景',
    backgroundPlaceholder: '你的经历与来处…'
  },
  message: {
    needIntro: '请先写一段自我介绍',
    generated: '已生成 persona 六维，请核对后保存',
    generateFailed: '生成失败，请稍后重试',
    cleared: '已清空 persona 六维',
    saveFailed: '保存失败，请稍后重试'
  },
  firstRun: {
    splash: {
      slogan: '让世界像真人一样生活',
      sub: '每个角色都有自己的记忆、情绪与人生',
      skip: '点击任意处进入'
    },
    stepsLabel: '设置步骤',
    filled: '已填 {done}/{total}',
    filledTitle: '已填写 {done} / {total} 个字段（全部选填）',
    apiConfigured: '{count} 个接口已配置',
    stage: {
      api: {
        title: '连接模型',
        desc: '配置用户级模型接口（可跳过）',
        sub: '配置一个用户级模型接口（所有项目共享），之后可在「设置 → API 配置」修改'
      },
      persona: {
        title: '我的形象',
        desc: '让 NPC 认识真实的你',
        sub: '让 NPC 记住真实的你——全部选填，可写一段自我介绍让 AI 补全'
      }
    },
    note: {
      apiTitle: '为什么必须先配模型？',
      apiBody:
        '世界的推进、角色的决策与对话全部依赖模型调用。这里配置的是一个用户级模型接口（所有项目共享），之后可在「设置 → API 配置」随时修改、新增多个并测试。',
      apiFallback: '不配模型时，世界会退回机械的作息循环——角色只会按表起床睡觉，非常僵硬、非常不真实。'
    },
    api: {
      title: '模型供应商',
      state: '已配置 {count} 个供应商 · {names}',
      empty: '还没有配置任何供应商',
      desc: '先连一个模型供应商，之后可随时修改'
    },
    section: {
      base: '基本信息',
      npc: 'NPC 眼中的你',
      npcDesc: '角色会把这些当作「对你的了解」：影响他们怎么称呼你、跟你聊什么、避开什么。',
      persona: '玩家 persona（对谈）',
      personaDesc:
        '对谈（静止世界聊天）以「玩家档案」身份与你对话：以下六维会注入对谈上下文，可手填，也可用下方「AI 补充生成」。',
      ai: 'AI 补充生成',
      aiNeedsModel: '需先配置模型接口',
      aiDesc: '写一段你想成为的角色（或真实的自己），AI 会把它扩写为 persona 六维并回填到上面的分区，你确认后再保存。',
      aiPlaceholder: '例如：我是旅行编辑，喜欢收集九州各地的民间故事，性格温和慢热，说话慢条斯理…',
      aiHint: '生成后请核对，再点「保存并进入世界画廊」',
      aiClear: '清空生成结果'
    },
    action: {
      prev: '上一步',
      skipToPersona: '跳过，直接设置形象',
      next: '下一步',
      later: '以后再说',
      save: '保存并进入世界画廊'
    },
    tip: '提示：本地数据只保存在你的电脑上；保存后我们会带你在世界画廊里快速逛逛示例世界。所有内容都可在「设置」中随时修改。',
    saved: '账户设置完成，开始逛逛你的世界吧'
  },
  page: {
    brand: '本地账户',
    title: '本地账户设置',
      desc: '本地账户与角色眼中的你'
  },
  form: {
    section: {
      base: '基本信息',
      npc: 'NPC 眼中的你（影响角色对你的了解与回应）',
      persona: '玩家 persona（对谈时角色如何认识你）',
      personaDesc:
        '对谈（静止世界聊天）以「玩家档案」身份与你对话：以下六维会注入对谈上下文。可以手填，也可以用下方「AI 补充生成」写一段自我介绍让 AI 帮你补全。',
      ai: 'AI 补充生成',
      aiNeedsModel: '需先配置模型接口',
      aiDesc: '写一段你想成为的角色（或真实的自己），AI 会把它扩写为 persona 六维并回填到上面的表单，你确认后再保存。',
      aiPlaceholder: '例如：我是旅行编辑，喜欢收集九州各地的民间故事，性格温和慢热，说话慢条斯理…',
      aiHint: '生成后请核对，再点「保存」',
      aiClear: '清空生成结果'
    },
    save: '保存本地账户',
    saved: '账户设置已保存'
  }
}
