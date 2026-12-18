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
    title: 'Knowledge',
    desc: 'Knowledge documents and milestones',
    newDoc: 'New document',
    upload: 'Upload txt/md',
    embeddingAlert:
      'No embedding provider is configured, so retrieval uses text keywords. After enabling embedding in Settings · API configuration, you can re-vectorize documents.'
  },
  tabs: {
    docs: 'Knowledge documents',
    search: 'Retrieval preview',
    memory: 'Project milestones'
  },
  docs: {
    filterPlaceholder: 'Filter documents by title or content (multiple words allowed)',
    count: '{shown} / {total} documents',
    empty: 'No knowledge documents yet; create one or upload a txt/md file to start the knowledge base',
    columns: {
      title: 'Title',
      summary: 'Summary',
      owner: 'Owner',
      length: 'Length',
      vector: 'Vector index',
      updated: 'Updated',
      actions: 'Actions'
    },
    ownerCharacter: 'Character-level',
    ownerProject: 'Project-level',
    chunks: '{count} chunks',
    notConfigured: 'Not configured',
    vectorFailed: 'Vectorization failed',
    emptyDoc: 'Empty document',
    notVectorized: 'Not vectorized',
    view: 'View',
    more: 'More actions',
    reindex: 'Re-vectorize',
    delete: 'Delete'
  },
  search: {
    placeholder: 'Enter the content to retrieve (knowledge snippets injected into dialogue)',
    characterFilter: 'Character-level filter',
    submit: 'Search',
    modeVector: 'Vector search',
    modeText: 'Text keyword fallback',
    empty: 'No matches',
    relevance: 'Relevance {score}',
    hitTitle: '[{title}]'
  },
  memory: {
    empty: 'No project-level memories yet',
    summary: 'Summary',
    fact: 'Fact',
    importance: 'Importance {value}',
    deleteTitle: 'Delete this memory',
    deleteConfirm: 'Delete this memory? It will no longer be injected into character dialogues.',
    deleteBoxTitle: 'Confirm deletion',
    deleted: 'Deleted'
  },
  dialog: {
    editTitle: 'Edit document',
    createTitle: 'New knowledge document',
    title: 'Title',
    owner: 'Owner character',
    ownerPlaceholder: 'None = project-level (searchable by all characters)',
    ownerOption: '{name} (character-level)',
    content: 'Content',
    contentPlaceholder: 'Paste knowledge content (world setting, events, character notes); it is chunked and vectorized on save',
    cancel: 'Cancel',
    save: 'Save'
  },
  upload: {
    title: 'Upload knowledge document (txt / md)',
    owner: 'Owner character',
    ownerPlaceholder: 'None = project-level',
    ownerOption: '{name} (character-level)',
    file: 'Choose file',
    dropText: 'Drop a file here, or ',
    dropAction: 'click to choose',
    tip: 'Only txt / md / markdown text files (max 5 MB) are supported; the file name becomes the title',
    cancel: 'Cancel',
    submit: 'Upload and store'
  },
  validation: {
    titleRequired: 'Enter a title',
    contentRequired: 'Enter the content'
  },
  messages: {
    loadDocsFailed: 'Failed to load the knowledge base',
    loadMemoriesFailed: 'Failed to load milestones',
    savedAndVectorized: 'Saved and vectorized',
    updatedAndVectorized: 'Updated; changed content was re-vectorized',
    saveFailed: 'Failed to save',
    reindexed: 'Re-vectorized',
    reindexFailed: 'Failed to re-vectorize',
    deleteConfirm: 'Delete knowledge document "{title}"?',
    deleteBoxTitle: 'Confirm deletion',
    deleted: 'Deleted',
    deleteFailed: 'Failed to delete',
    uploaded: 'Uploaded "{title}" and vectorized it',
    uploadFailed: 'Failed to upload',
    searchRequired: 'Enter the search text',
    searchFailed: 'Search failed'
  }
}
