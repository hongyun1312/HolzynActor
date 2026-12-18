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
  <!-- Uses the global shell instead of drawing its own full-screen container and background -->
  <AppShell mode="global" :brand-label="t('account.page.brand')" :show-sidebar="false" :show-back="false">
    <div class="content-col account-page">
      <PageHeader :title="t('account.page.title')" :desc="t('account.page.desc')" />
      <div class="ac-card">
        <!-- The same form as the wizard profile stage, so both edit one record the same way -->
        <LocalAccountForm @saved="onSaved" />
      </div>
    </div>
  </AppShell>
</template>

<script setup>
/**
 * Local account settings page, mounted at /account and independent of any project.
 *
 * Edits the local account at any time: nickname, avatar, signature, structured profile,
 * free form profile and the six player persona facets. The fields match the first-run
 * profile stage because both share LocalAccountForm.
 */
import { useRouter } from 'vue-router'
import AppShell from '@/shared/layout/AppShell.vue'
import PageHeader from '@/shared/layout/PageHeader.vue'
import LocalAccountForm from '@/shared/components/LocalAccountForm.vue'
import { t } from '@/i18n'

const router = useRouter()

/** Saved: the form already reported success and reloaded the values, so just go back */
function onSaved() {
  router.back()
}
</script>

<style scoped>
/* The page keeps the shared content column; only the form card is narrower, so the header still
   spans the column and both start from the same left edge. */
.account-page {
  display: flex;
  flex-direction: column;
  align-items: stretch;
}
.ac-card {
  width: 100%;
  max-width: var(--page-w-form, 720px);
  background: var(--bg-layer-1);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lv2);
  padding: 32px 40px;
  height: fit-content;
}
/* Single column below 1024, matching the site-wide breakpoints */
@media (max-width: 1024px) {
  .ac-card {
    padding: 24px 20px;
  }
}
</style>
