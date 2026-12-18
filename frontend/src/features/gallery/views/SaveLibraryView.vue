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
  <!-- World gallery, the app landing page. World data is stored as archive directories, but the
       interface keeps showing worlds rather than save slots. The list reads the catalog summary
       columns, so no world database has to be mounted to render a card. -->
  <AppShell mode="global" brand-label="HolzynActor" :show-sidebar="false" :show-back="false">
    <div class="library-scene">
      <div class="content-col">
        <PageHeader :title="t('gallery.library.title')" :desc="headerDesc">
          <template #actions>
            <SettingsButton @click="openSettings()" />
            <el-button plain :disabled="busy" @click="load">
              <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('common.action.refresh') }}
            </el-button>
            <!-- Import accepts a world package or another plugin content block; the backend reads
                 the manifest and dispatches. A world package always becomes a new world. -->
            <el-button plain :disabled="busy || importing" :loading="importing" @click="pickImportFile">
              <el-icon><HIcon name="Upload" /></el-icon>&nbsp;{{ t('gallery.library.importArchive') }}
            </el-button>
            <!-- data-tour: spotlight target for step two of the onboarding tour. -->
            <el-button type="primary" :disabled="busy" data-tour="fr-add-project" @click="goNewWorld">
              <el-icon><HIcon name="Plus" /></el-icon>&nbsp;{{ t('gallery.library.newWorld') }}
            </el-button>
            <input
              ref="fileInputRef"
              type="file"
              accept=".holzyn,.zip"
              class="library-file-input"
              @change="onImportFilePicked"
            />
            <!-- Cover upload keeps its own input so the two never clear each other's value. -->
            <input
              ref="coverInputRef"
              type="file"
              accept="image/png,image/jpeg,.png,.jpg,.jpeg"
              class="library-file-input"
              @change="onCoverPicked"
            />
          </template>
        </PageHeader>

        <!-- No model configured: warn without blocking, because the world still loads. -->
        <el-alert
          v-if="showApiBanner"
          class="library-api-banner"
          type="warning"
          show-icon
          :closable="true"
          @close="dismissApiBanner"
          :title="t('gallery.library.apiBanner.title')"
          :description="t('gallery.library.apiBanner.desc')"
        >
          <template #default>
            <el-button size="small" type="warning" plain @click="openSettings('apis')">{{
              t('gallery.library.apiBanner.action')
            }}</el-button>
          </template>
        </el-alert>

        <div v-if="loading && worlds.length === 0" v-loading="true" class="library-loading" />
        <EmptyState
          v-else-if="worlds.length === 0"
          size="page"
          icon="ic_gallery_map_all"
          :title="t('gallery.library.empty.title')"
          :desc="t('gallery.library.empty.desc')"
          :primary-text="t('gallery.library.empty.primary')"
          :secondary-text="t('gallery.library.empty.secondary')"
          @primary="goNewWorld"
          @secondary="openSettings('apis')"
        />
        <template v-else>
          <section class="library-section">
            <div class="section-head">
              <div>
                <div class="section-title">{{ t('gallery.library.section.title') }}</div>
                <div class="section-sub">{{ t('gallery.library.section.count', { count: worlds.length }) }}</div>
              </div>
              <el-input
                v-model="searchText"
                :placeholder="t('gallery.library.section.search')"
                clearable
                class="all-search"
                :prefix-icon="Search"
              />
            </div>

            <div v-if="filteredWorlds.length === 0" class="section-empty">{{ t('gallery.library.section.empty') }}</div>
            <div v-else class="world-grid">
              <!-- data-tour and data-guide-demo mark the spotlight target for tour step three; the
                   demo card is chosen by the same rule the tour uses, so both point at one world. -->
              <div
                v-for="w in filteredWorlds"
                :key="w.id"
                class="world-card tech-card"
                :class="{ 'is-broken': !w.mountable }"
                data-tour="project-card"
                :data-guide-demo="w.id === guideDemoId ? '1' : null"
              >
                <!-- A cover when there is one, otherwise the built-in card back; both get a bottom
                     gradient so the corner tag stays readable. The cover carries no world name. -->
                <div
                  class="card-cover"
                  :class="{ 'is-back': !worldCoverUrl(w) }"
                  :style="coverStyle(w)"
                  @click="continueWorld(w)"
                >
                  <el-tag v-if="w.mounted" size="small" type="success" class="cover-tag">
                    {{ t('gallery.library.card.running') }}
                  </el-tag>
                  <el-tag v-else-if="w.characterCount" size="small" class="cover-tag">
                    {{ t('gallery.library.card.characters', { count: w.characterCount }) }}
                  </el-tag>
                </div>
                <div class="card-body">
                  <div class="card-name" :title="w.name" @click="continueWorld(w)">
                    <!-- The name needs its own box to ellipsise: a bare text node is not a flex item
                         and silently ran past the card edge once the column got narrow. -->
                    <span class="card-name-text">{{ w.name || t('gallery.library.card.untitled') }}</span>
                    <!-- Genre and scale, so the card says what kind of world this is at a glance. -->
                    <el-tag v-if="classifyText(w)" size="small" type="info" effect="plain" class="name-tag">
                      {{ classifyText(w) }}
                    </el-tag>
                  </div>
                  <div class="card-summary" :title="w.summary">{{ summaryText(w) }}</div>
                  <!-- Initialization state: an unfinished world gets its entry right here. -->
                  <div v-if="initState(w)" class="card-init">
                    <template v-if="initState(w) === 'pending'">
                      <el-tag size="small" type="warning" effect="plain">{{ initBriefText(w) }}</el-tag>
                      <el-button size="small" type="warning" link @click="goInit(w)">
                        {{ t('gallery.library.card.continueInit') }}
                      </el-button>
                    </template>
                    <el-tag v-else-if="initState(w) === 'degraded'" size="small" type="info" effect="plain">
                      {{ t('gallery.library.card.initDegraded') }}
                    </el-tag>
                    <el-tag v-else size="small" type="success" effect="plain">
                      {{ t('gallery.library.card.initDone') }}
                    </el-tag>
                  </div>
                  <div class="card-meta">
                    <span class="meta-item" :title="gameClockTitle(w)">
                      <el-icon><HIcon name="AlarmClock" /></el-icon>{{ gameClockText(w) }}
                    </span>
                    <span class="meta-item" :title="t('gallery.library.meta.size')">
                      <el-icon><HIcon name="Document" /></el-icon>{{ sizeText(w.sizeBytes) }}
                    </span>
                    <span class="meta-item" :title="t('gallery.library.meta.lastOpened')">
                      <el-icon><HIcon name="Clock" /></el-icon>{{ relativeText(w.lastOpenedAt) }}
                    </span>
                  </div>
                  <div class="card-foot">
                    <!-- A mounted world already shows the running tag on its cover. -->
                    <el-tag v-if="!w.mounted" size="small" effect="light" :type="statusType(w.worldStatus)">
                      {{ tBackend('worldStatus', w.worldStatus, w.worldStatusLabel) }}
                    </el-tag>
                    <div class="foot-actions">
                      <el-button
                        size="small"
                        type="primary"
                        :disabled="busy || (!w.mountable && !w.mounted)"
                        @click="continueWorld(w)"
                      >
                        {{ w.mounted ? t('gallery.library.card.resume') : t('gallery.library.card.open') }}
                      </el-button>
                      <el-dropdown trigger="click" @command="(cmd) => onCommand(cmd, w)">
                        <el-button size="small" text :disabled="busy"
                          ><el-icon><HIcon name="MoreFilled" /></el-icon
                        ></el-button>
                        <template #dropdown>
                          <el-dropdown-menu>
                            <el-dropdown-item command="init">{{ t('gallery.library.menu.init') }}</el-dropdown-item>
                            <el-dropdown-item command="rename">{{ t('gallery.library.menu.rename') }}</el-dropdown-item>
                            <el-dropdown-item command="cover">
                              {{
                                w.coverUrl
                                  ? t('gallery.library.menu.changeCover')
                                  : t('gallery.library.menu.uploadCover')
                              }}
                            </el-dropdown-item>
                            <el-dropdown-item v-if="w.coverUrl" command="cover-remove">
                              {{ t('gallery.library.menu.removeCover') }}
                            </el-dropdown-item>
                            <el-dropdown-item command="manifest">{{
                              t('gallery.library.menu.manifest')
                            }}</el-dropdown-item>
                            <el-dropdown-item command="export" :disabled="!!w.mounted" divided>
                              {{ t('gallery.library.menu.export') }}</el-dropdown-item
                            >
                            <el-dropdown-item command="delete">{{ t('gallery.library.menu.delete') }}</el-dropdown-item>
                          </el-dropdown-menu>
                        </template>
                      </el-dropdown>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </section>
        </template>
      </div>
    </div>

    <!-- World settings: catalog only, so renaming never touches the world database. -->
    <el-dialog
      v-model="metaDialog.visible"
      :title="t('gallery.library.meta.title')"
      width="520px"
      :close-on-click-modal="false"
    >
      <el-form label-width="96px">
        <el-form-item :label="t('gallery.library.meta.name')">
          <el-input
            v-model="metaDialog.name"
            maxlength="100"
            show-word-limit
            :placeholder="t('gallery.library.meta.name')"
          />
        </el-form-item>
        <el-form-item :label="t('gallery.library.meta.summary')">
          <el-input
            v-model="metaDialog.summary"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            :placeholder="t('gallery.library.meta.summaryPlaceholder')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="metaDialog.visible = false">{{ t('common.action.cancel') }}</el-button>
        <el-button type="primary" :loading="busy" @click="saveMeta">{{ t('common.action.save') }}</el-button>
      </template>
    </el-dialog>

    <!-- World manifest: read only JSON, for answering which build created this world. -->
    <el-dialog v-model="manifestDialog.visible" :title="t('gallery.library.manifest.title')" width="720px">
      <pre class="manifest-pre">{{ manifestDialog.text }}</pre>
    </el-dialog>
  </AppShell>
</template>

<script setup>
/**
 * World gallery, the application landing page.
 *
 * Reads the catalog summary columns rather than the project list plus a character count query per
 * row, so no card needs a mounted world. Data lives per archive directory while the wording stays
 * "world" everywhere, because that is what the user opens.
 *
 * Opening mounts a world and rejects a second one with 409; creating jumps to the dedicated route
 * so there is one creation entry; archiving moves the directory aside and soft deletes the index;
 * world settings writes the catalog only.
 */
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import AppShell from '@/shared/layout/AppShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'
import EmptyState from '@/shared/components/EmptyState.vue'
import HIcon from '@/shared/components/HIcon.vue'
import SettingsButton from '@/shared/components/SettingsButton.vue'
import { openSettings, settingsClosedTick } from '@/shared/layout/settingsEntry'
import {
  fetchWorlds,
  openWorld,
  deleteWorld,
  updateWorldMeta,
  fetchWorldManifest,
  exportWorld,
  importArchive,
  worldCoverUrl,
  uploadWorldCover,
  removeWorldCover,
  fetchAiReadiness
} from '@/shared/api'
import { pickGuideProject } from '@/shared/onboarding/guideProject'
import { formatElapsedDay, formatWorldTimeMinute } from '@/shared/worldClock'
import { genreLabel } from '@/shared/worldGenres'
import { tBackend } from '@/i18n/resolve'
import cardBackUrl from '@/assets/world-card-back.svg'

const { t } = useI18n()
const router = useRouter()
const loading = ref(false)
const busy = ref(false)
const worlds = ref([])
const searchText = ref('')

/** Whether a model is configured at any level, as judged by the backend readiness probe. */
const apiReady = ref(false)

/** Set once the user dismisses the banner; remembered in localStorage. */
const bannerDismissed = ref(false)

/** Banner shows only when nothing is configured and the user has not dismissed it. */
const showApiBanner = computed(() => !apiReady.value && !bannerDismissed.value)

const metaDialog = ref({ visible: false, id: null, name: '', summary: '' })
const manifestDialog = ref({ visible: false, text: '' })

/** Import in progress: disables the button and shows its spinner. */
const importing = ref(false)

/** Hidden file input for importing a world. */
const fileInputRef = ref(null)

/** Hidden file input for uploading a cover. */
const coverInputRef = ref(null)

/** World whose cover is being replaced; the input is shared, so the target is remembered here. */
const coverTargetId = ref(null)

const headerDesc = computed(() =>
  worlds.value.length ? t('gallery.library.descActive') : t('gallery.library.descEmpty')
)

const filteredWorlds = computed(() => {
  const key = searchText.value.trim().toLowerCase()
  if (!key) return worlds.value
  return worlds.value.filter((w) => (w.name || '').toLowerCase().includes(key))
})

/**
 * Example world the onboarding tour points at, chosen by the same rule FirstRunGuide uses so the
 * tour text and the spotlight cannot name two different cards. A hidden target falls back to a
 * centred spotlight, which is intended.
 */
const guideDemoId = computed(() => pickGuideProject(worlds.value)?.id ?? null)

/** Read the world list; catalog only, never mounting a world. */
async function load() {
  loading.value = true
  try {
    const list = await fetchWorlds()
    worlds.value = Array.isArray(list) ? list : []
  } catch (e) {
    ElMessage.error(t('gallery.library.message.loadFailed', { error: e?.message || t('common.text.unknownError') }))
  } finally {
    loading.value = false
  }
}

/** Open a world and enter its sandbox; a 409 means another world is already mounted. */
async function continueWorld(w) {
  if (busy.value || !w) return
  if (w.mounted) {
    router.push(`/world/${w.id}/sandbox`)
    return
  }
  if (!w.mountable) {
    ElMessage.warning(
      t('gallery.library.message.notMountable', {
        status: tBackend('worldStatus', w.worldStatus, w.worldStatusLabel)
      })
    )
    return
  }
  busy.value = true
  try {
    await openWorld(w.id)
    ElMessage.success(t('gallery.library.message.opened', { name: w.name || w.id }))
    router.push(`/world/${w.id}/sandbox`)
  } catch (e) {
    const msg = e?.message || t('gallery.library.message.openFailed')
    ElMessage.error(msg)
    if (String(msg).includes('WORLD_BUSY')) {
      await load()
    }
  } finally {
    busy.value = false
  }
}

function goNewWorld() {
  router.push('/world/new')
}

/**
 * Initialization state in three buckets, with null meaning the snapshot is unknown.
 *
 * The value comes from the catalog snapshot that WorldInitStatusService refreshes on every change.
 * An unknown state shows no tag: worlds built before the snapshot existed are long since
 * initialized, and claiming otherwise sends the user on a pointless trip.
 */
function initState(w) {
  const s = w?.initStatus
  if (!s) return ''
  if (s === 'DONE') return 'done'
  if (s === 'DEGRADED') return 'degraded'
  return 'pending'
}

/** Short initialization label for a pending card. */
function initBriefText(w) {
  const done = w?.initDone
  const total = w?.initTotal
  if (w?.initStatus === 'NOT_STARTED') return t('gallery.library.card.initNotStarted')
  if (done == null || !total) return t('gallery.library.card.initPending')
  return t('gallery.library.card.initProgress', { done, total })
}

/** Genre and mode label, omitted entirely when both are missing. */
function classifyText(w) {
  const genre = genreLabel(w?.genre)
  const modeLabel = tBackend('worldMode', worldModeKey(w))
  if (genre && modeLabel) return t('gallery.library.card.classify', { genre, mode: modeLabel })
  return genre || modeLabel
}

/** Mode key of a card, mapping the older four step snapshots onto the current two. */
function worldModeKey(w) {
  const raw = String(w?.worldMode || w?.tone || '').trim()
  if (raw === 'daily' || raw === 'normal') return raw
  if (raw === 'casual' || raw === 'light') return 'daily'
  return 'normal'
}

/**
 * Card summary without the creation source prefix.
 *
 * The prefix only says how the world was created, which the flow already shows, and it pushes the
 * real summary out of the two line clamp.
 */
function summaryText(w) {
  const raw = (w?.summary || '').trim()
  if (!raw) return t('gallery.library.card.noSummary')
  return raw.replace(/^由\s*[「『][^」』]{1,12}[」』]\s*(创建|生成|发散)\s*[：:]\s*/, '')
}

/** Enter the initialization wizard of a world; it only reads state and never spends AI on load. */
function goInit(w) {
  if (!w?.id) return
  router.push(`/world/${w.id}/init`)
}

/** Card menu: initialize, rename, manifest, export, archive delete. */
async function onCommand(cmd, w) {
  if (cmd === 'init') {
    goInit(w)
    return
  }
  if (cmd === 'rename') {
    metaDialog.value = { visible: true, id: w.id, name: w.name || '', summary: w.summary || '' }
    return
  }
  if (cmd === 'cover') {
    coverTargetId.value = w.id
    coverInputRef.value?.click()
    return
  }
  if (cmd === 'cover-remove') {
    await removeCoverOf(w)
    return
  }
  if (cmd === 'export') {
    await exportWorldPackage(w)
    return
  }
  if (cmd === 'manifest') {
    try {
      const node = await fetchWorldManifest(w.id)
      manifestDialog.value = { visible: true, text: JSON.stringify(node, null, 2) }
    } catch (e) {
      ElMessage.error(
        t('gallery.library.message.manifestFailed', { error: e?.message || t('common.text.unknownError') })
      )
    }
    return
  }
  if (cmd === 'delete') {
    try {
      await ElMessageBox.confirm(
        t('gallery.library.delete.confirm', { name: w.name || w.id }),
        t('gallery.library.delete.title'),
        {
          type: 'warning',
          confirmButtonText: t('gallery.library.delete.confirmButton'),
          cancelButtonText: t('common.action.cancel')
        }
      )
    } catch (_) {
      return
    }
    busy.value = true
    try {
      const r = await deleteWorld(w.id)
      ElMessage.success(
        r?.archivedTo
          ? t('gallery.library.message.deletedWithPath', { path: r.archivedTo })
          : t('gallery.library.message.deleted')
      )
      await load()
    } catch (e) {
      ElMessage.error(t('gallery.library.message.deleteFailed', { error: e?.message || t('common.text.unknownError') }))
    } finally {
      busy.value = false
    }
  }
}

/**
 * Export a world as a .holzyn archive.
 *
 * Requires an unmounted world because the mounted database is locked by H2 and a copy would catch
 * a transaction mid flight. The menu entry is disabled while mounted; this guard covers a stale
 * menu that would otherwise start a doomed export.
 */
async function exportWorldPackage(w) {
  if (w.mounted) {
    ElMessage.warning(t('gallery.library.message.exportBusy'))
    return
  }
  busy.value = true
  const tip = ElMessage({
    message: t('gallery.library.message.exporting', { name: w.name || w.id }),
    duration: 0,
    type: 'info'
  })
  try {
    const { blob, fileName } = await exportWorld(w.id)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = fileName
    document.body.appendChild(a)
    a.click()
    a.remove()
    // Release the blob: a multi gigabyte tile pack would otherwise hold the tab hostage.
    setTimeout(() => URL.revokeObjectURL(url), 10000)
    ElMessage.success(t('gallery.library.message.exported', { file: fileName, size: sizeText(blob.size) }))
  } catch (e) {
    ElMessage.error(t('gallery.library.message.exportFailed', { error: e?.message || t('common.text.unknownError') }))
  } finally {
    tip.close()
    busy.value = false
  }
}

/** Open the file picker for importing an archive. */
function pickImportFile() {
  fileInputRef.value?.click()
}

/**
 * Hand the picked file to the generic import endpoint. The same extension can carry a world
 * package or another plugin content block, so the backend reads the manifest and dispatches.
 */
async function onImportFilePicked(ev) {
  const file = ev?.target?.files?.[0]
  if (ev?.target) ev.target.value = '' // Allow picking the same file twice.
  if (!file) return
  importing.value = true
  const tip = ElMessage({
    message: t('gallery.library.message.reading', { file: file.name }),
    duration: 0,
    type: 'info'
  })
  try {
    const outcome = await importArchive(file)
    tip.close()
    if (outcome?.kind === 'world') {
      const r = outcome.world
      await load()
      // Read the day count back from the refreshed list, so the toast and the card agree.
      const landed = worlds.value.find((w) => w.worldUid === r.worldUid)
      ElMessage.success(
        t('gallery.library.message.imported', {
          name: r.name,
          conflict: r.uidRewritten ? t('gallery.library.message.importedConflict') : '',
          characters: r.characterCount ?? 0,
          gameTime: dayCountText(landed?.elapsedGameSecond)
        })
      )
      return
    }
    const report = (outcome?.reports || [])[0]
    ElMessage.warning(
      report?.detail || t('gallery.library.message.importNothing', { kind: outcome?.kind || t('common.text.unknown') })
    )
  } catch (e) {
    tip.close()
    ElMessage.error(t('gallery.library.message.importFailed', { error: e?.message || t('common.text.unknownError') }))
  } finally {
    importing.value = false
  }
}

/**
 * Upload the picked cover immediately; the backend validates it, downscales it and writes the
 * index back. The input value is cleared first, otherwise picking the same image twice fires no
 * change event and the button looks dead.
 */
async function onCoverPicked(ev) {
  const file = ev?.target?.files?.[0]
  if (ev?.target) ev.target.value = ''
  const id = coverTargetId.value
  if (!file || !id) return
  busy.value = true
  const tip = ElMessage({ message: t('gallery.library.message.savingCover'), duration: 0, type: 'info' })
  try {
    await uploadWorldCover(id, file)
    tip.close()
    ElMessage.success(t('gallery.library.message.coverUpdated'))
    await load()
  } catch (e) {
    tip.close()
    ElMessage.error(t('gallery.library.message.coverFailed', { error: e?.message || t('common.text.unknownError') }))
  } finally {
    busy.value = false
    coverTargetId.value = null
  }
}

/** Remove a cover: delete the file, clear the index and fall back to the card back. */
async function removeCoverOf(w) {
  try {
    await ElMessageBox.confirm(
      t('gallery.library.cover.confirm', { name: w.name || w.id }),
      t('gallery.library.cover.title'),
      {
        type: 'warning',
        confirmButtonText: t('gallery.library.cover.remove'),
        cancelButtonText: t('common.action.cancel')
      }
    )
  } catch (_) {
    return
  }
  busy.value = true
  try {
    await removeWorldCover(w.id)
    ElMessage.success(t('gallery.library.message.coverRemoved'))
    await load()
  } catch (e) {
    ElMessage.error(
      t('gallery.library.message.coverRemoveFailed', { error: e?.message || t('common.text.unknownError') })
    )
  } finally {
    busy.value = false
  }
}

/** Save the world settings, which write the catalog only. */
async function saveMeta() {
  const { id, name, summary } = metaDialog.value
  busy.value = true
  try {
    const updated = await updateWorldMeta(id, { name, summary })
    const idx = worlds.value.findIndex((w) => w.id === id)
    if (idx >= 0 && updated) worlds.value[idx] = { ...worlds.value[idx], ...updated }
    metaDialog.value.visible = false
    ElMessage.success(t('gallery.library.message.saved'))
  } catch (e) {
    ElMessage.error(t('gallery.library.message.saveFailed', { error: e?.message || t('common.text.unknownError') }))
  } finally {
    busy.value = false
  }
}

/**
 * Card time text: how many days this world has actually run, not where its calendar sits.
 *
 * The two are different questions. The calendar is internal (inferred from the setting and possibly
 * a far away year), while the player cares about days since creation: created today is day 1 and
 * two more game days make day 3. A world that has not been anchored yet has no day at all.
 */
function gameClockText(w) {
  return dayCountText(w?.elapsedGameSecond)
}

/** Day text for an elapsed second count; null means the world never started. */
function dayCountText(elapsedGameSecond) {
  if (elapsedGameSecond == null) return t('gallery.library.card.notStarted')
  try {
    return formatElapsedDay(elapsedGameSecond)
  } catch (_) {
    return String(elapsedGameSecond)
  }
}

/** Tooltip for the day text: the internal calendar, which still drives prompts and the timeline. */
function gameClockTitle(w) {
  const label = t('gallery.library.meta.gameTime')
  if (w?.gameSecond == null) return label
  try {
    return `${label}：${formatWorldTimeMinute(w.gameSecond, w.calendarName)}`
  } catch (_) {
    return label
  }
}

/** Directory size text. */
function sizeText(bytes) {
  if (bytes == null) return '—'
  const mb = bytes / (1024 * 1024)
  if (mb >= 1) return mb.toFixed(1) + ' MB'
  return Math.max(1, Math.round(bytes / 1024)) + ' KB'
}

/** Relative time since the last open. */
function relativeText(iso) {
  if (!iso) return t('gallery.library.time.neverOpened')
  const t0 = new Date(iso).getTime()
  if (Number.isNaN(t0)) return ''
  const diff = Date.now() - t0
  if (diff < 60_000) return t('gallery.library.time.justNow')
  if (diff < 3_600_000) return t('gallery.library.time.minutesAgo', { count: Math.floor(diff / 60_000) })
  if (diff < 86_400_000) return t('gallery.library.time.hoursAgo', { count: Math.floor(diff / 3_600_000) })
  return t('gallery.library.time.daysAgo', { count: Math.floor(diff / 86_400_000) })
}

/** Tag colour for a world status. */
function statusType(status) {
  switch (status) {
    case 'mounted':
      return 'success'
    case 'broken':
      return 'danger'
    case 'missing':
      return 'warning'
    case 'incompatible':
      return 'info'
    default:
      return ''
  }
}

/**
 * Card cover background. The URL is built here because the index stores a relative file name;
 * worldCoverUrl combines it with the id, so a reimported world with a new id still resolves.
 */
function coverStyle(w) {
  return { backgroundImage: `url("${worldCoverUrl(w) || cardBackUrl}")` }
}

function dismissApiBanner() {
  bannerDismissed.value = true
  try {
    localStorage.setItem('holzyn.apiBannerDismissed', '1')
  } catch (_) {
    /* Private mode: the banner returns next launch, which is acceptable. */
  }
}

/**
 * Ask the backend whether a model is configured at any level.
 *
 * The banner used to trust only the dismissed flag, so it kept appearing after a key was filled
 * in. The readiness probe merges the user level and every project level provider, which reading
 * the provider list here would miss.
 */
async function checkApiReady() {
  try {
    const res = await fetchAiReadiness()
    apiReady.value = res?.configured === true
  } catch (_) {
    // A failed probe counts as unconfigured, and a manual dismissal still keeps it quiet.
    apiReady.value = false
  }
}

/** Re-check when the window regains focus, so configuring a model elsewhere clears the banner. */
function onWindowFocus() {
  checkApiReady()
}

/** The settings surface closes after an edit; re-probe so the banner disappears without a reload. */
watch(settingsClosedTick, () => checkApiReady())

onMounted(async () => {
  try {
    bannerDismissed.value = localStorage.getItem('holzyn.apiBannerDismissed') === '1'
  } catch (_) {
    bannerDismissed.value = false
  }
  window.addEventListener('focus', onWindowFocus)
  await checkApiReady()
  load()
})

onBeforeUnmount(() => {
  window.removeEventListener('focus', onWindowFocus)
})
</script>

<style scoped>
/* Hidden file input for world import; the toolbar triggers it, so the parent cannot be hidden. */
.library-file-input {
  display: none;
}
.library-scene {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  overflow: auto;
}
.content-col {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 4px 4px 24px;
  min-height: 0;
}
.library-loading {
  min-height: 320px;
}
.library-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
}
.section-title {
  font-size: var(--fs-subtitle);
  font-weight: 600;
}
.section-sub {
  /* Small text sits on a translucent layer over the animated canvas, where the stock secondary
     colour washes out; the regular text colour stays readable. */
  font-size: var(--fs-meta);
  color: var(--text-regular);
  margin-top: 2px;
}
.all-search {
  max-width: 240px;
}
.section-empty {
  padding: 24px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: var(--fs-body-sm);
}
.world-grid {
  display: grid;
  /* 320 rather than 260: at 1440 the narrower track produced five columns of 255px, which cut
     world names off after a dozen characters; this keeps four columns and a readable title. */
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 14px;
}
.world-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: var(--radius-md);
  /* The content surface rather than the overlay colour: in dark mode the overlay is a 0.58 glass
     layer and the animated background shows through the card text. */
  background: var(--surface-content, var(--el-bg-color-overlay));
  border: 1px solid var(--el-border-color-lighter);
  transition:
    transform var(--duration-control) var(--ease-standard),
    box-shadow var(--duration-control) var(--ease-standard);
}
.world-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--el-box-shadow-light);
}
.world-card.is-broken {
  opacity: 0.72;
}
.card-cover {
  position: relative;
  height: 132px;
  display: flex;
  align-items: flex-end;
  padding: 10px;
  /* Fallback colour so a missing or loading cover never flashes white. */
  background-color: #141d33;
  background-size: cover;
  background-position: center;
  cursor: pointer;
  isolation: isolate;
}
/* Bottom gradient: covers can be bright photos, and the corner tag needs a readable base. */
.card-cover::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(8, 12, 22, 0) 38%, rgba(8, 12, 22, 0.62) 100%);
  pointer-events: none;
}
.cover-tag {
  position: absolute;
  top: 8px;
  right: 8px;
  z-index: 1;
}
.card-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px 12px;
}
.card-name {
  font-size: var(--fs-body);
  font-weight: 600;
  cursor: pointer;
  overflow: hidden;
  display: flex;
  align-items: center;
  gap: 6px;
}
/* The name itself does the ellipsis; the tag keeps its intrinsic width. */
.card-name-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* Genre and mode tag: sits beside the name, which shrinks first when space runs out. */
.card-name .name-tag {
  flex: 0 0 auto;
  font-weight: 400;
}
.card-name .name-tag :deep(.el-tag__content) {
  font-size: var(--fs-meta);
}
.card-summary {
  font-size: var(--fs-meta);
  color: var(--el-text-color-secondary);
  height: 32px;
  line-height: 16px;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.card-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 12px;
  font-size: var(--fs-meta);
  color: var(--el-text-color-secondary);
}
/* Pending initialization row: state tag plus the entry, so nobody learns about it only after
   opening the world. */
.card-init {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 6px;
  border-radius: var(--radius-md);
  background: var(--el-color-warning-light-9, rgba(230, 162, 60, 0.1));
}
.meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 2px;
}
.foot-actions {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.manifest-pre {
  max-height: 60vh;
  overflow: auto;
  margin: 0;
  font-size: var(--fs-meta);
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
}

/* Phone tier: the section header is a label plus a 240px search box; side by side at 390px the label
   column collapsed to one character per line. Stack them and let the search take the full width. */
html[data-viewport='phone'] .section-head {
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
}
html[data-viewport='phone'] .all-search {
  max-width: none;
  width: 100%;
}
/* One card per row on a phone: the 320px auto-fill track already yields a single column, so the
   cover does not need to stay 132px tall for a two-up grid. */
html[data-viewport='phone'] .card-cover {
  height: 116px;
}
</style>
