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
  <div class="it-tab">
    <div class="it-filters">
      <el-select v-model="holder" filterable :placeholder="t('worldMemory.item.holderPlaceholder')" class="it-f-holder" @change="loadHolder">
        <el-option v-for="h in holders" :key="h.holderRef"
          :label="t('worldMemory.item.holderOption', { name: h.name, kind: kindLabel(h.kind), count: h.totalQty })"
          :value="h.holderRef" />
      </el-select>
      <el-button @click="reloadAll">
        <el-icon><HIcon name="Refresh" /></el-icon>&nbsp;{{ t('worldMemory.item.refresh') }}
      </el-button>
      <el-button type="primary" plain :loading="provisioning" @click="doProvision">
        <el-icon><HIcon name="Box" /></el-icon>&nbsp;{{ t('worldMemory.item.provision') }}
      </el-button>
      <span class="it-spacer"></span>
      <span class="it-count">{{ t('worldMemory.item.holderCount', { count: holders.length }) }}</span>
    </div>

    <div v-if="!holders.length && !loading" class="it-empty">
      <p>{{ t('worldMemory.item.emptyTitle') }}</p>
      <p class="it-dim">
        {{ t('worldMemory.item.emptyDescLead') }}<code>HOLOZYN_ACTOR_ITEM_ENABLED=true</code>{{ t('worldMemory.item.emptyDescTail') }}
      </p>
    </div>

    <div v-else class="it-grid">
      <section class="it-panel">
        <header class="it-panel-head">
          <span>{{ t('worldMemory.item.carry') }}</span>
          <span class="it-dim">{{ t('worldMemory.item.carrySummary', { layers: items.length, total: totalQty }) }}</span>
        </header>
        <div v-loading="loading" class="it-panel-body">
          <el-table :data="items" height="100%" row-key="rowKey" :empty-text="t('worldMemory.item.emptyItems')">
            <el-table-column :label="t('worldMemory.item.columns.item')" min-width="150">
              <template #default="{ row }">
                <span class="it-name">{{ row.name }}</span>
                <el-tag v-if="row.weaponLike" size="small" effect="plain" class="it-mini">{{ t('worldMemory.item.kinds.weapon') }}</el-tag>
                <el-tag v-else-if="row.foodLike" size="small" type="success" effect="plain" class="it-mini">{{ t('worldMemory.item.kinds.food') }}</el-tag>
                <el-tag v-else-if="row.drinkLike" size="small" type="info" effect="plain" class="it-mini">{{ t('worldMemory.item.kinds.drink') }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.quantity')" width="70" align="right">
              <template #default="{ row }">{{ row.quantity }}</template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.condition')" width="120" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="condTag(row.condition)" effect="light">
                  {{ row.conditionLabel }} {{ row.condition }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.category')" width="88" align="center">
              <template #default="{ row }">{{ row.category || '—' }}</template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.slot')" width="72" align="center">
              <template #default="{ row }">{{ row.equipSlot ? slotLabel(row.equipSlot) : '—' }}</template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <section class="it-panel">
        <header class="it-panel-head">
          <span>{{ t('worldMemory.item.equipment') }}</span>
          <span class="it-dim">{{ equipmentEnabled ? t('worldMemory.item.equipmentHint') : t('worldMemory.item.equipmentDisabled') }}</span>
        </header>
        <div class="it-slots">
          <div v-for="s in ['hand', 'body']" :key="s" class="it-slot">
            <div class="it-slot-label">{{ slotLabel(s) }}</div>
            <div class="it-slot-value">
              <template v-if="equippedOf(s)">
                <span class="it-name">{{ equippedOf(s).name }}</span>
                <el-tag size="small" :type="condTag(equippedOf(s).condition)" effect="light" class="it-mini">
                  {{ equippedOf(s).conditionLabel }} {{ equippedOf(s).condition }}
                </el-tag>
              </template>
              <span v-else class="it-dim">{{ t('worldMemory.item.emptySlot') }}</span>
            </div>
          </div>
        </div>

        <header class="it-panel-head it-panel-head-gap">
          <span>{{ t('worldMemory.item.recentLedger') }}</span>
          <span class="it-dim">{{ t('worldMemory.item.ledgerOrder') }}</span>
        </header>
        <div class="it-panel-body">
          <el-table :data="ledger" height="100%" row-key="id" :empty-text="t('worldMemory.item.emptyLedger')">
            <el-table-column :label="t('worldMemory.item.columns.item')" width="110" show-overflow-tooltip>
              <template #default="{ row }">{{ row.name }}</template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.delta')" width="72" align="right">
              <template #default="{ row }">
                <span :class="row.qtyDelta >= 0 ? 'it-plus' : 'it-minus'">
                  {{ row.qtyDelta > 0 ? '+' : '' }}{{ row.qtyDelta }}
                </span>
              </template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.reason')" width="82" align="center">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ reasonLabel(row.reason) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="t('worldMemory.item.columns.direction')" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="it-mono">{{ row.fromRef || t('worldMemory.item.produced') }} → {{ row.toRef || t('worldMemory.item.consumed') }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
/**
 * Items and equipment tab.
 *
 * Surfaces the item domain: who holds what, condition, equipped slots and recent movements.
 * Everything is read-only except "Grant starting supplies", which is idempotent.
 */
import { ref, computed, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { fetchItemHolders, fetchItemHolder, fetchItemLedger, provisionItems } from '@/shared/api'

const props = defineProps({
  projectId: { type: Number, required: true }
})

const { t } = useI18n()

const loading = ref(false)
const provisioning = ref(false)
const holders = ref([])
const holder = ref('')
const items = ref([])
const equipment = ref([])
const equipmentEnabled = ref(false)
const ledger = ref([])

const totalQty = computed(() => items.value.reduce((sum, i) => sum + (i.quantity || 0), 0))

onMounted(loadHolders)

async function loadHolders() {
  loading.value = true
  try {
    holders.value = (await fetchItemHolders(props.projectId)) || []
    if (!holder.value && holders.value.length) {
      holder.value = holders.value[0].holderRef
    }
    if (holder.value) {
      await loadHolder()
    }
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.item.messages.holdersFailed'))
  } finally {
    loading.value = false
  }
}

async function loadHolder() {
  if (!holder.value) return
  loading.value = true
  try {
    const detail = await fetchItemHolder(props.projectId, holder.value)
    items.value = detail.items || []
    equipment.value = detail.equipment || []
    equipmentEnabled.value = !!detail.equipmentEnabled
    ledger.value = (await fetchItemLedger(props.projectId, { holder: holder.value, limit: 50 })) || []
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.item.messages.holderFailed'))
  } finally {
    loading.value = false
  }
}

async function reloadAll() {
  holder.value = ''
  await loadHolders()
}

async function doProvision() {
  provisioning.value = true
  try {
    const report = await provisionItems(props.projectId)
    if (report.skipped) {
      ElMessage.warning(t('worldMemory.item.messages.provisionSkipped', { reason: report.skipped }))
    } else {
      ElMessage.success(
        t('worldMemory.item.messages.provisionDone', {
          grants: report.grants,
          characters: report.characters,
          locations: report.locations,
          worn: report.worn
        })
      )
    }
    await reloadAll()
  } catch (e) {
    ElMessage.error(e.message || t('worldMemory.item.messages.provisionFailed'))
  } finally {
    provisioning.value = false
  }
}

function equippedOf(slot) {
  return equipment.value.find((e) => e.slot === slot) || null
}

function slotLabel(slot) {
  return ['hand', 'body'].includes(slot) ? t(`worldMemory.item.slots.${slot}`) : slot
}

function kindLabel(kind) {
  return ['location', 'npc'].includes(kind)
    ? t(`worldMemory.item.kindsByHolder.${kind}`)
    : t('worldMemory.item.kindsByHolder.other')
}

function condTag(condition) {
  if (condition >= 80) return 'success'
  if (condition >= 40) return 'warning'
  return 'danger'
}

function reasonLabel(reason) {
  const keys = [
    'spawn', 'initial', 'craft', 'loot', 'trade', 'gift',
    'consume', 'drink', 'decay', 'wear', 'break', 'repair'
  ]
  return keys.includes(reason) ? t(`worldMemory.item.reasons.${reason}`) : reason || '—'
}
</script>

<style scoped>
.it-tab {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  gap: 12px;
}

.it-filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.it-f-holder { width: 320px; }
.it-spacer { flex: 1; }
.it-count { color: var(--text-tertiary); font-size: var(--fs-body-sm); }
.it-dim { color: var(--text-tertiary); font-size: var(--fs-meta); }
.it-mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: var(--fs-meta); }
.it-name { color: var(--text-primary); font-weight: 500; }
.it-mini { margin-left: 6px; }
.it-plus { color: #2f9e44; }
.it-minus { color: #c92a2a; }

.it-empty {
  padding: 32px;
  border: 1px dashed var(--border-l2);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  line-height: 1.7;
}

.it-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
  gap: 12px;
  flex: 1;
  min-height: 0;
}

.it-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-lg);
  background: var(--bg-layer-1);
  overflow: hidden;
}

.it-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  font-weight: 600;
  color: var(--text-regular);
  border-bottom: 1px solid var(--border-l1);
}

.it-panel-head-gap { margin-top: 8px; border-top: 1px solid var(--border-l1); }
.it-panel-body { flex: 1; min-height: 0; }

.it-slots {
  display: flex;
  gap: 12px;
  padding: 12px;
}

.it-slot {
  flex: 1;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-md);
  padding: 10px 12px;
  background: var(--bg-layer-2);
}

.it-slot-label { color: var(--text-tertiary); font-size: var(--fs-meta); margin-bottom: 4px; }
.it-slot-value { color: var(--text-primary); }
</style>
