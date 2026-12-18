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
  <div ref="el" class="echart-box" :style="{ height }"></div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'

/**
 * Thin ECharts wrapper.
 *
 * A reactive `option` is applied through setOption, a ResizeObserver follows the
 * container, and unmounting disposes the instance and its GPU resources.
 *
 * echarts loads on demand. A static `import 'echarts'` made every page using this
 * component download about 1.1 MB, 361 KB gzipped, on first paint, and the sandbox
 * measured 360 KB of that before anything rendered. A dynamic import keeps the first
 * paint clean and costs chart pages one cached async request.
 */
const props = defineProps({
  option: { type: Object, required: true },
  height: { type: String, default: '320px' }
})

const el = ref(null)
let chart = null
let resizeObserver = null
/** echarts namespace from the dynamic import; one shared load per session */
let echartsLib = null

async function ensureEcharts() {
  if (!echartsLib) echartsLib = await import('echarts')
  return echartsLib
}

function render() {
  if (!chart) return
  chart.setOption(props.option, true)
}

onMounted(async () => {
  const ec = await ensureEcharts()
  // The component may unmount while the import is in flight; initialising then would
  // leak a canvas that nothing can dispose.
  if (!el.value || !ec) return
  chart = ec.init(el.value, null, { renderer: 'canvas' })
  render()
  resizeObserver = new ResizeObserver(() => chart && chart.resize())
  resizeObserver.observe(el.value)
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  chart?.dispose()
  chart = null
})

watch(() => props.option, render, { deep: true })
</script>

<style scoped>
.echart-box {
  width: 100%;
  min-height: 200px;
}
</style>
