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
  <!--
    Getting started tutorial center. Each chapter is an actionable checklist with real entries,
    distinct from the one-time guided tour that explains why the interface looks this way.
  -->
  <AppShell
    mode="global"
    :brand-label="t('tutorial.shell.brandLabel')"
    :breadcrumb="t('tutorial.shell.breadcrumb')"
    :show-sidebar="false"
    :show-back="true"
    back-to="/"
  >
    <div class="content-col tutorial-page">
      <PageHeader :title="t('tutorial.header.title')" :desc="t('tutorial.header.desc')">
        <template #actions>
          <el-button size="small" @click="replayTour">
            <el-icon><HIcon name="ic_public_highlight" /></el-icon>&nbsp;{{ t('tutorial.header.replayTour') }}
          </el-button>
          <el-button size="small" @click="replayFirstRunGuide">
            <el-icon><HIcon name="MagicStick" /></el-icon>&nbsp;{{ t('tutorial.header.replayGuide') }}
          </el-button>
          <el-button size="small" :disabled="!doneCount" @click="resetProgress">{{ t('tutorial.header.resetProgress') }}</el-button>
        </template>
      </PageHeader>

      <!-- Progress -->
      <div class="tut-progress">
        <el-progress :percentage="percent" :stroke-width="10" :show-text="false" />
        <span class="tut-progress-text">{{ t('tutorial.progress.text', { done: doneCount, total: chapters.length }) }}</span>
        <span v-if="percent === 100" class="tut-progress-done">{{ t('tutorial.progress.allDone') }}</span>
      </div>

      <!-- Chapter cards -->
      <div class="tut-grid">
        <section v-for="(ch, i) in chapters" :key="ch.key" class="tut-card" :class="{ done: isDone(ch.key) }">
          <header class="tut-card-head">
            <span class="tut-card-idx">{{ i + 1 }}</span>
            <el-icon :size="16"><HIcon :name="ch.icon" /></el-icon>
            <span class="tut-card-title">{{ ch.title }}</span>
            <el-tag v-if="isDone(ch.key)" size="small" type="success" effect="plain">{{ t('tutorial.progress.done') }}</el-tag>
          </header>
          <p class="tut-card-desc">{{ ch.desc }}</p>
          <ul class="tut-steps">
            <li v-for="(s, si) in ch.steps" :key="si">{{ s }}</li>
          </ul>
          <div class="tut-card-foot">
            <el-button
              v-for="a in ch.actions"
              :key="a.route || a.drawer"
              size="small"
              :type="a.primary ? 'primary' : 'default'"
              :plain="!a.primary"
              @click="go(a)"
              >{{ a.label }}</el-button
            >
            <span class="tut-spacer"></span>
            <el-button size="small" text @click="toggleDone(ch.key)">
              {{ isDone(ch.key) ? t('tutorial.progress.undoChip') : t('tutorial.progress.markDone') }}
            </el-button>
          </div>
        </section>
      </div>

      <!-- Demo project -->
      <section class="tut-demo tech-card">
        <header class="tut-card-head">
          <el-icon :size="16"><HIcon name="ic_gallery_map_all" /></el-icon>
          <span class="tut-card-title">{{ t('tutorial.demo.label') }}{{ t('tutorial.demo.name') }}</span>
        </header>
        <p class="tut-card-desc">
          {{ t('tutorial.demo.descLead') }}<code>1</code>{{ t('tutorial.demo.descAfterCode') }}
        </p>
        <div class="tut-card-foot">
          <el-button size="small" type="primary" @click="go('/world/1/dashboard')">{{ t('tutorial.demo.openDashboard') }}</el-button>
          <el-button size="small" plain @click="go('/world/1/chat')">{{ t('tutorial.demo.chat') }}</el-button>
          <el-button size="small" plain @click="go('/world/1/sandbox')">{{ t('tutorial.demo.map') }}</el-button>
          <el-button size="small" plain @click="go('/world/1/timeline')">{{ t('tutorial.demo.timeline') }}</el-button>
        </div>
      </section>

      <section class="tut-note">
        <p>
          <strong>{{ t('tutorial.note.whyTitle') }}</strong>{{ t('tutorial.note.whyBody') }}
        </p>
        <p>
          {{ t('tutorial.note.tavernBody') }}
        </p>
      </section>
    </div>
  </AppShell>
</template>

<script setup>
/**
 * Tutorial center: a static chapter checklist, completion progress kept in localStorage as an
 * interface preference, direct entry buttons, the tour replay and a progress reset.
 */
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import AppShell from '@/shared/layout/AppShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'
import { useLayoutStore } from '@/shared/store/layout'
import { replayGuide } from '@/shared/onboarding/firstRunGuide'

const router = useRouter()
const layout = useLayoutStore()
const { t } = useI18n()

/** Versioned localStorage key; changing the shape uses a new key. */
const STORE_KEY = 'holzyn.tutorial.v1'

/** Built-in demo project id. */
const DEMO_PROJECT_ID = 1

/** Completed chapter keys. */
const done = ref(loadDone())

/** Chapter list; each action targets a real route or drawer. */
const chapters = computed(() => [
  {
    key: 'concept',
    icon: 'ic_public_albums',
    title: t('tutorial.chapters.concept.title'),
    desc: t('tutorial.chapters.concept.desc'),
    steps: [
      t('tutorial.chapters.concept.step1'),
      t('tutorial.chapters.concept.step2'),
      t('tutorial.chapters.concept.step3')
    ],
    actions: [{ label: t('tutorial.chapters.concept.actionGallery'), route: '/', primary: true }]
  },
  {
    key: 'start',
    icon: 'ic_public_add',
    title: t('tutorial.chapters.start.title'),
    desc: t('tutorial.chapters.start.desc'),
    steps: [
      t('tutorial.chapters.start.step1'),
      t('tutorial.chapters.start.step2'),
      t('tutorial.chapters.start.step3')
    ],
    actions: [
      { label: t('tutorial.chapters.start.actionNew'), route: '/world/new', primary: true },
      {
        label: t('tutorial.chapters.start.actionDemoSkip'),
        route: `/world/${DEMO_PROJECT_ID}/dashboard`
      }
    ]
  },
  {
    key: 'domains',
    icon: 'ic_public_view_list',
    title: t('tutorial.chapters.domains.title'),
    desc: t('tutorial.chapters.domains.desc'),
    steps: [
      t('tutorial.chapters.domains.step1'),
      t('tutorial.chapters.domains.step2'),
      t('tutorial.chapters.domains.step3'),
      t('tutorial.chapters.domains.step4'),
      t('tutorial.chapters.domains.step5'),
      t('tutorial.chapters.domains.step6')
    ],
    actions: [
      {
        label: t('tutorial.chapters.domains.actionWorld'),
        route: `/world/${DEMO_PROJECT_ID}/world`,
        primary: true
      },
      {
        label: t('tutorial.chapters.domains.actionCharacters'),
        route: `/world/${DEMO_PROJECT_ID}/characters`
      }
    ]
  },
  {
    key: 'interact',
    icon: 'ic_public_connection',
    title: t('tutorial.chapters.interact.title'),
    desc: t('tutorial.chapters.interact.desc'),
    steps: [
      t('tutorial.chapters.interact.step1'),
      t('tutorial.chapters.interact.step2'),
      t('tutorial.chapters.interact.step3')
    ],
    actions: [
      {
        label: t('tutorial.chapters.interact.actionChat'),
        route: `/world/${DEMO_PROJECT_ID}/chat`,
        primary: true
      },
      { label: t('tutorial.chapters.interact.actionMap'), route: `/world/${DEMO_PROJECT_ID}/sandbox` }
    ]
  },
  {
    key: 'observe',
    icon: 'ic_public_view_list',
    title: t('tutorial.chapters.observe.title'),
    desc: t('tutorial.chapters.observe.desc'),
    steps: [
      t('tutorial.chapters.observe.step1'),
      t('tutorial.chapters.observe.step2'),
      t('tutorial.chapters.observe.step3')
    ],
    actions: [
      {
        label: t('tutorial.chapters.observe.actionUsage'),
        route: `/world/${DEMO_PROJECT_ID}/settings/usage`,
        primary: true
      },
      { label: t('tutorial.chapters.observe.actionDebug'), route: '/debug/' }
    ]
  },
  {
    key: 'keys',
    icon: 'ic_public_highlight',
    title: t('tutorial.chapters.keys.title'),
    desc: t('tutorial.chapters.keys.desc'),
    steps: [
      t('tutorial.chapters.keys.step1'),
      t('tutorial.chapters.keys.step2'),
      t('tutorial.chapters.keys.step3'),
      t('tutorial.chapters.keys.step4')
    ],
    actions: [
      {
        label: t('tutorial.chapters.keys.actionAppearance'),
        route: `/world/${DEMO_PROJECT_ID}/settings/appearance`,
        primary: true
      },
      { label: t('tutorial.chapters.keys.actionShortcuts'), drawer: 'help' }
    ]
  }
])

/** Progress percentage. */
const percent = computed(() => Math.round((doneCount.value / chapters.value.length) * 100))

/** Number of completed chapters that still exist. */
const doneCount = computed(() => chapters.value.filter((c) => done.value.includes(c.key)).length)

/** Read progress. */
function loadDone() {
  try {
    const raw = localStorage.getItem(STORE_KEY)
    const parsed = raw ? JSON.parse(raw) : null
    return Array.isArray(parsed) ? parsed : []
  } catch (_) {
    return []
  }
}

/** Write progress. */
function persist() {
  try {
    localStorage.setItem(STORE_KEY, JSON.stringify(done.value))
  } catch (_) {
    /* Stay silent in private mode. */
  }
}

/** Whether a chapter is complete. */
function isDone(key) {
  return done.value.includes(key)
}

/** Toggle a chapter's completion. */
function toggleDone(key) {
  done.value = isDone(key) ? done.value.filter((k) => k !== key) : [...done.value, key]
  persist()
}

/** Reset progress. */
function resetProgress() {
  done.value = []
  persist()
}

/** Navigate or open a drawer; accepts a route string or an action object. */
function go(target) {
  const action = typeof target === 'string' ? { route: target } : target || {}
  if (action.drawer) {
    layout.openDrawer(action.drawer)
    return
  }
  if (!action.route) return
  if (action.route === '/debug/') {
    window.open('/debug/', '_blank', 'noopener')
    return
  }
  router.push(action.route)
}

/** Replay the interface tour by clearing its seen flag first. */
function replayTour() {
  layout.resetTour()
  layout.startTour()
}

/** Replay the first-run guide through the shared onboarding state and return to the gallery. */
async function replayFirstRunGuide() {
  await replayGuide()
  router.push('/')
}
</script>

<style scoped>
  /* One content column for every page: the width comes from --content-max-w, never from a tier. */
  .tutorial-page {
    display: flex;
    flex-direction: column;
    gap: 14px;
    width: 100%;
    max-width: var(--content-max-w, 1440px);
    margin: 0 auto;
  }

.tut-progress {
  display: flex;
  align-items: center;
  gap: 12px;
}
.tut-progress :deep(.el-progress) {
  flex: 1;
}
.tut-progress-text {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  white-space: nowrap;
}
.tut-progress-done {
  font-size: var(--fs-body);
  color: var(--state-success);
}

.tut-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(360px, 100%), 1fr));
  gap: 14px;
}
.tut-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px;
  background: var(--bg-layer-1);
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv1);
}
.tut-card.done {
  border-color: var(--state-success);
}
.tut-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.tut-card-idx {
  width: 22px;
  height: 22px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: var(--fs-body-sm);
  font-weight: 700;
  color: var(--accent-text);
  background: var(--accent-soft);
  border-radius: var(--radius-circle);
}
.tut-card-title {
  flex: 1;
  font-weight: 600;
  color: var(--text-primary);
}
.tut-card-desc {
  margin: 0;
  font-size: var(--fs-body);
  color: var(--text-secondary);
  line-height: 1.7;
}
.tut-steps {
  margin: 0;
  padding-left: 1.1em;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.tut-steps li {
  font-size: var(--fs-body);
  color: var(--text-regular);
  line-height: 1.7;
}
.tut-card-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: auto;
}
.tut-spacer {
  flex: 1;
}

.tut-demo {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.tut-note {
  padding: 14px 16px;
  font-size: var(--fs-body);
  line-height: 1.8;
  color: var(--text-secondary);
  background: var(--bg-layer-2);
  border-radius: var(--radius-md);
}
.tut-note p {
  margin: 0 0 8px;
}
.tut-note p:last-child {
  margin-bottom: 0;
}
.tut-note code {
  padding: 1px 5px;
  background: var(--bg-layer-1);
  border-radius: var(--radius-xs);
  font-family: var(--dsw-font-family-code);
}
</style>
