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
 * Reply candidate state for one conversation surface.
 *
 * Owns three things the two dialogue pages must agree on: when a batch is relevant, when it is
 * generated, and how a stale answer is thrown away. A batch belongs to the turn it answers, so the
 * whole relevance rule is "the stored messageId still equals the last message id"; once the player
 * replies, that comparison fails and the row disappears without any cleanup call.
 *
 * `settle` is the list of refs that flip to false when a round finishes (streaming for both pages,
 * the greeting flag for the talk page). Watching those transitions instead of patching the two
 * stream composables keeps their contracts untouched.
 *
 * Cost is bounded on purpose: opening a conversation only reads the stored batch, and a batch is
 * generated once per settled round, plus once per refresh click.
 */

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { t } from '@/i18n'
import {
  fetchConversationSuggestions,
  fetchDialogueSuggestions,
  fetchGroupChatConfig,
  generateConversationSuggestions,
  generateDialogueSuggestions
} from '@/shared/api'

/**
 * Wires candidate state to the caller's refs.
 *
 * @param {object} config
 * @param {'dialogue'|'conversation'} config.kind which API pair to call
 * @param {number} config.projectId project id (talk pages only)
 * @param {import('vue').Ref<number|null>} config.sessionId current session/conversation id
 * @param {import('vue').Ref<Array>} config.messages rendered messages, newest last
 * @param {import('vue').Ref<boolean>} config.busy a round is streaming (row hidden, no calls)
 * @param {Array<import('vue').Ref<boolean>>} config.settle refs that turn false when a round ends
 * @param {import('vue').Ref<string>} [config.input] composer input, filled by apply
 * @param {() => void} [config.onFilled] called after the input is filled (autosize)
 * @param {() => void} [config.onChanged] called when the visible candidates change (scroll)
 */
export function useReplySuggestions(config) {
  const { kind, projectId, sessionId, messages, busy, settle = [], input, onFilled, onChanged } = config

  /** User-level switch; when off nothing is generated automatically, reading stays available. */
  const enabled = ref(true)

  /** Stored batch of the turn we asked about (may belong to an older turn). */
  const stored = ref([])
  const storedMessageId = ref(null)

  /** Generation in flight. */
  const loading = ref(false)

  /** Bumped on every request so an answer that arrives after a switch is dropped. */
  let seq = 0

  /** Last rendered message; a batch is only ever shown for this one. */
  const lastMessage = computed(() => {
    const list = messages.value || []
    return list.length ? list[list.length - 1] : null
  })

  /** Whether the newest message is a character line (the only thing worth answering). */
  const lastIsCharacter = computed(() => {
    const m = lastMessage.value
    return !!m && (m.role === 'assistant' || m.role === 'group')
  })

  /** The row is visible whenever there is a character line to answer and nothing is streaming. */
  const visible = computed(() => lastIsCharacter.value && !(busy && busy.value))

  /** Options that still belong to the newest message. */
  const options = computed(() => {
    const last = lastMessage.value
    if (!last || storedMessageId.value == null || storedMessageId.value !== last.id) return []
    return stored.value
  })

  /** Which API pair to use for a given verb. */
  function call(verb) {
    const id = sessionId.value
    const talk = kind === 'dialogue'
    if (verb === 'read') {
      return talk ? fetchDialogueSuggestions(projectId, id) : fetchConversationSuggestions(id)
    }
    return talk ? generateDialogueSuggestions(projectId, id) : generateConversationSuggestions(id)
  }

  /** Forget the batch in memory (the server copy stays until the next generation). */
  function clear() {
    stored.value = []
    storedMessageId.value = null
  }

  /** Read the stored batch; cheap and safe to call on every turn change. */
  async function load() {
    if (loading.value || (busy && busy.value) || sessionId.value == null) return
    const last = lastMessage.value
    if (!last || !lastIsCharacter.value) {
      clear()
      return
    }
    if (storedMessageId.value === last.id && stored.value.length) return
    const mine = ++seq
    try {
      const data = await call('read')
      if (mine !== seq) return
      if (
        data &&
        data.messageId != null &&
        data.messageId === last.id &&
        Array.isArray(data.options) &&
        data.options.length
      ) {
        storedMessageId.value = data.messageId
        stored.value = data.options
      } else {
        clear()
      }
    } catch (_) {
      if (mine === seq) clear()
    }
  }

  /** Generate a batch; `manual` decides whether the user hears about failures. */
  async function generate({ manual = false } = {}) {
    if (loading.value || sessionId.value == null || !lastIsCharacter.value) return
    const last = lastMessage.value
    loading.value = true
    const mine = ++seq
    try {
      const data = await call('generate')
      if (mine !== seq) return
      const list = data && Array.isArray(data.options) ? data.options : []
      stored.value = list
      storedMessageId.value = data && data.messageId != null ? data.messageId : last.id
    if (!list.length && manual) ElMessage.info(t('shared.replySuggestions.noSuggestion'))
    } catch (e) {
      if (mine === seq) clear()
    if (manual) ElMessage.error((e && e.message) || t('shared.replySuggestions.failed'))
    } finally {
      if (mine === seq) loading.value = false
    }
  }

  /** One automatic attempt, only when the newest message is answerable and nothing is streaming. */
  function maybeGenerate() {
    if (!enabled.value || (busy && busy.value) || !lastIsCharacter.value) return
    generate()
  }

  // A finished round (stream ends / greeting lands) is the only automatic trigger.
  for (const signal of settle) {
    watch(signal, (now, before) => {
      if (before && !now) maybeGenerate()
    })
  }

  // Turn changes read the stored batch: covers conversation switch and the resync after a round.
  watch(
    () => (lastMessage.value ? lastMessage.value.id : null),
    () => {
      if (loading.value) return
      if (!lastIsCharacter.value) {
        clear()
        return
      }
      load()
    },
    { immediate: true }
  )

  // The switch is user-level, so it is read once per page.
  onMounted(async () => {
    try {
      const cfg = await fetchGroupChatConfig()
      enabled.value = !cfg || cfg.suggestionsEnabled !== false
    } catch (_) {
      enabled.value = true
    }
  })

  onBeforeUnmount(() => {
    // Any answer still in flight must not touch unmounted refs.
    seq++
  })

  // Candidates arrive after the reply, so the row must not push the last line out of view.
  watch(options, () => {
    if (onChanged) onChanged()
  })

  /** Put a candidate into the composer; sending stays a separate, deliberate action. */
  function apply(text) {
    if (!input) return
    input.value = text
    if (onFilled) onFilled()
  }

  return {
    enabled,
    loading,
    visible,
    options,
    apply,
    refresh: () => generate({ manual: true })
  }
}
