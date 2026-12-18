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

export default {
  account: {
    localUser: 'Local user'
  },
  dialogue: {
    innerThought: 'Inner thoughts'
  },
  replySuggestions: {
    ariaLabel: 'Reply suggestions',
    loadingTitle: 'Generating reply suggestions',
    refreshTitle: 'Refresh reply suggestions',
    askTitle: 'Ask AI for three possible replies',
    loading: 'Generating…',
    refresh: 'Refresh',
    ask: 'Help me think',
    noSuggestion: 'No suitable replies this time; try again',
    failed: 'Failed to generate reply suggestions'
  },
  export: {
    speakerUser: 'User',
    speakerSystem: 'System',
    speakerEvent: 'World event',
    speakerScene: 'Scene',
    speakerCharacter: 'Character',
    defaultFileName: 'dialogue',
    failedSuffix: ' (generation interrupted, incomplete)',
    stoppedSuffix: ' (stopped, incomplete)',
    line: '{speaker}: {content}{suffix}',
    exportButton: 'Export',
    hintReady: 'Export this conversation as a txt file',
    hintEmpty: 'This conversation has nothing to export yet',
    exported: 'Exported {count} messages',
    noMessages: 'This conversation has nothing to export yet'
  },
  companion: {
    exportFailed: 'Export failed'
  },
  api: {
    requestFailed: 'Request failed',
    aiFailed: 'AI generation failed',
    noResult: 'Parsing returned no result',
    worldInitNoResult: 'World initialisation returned no result',
    exportFailed: 'Export failed'
  },
  sse: {
    defaultError: 'SSE connection error',
    connectFailed: 'Could not open the SSE connection: {message}',
    disconnected: 'Connection lost',
    retryGaveUp: 'Gave up after reaching the retry limit',
    heartbeatTimeout: 'Heartbeat timed out ({ms} ms without data)',
    generateFailed: 'Generation failed',
    generateDisconnected: 'Generation connection lost before completion; not reconnecting automatically',
    generateTimeout: 'Generation timed out ({ms} ms)',
    streamRequestFailed: 'Could not start the stream request: {message}',
    streamHttpFailed: 'Stream request failed (HTTP {status})',
    streamExecFailed: 'Stream execution failed',
    streamReadInterrupted: 'Stream reading interrupted: {message}',
    streamTimeout: 'Stream request timed out ({ms} ms)'
  }
}
