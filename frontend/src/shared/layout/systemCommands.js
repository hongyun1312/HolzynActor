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
 * System commands exposed in the command palette.
 *
 * Built from the same nav model the sidebar renders, so a page hidden by the current world mode is
 * hidden here too. Titles come from the message catalog, which means the shell has to rebuild the
 * list on every locale switch; that is why this is a plain function rather than a static array.
 */

import { DENSITY_MODES } from '@/shared/store/layout'
import { worldModeOf } from '@/shared/store/worldMode'
import { t } from '@/i18n'
import { DIALOGUE_ITEMS, DIALOGUE_SETTINGS_ITEMS, DOMAINS, PINNED_ITEMS, itemPath, navItemsForMode } from './navModel'
import { navDomainDesc, navDomainName, navItemDesc, navItemName } from './navLabels'

/**
 * Split a comma-separated keyword list from the catalog into an array, so search terms stay
 * translatable instead of being hard-coded per language.
 */
function keywordsOf(key) {
  return t(key)
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
}

/**
 * Build every command the palette lists.
 *
 * Context carries the shell's own dependencies so this module stays free of stores and routers:
 * projectId, router, layout store, theme api, mode store, switchInterface callback, whether the
 * sidebar is collapsed, and the resolved drawer definitions.
 */
export function buildSystemCommands(ctx) {
  const { projectId: pid, router, layout, theme, modeStore, switchInterface, sidebarCollapsed, drawers } = ctx
  // The palette trims entries the same way the sidebar does, so a daily world hides live/graph/overview
  const navItems = navItemsForMode(worldModeOf(pid))

  const navCmds = [...PINNED_ITEMS, ...navItems, ...DIALOGUE_ITEMS, ...DIALOGUE_SETTINGS_ITEMS].map((i) => ({
    id: `nav.${i.key}`,
    title: navItemName(i),
    group: t('shell.command.group.navigate'),
    icon: i.icon,
    hint: navItemDesc(i),
    keywords: [navItemName(i), navItemDesc(i), i.domain, i.path],
    enabled: () => pid != null,
    run: () => router.push(itemPath(pid, i.path))
  }))

  const domainCmds = DOMAINS.map((d, idx) => {
    const first = navItems.find((i) => i.domain === d.key)
    return {
      id: `domain.${d.key}`,
      title: t('shell.command.gotoDomain', { name: navDomainName(d) }),
      group: t('shell.command.group.navigate'),
      icon: d.icon,
      hotkey: `Alt+${idx + 1}`,
      keywords: [navDomainName(d), navDomainDesc(d)],
      enabled: () => pid != null && !!first,
      run: () => first && router.push(itemPath(pid, first.path))
    }
  })

  const isChat = modeStore.modeOf(pid) === 'chat'

  const uiCmds = [
    {
      id: 'ui.command',
      title: t('shell.command.openPalette'),
      group: t('shell.command.group.ui'),
      icon: 'ic_public_search',
      hotkey: 'Ctrl+K',
      keywords: keywordsOf('shell.command.kw.palette'),
      run: () => layout.setCommandOpen(true)
    },
    // Run-mode toggle (world vs chat): the mode decides whether the world advances, independent of routing
    {
      id: 'ui.interface',
      title: isChat ? t('shell.command.switchToWorld') : t('shell.command.switchToChat'),
      group: t('shell.command.group.ui'),
      icon: isChat ? 'ic_public_worldclock' : 'ic_public_message',
      keywords: keywordsOf('shell.command.kw.interface'),
      run: () => switchInterface()
    },
    {
      id: 'ui.sidebar',
      title: sidebarCollapsed ? t('shell.command.expandSidebar') : t('shell.command.collapseSidebar'),
      group: t('shell.command.group.ui'),
      icon: 'ic_public_view_list',
      hotkey: 'Ctrl+B',
      keywords: keywordsOf('shell.command.kw.sidebar'),
      run: () => ctx.toggleSidebar()
    },
    {
      id: 'ui.theme',
      title: t('shell.command.toggleTheme'),
      group: t('shell.command.group.ui'),
      icon: 'ic_public_brightness',
      hotkey: 'Ctrl+Shift+L',
      keywords: keywordsOf('shell.command.kw.theme'),
      run: () => theme.toggleMode()
    },
    ...DENSITY_MODES.map((d) => ({
      id: `ui.density.${d.key}`,
      title: t('shell.command.density', { name: t(`shell.density.${d.key}.name`) }),
      group: t('shell.command.group.ui'),
      icon: 'ic_public_view_list',
      hint: t(`shell.density.${d.key}.desc`),
      keywords: [...keywordsOf('shell.command.kw.density'), t(`shell.density.${d.key}.name`)],
      run: () => layout.setDensity(d.key)
    })),
    {
      id: 'ui.width.reset',
      title: t('shell.command.resetWidth'),
      group: t('shell.command.group.ui'),
      icon: 'ic_public_refresh',
      keywords: keywordsOf('shell.command.kw.width'),
      run: () => layout.resetSidebarWidth()
    },
    {
      id: 'ui.tour',
      title: t('shell.command.replayTour'),
      group: t('shell.command.group.help'),
      icon: 'ic_public_highlight',
      hotkey: 'Ctrl+Shift+T',
      keywords: keywordsOf('shell.command.kw.tour'),
      run: () => layout.startTour()
    },
    {
      id: 'ui.tutorial',
      title: t('shell.command.openTutorial'),
      group: t('shell.command.group.help'),
      icon: 'ic_public_albums',
      keywords: keywordsOf('shell.command.kw.tutorial'),
      run: () => router.push('/tutorial')
    },
    ...drawers.map((d) => ({
      id: `drawer.${d.id}`,
      title: t('shell.command.openDrawer', { title: d.title }),
      group: t('shell.command.group.panel'),
      icon: d.icon,
      keywords: [...keywordsOf('shell.command.kw.drawer'), d.title],
      run: () => layout.openDrawer(d.id)
    })),
    {
      id: 'drawer.ai-runtime.refresh',
      title: t('shell.command.refreshAi'),
      group: t('shell.command.group.panel'),
      icon: 'ic_public_refresh',
      keywords: keywordsOf('shell.command.kw.aiRuntime'),
      run: () => layout.openDrawer('ai-runtime')
    }
  ]

  return [...navCmds, ...domainCmds, ...uiCmds]
}
