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
  <!--
    Application menu at the far right of the topbar.
    This is a local single-user application with no accounts, so the corner no
    longer shows an identity. It shows the application itself instead, the way
    desktop IDEs do: identity block (logo, name, version, environment), then
    application actions, then workspace shortcuts.
  -->
  <el-popover v-model="menuOpen" placement="bottom-end" :width="316" trigger="click" popper-class="app-menu-popper">
    <template #reference>
      <button class="app-trigger" :title="t('shell.appMenu.trigger')">
        <span class="app-mark" aria-hidden="true">H</span>
        <el-icon :size="12" class="app-chevron"><HIcon name="ArrowDown" /></el-icon>
      </button>
    </template>

    <div class="app-panel">
      <!-- Identity block: the application, not a user account. -->
      <div class="panel-app">
        <span class="app-logo" aria-hidden="true">H</span>
        <div class="panel-app-info">
          <div class="app-name">{{ t('common.brand.app') }}</div>
          <div class="app-subtitle">{{ t('common.brand.tagline') }}</div>
          <div class="app-meta">
            <el-tag size="small" type="primary" effect="light" class="app-version-tag">v{{ version }}</el-tag>
            <span class="app-env">{{ envLabel }}</span>
          </div>
        </div>
      </div>

      <!-- Application actions. -->
      <div class="panel-group">
        <div class="group-label">{{ t('shell.appMenu.groupApp') }}</div>
        <div
          v-for="item in appItems"
          :key="item.key"
          class="menu-item"
          :class="{ 'is-danger': item.danger }"
          @click="onAppItem(item)"
        >
          <el-icon :size="16" class="menu-icon"><HIcon :name="item.icon" /></el-icon>
          <span class="menu-label">{{ t(`shell.appMenu.${item.key}.label`) }}</span>
          <span v-if="item.hint" class="menu-hint">{{ t(`shell.appMenu.${item.key}.hint`) }}</span>
        </div>
      </div>

      <!-- Workspace shortcuts. -->
      <div class="panel-group">
        <div class="group-label">{{ t('shell.appMenu.groupWorkspace') }}</div>
        <div v-for="item in navItems" :key="item.path" class="menu-item" @click="go(item.path)">
          <el-icon :size="16" class="menu-icon"><HIcon :name="item.icon" /></el-icon>
          <span class="menu-label">{{ t(`shell.appMenu.${item.key}`) }}</span>
        </div>
      </div>

      <!-- Footer: reinforces that this is a local application. -->
      <div class="panel-footer">
        <span class="footer-note">{{ t('shell.appMenu.footerLocal') }}</span>
        <span class="footer-copy">© 2026 HONGYUN</span>
      </div>
    </div>
  </el-popover>

  <!-- About dialog. -->
  <el-dialog
    v-model="aboutOpen"
    :width="420"
    :show-close="true"
    append-to-body
    class="about-dialog"
    :close-on-click-modal="true"
  >
    <div class="about-body">
      <span class="about-logo" aria-hidden="true">H</span>
      <div class="about-name">{{ t('common.brand.app') }}</div>
      <div class="about-slogan">{{ t('shell.appMenu.slogan') }}</div>
      <div class="about-meta">
        <el-tag size="small" type="primary" effect="light">v{{ version }}</el-tag>
        <span class="about-env">{{ envLabel }} · {{ t('shell.appMenu.localEdition') }}</span>
      </div>
      <div class="about-desc">
        {{ t('shell.appMenu.aboutDesc') }}<br />
        <span class="about-stack">Electron · Spring Boot · Vue 3 · WebGL 2</span>
      </div>
      <div class="about-copy">Copyright © 2026 HONGYUN · Apache-2.0</div>
    </div>
    <template #footer>
      <el-button type="primary" @click="aboutOpen = false">{{ t('common.action.close') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
/**
 * Application menu at the far right of the topbar.
 *
 * Replaces the old local-account dropdown, which had nothing meaningful to show in
 * a single-user application. The identity block describes the application, the
 * application group offers about, updates and preferences, and the workspace group
 * keeps project shortcuts.
 *
 * The version comes from frontend/package.json so the about dialog always matches
 * the release that shipped it.
 */
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import pkg from '../../../../package.json'
import { openSettings } from '@/shared/layout/settingsEntry'

const router = useRouter()
const { t } = useI18n()

/** Whether the popover is open; clicking an entry closes it. */
const menuOpen = ref(false)

/** Whether the about dialog is open. */
const aboutOpen = ref(false)

/** Version, kept in sync with frontend/package.json. */
const version = pkg.version || '1.1.2-beta.1'

/** Whether the app runs inside the Electron shell. */
const isDesktop = computed(() => typeof window !== 'undefined' && !!window.holzynDesktop)

/** Environment label shown next to the version. */
const envLabel = computed(() => (isDesktop.value ? t('shell.appMenu.envDesktop') : t('shell.appMenu.envWeb')))

/** Application actions; labels are resolved from the key. */
const appItems = [
  { key: 'about', icon: 'InfoFilled' },
  { key: 'update', icon: 'Download' },
  { key: 'settings', icon: 'Setting' }
]

/** Workspace shortcuts; labels are resolved from the key. */
const navItems = [
  { key: 'navOverview', path: '/', icon: 'FolderOpened' },
  { key: 'navNewProject', path: '/world/new', icon: 'Plus' }
]

/** Application action click: about opens the dialog, the rest ask for the shared settings surface. */
function onAppItem(item) {
  menuOpen.value = false
  if (item.key === 'about') {
    aboutOpen.value = true
    return
  }
  if (item.key === 'update') {
    openSettings('update')
    return
  }
  if (item.key === 'settings') {
    openSettings('general')
  }
}

/** Workspace navigation. */
function go(path) {
  menuOpen.value = false
  router.push(path)
}
</script>

<style scoped>
/* Trigger: brand mark plus a small caret, replacing the old avatar. */
.app-trigger {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  height: 32px;
  padding: 0 4px;
  background: transparent;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all var(--duration-hover) var(--ease-standard);
  flex-shrink: 0;
}
.app-trigger:hover {
  background: var(--bg-hover);
  color: var(--text-primary);
}
.app-mark {
  width: 26px;
  height: 26px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--brand-gradient);
  border-radius: var(--radius-sm);
  color: #fff;
  font-size: var(--fs-body);
  font-weight: 700;
  letter-spacing: 0.02em;
  user-select: none;
}
.app-chevron {
  opacity: 0.7;
  transition: transform var(--duration-control) var(--ease-standard);
}
.app-trigger:hover .app-chevron {
  opacity: 1;
}

/* Popover panel. */
.app-panel {
  padding: 4px 0;
}

/* Identity block: the application, not a user. */
.panel-app {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 10px 14px 14px;
  border-bottom: 1px solid var(--border-l1);
}
.app-logo {
  width: 42px;
  height: 42px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--brand-gradient);
  border-radius: var(--radius-md);
  color: #fff;
  font-size: var(--fs-title);
  font-weight: 700;
  flex-shrink: 0;
  user-select: none;
}
.panel-app-info {
  flex: 1;
  min-width: 0;
}
.app-name {
  font-size: var(--fs-subtitle);
  font-weight: 650;
  color: var(--text-primary);
}
.app-subtitle {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  margin-top: 1px;
}
.app-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 7px;
}
.app-version-tag {
  font-family: var(--dsw-font-family-code);
}
.app-env {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

/* Group. */
.panel-group {
  padding: 5px 0;
  border-bottom: 1px solid var(--border-l1);
}
.group-label {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  padding: 4px 16px 3px;
  letter-spacing: 0.05em;
}
.menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 16px;
  cursor: pointer;
  color: var(--text-regular);
  transition: background var(--duration-hover) var(--ease-standard);
}
.menu-item:hover {
  background: var(--bg-hover);
  color: var(--accent-text);
}
.menu-icon {
  color: var(--text-secondary);
  flex-shrink: 0;
}
.menu-item:hover .menu-icon {
  color: var(--accent-text);
}
.menu-label {
  flex: 1;
  font-size: var(--fs-body);
}
.menu-hint {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  white-space: nowrap;
}

/* Footer. */
.panel-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px 4px;
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
}

/* About dialog: centred logo, name, version and copyright. */
.about-body {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 6px 8px 0;
}
.about-logo {
  width: 56px;
  height: 56px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--brand-gradient);
  border-radius: var(--radius-lg);
  color: #fff;
  font-size: var(--fs-display);
  font-weight: 700;
  margin-bottom: 14px;
  user-select: none;
  box-shadow: var(--shadow-lv1);
}
.about-name {
  font-size: var(--fs-title);
  font-weight: 700;
  color: var(--text-primary);
}
.about-slogan {
  font-size: var(--fs-body);
  color: var(--text-secondary);
  margin-top: 4px;
}
.about-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
}
.about-env {
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}
.about-desc {
  font-size: var(--fs-body-sm);
  color: var(--text-secondary);
  line-height: 1.8;
  margin-top: 14px;
}
.about-stack {
  color: var(--text-tertiary);
  font-family: var(--dsw-font-family-code);
  font-size: var(--fs-meta);
}
.about-copy {
  font-size: var(--fs-meta);
  color: var(--text-tertiary);
  margin-top: 14px;
}
</style>

<style>
/* The popover is teleported to body: tighten its padding to match the panel. */
.app-menu-popper.el-popover {
  padding: 4px 0;
}
</style>
