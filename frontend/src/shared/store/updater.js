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

import { defineStore } from 'pinia'
import { t } from '@/i18n'
import { fetchAppReleaseNotes, fetchAppUpdate, fetchAppVersion } from '@/shared/api/appRelease'

function channelOfVersion(version) {
  const value = typeof version === 'string' ? version.trim() : ''
  if (!value) return 'latest'
  const bare = value.replace(/^v/i, '').split('+')[0]
  if (bare.toLowerCase() === 'dev') return 'dev'
  return bare.includes('-') ? 'beta' : 'latest'
}

function safeHttpUrl(value) {
  if (typeof value !== 'string' || !value.trim()) return ''
  try {
    const parsed = new URL(value.trim())
    return parsed.protocol === 'http:' || parsed.protocol === 'https:' ? parsed.toString() : ''
  } catch (_) {
    return ''
  }
}

function notesFromRelease(release) {
  return {
    tagName: release.tagName || '',
    name: release.name || '',
    body: release.body || '',
    publishedAt: release.publishedAt || ''
  }
}

/**
 * Version and updater store shared by the web build and the desktop shell.
 *
 * Browser deployments read the backend build version and use the same-origin release endpoints.
 * Desktop builds keep the preload bridge for installation and state pushes.
 */
export const useUpdaterStore = defineStore('updater', {
  state: () => ({
    ready: false, // first state received
    enabled: false, // updater available
    portable: false, // portable build; installation is manual
    isDev: false, // unpacked development mode
    mock: false, // update smoke mode
    currentVersion: '', // desktop updater state version
    runtimeVersion: '', // running backend build version
    status: 'idle', // idle|checking|available|downloading|downloaded|not-available|unconfigured|error|installing
    info: null, // update info: version / releaseName / releaseNotes
    progress: null, // { percent, transferred, total, bytesPerSecond }
    error: null, // error message
    autoCheck: true, // check on startup
    channel: 'latest', // latest(stable) | beta
    releaseNotes: null, // { tagName, name, body, publishedAt }
    releasePageUrl: '',
    installerUrl: '',
    serviceConfigured: null,
    _unsubscribe: null
  }),

  getters: {
    /** Whether an update is available, downloading or downloaded. */
    hasUpdate: (s) => s.status === 'available' || s.status === 'downloading' || s.status === 'downloaded',
    /** Whether the update is downloaded and can be installed. */
    downloaded: (s) => s.status === 'downloaded',
    /** Whether a check is running. */
    checking: (s) => s.status === 'checking',
    /** Whether a download is running. */
    downloading: (s) => s.status === 'downloading',
    /** Download percentage as 0-100. */
    progressPercent: (s) => (s.progress ? Math.round(s.progress.percent) : 0),
    /** New version number when known. */
    newVersion: (s) => (s.info && s.info.version) || '',
    /** Display text for the running backend build version. */
    displayVersion: (s) => {
      const raw = String(s.runtimeVersion || s.currentVersion || '').trim()
      if (!raw) return '—'
      if (raw.toLowerCase() === 'dev') return 'dev'
      return `v${raw.replace(/^v/i, '')}`
    },
    /** Channel implied by the running version, independent of the update preference. */
    versionChannel: (s) => channelOfVersion(s.runtimeVersion || s.currentVersion),
    /** Whether the release data contains a link that can be opened safely. */
    hasReleaseLink: (s) => !!(s.installerUrl || s.releasePageUrl),
    /** Preferred download link supplied by the own-site source. */
    downloadUrl: (s) => s.installerUrl || s.releasePageUrl || ''
  },

  actions: {
    _desktop() {
      return typeof window !== 'undefined' ? window.holzynDesktop : null
    },

    /** Load the backend version and, on desktop, subscribe to bridge state updates. */
    async init() {
      const d = this._desktop()
      const hasDesktopUpdater = !!(d && d.updater)
      if (this.ready) return this
      this.ready = true
      if (hasDesktopUpdater) {
        const s = await d.updater.getState().catch(() => null)
        if (s) this.applyState(s)
        this._unsubscribe = d.updater.onState((s) => this.applyState(s))
      }
      const info = await fetchAppVersion().catch(() => null)
      if (info && info.version) {
        this.runtimeVersion = String(info.version).trim()
        if (!hasDesktopUpdater) this.currentVersion = this.runtimeVersion
      }
      return this
    },

    applyState(s) {
      if (!s) return
      this.enabled = !!s.enabled
      this.portable = !!s.portable
      this.isDev = !!s.isDev
      this.mock = !!s.mock
      this.currentVersion = s.currentVersion || this.currentVersion
      this.status = s.status || 'idle'
      this.info = s.info || null
      this.progress = s.progress || null
      this.error = s.error || null
      this.autoCheck = s.autoCheck !== false
      this.channel = s.channel || 'latest'
      const page = safeHttpUrl(s.info && s.info.releasePageUrl)
      const installer = safeHttpUrl(s.info && s.info.installerUrl)
      if (page) this.releasePageUrl = page
      if (installer) this.installerUrl = installer
    },

    /** Check for updates manually; browsers use the own-site placeholder endpoint. */
    async check() {
      const d = this._desktop()
      if (d && d.updater) {
        this.releaseNotes = null
        await d.updater.check().catch(() => {})
        return
      }
      this.status = 'checking'
      this.error = null
      this.info = null
      try {
        this.applyUpdateResult(await fetchAppUpdate())
      } catch (e) {
        this.status = 'error'
        this.error = (e && e.message) || ''
      }
    },

    applyUpdateResult(res) {
      if (!res || res.status === 'unconfigured' || res.configured === false) {
        this.serviceConfigured = false
        this.status = 'unconfigured'
        this.info = null
        this.error = null
        this.releaseNotes = null
        this.releasePageUrl = ''
        this.installerUrl = ''
        return
      }
      this.serviceConfigured = true
      this.error = null
      const release = res.release || null
      if (release) {
        this.releaseNotes = notesFromRelease(release)
        this.releasePageUrl = safeHttpUrl(release.releasePageUrl)
        this.installerUrl = safeHttpUrl(release.installerUrl)
        this.info = {
          version: release.version,
          releaseName: release.name || release.tagName || `v${release.version}`,
          releaseNotes: release.body || ''
        }
      }
      if (res.status === 'available' || res.status === 'not-available') {
        this.status = res.status
      } else {
        this.status = 'error'
        this.error = res.message || ''
      }
    },

    /** Confirm installation: stop backend, back up, install silently, restart. */
    async confirmInstall() {
      const d = this._desktop()
      if (!d) return { ok: false, reason: t('updateSettings.messages.reasons.desktopUnavailable') }
      return d.updater.confirmInstall().catch(() => ({
        ok: false,
        reason: t('updateSettings.messages.reasons.callFailed')
      }))
    },

    /** Toggle the startup check. */
    async setAutoCheck(value) {
      const d = this._desktop()
      if (!d) return
      const s = await d.updater.setAutoCheck(value).catch(() => null)
      if (s) this.applyState(s)
    },

    /**
     * Switch update channel (latest for stable, beta for prereleases).
     * The main process persists the choice, sets autoUpdater.channel and checks once.
     */
    async setChannel(value) {
      const d = this._desktop()
      if (!d) return
      if (value !== 'latest' && value !== 'beta') return
      const s = await d.updater.setChannel(value).catch(() => null)
      if (s) this.applyState(s)
    },

    /** Fetch the latest release notes from the own-site source. */
    async loadReleaseNotes() {
      const d = this._desktop()
      if (d && d.updater) {
        const notes = await d.updater.fetchReleaseNotes().catch(() => null)
        if (!notes) {
          this.releaseNotes = null
          return
        }
        this.releaseNotes = {
          tagName: notes.tagName || '',
          name: notes.name || '',
          body: notes.body || '',
          publishedAt: notes.publishedAt || ''
        }
        const page = safeHttpUrl(notes.releasePageUrl)
        const installer = safeHttpUrl(notes.installerUrl)
        if (page) this.releasePageUrl = page
        if (installer) this.installerUrl = installer
        return
      }
      try {
        const res = await fetchAppReleaseNotes()
        if (!res || res.status === 'unconfigured' || res.configured === false) {
          this.serviceConfigured = false
          this.releaseNotes = null
          if (this.status === 'idle' || this.status === 'unconfigured') this.status = 'unconfigured'
          return
        }
        if (res.release) {
          this.serviceConfigured = true
          this.releaseNotes = notesFromRelease(res.release)
          this.releasePageUrl = safeHttpUrl(res.release.releasePageUrl)
          this.installerUrl = safeHttpUrl(res.release.installerUrl)
        } else {
          this.releaseNotes = null
        }
      } catch (_) {
        this.releaseNotes = null
      }
    },

    /** Open the release page supplied by the own-site source. */
    openReleasePage() {
      const d = this._desktop()
      if (d && d.updater) {
        d.updater.openReleasePage()
        return
      }
      const url = safeHttpUrl(this.releasePageUrl)
      if (url) window.open(url, '_blank', 'noopener,noreferrer')
    },

    /** Open the installer or download page supplied by the own-site source. */
    openDownloadPage() {
      const d = this._desktop()
      if (d && d.updater) {
        d.updater.openReleasePage()
        return
      }
      const url = safeHttpUrl(this.installerUrl) || safeHttpUrl(this.releasePageUrl)
      if (url) window.open(url, '_blank', 'noopener,noreferrer')
    },

    openDataDir() {
      const d = this._desktop()
      if (d) d.updater.openDataDir()
    },

    /** Drop the subscription when the session is disposed. */
    dispose() {
      if (this._unsubscribe) {
        this._unsubscribe()
        this._unsubscribe = null
      }
      this.ready = false
    }
  }
})
