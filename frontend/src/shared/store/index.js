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
import { fetchAccountMe, fetchAccount, saveAccount, markAccountOnboarded, markLayoutTourSeen as markLayoutTourSeenApi } from '@/shared/api/account'
import { t } from '@/i18n'

/**
 * Local account store.
 *
 * Loads /api/local-account/me on startup, tracks onboarding for the first-run wizard and exposes
 * the profile shown in the top bar and sidebar. The local single-user id is always 1.
 */
export const useAccountStore = defineStore('account', {
  state: () => ({
    loaded: false,     // Account has been loaded
    account: null,     // LocalAccountVO
    onboarded: false   // First-run setup completed
  }),
  getters: {
    // Local single-user id
    userId: () => 1,
    // Display nickname, falling back to the localized default
    nickname: (state) => state.account?.nickname || t('shared.account.localUser'),
    // Avatar URL
    avatarUrl: (state) => state.account?.avatarUrl || '',
    // Onboarding completes only after loaded; unloaded accounts are treated as not onboarded
    isOnboarded: (state) => state.loaded && state.onboarded,
    // Last project id used for startup redirects
    lastProjectId: (state) => state.account?.lastProjectId ?? null
  },
  actions: {
    // Load the account once unless forced
    async loadAccount(force = false) {
      if (this.loaded && !force) return this
      try {
        const me = await fetchAccountMe()
        this.account = me.account || null
        this.onboarded = !!me.onboarded
      } catch (_) {
        // Keep an empty account when the backend is unavailable.
        this.account = null
        this.onboarded = false
      } finally {
        this.loaded = true
      }
      return this
    },
    // Save the account and sync local state; onboarded=1 finishes the wizard
    async save(payload) {
      const vo = await saveAccount(payload)
      this.account = vo
      this.onboarded = !!vo.onboarded
      return vo
    },
    // Mark the first-run setup complete
    async completeOnboarding() {
      const vo = await markAccountOnboarded()
      this.account = vo
      this.onboarded = true
      return vo
    },
    // Refresh the account after editing it in settings
    async refresh() {
      const vo = await fetchAccount()
      this.account = vo
      this.onboarded = !!vo.onboarded
      return vo
    },
    /** Persist the layout tour flag server-side; the local flag still works when the backend fails. */
    async markLayoutTourSeen() {
      if (Number(this.account?.layoutTourSeen) === 1) return
      try {
        const vo = await markLayoutTourSeenApi()
        if (vo && this.account) this.account = { ...this.account, layoutTourSeen: vo.layoutTourSeen }
      } catch (_) { /* The local flag still applies when the backend is unavailable. */ }
    }
  }
})
