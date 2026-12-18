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
 * Conversation to plain-text export, shared by every chat surface.
 *
 * The world chat page and the frozen-world dialogue page keep different message shapes, so this
 * module only relies on the fields they have in common: role, type, content and an optional
 * character name. Callers may pass a nameOf resolver when a message carries only a character id.
 *
 * Output contract: one physical line per message, `speaker：content`, so a log stays readable and
 * greppable without a parser. Internal line breaks are flattened for the same reason. Files are
 * UTF-8 with a BOM and CRLF line endings, because Windows Notepad and Excel otherwise fall back to
 * GBK and show the Chinese text as mojibake.
 *
 * Accepted options: labels (speaker label overrides), nameOf (character name resolver), title and
 * fallback (file name candidates), fileName (explicit name), at (Date used for the file stamp).
 */
import { saveBlob } from '@/shared/api/download'
import { t } from '@/i18n'

/** Default speaker labels in the active interface language; labels override one key at a time. */
export const SPEAKER_LABELS = Object.freeze({
  get user() {
    return t('shared.export.speakerUser')
  },
  get system() {
    return t('shared.export.speakerSystem')
  },
  get event() {
    return t('shared.export.speakerEvent')
  },
  get scene() {
    return t('shared.export.speakerScene')
  },
  get character() {
    return t('shared.export.speakerCharacter')
  }
})

const LINE_ENDING = '\r\n'
const BYTE_ORDER_MARK = '\uFEFF'
const TEXT_MIME = 'text/plain;charset=utf-8'
const FILE_BASE_MAX = 60
/** Characters Windows rejects in a file name, plus control characters a pasted title may carry. */
const UNSAFE_FILE_CHARS = /[\\/:*?"<>|\p{Cc}]/gu

/**
 * Flatten one message body onto a single line.
 *
 * Collapsing runs of whitespace keeps the one-line-per-message promise; the stored text itself is
 * never rewritten, only the separators inside it.
 */
function flattenContent(content) {
  return String(content === null || content === undefined ? '' : content)
    .replace(/\s+/g, ' ')
    .trim()
}

/**
 * Speaker of one message.
 *
 * An event or a system note keeps its label; every other role is a character voice, named by the
 * message itself or by the caller's resolver. An unnamed character degrades to a generic label
 * rather than dropping the line.
 */
function speakerOf(message, labels, nameOf) {
  if (message.type === 'event' || message.role === 'event') return labels.event
  if (message.type === 'scene') return labels.scene
  if (message.role === 'system') return labels.system
  if (message.role === 'user') return labels.user
  const resolved = nameOf ? nameOf(message) : ''
  return resolved || message.characterName || labels.character
}

/**
 * Convert messages into `speaker：content` lines.
 *
 * Messages without text are skipped: streaming placeholders and failed rows would otherwise leave
 * a bare `name：` line behind, and the count is reported to the caller as the number of lines.
 */
export function dialogueLines(messages, options = {}) {
  const labels = { ...SPEAKER_LABELS, ...(options.labels || {}) }
  const nameOf = typeof options.nameOf === 'function' ? options.nameOf : null
  const lines = []
  for (const message of Array.isArray(messages) ? messages : []) {
    if (!message) continue
    const content = flattenContent(message.content)
    if (!content) continue
    // A cut turn keeps its fragment but says so: an exported log must not read as a complete reply,
    // and a stop reads differently from a model error because only one of them is worth retrying.
    const suffix =
      message.status === 'failed'
        ? t('shared.export.failedSuffix')
        : message.status === 'stopped'
          ? t('shared.export.stoppedSuffix')
          : ''
    lines.push(
      t('shared.export.line', { speaker: speakerOf(message, labels, nameOf), content, suffix })
    )
  }
  return lines
}

/** Join lines into a document body; an empty line list produces an empty string. */
export function joinDialogueLines(lines) {
  const rows = Array.isArray(lines) ? lines : []
  return rows.length ? rows.join(LINE_ENDING) + LINE_ENDING : ''
}

/** Full text of a conversation export. */
export function buildDialogueText(messages, options = {}) {
  return joinDialogueLines(dialogueLines(messages, options))
}

/** Local-time `yyyyMMdd-HHmm` stamp, which keeps repeated exports from overwriting each other. */
function fileStamp(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return (
    `${date.getFullYear()}${pad(date.getMonth() + 1)}${pad(date.getDate())}` +
    `-${pad(date.getHours())}${pad(date.getMinutes())}`
  )
}

/** Strip characters Windows rejects and bound the length, so the name is usable everywhere. */
function safeFileBase(value) {
  return String(value === null || value === undefined ? '' : value)
    .replace(UNSAFE_FILE_CHARS, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/[. ]+$/, '')
    .slice(0, FILE_BASE_MAX)
}

/**
 * File name of an export: the conversation title, then the character name, then a generic label.
 */
export function dialogueFileName(options = {}) {
  if (options.fileName) return options.fileName
  const base =
    safeFileBase(options.title) || safeFileBase(options.fallback) || t('shared.export.defaultFileName')
  const at = options.at instanceof Date ? options.at : new Date()
  return `${base}-${fileStamp(at)}.txt`
}

/**
 * Build and download the export.
 *
 * Returns the number of exported lines; zero means nothing was written, so the caller can tell the
 * user why instead of saving an empty file.
 */
export function exportDialogueText(messages, options = {}) {
  const lines = dialogueLines(messages, options)
  if (!lines.length) return 0
  const body = BYTE_ORDER_MARK + joinDialogueLines(lines)
  saveBlob(new Blob([body], { type: TEXT_MIME }), dialogueFileName(options))
  return lines.length
}
