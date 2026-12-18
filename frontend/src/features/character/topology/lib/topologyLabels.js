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
 * Presentation-layer translations for topology enum values.
 * Pure libraries keep their Chinese labels for Node assertions; UI reads keys here.
 */

function translateOrFallback(t, key, fallback) {
  const label = t(key)
  return label === key ? fallback : label
}

export function relationStateLabel(t, state) {
  if (!state) return translateOrFallback(t, 'character.topology.relationState.unformed', state)
  return translateOrFallback(t, `character.topology.relationState.${state}`, state)
}

export function clusterTypeText(t, type) {
  return translateOrFallback(t, `character.topology.clusterType.${type || 'unknown'}`, type || '')
}

export function clusterSourceText(t, source) {
  return translateOrFallback(t, `character.topology.clusterSource.${source || 'unknown'}`, source || '')
}

export function groupRoleText(t, role) {
  if (!role) return ''
  return translateOrFallback(t, `character.topology.groupRole.${role}`, role)
}

export function freshnessLabel(t, iso, nowMs = Date.now()) {
  if (!iso) return t('character.topology.freshness.none')
  const time = Date.parse(iso)
  if (Number.isNaN(time)) return t('character.topology.freshness.none')
  const days = Math.floor((nowMs - time) / 86400000)
  if (days <= 0) return t('character.topology.freshness.today')
  if (days === 1) return t('character.topology.freshness.yesterday')
  if (days < 7) return t('character.topology.freshness.days', { count: days })
  if (days < 30) return t('character.topology.freshness.weeks', { count: Math.floor(days / 7) })
  if (days < 365) return t('character.topology.freshness.months', { count: Math.floor(days / 30) })
  return t('character.topology.freshness.years', { count: Math.floor(days / 365) })
}

export function clusterFallbackLabel(t, cluster) {
  if (cluster?.label === '未命名组织') return t('character.topology.clusterDefaults.unnamedGroup')
  if (cluster?.label === '同族') return t('character.topology.clusterDefaults.sameFamily')
  if (cluster?.label === '未归类') return t('character.topology.clusterDefaults.uncategorized')
  const detected = /^往来圈 · (.+)$/.exec(cluster?.label || '')
  if (detected) {
    const name =
      detected[1] === '未命名' ? t('character.topology.clusterDefaults.unnamed') : detected[1]
    return t('character.topology.clusterDefaults.detected', { name })
  }
  return cluster?.label || ''
}
