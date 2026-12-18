<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at
  http://www.apache.org/licenses/LICENSE-2.0
  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <div class="lineage-view project-col">
    <!-- Shared page header; character selection and refresh live in the action area. -->
    <PageHeader :title="t('lineage.header.title')" :desc="t('lineage.header.desc')">
      <template #actions>
        <el-select v-model="npcRef" filterable :placeholder="t('lineage.header.selectPlaceholder')" class="lg-select" @change="loadAll">
          <el-option v-for="ch in characters" :key="ch.id" :label="charLabel(ch)" :value="refOf(ch)" />
        </el-select>
        <el-button type="primary" :disabled="!npcRef" :loading="loading" @click="loadAll">{{ t('lineage.header.refresh') }}</el-button>
      </template>
    </PageHeader>

    <!-- Surface load failures instead of leaving the page silently empty. -->
    <el-alert
      v-if="loadError"
      class="lg-error"
      type="error"
      show-icon
      :closable="false"
      :title="loadError"
      :description="t('lineage.alerts.loadErrorDesc')"
    />

    <template v-if="npcRef">
      <el-row :gutter="12">
        <!-- Family tree by generation -->
        <el-col :span="15">
          <el-card shadow="never" class="lg-card">
            <template #header>
              <div class="lg-card-head">
                <span>{{ t('lineage.tree.title') }}</span>
                <el-button size="small" :disabled="!tree" @click="loadAll">{{ t('lineage.tree.refresh') }}</el-button>
              </div>
            </template>
            <template v-if="tree && tree.nodes.length">
              <div class="lg-tree">
                <div v-for="gen in generations" :key="gen.key" class="lg-gen">
                  <div class="lg-gen-title">{{ gen.title }}</div>
                  <div class="lg-gen-cards">
                    <div
                      v-for="node in gen.nodes"
                      :key="node.ref"
                      class="lg-node"
                      :class="{ focus: node.ref === tree.focus, deceased: node.deceased }"
                      @click="switchFocus(node.ref)"
                    >
                      <div class="lg-node-name">{{ node.name }}</div>
                      <div class="lg-node-rel">
                        <el-tag size="small" :type="relTagType(node.relation)" effect="plain">{{
                          relationLabel(node.relation)
                        }}</el-tag>
                      </div>
                      <div class="lg-node-meta">
                        <el-tag size="small" :type="genderType(node.gender)" effect="plain">{{
                          genderLabel(node.gender)
                        }}</el-tag>
                        <span class="lg-node-stage">{{ stageLabel(node.stage) }}</span>
                        <span class="lg-node-age">{{ t('lineage.tree.age', { age: node.age ?? t('lineage.tree.unknownAge') }) }}</span>
                      </div>
                      <div v-if="node.deceased" class="lg-node-dead">{{ t('lineage.tree.deceased') }}</div>
                    </div>
                  </div>
                  <div v-if="!gen.nodes.length" class="lg-gen-empty">{{ t('lineage.tree.emptyCell') }}</div>
                </div>
              </div>
              <div class="lg-tree-hint">{{ t('lineage.tree.hint') }}</div>
            </template>
            <EmptyState v-else size="inline" :title="t('lineage.tree.empty')" />
          </el-card>

          <!-- Lineage edge details -->
          <el-card shadow="never" class="lg-card">
            <template #header>
              <div class="lg-card-head">
                <span>{{ t('lineage.independent.title', { count: tree ? tree.relations.length : 0 }) }}</span>
              </div>
            </template>
            <el-table v-if="tree && tree.relations.length" :data="tree.relations" size="small" max-height="240">
              <el-table-column :label="t('lineage.independent.columns.type')" width="90">
                <template #default="{ row }">
                  <el-tag size="small" :type="isMarriage(row) ? 'danger' : 'success'" effect="plain">
                    {{ isMarriage(row) ? t('lineage.independent.kinds.marriage') : t('lineage.independent.kinds.parentChild') }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column :label="t('lineage.independent.columns.relation')" width="80">
                <template #default="{ row }">
                  <!-- Marriage edges leave relation empty; fill in Spouse rather than a dash. -->
                  <span class="lg-rel">{{ relLabel(row.relation, row.type) }}</span>
                </template>
              </el-table-column>
              <el-table-column :label="t('lineage.independent.columns.parties')" min-width="170">
                <template #default="{ row }">
                  <span class="lg-ref">{{ refName(row.from) }}</span>
                  <span class="lg-arrow">→</span>
                  <span class="lg-ref">{{ refName(row.to) }}</span>
                </template>
              </el-table-column>
              <el-table-column :label="t('lineage.independent.columns.gameTime')" width="110">
                <template #default="{ row }">
                  <span class="sub-text">{{ row.gameSecond ?? '—' }}</span>
                </template>
              </el-table-column>
              <el-table-column :label="t('lineage.independent.columns.active')" width="70">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'" effect="plain">
                    {{ row.active === 1 ? t('lineage.independent.active') : t('lineage.independent.ended') }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>
            <EmptyState v-else size="inline" :title="t('lineage.independent.empty')" />
          </el-card>
        </el-col>

        <!-- Genome record -->
        <el-col :span="9">
          <el-card shadow="never" class="lg-card">
            <template #header>
              <div class="lg-card-head">
                <span>{{ t('lineage.genome.title', { name: focusName }) }}</span>
                <el-tag v-if="genome" size="small" :type="genome.present ? 'success' : 'info'" effect="plain">
                  {{ genome.present ? t('lineage.genome.present') : t('lineage.genome.missing') }}
                </el-tag>
              </div>
            </template>
            <template v-if="genome && genome.present">
              <div class="lg-genome-src">
                {{ t('lineage.genome.source', { value: sourceLabel(genome.source) }) }}
                <template v-if="genome.sourceParentA || genome.sourceParentB">
                  {{ t('lineage.genome.parents', {
                    a: refName(toNpcRef(genome.sourceParentA)),
                    b: refName(toNpcRef(genome.sourceParentB))
                  }) }}
                </template>
              </div>
              <!-- Derived traits: OCEAN plus temperament, learning and aptitude -->
              <div class="lg-genome-sec-title">{{ t('lineage.genome.derivedTitle') }}</div>
              <div v-for="t in derivedList" :key="t.key" class="lg-trait">
                <div class="lg-trait-head">
                  <span class="lg-trait-key">{{ traitLabel(t.key) }}</span>
                  <span class="lg-trait-val">{{ (t.value ?? 0).toFixed(2) }}</span>
                </div>
                <el-progress
                  :percentage="Math.round((t.value ?? 0) * 100)"
                  :show-text="false"
                  :stroke-width="6"
                  :color="t.value >= 0.6 ? '#67c23a' : t.value >= 0.4 ? '#e6a23c' : '#909399'"
                />
              </div>
              <!-- Gene loci -->
              <div class="lg-genome-sec-title">{{ t('lineage.genome.lociTitle', { count: (genome.geneLoci?.loci || []).length }) }}</div>
              <el-table
                v-if="(genome.geneLoci?.loci || []).length"
                :data="genome.geneLoci.loci"
                size="small"
                height="240"
              >
                <el-table-column prop="locus_id" :label="t('lineage.genome.columns.locus')" width="130" />
                <el-table-column :label="t('lineage.genome.columns.alleles')" width="110">
                  <template #default="{ row }">{{ (row.alleles || []).join(' / ') }}</template>
                </el-table-column>
                <el-table-column :label="t('lineage.genome.columns.effect')" width="80">
                  <template #default="{ row }">
                    <el-tag size="small" :type="row.effect === 'dominant' ? 'warning' : 'info'" effect="plain">
                      {{ row.effect === 'dominant' ? t('lineage.genome.effects.dominant') : t('lineage.genome.effects.additive') }}
                    </el-tag>
                  </template>
                </el-table-column>
              </el-table>
              <!-- Epigenetic marks -->
              <div class="lg-genome-sec-title">{{ t('lineage.genome.epigeneticTitle', { count: (epigeneticMarks || []).length }) }}</div>
              <div v-if="(epigeneticMarks || []).length" class="lg-epi-list">
                <div v-for="(m, i) in epigeneticMarks" :key="i" class="lg-epi-item">
                  <span class="lg-epi-target">{{ epiTargetLabel(m.target) }}</span>
                  <span class="lg-epi-factor">×{{ (m.factor ?? 1).toFixed(2) }}</span>
                  <span class="lg-epi-src">{{ m.sourceEvent || '—' }}</span>
                </div>
              </div>
              <div v-else class="sub-text">{{ t('lineage.genome.noMarks') }}</div>
            </template>
            <EmptyState v-else size="inline" :title="t('lineage.genome.empty')" />
          </el-card>
        </el-col>
      </el-row>
    </template>
    <EmptyState
      v-else
      size="page"
      icon="ic_public_albums"
      :title="t('lineage.pageEmpty.title')"
      :desc="t('lineage.pageEmpty.desc')"
    />
  </div>
</template>

<script setup>
/**
 * Family lineage page: a three-generation family tree with marriage and parent-child edges, and
 * the genome record of the focused character. Data comes from /api/debug/growth/lineage and
 * /api/debug/growth/genome. Every request needs an npcRef built through the shared helper.
 */
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { fetchCharacters, fetchLineageTree, fetchGenome } from '@/shared/api'
import { npcRef as toNpcRef } from '@/shared/npcRef'
import PageHeader from '@/shared/layout/PageHeader.vue'
// Shared empty state component
import EmptyState from '@/shared/components/EmptyState.vue'

const route = useRoute()
const { t } = useI18n()
const projectId = computed(() => Number(route.params.id))

const characters = ref([])
const npcRef = ref(null)
const tree = ref(null)
const genome = ref(null)
const loading = ref(false)
/** Load failure shown as an alert at the top. */
const loadError = ref('')

/** Character to canonical npc:{id} reference, using the backend field when present. */
function refOf(ch) {
  return ch?.npcRef || toNpcRef(ch?.id) || null
}

/** Selector label with stage and age when present. */
function charLabel(ch) {
  const parts = []
  if (ch?.stage) parts.push(stageLabel(ch.stage))
  if (ch?.age != null) parts.push(t('lineage.characters.age', { age: ch.age }))
  return parts.length
    ? t('lineage.characters.withMeta', { name: ch.name, meta: parts.join(' ') })
    : ch?.name || t('lineage.characters.unnamed')
}

/** Generation column for each relation label returned by the backend. */
const GEN = {
  祖辈: -2,
  祖父: -2,
  祖母: -2,
  外祖父: -2,
  外祖母: -2,
  祖辈配偶: -2,
  父亲: -1,
  母亲: -1,
  继父: -1,
  继母: -1,
  岳父: -1,
  岳母: -1,
  公公: -1,
  婆婆: -1,
  本人: 0,
  配偶: 0,
  兄弟姐妹: 0,
  亲属: 0,
  子女: 1,
  女婿: 1,
  儿媳: 1,
  孙辈: 2
}

const generations = computed(() => {
  if (!tree.value) return []
  const cols = [
    { key: 'g-2', title: t('lineage.tree.generations.ancestors'), gen: -2 },
    { key: 'g-1', title: t('lineage.tree.generations.parents'), gen: -1 },
    { key: 'g0', title: t('lineage.tree.generations.self'), gen: 0 },
    { key: 'g1', title: t('lineage.tree.generations.children'), gen: 1 }
  ]
  return cols.map((c) => ({
    ...c,
    nodes: (tree.value.nodes || []).filter((n) => (GEN[n.relation] ?? 0) === c.gen)
  }))
})

const focusName = computed(() => {
  if (!tree.value) return npcRef.value || '—'
  const n = (tree.value.nodes || []).find((x) => x.ref === tree.value.focus)
  return n ? n.name : tree.value.focus
})

const derivedList = computed(() => {
  const traits = genome.value?.geneLoci?.derived_traits || {}
  return [
    ...['OCEAN_OPENNESS', 'OCEAN_CONSCIENTIOUSNESS', 'OCEAN_EXTRAVERSION', 'OCEAN_AGREEABLENESS', 'OCEAN_NEUROTICISM'],
    ...['TEMPO_AROUSAL', 'TEMPO_RECOVERY', 'LEARN_SOCIAL', 'LEARN_HABIT', 'APTITUDE_GENERAL']
  ]
    .filter((k) => traits[k] != null)
    .map((k) => ({ key: k, value: traits[k] }))
})

const epigeneticMarks = computed(() => {
  const e = genome.value?.epigenetics
  if (!e) return []
  if (Array.isArray(e)) return e
  if (Array.isArray(e.marks)) return e.marks
  return []
})

async function loadCharacters() {
  try {
    characters.value = (await fetchCharacters(projectId.value)) || []
  } catch (e) {
    characters.value = []
    loadError.value = t('lineage.messages.charactersFailed', {
      message: e?.message || t('lineage.messages.unknownError')
    })
  }
}

async function loadAll() {
  if (!projectId.value || !npcRef.value) return
  loading.value = true
  loadError.value = ''
  try {
    const [treeRes, genomeRes] = await Promise.all([
      fetchLineageTree(projectId.value, npcRef.value),
      fetchGenome(projectId.value, npcRef.value)
    ])
    tree.value = treeRes
    genome.value = genomeRes
  } catch (e) {
    tree.value = null
    genome.value = null
    loadError.value = t('lineage.messages.lineageFailed', {
      message: e?.message || t('lineage.messages.unknownError')
    })
    console.error('[lineage] load failed', e)
  } finally {
    loading.value = false
  }
}

function switchFocus(ref) {
  if (ref && ref !== npcRef.value) {
    npcRef.value = ref
    loadAll()
  }
}

function refName(ref) {
  if (!ref) return '—'
  const ch = characters.value.find((c) => c.npcRef === ref)
  return ch ? ch.name : ref
}

const STAGE_CODES = [
  'INFANT',
  'TODDLER',
  'CHILD',
  'ADOLESCENT',
  'YOUTH',
  'PRIME',
  'MIDDLE',
  'ELDER',
  'ANCIENT',
  'DECEASED'
]

function stageLabel(s) {
  return STAGE_CODES.includes(s) ? t(`lineage.stages.${s}`) : s || '—'
}

const RELATION_KEYS = {
  本人: 'self',
  配偶: 'spouse',
  父亲: 'father',
  母亲: 'mother',
  子女: 'child',
  兄弟姐妹: 'sibling',
  祖父: 'grandfather',
  祖母: 'grandmother',
  继母: 'stepmother',
  继父: 'stepfather',
  亲属: 'relative',
  祖辈: 'grandparent',
  外祖父: 'maternalGrandfather',
  外祖母: 'maternalGrandmother',
  祖辈配偶: 'grandparentSpouse',
  岳父: 'fatherInLaw',
  岳母: 'motherInLaw',
  公公: 'husbandFather',
  婆婆: 'husbandMother',
  女婿: 'sonInLaw',
  儿媳: 'daughterInLaw',
  孙辈: 'grandchild'
}

function relationLabel(value) {
  const key = RELATION_KEYS[value]
  return key ? t(`lineage.relations.${key}`) : value || '—'
}

function genderType(g) {
  return g === '女' ? 'danger' : 'success'
}

function genderLabel(g) {
  if (g === '女') return t('lineage.genders.female')
  if (g === '男') return t('lineage.genders.male')
  return g || '—'
}

function relTagType(r) {
  if (!r) return 'info'
  if (['本人', '配偶'].includes(r)) return 'danger'
  if (['父亲', '母亲', '祖父', '祖母', '外祖父', '外祖母'].includes(r)) return 'success'
  if (['子女'].includes(r)) return 'warning'
  return 'info'
}

/** Whether an edge is a marriage; the backend stores the lower-case code. */
function isMarriage(row) {
  const type = String(row?.type || '').toLowerCase()
  return type === 'marriage'
}

/** Edge relation label from its code and edge type. */
function relLabel(r, type) {
  if (r === 'father') return t('lineage.relations.edgeFather')
  if (r === 'mother') return t('lineage.relations.edgeMother')
  if (r) return r
  return String(type || '').toLowerCase() === 'marriage' ? t('lineage.relations.spouse') : '—'
}

function sourceLabel(s) {
  return ['inherited', 'inferred', 'random'].includes(s) ? t(`lineage.sources.${s}`) : s || '—'
}

function traitLabel(k) {
  const keys = [
    'OCEAN_OPENNESS',
    'OCEAN_CONSCIENTIOUSNESS',
    'OCEAN_EXTRAVERSION',
    'OCEAN_AGREEABLENESS',
    'OCEAN_NEUROTICISM',
    'TEMPO_AROUSAL',
    'TEMPO_RECOVERY',
    'LEARN_SOCIAL',
    'LEARN_HABIT',
    'APTITUDE_GENERAL'
  ]
  return keys.includes(k) ? t(`lineage.traits.${k}`) : k
}

function epiTargetLabel(target) {
  return ['NEUROTICISM', 'METABOLISM', 'EXTRAVERSION', 'AGREEABLENESS'].includes(target)
    ? t(`lineage.epigenetic.${target}`)
    : target || '—'
}

watch(projectId, () => {
  npcRef.value = null
  tree.value = null
  genome.value = null
  loadCharacters()
})

onMounted(async () => {
  await loadCharacters()
  // Focus the first special NPC when one exists.
  const first = characters.value.find((c) => c.type === 'special') || characters.value[0]
  const ref = refOf(first)
  if (ref) {
    npcRef.value = ref
    await loadAll()
  }
})
</script>

<style scoped>
.lineage-view {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* Selector width in the page header actions */
.lg-select {
  width: 280px;
}
/* Load failure alert */
.lg-error {
  margin: 0;
}

.lg-card {
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  margin-bottom: 12px;
}
.lg-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
}

/* Generation columns hug their content instead of stretching to the tallest column. */
.lg-tree {
  display: grid;
  grid-template-columns: repeat(4, minmax(150px, 1fr));
  gap: 10px;
  overflow-x: auto;
  align-items: start;
}
.lg-gen {
  background: var(--bg-layer-2, #f5f7fb);
  border: 1px dashed var(--border-l1);
  border-radius: var(--radius-md);
  padding: 10px;
  min-width: 150px;
}
.lg-gen-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.lg-gen-cards {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.lg-gen-empty {
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
  padding: 6px 0;
}

.lg-node {
  background: var(--bg-page, #fff);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 8px 10px;
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
  position: relative;
}
.lg-node:hover {
  border-color: var(--accent-border, #9db8ff);
  box-shadow: var(--shadow-lv1);
}
.lg-node.focus {
  border-color: var(--brand-primary, #1d5cff);
  box-shadow: 0 0 0 2px var(--accent-soft, #e8efff);
}
.lg-node.deceased {
  opacity: 0.55;
  filter: grayscale(0.6);
}
.lg-node-name {
  font-weight: 600;
  font-size: var(--fs-body);
  color: var(--text-primary);
}
.lg-node-rel {
  margin: 4px 0;
}
.lg-node-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
}
.lg-node-stage {
}
.lg-node-age {
}
.lg-node-dead {
  position: absolute;
  top: 6px;
  right: 8px;
  font-size: var(--fs-meta);
  color: var(--state-error, #f56c6c);
  font-weight: 600;
}
.lg-tree-hint {
  margin-top: 8px;
  font-size: var(--fs-body-sm);
  color: var(--text-placeholder);
}

/* Lineage edges */
.lg-rel {
  font-size: var(--fs-body-sm);
}
.lg-ref {
  font-size: var(--fs-body-sm);
  color: var(--text-primary);
}
.lg-arrow {
  margin: 0 6px;
  color: var(--text-placeholder);
}

/* Genome record */
.lg-genome-src {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-bottom: 8px;
}
.lg-genome-sec-title {
  font-size: var(--fs-body);
  font-weight: 600;
  color: var(--text-secondary);
  margin: 10px 0 6px;
  border-top: 1px dashed var(--border-l1);
  padding-top: 8px;
}
.lg-trait {
  margin-bottom: 6px;
}
.lg-trait-head {
  display: flex;
  justify-content: space-between;
  font-size: var(--fs-body-sm);
  margin-bottom: 2px;
}
.lg-trait-key {
  color: var(--text-regular);
}
.lg-trait-val {
  font-family: var(--font-mono, monospace);
  color: var(--text-secondary);
}
.lg-epi-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.lg-epi-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-body-sm);
  background: var(--bg-layer-2, #f5f7fb);
  border-radius: var(--radius-sm);
  padding: 6px 8px;
}
.lg-epi-target {
  font-weight: 600;
  color: var(--text-primary);
}
.lg-epi-factor {
  font-family: var(--font-mono, monospace);
  color: var(--state-warning, #e6a23c);
}
.lg-epi-src {
  color: var(--text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* Phone: the generation strip is a four-column grid with a sideways scroll, which hides two of the
   four generations behind a gesture the page never advertises. Stacked, every generation reads
   top to bottom in the same order as the title explains. */
html[data-viewport='phone'] .lg-tree {
  grid-template-columns: 1fr;
}
html[data-viewport='phone'] .lg-gen-cards {
  flex-wrap: wrap;
}
html[data-viewport='phone'] .lg-select {
  width: 100%;
}
</style>
