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
    Decision model settings (user level, local deployment).

    Three sections: how it runs (local process or remote API), the local install list, and runtime
    diagnostics. A decision model emits probabilities, booleans and tiers rather than prose, so it
    gets its own page next to API configuration instead of a row inside the provider table.
  -->
  <div class="settings-stack">
    <PageHeader :title="t('decisionModel.header.title')" :desc="t('decisionModel.header.desc')" />

    <!-- How it runs -->
    <div class="set-card">
      <div class="set-card-title">{{ t('decisionModel.run.title') }}</div>
      <div class="set-card-desc">
        {{ t('decisionModel.run.desc') }}
      </div>

      <div class="dm-modes">
        <button
          v-for="m in MODES"
          :key="m.value"
          type="button"
          class="dm-mode"
          :class="{ 'is-active': form.mode === m.value }"
          @click="form.mode = m.value"
        >
          <span class="dm-mode-radio" aria-hidden="true"><i v-if="form.mode === m.value" /></span>
          <span class="dm-mode-body">
            <span class="dm-mode-head">
              <b>{{ m.name }}</b>
              <el-tag v-if="m.value === 'local' && localReady" size="small" type="success" effect="plain">{{
                t('decisionModel.run.tags.localReady')
              }}</el-tag>
              <el-tag v-else-if="m.value === 'api' && remoteConfigured" size="small" type="success" effect="plain">{{
                t('decisionModel.run.tags.configured')
              }}</el-tag>
              <el-tag v-else-if="m.value === 'text' && textReady" size="small" type="success" effect="plain">{{
                t('decisionModel.run.tags.textReady')
              }}</el-tag>
              <el-tag v-else-if="m.value === 'text'" size="small" type="warning" effect="plain">{{
                t('decisionModel.run.tags.notConfigured')
              }}</el-tag>
              <el-tag v-else size="small" type="info" effect="plain">{{
                m.value === 'local' ? t('decisionModel.run.tags.offline') : t('decisionModel.run.tags.noDownload')
              }}</el-tag>
            </span>
            <span class="dm-mode-desc">{{ m.desc }}</span>
          </span>
        </button>
      </div>

      <!-- Remote form: only the base URL, since the adapter owns protocol and endpoint paths -->
      <el-form v-if="form.mode === 'api'" label-width="120px" class="set-form dm-form">
        <el-form-item :label="t('decisionModel.run.serviceAddress')">
          <el-input v-model="form.baseUrl" placeholder="https://decision.example.com/v1" clearable />
          <span class="set-hint">{{ t('decisionModel.run.serviceAddressHint') }}</span>
        </el-form-item>
        <el-form-item :label="t('decisionModel.run.adapter')">
          <el-select v-model="form.adapter" class="dm-select">
            <el-option
              v-for="a in adapters"
              :key="a.id"
              :label="t('decisionModel.run.adapterOption', { name: a.name, protocol: a.protocol })"
              :value="a.id"
            />
          </el-select>
          <span class="set-hint">{{ t('decisionModel.run.adapterHint') }}</span>
        </el-form-item>
      </el-form>

      <!-- Local form: port and model choice -->
      <el-form v-else-if="form.mode === 'local'" label-width="120px" class="set-form dm-form">
        <el-form-item :label="t('decisionModel.run.localPort')">
          <el-input-number v-model="form.localPort" :min="1024" :max="65535" :step="1" controls-position="right" />
          <span class="set-hint">{{
            t('decisionModel.run.localPortHint', { port: activeAdapter?.defaultLocalPort || '—' })
          }}</span>
        </el-form-item>
        <el-form-item :label="t('decisionModel.run.model')">
          <el-select v-model="form.adapter" class="dm-select">
            <el-option
              v-for="a in adapters"
              :key="a.id"
              :label="a.installed ? a.name : t('decisionModel.run.modelOptionMissing', { name: a.name })"
              :value="a.id"
            />
          </el-select>
          <span class="set-hint">{{ t('decisionModel.run.modelHint') }}</span>
        </el-form-item>
      </el-form>

      <div v-else class="dm-text-hint">
        <span class="set-hint">
          {{
            textReady
              ? t('decisionModel.run.textModelHint', { model: textModelName })
              : t('decisionModel.run.textModelMissing')
          }}
        </span>
      </div>

      <div class="set-row dm-actions">
        <el-button type="primary" :loading="applying" @click="applyMode">
          <el-icon><HIcon name="Check" /></el-icon>&nbsp;{{ applyLabel }}
        </el-button>
        <span class="set-hint dm-endpoint">
          {{ endpointText }}
        </span>
      </div>
    </div>

    <!-- Local install list -->
    <div class="set-card">
      <div class="set-card-head">
        <div>
          <div class="set-card-title">{{ t('decisionModel.local.title') }}</div>
          <div class="set-card-desc">
            {{ t('decisionModel.local.desc') }}
          </div>
        </div>
        <el-button :loading="loading" @click="load">
          <el-icon v-if="!loading"><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('decisionModel.local.refresh') }}
        </el-button>
      </div>

      <el-alert
        v-if="localInfo && !localInfo.enabled"
        type="warning"
        :closable="false"
        show-icon
        :title="t('decisionModel.local.disabledTitle')"
        :description="t('decisionModel.local.disabledDesc')"
        class="dm-alert"
      />

      <div v-if="loading && !adapters.length" class="dm-loading">
        <el-icon class="is-loading"><HIcon name="Loading" /></el-icon>
        <span>{{ t('decisionModel.local.loading') }}</span>
      </div>

      <div v-else class="dm-grid">
        <div
          v-for="a in adapters"
          :key="a.id"
          class="dm-card"
          :class="{ 'is-running': a.running, 'is-current': isCurrent(a) }"
        >
          <div class="dm-card-head">
            <div class="dm-card-name">
              <b>{{ a.name }}</b>
              <el-tag v-if="a.running" size="small" type="success">{{ t('decisionModel.local.running') }}</el-tag>
              <el-tag v-else-if="a.installed" size="small" type="info">{{ t('decisionModel.local.installed') }}</el-tag>
              <el-tag v-else size="small" effect="plain">{{ t('decisionModel.local.notInstalled') }}</el-tag>
            </div>
            <span class="dm-card-vendor">{{ a.vendor }}</span>
          </div>

          <p class="dm-card-desc">{{ a.description }}</p>

          <div class="dm-meta">
            <span
              ><em>{{ t('decisionModel.local.size') }}</em
              >{{ fmtBytes(a.approxWeightsBytes) }}</span
            >
            <span
              ><em>{{ t('decisionModel.local.protocol') }}</em
              >{{ a.protocol }}</span
            >
            <span
              ><em>{{ t('decisionModel.local.license') }}</em
              >{{ a.license }}</span
            >
            <span
              ><em>{{ t('decisionModel.local.port') }}</em
              >{{ a.state?.port || a.defaultLocalPort }}</span
            >
          </div>

          <!-- Download and install progress -->
          <div v-if="busyOf(a)" class="dm-progress">
            <div class="dm-progress-head">
              <span>{{ stateLabel(a.state.status) }}</span>
              <span v-if="a.state.progressPercent >= 0">{{ a.state.progressPercent }}%</span>
            </div>
            <el-progress
              :percentage="Math.max(0, Math.min(100, a.state.progressPercent))"
              :indeterminate="a.state.progressPercent < 0"
              :show-text="false"
              :stroke-width="6"
            />
            <div class="dm-progress-meta">
              <span>{{ fmtBytes(a.state.downloadedBytes) }} / {{ fmtBytes(a.state.totalBytes) }}</span>
              <span v-if="a.state.message" class="dm-progress-msg">{{ a.state.message }}</span>
            </div>
            <el-button size="small" text type="danger" @click="onCancel(a)">{{
              t('decisionModel.local.cancel')
            }}</el-button>
          </div>

          <!-- Failure reason -->
          <el-alert
            v-if="a.state?.status === 'error' && a.state.lastError"
            type="error"
            :closable="false"
            show-icon
            :title="a.state.lastError"
            class="dm-alert"
          />

          <!-- Installed: start, stop or uninstall -->
          <!-- A running process keeps its stop button even if the installed flag lags behind -->
          <div v-if="(a.installed || a.running) && !busyOf(a)" class="dm-card-actions">
            <el-button
              v-if="!a.running"
              size="small"
              type="primary"
              :loading="startingId === a.id"
              @click="onEnableLocal(a)"
              >{{ t('decisionModel.local.start') }}</el-button
            >
            <el-button v-else size="small" @click="onStop">{{ t('decisionModel.local.stop') }}</el-button>
            <el-button class="dm-secondary" size="small" text @click="onUninstall(a)">{{
              t('decisionModel.local.uninstall')
            }}</el-button>
            <span v-if="isCurrent(a)" class="dm-current-hint">{{ t('decisionModel.local.current') }}</span>
          </div>

          <!-- Not installed: two download sources -->
          <div v-else-if="!a.installed && !busyOf(a)" class="dm-card-actions">
            <el-button size="small" type="primary" :disabled="!canInstall" @click="onInstall(a, 'hf-mirror')">
              <el-icon><HIcon name="Download" /></el-icon>&nbsp;{{ t('decisionModel.local.mirrorDownload') }}
            </el-button>
            <el-button class="dm-secondary" size="small" :disabled="!canInstall" @click="onInstall(a, 'huggingface')">{{
              t('decisionModel.local.officialDownload')
            }}</el-button>
            <a class="dm-link" :href="a.docsUrl" target="_blank" rel="noopener">{{
              t('decisionModel.local.projectHome')
            }}</a>
          </div>

          <div v-if="!a.localDeployable" class="dm-na">{{ t('decisionModel.local.notSupported') }}</div>
        </div>
      </div>
    </div>

    <!-- Runtime info and diagnostics -->
    <div class="set-card">
      <div class="set-card-title">{{ t('decisionModel.info.title') }}</div>
      <div class="set-card-desc">{{ t('decisionModel.info.desc') }}</div>
      <dl class="dm-info">
        <div>
          <dt>{{ t('decisionModel.info.dataDir') }}</dt>
          <dd class="dm-mono">{{ localInfo?.dir || '—' }}</dd>
        </div>
        <div>
          <dt>{{ t('decisionModel.info.diskUsage') }}</dt>
          <dd>{{ fmtBytes(localInfo?.rootSizeBytes) }}</dd>
        </div>
        <div>
          <dt>{{ t('decisionModel.info.currentMode') }}</dt>
          <dd>
            {{ modeLabel
            }}<template v-if="catalog?.mode !== 'text' && catalog?.adapter">
              · {{ adapterName(catalog.adapter) }}</template
            >
          </dd>
        </div>
        <div>
          <dt>{{ t('decisionModel.info.endpoint') }}</dt>
          <dd class="dm-mono">{{ endpointInfo }}</dd>
        </div>
      </dl>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="t('decisionModel.info.pythonTitle')"
        :description="t('decisionModel.info.pythonDesc')"
        class="dm-alert"
      />
      <el-collapse v-if="currentState" class="dm-collapse">
        <el-collapse-item :title="t('decisionModel.info.detailTitle')" name="detail">
          <div class="dm-detail">
            <div>
              <em>{{ t('decisionModel.info.weightsDir') }}</em
              ><span class="dm-mono">{{ currentState.weightsDir || '—' }}</span>
            </div>
            <div>
              <em>{{ t('decisionModel.info.venvDir') }}</em
              ><span class="dm-mono">{{ currentState.venvDir || '—' }}</span>
            </div>
            <div>
              <em>{{ t('decisionModel.info.python') }}</em
              ><span class="dm-mono">{{ currentState.pythonExe || '—' }}</span>
            </div>
            <div>
              <em>{{ t('decisionModel.info.installState') }}</em
              ><span>{{
                currentState.installedAt
                  ? t('decisionModel.info.installStateDone')
                  : t('decisionModel.info.installStateMissing')
              }}</span>
            </div>
          </div>
          <div class="dm-custom">
            <span class="set-hint">
              {{ t('decisionModel.info.customHintLead')
              }}<code>python -m your_pkg serve &lt;weights-dir&gt; --port &lt;port&gt;</code
              >{{ t('decisionModel.info.customHintTail') }}
            </span>
            <el-input
              v-model="customCommand"
              type="textarea"
              :rows="2"
              :placeholder="t('decisionModel.info.customPlaceholder')"
            />
            <el-button size="small" :loading="savingCommand" @click="onSaveCommand">{{
              t('decisionModel.info.saveCommand')
            }}</el-button>
          </div>
        </el-collapse-item>
      </el-collapse>
    </div>
  </div>
</template>

<script setup>
/**
 * Decision model settings: local install plus how the model runs.
 *
 * API configuration owns provider, key and model name; this page owns the local weights and the
 * process lifecycle. Both meet in the backend selection file, so the frontend never stores the
 * same setting twice.
 *
 * Polling only runs while an install is in flight or a start was just requested: leaving a
 * settings page open for an hour must not hammer the API.
 */
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/shared/layout/PageHeader.vue'
import HIcon from '@/shared/components/HIcon.vue'
import {
  fetchDecisionModelCatalog,
  fetchDecisionModelStatus,
  installDecisionModel,
  cancelDecisionModelInstall,
  stopDecisionModel,
  uninstallDecisionModel,
  saveDecisionModelSelection,
  saveDecisionModelCustomCommand
} from '@/shared/api/settings'

const { t } = useI18n()

/** Run modes: local first so the offline option is seen before the remote and text routes. */
const MODES = computed(() => [
  { value: 'local', name: t('decisionModel.run.modes.local.name'), desc: t('decisionModel.run.modes.local.desc') },
  { value: 'api', name: t('decisionModel.run.modes.api.name'), desc: t('decisionModel.run.modes.api.desc') },
  { value: 'text', name: t('decisionModel.run.modes.text.name'), desc: t('decisionModel.run.modes.text.desc') }
])

/** Backend DecisionLocalState.STATUS_* to catalog keys */
const STATUS_KEYS = {
  'not-installed': 'notInstalled',
  downloading: 'downloading',
  verifying: 'verifying',
  provisioning: 'provisioning',
  installed: 'installed',
  starting: 'starting',
  running: 'running',
  stopped: 'stopped',
  error: 'error'
}

const loading = ref(true)
const applying = ref(false)
const catalog = ref(null)
const startingId = ref('')
const savingCommand = ref(false)
const customCommand = ref('')
/** Adapters with an install in flight, used by the poller */
const polling = ref([])
/** Adapter to auto-enable once its install finishes: "download" already means "make it usable" */
const pendingEnable = ref('')
let timer = null

const form = reactive({ mode: 'api', adapter: '', baseUrl: '', localPort: 0 })

const adapters = computed(() => catalog.value?.adapters || [])
const localInfo = computed(() => catalog.value?.local || null)
/** Whether any local process is running */
const localRunning = computed(() => adapters.value.some((a) => a.running))
/** Local form ready: the current model is installed and running */
const localReady = computed(() => localRunning.value && adapters.value.some((a) => a.running && isCurrent(a)))
const remoteConfigured = computed(() => !!catalog.value?.remote?.configuredBaseUrl)
const textReady = computed(() => !!catalog.value?.text?.available)
const textModelName = computed(() => catalog.value?.text?.model || '—')
const activeAdapter = computed(() => adapters.value.find((a) => a.id === form.adapter) || adapters.value[0] || null)
const currentState = computed(() => {
  const id = catalog.value?.adapter || form.adapter
  const a = adapters.value.find((x) => x.id === id)
  return a?.state || null
})
const canInstall = computed(() => !!localInfo.value?.enabled)
const applyLabel = computed(() =>
  form.mode === 'local'
    ? t('decisionModel.run.enableLocal')
    : form.mode === 'text'
      ? t('decisionModel.run.enableText')
      : t('decisionModel.run.enableApi')
)
const modeLabel = computed(() => {
  if (catalog.value?.mode === 'local') return t('decisionModel.info.localMode')
  if (catalog.value?.mode === 'text') return t('decisionModel.info.textMode')
  return t('decisionModel.info.remoteMode')
})
const endpointInfo = computed(() => {
  if (catalog.value?.mode === 'text') {
    return textReady.value ? textModelName.value : t('decisionModel.info.textNotReady')
  }
  return catalog.value?.endpoint?.ready ? catalog.value.endpoint.evaluateUrl : t('decisionModel.info.endpointNotReady')
})
const endpointText = computed(() => {
  if (form.mode === 'text') {
    return textReady.value
      ? t('decisionModel.run.endpointText', { model: textModelName.value })
      : t('decisionModel.run.endpointTextMissing')
  }
  const ep = catalog.value?.endpoint
  if (form.mode === 'local') {
    return localRunning.value && ep?.ready
      ? t('decisionModel.run.endpointReady', { url: ep.evaluateUrl })
      : t('decisionModel.run.endpointLocalStopped')
  }
  const url = catalog.value?.remote?.configuredBaseUrl
  return url ? t('decisionModel.run.endpointRemote', { url }) : t('decisionModel.run.endpointMissing')
})

onMounted(load)
onUnmounted(stopPolling)

/** Fetch the whole catalog: model states, the saved selection and the endpoint */
async function load() {
  loading.value = true
  try {
    const data = await fetchDecisionModelCatalog()
    catalog.value = data
    syncForm(data)
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.loadFailed'))
  } finally {
    loading.value = false
  }
}

/** Fill the form from the backend selection; polling must not clobber what the user is typing */
function syncForm(data) {
  const sel = data?.selection || {}
  const adapterId = sel.adapter || data?.adapter || data?.adapters?.[0]?.id || ''
  const savedMode = sel.updatedAt ? sel.mode : data?.mode
  form.mode = ['local', 'api', 'text'].includes(savedMode) ? savedMode : 'api'
  form.adapter = adapterId
  form.baseUrl = sel.baseUrl || data?.remote?.configuredBaseUrl || ''
  const a = data?.adapters?.find((x) => x.id === adapterId)
  form.localPort = sel.localPort || a?.state?.port || a?.defaultLocalPort || 0
  customCommand.value = a?.state?.customCommand || ''
}

function isCurrent(a) {
  return (catalog.value?.adapter || '') === a.id
}

function busyOf(a) {
  return a.state && ['downloading', 'verifying', 'provisioning', 'starting'].includes(a.state.status)
}

function stateLabel(status) {
  const key = STATUS_KEYS[status]
  return key ? t(`decisionModel.local.status.${key}`) : status || ''
}

function adapterName(id) {
  return adapters.value.find((a) => a.id === id)?.name || id
}

/** Bytes to a readable size, because weights are only meaningful in GB */
function fmtBytes(n) {
  const v = Number(n)
  if (!v || v <= 0) return '—'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let i = 0
  let x = v
  while (x >= 1024 && i < units.length - 1) {
    x /= 1024
    i += 1
  }
  return `${x >= 100 || i === 0 ? Math.round(x) : x.toFixed(1)} ${units[i]}`
}

/** Apply the form: local starts its process; api and text stop it and save the selection. */
async function applyMode() {
  if (form.mode === 'api' && !form.baseUrl.trim()) {
    ElMessage.warning(t('decisionModel.messages.addressRequired'))
    return
  }
  applying.value = true
  try {
    await saveDecisionModelSelection({
      mode: form.mode,
      adapter: form.adapter,
      baseUrl: form.baseUrl.trim(),
      localPort: form.mode === 'local' ? form.localPort : 0
    })
    ElMessage.success(
      form.mode === 'local'
        ? t('decisionModel.messages.switchedLocal')
        : form.mode === 'text'
          ? t('decisionModel.messages.switchedText')
          : t('decisionModel.messages.switchedRemote')
    )
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.switchFailed'))
  } finally {
    applying.value = false
  }
}

/** Download and install, then enable automatically so no second click is needed */
async function onInstall(a, source) {
  if (source === 'huggingface') {
    try {
      await ElMessageBox.confirm(t('decisionModel.messages.officialBody'), t('decisionModel.messages.officialTitle'), {
        confirmButtonText: t('decisionModel.messages.officialContinue'),
        cancelButtonText: t('decisionModel.messages.officialUseMirror'),
        type: 'warning'
      })
    } catch (_) {
      return
    }
  }
  try {
    await installDecisionModel(a.id, source)
    pendingEnable.value = a.id
    startPolling(a.id)
    ElMessage.success(t('decisionModel.messages.downloadStarted', { name: a.name }))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.downloadStartFailed'))
  }
}

async function onCancel(a) {
  try {
    await cancelDecisionModelInstall(a.id)
    pendingEnable.value = ''
    ElMessage.info(t('decisionModel.messages.cancelRequested'))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.cancelFailed'))
  }
}

/** Switch to local and start the process in one step */
async function onEnableLocal(a) {
  startingId.value = a.id
  try {
    await saveDecisionModelSelection({
      mode: 'local',
      adapter: a.id,
      baseUrl: form.baseUrl.trim(),
      localPort: form.localPort || 0
    })
    ElMessage.success(t('decisionModel.messages.started', { name: a.name }))
    startPolling(a.id)
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.startFailed'))
  } finally {
    startingId.value = ''
  }
}

async function onStop() {
  try {
    await stopDecisionModel()
    ElMessage.info(t('decisionModel.messages.stopped'))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.stopFailed'))
  }
}

async function onUninstall(a) {
  try {
    await ElMessageBox.confirm(
      t('decisionModel.messages.uninstallBody', { name: a.name, size: fmtBytes(a.approxWeightsBytes) }),
      t('decisionModel.messages.uninstallTitle'),
      {
        confirmButtonText: t('decisionModel.messages.uninstallConfirm'),
        cancelButtonText: t('decisionModel.messages.cancel'),
        type: 'warning'
      }
    )
  } catch (_) {
    return
  }
  try {
    await uninstallDecisionModel(a.id)
    ElMessage.success(t('decisionModel.messages.uninstalled'))
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.uninstallFailed'))
  }
}

async function onSaveCommand() {
  const id = activeAdapter.value?.id
  if (!id) return
  savingCommand.value = true
  try {
    await saveDecisionModelCustomCommand(id, customCommand.value.trim())
    ElMessage.success(
      customCommand.value.trim() ? t('decisionModel.messages.customSaved') : t('decisionModel.messages.customRestored')
    )
    await load()
  } catch (e) {
    ElMessage.error(e?.message || t('decisionModel.messages.saveFailed'))
  } finally {
    savingCommand.value = false
  }
}

// ==================== Polling, only while installing or starting ====================

function startPolling(adapterId) {
  if (adapterId && !polling.value.includes(adapterId)) polling.value = [...polling.value, adapterId]
  if (timer) return
  timer = setInterval(tick, 2000)
}

function stopPolling() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
  polling.value = []
}

async function tick() {
  if (!polling.value.length) {
    stopPolling()
    return
  }
  const ids = [...polling.value]
  for (const id of ids) {
    try {
      const st = await fetchDecisionModelStatus(id)
      const a = adapters.value.find((x) => x.id === id)
      if (a) a.state = st
      // Installed: enable once, then stop tracking this adapter
      if (st?.status === 'installed' && pendingEnable.value === id) {
        pendingEnable.value = ''
        polling.value = polling.value.filter((x) => x !== id)
        await autoEnable(id)
        continue
      }
      // Failed or stopped: nothing left to poll
      if (st && ['error', 'not-installed', 'stopped'].includes(st.status)) {
        polling.value = polling.value.filter((x) => x !== id)
      }
    } catch (_) {
      /* One failed poll is retried on the next tick */
    }
  }
  if (!polling.value.length) {
    stopPolling()
    await load()
  }
}

/** After install, switch to local and start the process so the model is usable immediately */
async function autoEnable(adapterId) {
  const a = adapters.value.find((x) => x.id === adapterId)
  try {
    await saveDecisionModelSelection({
      mode: 'local',
      adapter: adapterId,
      baseUrl: form.baseUrl.trim(),
      localPort: form.localPort || 0
    })
    form.mode = 'local'
    form.adapter = adapterId
    ElMessage.success(
      t('decisionModel.messages.started', { name: a?.name || t('decisionModel.messages.modelFallback') })
    )
  } catch (e) {
    ElMessage.warning(
      t('decisionModel.messages.autoStartFailed', {
        name: a?.name || t('decisionModel.messages.modelFallback'),
        error: e?.message || t('decisionModel.messages.manualStart')
      })
    )
  } finally {
    await load()
  }
}
</script>

<style scoped>
/* Form picker: cards side by side explain the modes better than a radio row. */
.dm-modes {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 12px;
  margin: 4px 0 14px;
}
.dm-mode {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  text-align: left;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color);
  border-radius: var(--radius-md);
  background: var(--el-fill-color-blank);
  cursor: pointer;
  transition:
    border-color var(--duration-hover) var(--ease-standard),
    background var(--duration-hover) var(--ease-standard);
}

.dm-mode:hover {
  border-color: var(--el-color-primary-light-5);
}
.dm-mode.is-active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.dm-mode-radio {
  flex: none;
  width: 14px;
  height: 14px;
  margin-top: 3px;
  border: 1px solid var(--el-border-color);
  border-radius: var(--radius-circle);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--el-fill-color-blank);
}

.dm-mode-radio i {
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--el-color-primary);
}

.dm-mode-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.dm-mode-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-subtitle);
}
.dm-mode-desc {
  font-size: var(--fs-body);
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.dm-form {
  padding-top: 0;
}
.dm-text-hint {
  margin: 4px 0 14px;
}
.dm-select {
  width: 260px;
}
.dm-actions {
  flex-wrap: wrap;
}
.dm-endpoint {
  flex: 1 1 320px;
  word-break: break-all;
}

/* Model card grid */
.dm-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 14px;
  margin-top: 12px;
}

.dm-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: var(--radius-md);
  background: var(--el-fill-color-blank);
}

.dm-card.is-current {
  border-color: var(--el-color-primary-light-5);
}
.dm-card.is-running {
  box-shadow: inset 3px 0 0 var(--el-color-success);
}

.dm-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.dm-card-name {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-subtitle);
}
.dm-card-vendor {
  font-size: var(--fs-body-sm);
  color: var(--el-text-color-secondary);
}
.dm-card-desc {
  margin: 0;
  font-size: var(--fs-body);
  color: var(--el-text-color-secondary);
  line-height: 1.7;
}

.dm-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  font-size: var(--fs-body-sm);
  color: var(--el-text-color-regular);
}

.dm-meta em,
.dm-detail em {
  font-style: normal;
  color: var(--el-text-color-placeholder);
  margin-right: 4px;
}

.dm-progress {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.dm-progress-head {
  display: flex;
  justify-content: space-between;
  font-size: var(--fs-body);
  color: var(--el-text-color-regular);
}
.dm-progress-meta {
  display: flex;
  gap: 10px;
  font-size: var(--fs-body-sm);
  color: var(--el-text-color-secondary);
}
.dm-progress-msg {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dm-card-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
/* Uninstall and the alternate download source are rare and destructive-ish, so each card shows one
   button. Hover or focus reveals the second one; touch devices (no hover) always show it. */
.dm-secondary {
  opacity: 0;
  transition: opacity var(--duration-hover) var(--ease-standard);
}
.dm-card-actions:hover .dm-secondary,
.dm-secondary:focus-visible {
  opacity: 1;
}
@media (hover: none) {
  .dm-secondary {
    opacity: 1;
  }
}
.dm-link {
  font-size: var(--fs-body);
  color: var(--el-color-primary);
  text-decoration: none;
}
.dm-link:hover {
  text-decoration: underline;
}
.dm-current-hint {
  font-size: var(--fs-body-sm);
  color: var(--el-color-success);
}
.dm-na {
  font-size: var(--fs-body-sm);
  color: var(--el-text-color-placeholder);
}

.dm-alert {
  margin-top: 10px;
}
.dm-loading {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 18px 0;
  color: var(--el-text-color-secondary);
}

.dm-info {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 10px 24px;
  margin: 12px 0 0;
}
.dm-info > div {
  display: flex;
  gap: 10px;
  align-items: baseline;
}
.dm-info dt {
  flex: none;
  width: 76px;
  font-size: var(--fs-body);
  color: var(--el-text-color-secondary);
}
.dm-info dd {
  margin: 0;
  font-size: var(--fs-body);
  word-break: break-all;
}
.dm-mono {
  font-family: var(--font-mono, ui-monospace, SFMono-Regular, Menlo, monospace);
  font-size: var(--fs-body);
}

.dm-collapse {
  margin-top: 12px;
}
.dm-detail {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: var(--fs-body);
}
.dm-detail > div {
  display: flex;
  gap: 8px;
}
.dm-custom {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
  margin-top: 12px;
}
.dm-custom code {
  background: var(--el-fill-color-light);
  padding: 1px 4px;
  border-radius: var(--radius-xs);
}
</style>
