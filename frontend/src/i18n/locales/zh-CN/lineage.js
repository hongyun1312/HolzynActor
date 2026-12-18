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
    title: '家族谱系',
    desc: '血缘谱系与遗传档案',
    selectPlaceholder: '选择角色（本人视角）',
    refresh: '刷新'
  },
  alerts: {
    loadErrorDesc: '谱系数据来自 /api/debug/growth/lineage（后端 18080）。若刚升级过前端，请确认后端已重启。'
  },
  tree: {
    title: '家族树（按代际分列：祖辈 → 父母 → 本人/兄弟姐妹 → 子女）',
    refresh: '刷新',
    generations: {
      ancestors: '祖辈（祖父母/外祖父母）',
      parents: '父母辈',
      self: '本人 / 配偶 / 兄弟姐妹',
      children: '子女辈'
    },
    age: '{age} 岁',
    unknownAge: '?',
    deceased: '已故',
    emptyCell: '（无）',
    hint: '点击任意节点切换聚焦视角（重新加载该角色三代家族树）',
    empty: '该角色暂无谱系信息（未登记婚姻/亲子边）'
  },
  independent: {
    title: '谱系边（{count}）',
    columns: {
      type: '类型',
      relation: '关系',
      parties: '当事人',
      gameTime: '游戏时刻',
      active: '存续'
    },
    kinds: {
      marriage: '婚姻',
      parentChild: '亲子'
    },
    active: '存续',
    ended: '已终止',
    empty: '暂无谱系边——登记婚姻 / 亲子关系后出现'
  },
  genome: {
    title: '基因档案：{name}',
    present: '已建档',
    missing: '未建档',
    source: '来源：{value}',
    parents: '｜父母：{a} × {b}',
    derivedTitle: '派生特征（遗传度框架 midparent 输入）',
    lociTitle: '位点（{count}）',
    columns: {
      locus: '位点',
      alleles: '等位基因',
      effect: '效应'
    },
    effects: {
      dominant: '显性',
      additive: '加性'
    },
    epigeneticTitle: '表观印记（{count}，7 岁前随年龄衰减）',
    noMarks: '（无表观印记——出生后 90 游戏日内父母经历创伤/饥荒/孤寂/丰裕才会留下）',
    empty: '选择左侧角色可查看基因档案'
  },
  pageEmpty: {
    title: '请选择一位角色',
    desc: '选中角色查看三代家族树'
  },
  characters: {
    unnamed: '未命名角色',
    withMeta: '{name}（{meta}）',
    age: '{age}岁'
  },
  stages: {
    INFANT: '婴儿',
    TODDLER: '幼儿',
    CHILD: '儿童',
    ADOLESCENT: '少年',
    YOUTH: '青年',
    PRIME: '壮年',
    MIDDLE: '中年',
    ELDER: '老年',
    ANCIENT: '耄耋',
    DECEASED: '已故'
  },
  sources: {
    inherited: '父母遗传（孟德尔重组）',
    inferred: '程序化推断（存量角色）',
    random: '随机初始化'
  },
  traits: {
    OCEAN_OPENNESS: '开放性 Openness',
    OCEAN_CONSCIENTIOUSNESS: '尽责性 Conscientiousness',
    OCEAN_EXTRAVERSION: '外向性 Extraversion',
    OCEAN_AGREEABLENESS: '宜人性 Agreeableness',
    OCEAN_NEUROTICISM: '神经质 Neuroticism',
    TEMPO_AROUSAL: '唤醒阈值（气质）',
    TEMPO_RECOVERY: '恢复速率（气质）',
    LEARN_SOCIAL: '社交学习倾向',
    LEARN_HABIT: '习惯形成倾向',
    APTITUDE_GENERAL: '天赋综合倾向'
  },
  epigenetic: {
    NEUROTICISM: '神经质',
    METABOLISM: '代谢基线',
    EXTRAVERSION: '外向性',
    AGREEABLENESS: '宜人性'
  },
  relations: {
    self: '本人',
    spouse: '配偶',
    father: '父亲',
    mother: '母亲',
    child: '子女',
    sibling: '兄弟姐妹',
    grandfather: '祖父',
    grandmother: '祖母',
    stepmother: '继母',
    stepfather: '继父',
    relative: '亲属',
    grandparent: '祖辈',
    maternalGrandfather: '外祖父',
    maternalGrandmother: '外祖母',
    grandparentSpouse: '祖辈配偶',
    fatherInLaw: '岳父',
    motherInLaw: '岳母',
    husbandFather: '公公',
    husbandMother: '婆婆',
    sonInLaw: '女婿',
    daughterInLaw: '儿媳',
    grandchild: '孙辈',
    edgeFather: '父',
    edgeMother: '母'
  },
  genders: {
    female: '女',
    male: '男'
  },
  messages: {
    charactersFailed: '读取角色列表失败：{message}',
    lineageFailed: '加载谱系失败：{message}',
    unknownError: '未知错误'
  }
}
