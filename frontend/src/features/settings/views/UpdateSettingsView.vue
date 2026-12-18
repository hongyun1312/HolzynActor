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
  <div class="settings-stack">
    <!-- Shared page header -->
    <PageHeader
      :title="t('updateSettings.header.title')"
      :desc="
        desktopBridge
          ? store.portable
            ? t('updateSettings.header.descPortable')
            : t('updateSettings.header.descAuto')
          : t('updateSettings.header.descBrowser')
      "
    />

    <!-- Update check and status -->
    <div class="set-card">
      <div class="set-card-title">{{ t('updateSettings.check.title') }}</div>
      <div class="set-card-desc">
        {{
          desktopBridge
            ? store.portable
              ? t('updateSettings.check.descPortable')
              : t('updateSettings.check.descAuto')
            : t('updateSettings.check.descBrowser')
        }}
      </div>

      <div class="set-row">
        <span class="set-row-label">{{ t('updateSettings.check.currentVersion') }}</span>
        <!-- Developer entry: five clicks within three seconds unlock it; earlier clicks stay silent. -->
        <b class="uv-value" :title="t('updateSettings.check.devUnlockTitle')" @click="onVersionTap">{{
          store.displayVersion
        }}</b>
        <el-tag v-if="store.versionChannel === 'beta'" size="small" type="warning">{{
          t('updateSettings.check.betaTag')
        }}</el-tag>
        <el-tag v-else-if="store.versionChannel === 'latest'" size="small" type="info">{{
          t('updateSettings.check.stableTag')
        }}</el-tag>
        <el-tag v-if="store.portable" size="small" type="info">{{ t('updateSettings.check.portableTag') }}</el-tag>
        <el-tag v-if="store.isDev || store.versionChannel === 'dev'" size="small" type="danger">{{
          t('updateSettings.check.devTag')
        }}</el-tag>
        <span v-if="devHint" class="set-hint uv-dev-hint">{{ devHint }}</span>
      </div>

      <!-- Developer entry appears after unlocking as a normal single-row setting; details live in the button tooltip. -->
      <div v-if="devUnlocked" class="set-row uv-dev-entry">
        <span class="set-row-label">{{ t('updateSettings.check.devModeLabel') }}</span>
        <span class="uv-dev-desc">{{ t('updateSettings.check.devModeDesc') }}</span>
        <el-button plain :title="t('updateSettings.check.devOpenTitle')" @click="openDev">{{
          t('updateSettings.check.open')
        }}</el-button>
      </div>

      <div class="set-row">
        <el-button type="primary" :loading="store.checking" @click="onCheck">
          <el-icon v-if="!store.checking"><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('updateSettings.check.button') }}
        </el-button>
      </div>

      <!-- Status area -->
      <el-alert
        v-if="store.status === 'not-available'"
        type="success"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.notAvailableTitle')"
        :description="t('updateSettings.check.notAvailableDesc', { version: store.currentVersion })"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'available' && !desktopBridge"
        type="info"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.availableBrowserTitle')"
        :description="t('updateSettings.check.availableBrowserDesc', { version: store.newVersion })"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'available' && store.portable"
        type="info"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.availableDownloadingTitle')"
        :description="t('updateSettings.check.portableAvailableDesc')"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'available'"
        type="info"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.availableDownloadingTitle')"
        :description="t('updateSettings.check.availableDesc', { version: store.newVersion })"
        class="uv-alert"
      />
      <template v-else-if="store.downloading">
        <div class="uv-progress-head">
          <span>{{ t('updateSettings.check.downloading', { version: store.newVersion }) }}</span>
          <span>{{ store.progressPercent }}%</span>
        </div>
        <el-progress :percentage="store.progressPercent" :stroke-width="10" class="uv-progress" />
      </template>
      <el-alert
        v-else-if="store.downloaded"
        type="success"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.readyTitle')"
        :description="t('updateSettings.check.readyDesc', { version: store.newVersion })"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'unconfigured'"
        type="warning"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.unconfiguredTitle')"
        :description="t('updateSettings.check.unconfiguredDesc')"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'error'"
        type="warning"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.errorTitle')"
        :description="store.error || t('updateSettings.check.errorDesc')"
        class="uv-alert"
      />
      <el-alert
        v-else-if="store.status === 'installing'"
        type="info"
        :closable="false"
        show-icon
        :title="t('updateSettings.check.preparingTitle')"
        :description="t('updateSettings.check.preparingDesc')"
        class="uv-alert"
      />

      <div v-if="store.downloaded" class="set-row">
        <el-button type="primary" size="large" @click="onConfirmInstall">
          <el-icon><HIcon name="Download" /></el-icon>&nbsp;{{ t('updateSettings.check.installButton') }}
        </el-button>
        <span class="set-hint">{{ t('updateSettings.check.installHint') }}</span>
      </div>

      <!-- Portable build: direct to the download page -->
      <div v-if="store.portable && store.status === 'available'" class="set-row">
        <el-button type="primary" size="large" @click="store.openReleasePage()">
          <el-icon><HIcon name="Download" /></el-icon>&nbsp;{{ t('updateSettings.check.downloadPage') }}
        </el-button>
        <span class="set-hint">{{ t('updateSettings.check.portableHint') }}</span>
      </div>

      <div v-if="!desktopBridge && store.status === 'available' && store.downloadUrl" class="set-row">
        <el-button type="primary" size="large" @click="store.openDownloadPage()">
          <el-icon><HIcon name="Download" /></el-icon>&nbsp;{{ t('updateSettings.check.downloadPage') }}
        </el-button>
      </div>

      <div v-if="store.mock" class="set-tip uv-mock-hint">
        {{ t('updateSettings.check.mockHint') }}
      </div>
    </div>

    <!-- Release notes -->
    <div class="set-card">
      <div class="set-card-title">{{ t('updateSettings.whatsNew.title') }}</div>
      <div class="set-card-desc">{{ t('updateSettings.whatsNew.desc') }}</div>
      <div v-if="notesLoading" class="set-tip uv-notes-loading">{{ t('updateSettings.whatsNew.loading') }}</div>
      <div v-else-if="store.releaseNotes" class="uv-notes">
        <div class="uv-notes-tag">{{ store.releaseNotes.tagName }}</div>
        <div class="uv-notes-body">{{ store.releaseNotes.body || t('updateSettings.whatsNew.noBody') }}</div>
      </div>
      <div v-else class="set-tip uv-notes-empty">
        {{
          store.status === 'unconfigured'
            ? t('updateSettings.check.unconfiguredDesc')
            : t('updateSettings.whatsNew.empty')
        }}
      </div>
      <el-button plain size="small" class="uv-notes-btn" @click="store.loadReleaseNotes()">{{
        t('updateSettings.whatsNew.refresh')
      }}</el-button>
      <el-button v-if="store.hasReleaseLink" text size="small" class="uv-notes-btn" @click="store.openReleasePage()">{{
        t('updateSettings.whatsNew.openReleases')
      }}</el-button>
    </div>

    <!-- Data and safety: backup and rollback notes -->
    <div class="set-card">
      <div class="set-card-title">{{ t('updateSettings.data.title') }}</div>
      <div class="set-card-desc">
        {{ t('updateSettings.data.beforePath') }}<code>%LOCALAPPDATA%\HolzynActor</code
        >{{ t('updateSettings.data.afterPath') }}<code>data</code>{{ t('updateSettings.data.betweenSources')
        }}<code>uploads</code>{{ t('updateSettings.data.afterSources') }}<code>backups\</code
        >{{ t('updateSettings.data.afterBackups') }}
      </div>
      <div class="set-row">
        <el-button plain @click="store.openDataDir()"
          ><el-icon><HIcon name="FolderOpened" /></el-icon>&nbsp;{{ t('updateSettings.data.openDataDir') }}</el-button
        >
        <el-button v-if="store.hasReleaseLink" text @click="store.openReleasePage()">{{
          t('updateSettings.data.openReleasePage')
        }}</el-button>
      </div>
    </div>

    <!-- Update preferences -->
    <div v-if="desktopBridge" class="set-card">
      <div class="set-card-title">{{ t('updateSettings.preferences.title') }}</div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('updateSettings.preferences.autoCheckLabel')">
          <el-switch v-model="autoCheckModel" @change="onAutoCheckChange" />
          <span class="set-hint">{{
            autoCheckModel ? t('updateSettings.preferences.autoCheckOn') : t('updateSettings.preferences.autoCheckOff')
          }}</span>
        </el-form-item>
        <el-form-item :label="t('updateSettings.preferences.channelLabel')">
          <el-radio-group :model-value="store.channel" @change="onChannelChange">
            <el-radio-button value="latest">{{ t('updateSettings.preferences.channelStable') }}</el-radio-button>
            <el-radio-button value="beta">{{ t('updateSettings.preferences.channelBeta') }}</el-radio-button>
          </el-radio-group>
          <span class="set-hint">
            {{
              store.channel === 'beta'
                ? t('updateSettings.preferences.channelBetaHint')
                : t('updateSettings.preferences.channelStableHint')
            }}
          </span>
        </el-form-item>
        <el-alert
          v-if="store.channel === 'beta'"
          type="warning"
          :closable="false"
          show-icon
          :title="t('updateSettings.preferences.betaAlertTitle')"
          :description="t('updateSettings.preferences.betaAlertDesc')"
          class="uv-alert"
        />
      </el-form>
    </div>

    <!-- Background running, desktop only -->
    <div class="set-card">
      <div class="set-card-title">{{ t('updateSettings.background.title') }}</div>
      <div class="set-card-desc">
        {{ t('updateSettings.background.desc') }}
      </div>
      <el-form label-width="140px" class="set-form">
        <el-form-item :label="t('updateSettings.background.closeBehaviorLabel')">
          <el-radio-group :model-value="closeBehavior" @change="onCloseBehaviorChange">
            <el-radio-button value="tray">{{ t('updateSettings.background.closeTray') }}</el-radio-button>
            <el-radio-button value="quit">{{ t('updateSettings.background.closeQuit') }}</el-radio-button>
          </el-radio-group>
          <span class="set-hint">
            {{
              closeBehavior === 'tray'
                ? t('updateSettings.background.trayHint')
                : t('updateSettings.background.quitHint')
            }}
          </span>
        </el-form-item>
      </el-form>
      <el-alert
        v-if="!desktopBridge"
        type="info"
        :closable="false"
        show-icon
        :title="t('updateSettings.background.browserAlertTitle')"
        :description="t('updateSettings.background.browserAlertDesc')"
        class="uv-alert"
      />
    </div>
  </div>
</template>

<script setup>
/**
 * Updates and version settings page shared by global and project settings. Browsers read the
 * backend version and own-site release endpoints; desktop builds keep the updater bridge.
 */
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/shared/layout/PageHeader.vue'
import HIcon from '@/shared/components/HIcon.vue'
import { useUpdaterStore } from '@/shared/store/updater'
import { useDevMode, devUnlocked } from '@/shared/composables/useDevMode'

const store = useUpdaterStore()
const router = useRouter()
const { t } = useI18n()
const { onVersionClick, openDevConsole } = useDevMode()
/** Tap hint shown only on the last two clicks. */
const devHint = ref('')
const autoCheckModel = ref(store.autoCheck)
const notesLoading = ref(false)
/** Whether the desktop bridge exists. */
const desktopBridge = !!window.holzynDesktop?.desktop
const closeBehavior = ref('tray') // 'tray' minimizes to the tray; 'quit' exits the app

onMounted(async () => {
  await store.init()
  autoCheckModel.value = store.autoCheck
  // Read the desktop background-running setting.
  if (desktopBridge) {
    try {
      const ds = await window.holzynDesktop.desktop.getSettings()
      if (ds) closeBehavior.value = ds.closeToTray ? 'tray' : 'quit'
    } catch (_) {
      /* Keep defaults when reading fails. */
    }
  }
  // Fetch release notes on entry; failures stay silent.
  notesLoading.value = true
  await store.loadReleaseNotes()
  notesLoading.value = false
})

async function onCloseBehaviorChange(v) {
  if (!desktopBridge) return
  try {
    const res = await window.holzynDesktop.desktop.setCloseBehavior(v)
    if (res) closeBehavior.value = res.closeToTray ? 'tray' : 'quit'
    ElMessage.success(v === 'tray' ? t('updateSettings.messages.traySaved') : t('updateSettings.messages.quitSaved'))
  } catch (_) {
    ElMessage.error(t('updateSettings.messages.closeFailed'))
  }
}

async function onCheck() {
  await store.check()
  // Refresh release notes after a successful check.
  if (store.status === 'available' || store.status === 'downloaded' || store.status === 'downloading') {
    await store.loadReleaseNotes()
  }
}

async function onAutoCheckChange(v) {
  await store.setAutoCheck(v)
  ElMessage.success(v ? t('updateSettings.messages.autoCheckEnabled') : t('updateSettings.messages.autoCheckDisabled'))
}

async function onChannelChange(v) {
  const isBeta = v === 'beta'
  try {
    await ElMessageBox.confirm(
      isBeta ? t('updateSettings.messages.betaConfirm') : t('updateSettings.messages.stableConfirm'),
      t('updateSettings.messages.switchTitle'),
      {
        confirmButtonText: t('updateSettings.messages.switchConfirm'),
        cancelButtonText: t('updateSettings.messages.cancel'),
        type: isBeta ? 'warning' : 'info'
      }
    )
  } catch (_) {
    return // Cancelled: keep the current channel; the controlled radio does not change on its own.
  }
  await store.setChannel(v)
  ElMessage.success(
    isBeta ? t('updateSettings.messages.switchedToBeta') : t('updateSettings.messages.switchedToStable')
  )
}

/**
 * Version tap unlocks developer mode after five clicks. The first three stay silent, the fourth
 * hints once more, and the fifth shows a risk confirmation that must be accepted.
 */
async function onVersionTap() {
  const result = onVersionClick()
  if (result === 'progress') {
    devHint.value = t('updateSettings.messages.tapAgain')
    return
  }
  devHint.value = ''
  if (result === 'unlocked') {
    try {
      await ElMessageBox.confirm(
        t('updateSettings.messages.devUnlockBody'),
        t('updateSettings.messages.devUnlockTitle'),
        {
          type: 'warning',
          confirmButtonText: t('updateSettings.messages.devUnlockConfirm'),
          cancelButtonText: t('updateSettings.messages.cancel')
        }
      )
    } catch (_) {
      // Cancelled: relock immediately so the entry does not silently stay unlocked.
      useDevMode().lock()
      return
    }
    ElMessage.success(t('updateSettings.messages.devUnlocked'))
  }
}

/** Open the developer console in a desktop window or browser tab. */
async function openDev() {
  await openDevConsole(router, '/dev/overview')
}

async function onConfirmInstall() {
  try {
    await ElMessageBox.confirm(t('updateSettings.messages.installBody'), t('updateSettings.messages.installTitle'), {
      confirmButtonText: t('updateSettings.messages.installConfirm'),
      cancelButtonText: t('updateSettings.messages.installLater'),
      type: 'info'
    })
  } catch (_) {
    return // Cancelled by the user.
  }
  const res = await store.confirmInstall()
  if (res && res.ok) {
    if (res.dev) {
      ElMessage.success(t('updateSettings.messages.smokeDone', { dir: res.backupDir }))
    } else {
      // The main process is about to exit and restart, so no further notice is needed.
    }
  } else {
    ElMessage.error(
      t('updateSettings.messages.installFailed', {
        reason: (res && res.reason) || t('updateSettings.messages.unknownReason')
      })
    )
  }
}
</script>

<style scoped>
/* Shared settings classes handle cards, titles, rows and hints; only update status styles live here.
   Colours use tokens so light and dark themes adapt. */
.uv-value {
  font-size: var(--fs-subtitle);
  cursor: default;
  user-select: none;
}
.uv-alert {
  margin-top: var(--space-3, 12px);
}
.uv-progress-head {
  display: flex;
  justify-content: space-between;
  margin-top: var(--space-3, 12px);
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
.uv-progress {
  margin-top: 6px;
  width: 100%;
}
.uv-mock-hint {
  margin-top: var(--space-3, 12px);
}
.uv-notes-loading {
  padding: 8px 0;
}
.uv-notes {
  margin-top: var(--space-2, 8px);
  padding: 10px 12px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  background: var(--bg-layer-2);
  white-space: pre-wrap;
  word-break: break-word;
  font-size: var(--fs-body);
  line-height: 1.7;
}
.uv-notes-tag {
  font-weight: 600;
  color: var(--accent-text);
  margin-bottom: 4px;
}
.uv-notes-empty {
  padding: 8px 0;
}
.uv-notes-btn {
  margin-top: var(--space-3, 12px);
  margin-right: var(--space-2, 8px);
}

/* Developer entry uses the shared single-row setting layout; uv-dev-entry stays as a semantic and
   test anchor (browser verification scripts rely on it) without extra warning colours. */
.uv-dev-hint {
  color: var(--text-tertiary);
}
.uv-dev-desc {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-body);
  color: var(--text-secondary);
}
</style>
