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
 * Narrative director domain of the home page: today's story card and the open hooks.
 *
 * <p>The director writes one story per game day at the day boundary, so the card changes at most
 * once a day. Loading therefore hangs off the game day rather than a timer: a day change is the
 * only event that can produce new content, and polling would spend requests to re-read the same
 * story. Failures stay silent — the feed below the card is the page's primary content and must
 * not be blocked by a read-only view.</p>
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { fetchNarrativeThreads, fetchNarrativeToday } from '@/shared/api/narrative'

/** Minimum gap between two loads; the clock payload can report the same day twice in a row. */
const MIN_GAP_MS = 3000

/**
 * Narrative state of one project.
 *
 * @param {number} projectId project id
 * @param {object} clock reactive world clock of the page (only `gameDay` is read)
 * @returns {object} story / hooks / source and a manual `refresh`
 */
export function useHomeNarrative(projectId, clock) {
  /** Raw view of `/narrative/today`, null before the first successful load. */
  const today = ref(null)
  const loading = ref(false)
  const failed = ref(false)
  let lastFetchAt = 0
  let unmounted = false

  /** Story of the day that just ended; empty before the first day boundary. */
  const story = computed(() => String(today.value?.story || '').trim())
  const hasStory = computed(() => story.value.length > 0)
  /** ai / template / none. */
  const source = computed(() => today.value?.source || 'none')
  /** Unresolved lines, most salient first. */
  const hooks = computed(() => today.value?.hooks || [])
  /** Today's main line, null when the director has not chosen one yet. */
  const mainLine = computed(() => (today.value?.threads || []).find((t) => t.main) || null)
  /** Today's beat of the main line, null before the boundary picked one. */
  const todayBeat = ref(null)

  /**
   * Loads the beat the director planned for today.
   *
   * <p>The story card can only be written after a day ends, which leaves the player reading
   * yesterday while today runs blind. The beat is the one sentence that tells them what today is
   * about, and it already exists in the thread view, so the card borrows it instead of asking the
   * backend for another endpoint.</p>
   */
  async function loadTodayBeat() {
    const threadId = mainLine.value?.id
    if (threadId == null) {
      todayBeat.value = null
      return
    }
    try {
      const threads = await fetchNarrativeThreads(projectId)
      const thread = (threads || []).find((it) => it.id === threadId)
      const beats = thread?.beats || []
      const day = Number(today.value?.day)
      todayBeat.value = beats.find((b) => Number(b.gameDay) === day) || beats[beats.length - 1] || null
    } catch (_) {
      todayBeat.value = null
    }
  }

  async function refresh() {
    if (unmounted || loading.value) return
    const now = Date.now()
    if (now - lastFetchAt < MIN_GAP_MS) return
    lastFetchAt = now
    loading.value = true
    try {
      today.value = await fetchNarrativeToday(projectId)
      failed.value = false
      await loadTodayBeat()
    } catch (_) {
      failed.value = true
    } finally {
      loading.value = false
    }
  }

  onMounted(refresh)

  // A day change is the only trigger that can bring new content; the first payload overwrites the
  // placeholder day and must not count as a change.
  let seenDay = null
  watch(
    () => clock?.gameDay,
    (day) => {
      if (day == null) return
      if (seenDay == null) {
        seenDay = day
        return
      }
      if (day !== seenDay) {
        seenDay = day
        refresh()
      }
    }
  )

  onBeforeUnmount(() => {
    unmounted = true
  })

  return {
    today,
    loading,
    failed,
    story,
    hasStory,
    source,
    hooks,
    mainLine,
    todayBeat,
    refresh
  }
}
