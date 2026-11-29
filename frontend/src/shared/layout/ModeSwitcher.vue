<!--
  Copyright (c) 2026 HONGYUN
  Licensed under the Apache License, Version 2.0 (the "License");
  You may not use this file except in compliance with the License.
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
    运行模式切换器（顶栏：世界名右侧）。
    三态 + 「自定义」角标：模式是运行契约，角标回答的是「你把这个模式的预设掰到哪去了」。
    模式与界面不是同一层：世界模式 → 浮生壳、聊天模式 → 对谈壳；陪伴模式暂时没有可进入的壳，
    因此在列表里置灰并写明原因，而不是让用户点进一个不存在的路由。
  -->
  <el-dropdown v-if="projectId != null" trigger="click" placement="bottom-start" @command="onCommand">
    <button
      class="ms-btn"
      data-tour="mode-switch"
      :title="`当前：${current.name}（${current.desc}）· 点击切换运行模式`"
    >
      <el-icon :size="15"><HIcon :name="current.icon" /></el-icon>
      <span class="ms-name">{{ current.short }}</span>
      <span
        v-if="customized"
        class="ms-badge"
        :title="`底层开关已偏离预设：${deviationText}`"
      >自定义</span>
      <el-icon :size="12" class="ms-caret"><HIcon name="ArrowDown" /></el-icon>
    </button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item :disabled="true">
          <span class="ms-head">运行模式</span>
        </el-dropdown-item>
        <el-dropdown-item
          v-for="m in MODES"
          :key="m.key"
          :command="m.key"
          :disabled="!m.routeReady"
          :class="{ 'is-current': m.key === current.key }"
        >
          <span class="ms-item">
            <span class="ms-item-name">
              {{ m.name }}
              <em v-if="m.key === current.key" class="ms-item-tag">当前</em>
            </span>
            <span class="ms-item-desc">{{ m.routeReady ? m.desc : m.unavailableReason }}</span>
          </span>
        </el-dropdown-item>
        <el-dropdown-item v-if="customized" :disabled="true">
          <span class="ms-foot">偏离预设：{{ deviationText }}</span>
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup>
/**
 * 运行模式切换器。
 *
 * <p>职责：展示当前模式与「自定义」角标、提供三态切换、在需要解冻世界时要求确认。
 * 它<b>不做</b>三件事：不读开关判断模式（模式只从后端来）、不自己做请求（切换由外壳统一发起，
 * 免得同一个动作有两条错误处理路径）、不自己跳路由（导航归外壳，按钮只管发出意图）。</p>
 *
 * <p>为什么从聊天模式切回世界必须弹确认：那一次切换会把世界时间从冻结处恢复运行，
 * 是一次用户可感知的状态变化。历史教训是反过来的——「点了一下对谈，世界就停了却没人知道」；
 * 恢复方向的默认值同样不能替用户决定。</p>
 */
import { computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MODES, modeInfo } from './navModel'
import { useModeStore } from '@/shared/store/mode'

const props = defineProps({
  /** 项目 ID（模式是项目级事实） */
  projectId: { type: Number, default: null }
})

const emit = defineEmits(['switch-mode'])

const modeStore = useModeStore()

/** 当前模式元信息（缺数据按世界模式渲染，界面不能因为没拉到就空着） */
const current = computed(() => modeInfo(modeStore.modeOf(props.projectId)))
/** 是否被手动改过（角标） */
const customized = computed(() => modeStore.customizedOf(props.projectId))

/** 偏离项 → 人话（后端给的是开关标识，界面要说用户能懂的那件事） */
const DEVIATION_TEXT = {
  paused: '世界已解冻',
  'world-running': '持续运行已改动',
  'realtime-decision': '实时决策已改动'
}

const deviationText = computed(() => {
  const deviations = modeStore.viewOf(props.projectId)?.deviations || []
  return deviations.map(d => DEVIATION_TEXT[d] || d).join('、') || '无'
})

/**
 * 选中某个模式：同模式不动作；需要解冻时先确认。
 *
 * @param {string} mode 目标模式 key
 */
function onCommand(mode) {
  if (!mode || mode === current.value.key) return
  const target = modeInfo(mode)
  if (!target.routeReady) {
    ElMessage.info(target.unavailableReason || '该模式暂不可进入')
    return
  }
  // 聊天 → 世界：会解冻世界时间，必须显式确认（后端同样会拒绝未确认的请求）
  if (current.value.key === 'chat' && mode === 'world') {
    ElMessageBox.confirm(
      '切回世界模式会把世界时间从冻结处恢复运行（冻结期间的时间不补推）。',
      '确认解冻世界',
      { confirmButtonText: '解冻并切换', cancelButtonText: '留在聊天模式', type: 'warning' }
    ).then(() => emit('switch-mode', { mode, confirmThaw: true }))
      .catch(() => { /* 用户取消：什么都不做，世界保持冻结 */ })
    return
  }
  emit('switch-mode', { mode, confirmThaw: false })
}
</script>

<style scoped>
.ms-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 8px;
  border: 1px solid var(--border-l1);
  border-radius: var(--radius-s, 6px);
  background: var(--bg-l2);
  color: var(--text-regular);
  cursor: pointer;
  font-size: 12px;
  line-height: 1;
  white-space: nowrap;
}
.ms-btn:hover {
  border-color: var(--brand-primary, var(--border-l2));
  color: var(--text-primary);
}
.ms-name {
  font-weight: 500;
}
.ms-badge {
  padding: 1px 5px;
  border-radius: 999px;
  background: var(--warning-bg, rgba(230, 162, 60, 0.18));
  color: var(--warning-text, #b88230);
  font-size: 11px;
}
.ms-caret {
  opacity: 0.6;
}
.ms-head {
  color: var(--text-secondary);
  font-size: 12px;
}
.ms-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 2px 0;
}
.ms-item-name {
  font-size: 13px;
  color: var(--text-primary);
}
.ms-item-tag {
  margin-left: 6px;
  padding: 0 4px;
  border-radius: 4px;
  background: var(--brand-primary-weak, rgba(64, 128, 255, 0.16));
  color: var(--brand-primary, #4080ff);
  font-size: 11px;
  font-style: normal;
}
.ms-item-desc {
  color: var(--text-secondary);
  font-size: 12px;
}
.ms-foot {
  color: var(--text-secondary);
  font-size: 12px;
}
</style>
