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
 * Auto play state of the chat page.
 *
 * The performance itself runs on the server, so this module only speaks to three endpoints and keeps a
 * status poll: start (with the scenario), stop, and status. The poll exists because the loop may also end
 * on its own — turn cap, wall clock, a beat that produced nothing — and the page has to drop the running
 * badge without the player acting.
 *
 * Options: conversationId (id ref), onRunning (the page subscribes to live frames), onSettled (the page
 * reloads messages).
 */
import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchAutoPlayStatus, startAutoPlay, stopAutoPlay } from '@/shared/api'
import { t } from '@/i18n'

/** How often the page asks whether the server loop is still running. */
const POLL_INTERVAL_MS = 4000
/** Delay before reloading after a stop, so the closing note written by the loop is already stored. */
const SETTLE_DELAY_MS = 600
/** Default turn cap, replaced by the first status response. */
const DEFAULT_MAX_TURNS = 12

export function useAutoPlay(options = {}) {
  const { conversationId, onRunning = () => {}, onSettled = () => {} } = options

  const running = ref(false)
  const turns = ref(0)
  const maxTurns = ref(DEFAULT_MAX_TURNS)
  const busy = ref(false)
  let timer = null

  /** Current conversation id, or null when nothing is selected. */
  function currentId() {
    const value = conversationId ? conversationId.value : null
    return value === null || value === undefined ? null : value
  }

  /** Apply a status snapshot from the server. */
  function apply(status) {
    running.value = !!(status && status.running)
    turns.value = (status && status.turns) || 0
    maxTurns.value = (status && status.maxTurns) || DEFAULT_MAX_TURNS
  }

  function stopPolling() {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
  }

  /** Poll while running; the loop can end on its own, and the badge must follow it. */
  function startPolling() {
    stopPolling()
    timer = setInterval(async () => {
      const id = currentId()
      if (id === null) {
        stopPolling()
        return
      }
      try {
        const wasRunning = running.value
        apply(await fetchAutoPlayStatus(id))
        if (wasRunning && !running.value) {
          stopPolling()
          onSettled()
        }
      } catch (_) {
        /* A failed poll does not end the watch: the next tick tries again */
      }
    }, POLL_INTERVAL_MS)
  }

  /** Read the state once, for a page load or a conversation switch. */
  async function refresh() {
    const id = currentId()
    stopPolling()
    if (id === null) {
      apply(null)
      return
    }
    try {
      apply(await fetchAutoPlayStatus(id))
    } catch (_) {
      apply(null)
      return
    }
    if (running.value) {
      onRunning()
      startPolling()
    }
  }

  /** Start a performance; resolves true when the server accepted it. */
  async function start(scenario) {
    const id = currentId()
    if (id === null || busy.value) return false
    busy.value = true
    try {
      apply(await startAutoPlay(id, (scenario || '').trim()))
      running.value = true
      onRunning()
      startPolling()
      ElMessage.success(t('chat.autoplay.started'))
      return true
    } catch (e) {
      ElMessage.error(e.message || t('chat.autoplay.startFailed'))
      return false
    } finally {
      busy.value = false
    }
  }

  // Stops a performance. With silent=true the player is about to speak: the server keeps the transcript
  // clean instead of adding a closing note, and the page must not reload history (that would drop the
  // message the player is sending right now).
  async function stop(opts = {}) {
    const { silent = false } = opts
    const id = currentId()
    if (id === null) return
    try {
      await stopAutoPlay(id, silent)
    } catch (e) {
      if (!silent) ElMessage.error(e.message || t('chat.autoplay.stopFailed'))
    }
    running.value = false
    stopPolling()
    // Non-silent stops wait one beat for the closing note the server loop writes after the abort
    setTimeout(() => onSettled(silent), silent ? 0 : SETTLE_DELAY_MS)
  }

  onBeforeUnmount(stopPolling)

  return { running, turns, maxTurns, busy, refresh, start, stop }
}
