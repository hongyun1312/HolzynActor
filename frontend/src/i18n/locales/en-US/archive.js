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
  header: {
    title: 'Memory archive',
    desc: 'Archived memory text',
    scanAge: 'Scan aged memories',
    scanAgeTitle: 'Archive long-term memories that exceed the age threshold and have not been reviewed or accessed recently',
    export: 'Export',
    exportJson: 'Export JSON (full)',
    exportMarkdown: 'Export Markdown (reading copy)'
  },
  filters: {
    allCharacters: 'All characters',
    allTypes: 'All types',
    allReasons: 'All reasons',
    keyword: 'Search archived content',
    query: 'Search'
  },
  empty: 'No archived entries yet',
  columns: {
    content: 'Content',
    type: 'Type',
    reason: 'Reason',
    owner: 'Owner',
    importance: 'Importance',
    archivedAt: 'Archived at',
    state: 'State',
    actions: 'Actions'
  },
  types: {
    semantic: 'Semantic',
    episodic: 'Episodic',
    reflection: 'Reflection',
    plan: 'Plan',
    core: 'Core block',
    working: 'Working item'
  },
  reasons: {
    age: 'Aged out',
    superseded: 'Superseded',
    downgraded: 'Reflection downgrade',
    evicted: 'Budget eviction',
    manual: 'Manual archive'
  },
  state: {
    restored: 'Restored',
    unrestored: 'Not restored'
  },
  actions: {
    restore: 'Restore',
    delete: 'Delete'
  },
  ownerProject: 'Project-level',
  confirm: {
    restoreTitle: 'Confirm restore',
    restoreMessage: 'Restore this archived entry? A new record will be created in its source table ({owner} · {type}) and the archive entry marked as restored.',
    deleteTitle: 'Confirm deletion',
    deleteMessage: 'Delete this archived entry? It is soft-deleted and physically purged after the retention period.',
    restoreTargetCore: 'core blocks',
    restoreTargetLongTerm: 'long-term memory',
    restored: 'Restored to {target} (id={id})',
    deleted: 'Archived entry deleted',
    scanDone: 'Aged-memory scan finished; {count} entries archived',
    exportStarted: 'Download started'
  },
  messages: {
    loadFailed: 'Failed to load the archive',
    restoreFailed: 'Failed to restore',
    deleteFailed: 'Failed to delete',
    scanFailed: 'Failed to scan aged memories',
    exportFailed: 'Failed to export'
  }
}
