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
 * 普通型人群页：AI 批量生成居民（SSE 进度）与预览确认入库（features/crowd/composables）。
 *
 * <p>纯提取自 CrowdView.vue：SSE 留在 composable（弹窗只展示 props 与 emit 意图），
 * 流式回调累加口径、失败批次提示与入库后刷新顺序逐字保留。</p>
 */
import { ref, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { generateOrdinaryNpcsStream, batchSaveOrdinaryNpcs } from '@/shared/api'

/**
 * @param {string|number} projectId 项目 ID
 * @param {object} deps 字段字典前置校验与生成/入库后的页面刷新
 * @param {object} deps.hasFieldDict 已保存字段字典的 computed
 * @param {Function} deps.openFieldDict 缺字段字典时打开的弹窗
 * @param {Function} deps.reloadPage 列表刷新
 * @param {Function} deps.reloadStats 统计刷新
 * @param {Function} deps.reloadEnv 环境摘要刷新
 * @returns 生成弹窗/预览弹窗状态与动作
 */
export function useCrowdGeneration(projectId, { hasFieldDict, openFieldDict, reloadPage, reloadStats, reloadEnv }) {
  // ===== AI 生成（SSE 进度 + 预览确认） =====
  const gen = reactive({
    visible: false,
    running: false,
    generating: false,
    count: 30,
    total: 0,
    generated: 0,
    failedBatches: 0,
    preview: []
  })
  const preview = reactive({ visible: false, items: [], failedBatches: 0 })
  const saving = ref(false)

  /** 打开生成对话框（前置校验：已保存字段字典）。 */
  function openGen() {
    if (!hasFieldDict.value) {
      ElMessage.warning('请先在「字段字典」中 AI 拟定并确认保存标准字段数据，再生成居民')
      openFieldDict()
      return
    }
    gen.count = 30
    gen.preview = []
    gen.generated = 0
    gen.total = 0
    gen.failedBatches = 0
    gen.running = false
    gen.visible = true
  }

  /** 开始 AI 生成（SSE 流式进度）。 */
  async function startGen() {
    gen.generating = true
    gen.running = true
    gen.generated = 0
    gen.failedBatches = 0
    gen.preview = []
    gen.total = gen.count
    try {
      await generateOrdinaryNpcsStream(projectId, gen.count, {
        onStart: (d) => {
          gen.total = d?.count || gen.count
        },
        onNpc: (d) => {
          gen.generated++
          gen.preview.push({ ...d })
        },
        onDone: (d) => {
          gen.failedBatches = d?.failedBatches || 0
          if (gen.preview.length) {
            preview.items = gen.preview.map((x) => ({ ...x }))
            preview.failedBatches = gen.failedBatches
            preview.visible = true
          } else {
            ElMessage.warning('AI 未生成有效居民，请检查世界观/字段字典后重试')
          }
        },
        onError: (msg) => {
          ElMessage.error(msg || 'AI 生成失败')
        }
      })
    } catch (e) {
      ElMessage.error(e.message || 'AI 生成失败')
    } finally {
      gen.running = false
      gen.generating = false
    }
  }

  /** 生成结果预览确认入库（勾选行由弹窗按当前选择 emit）。 */
  async function confirmGen(rows) {
    const items = (rows || []).map((r) => ({
      name: r.name,
      gender: r.gender || undefined,
      race: r.race || undefined,
      subRace: r.subRace || undefined,
      age: r.age,
      affiliation: r.affiliation || undefined,
      location: r.location || undefined,
      occupation: r.occupation || undefined,
      detail: r.detail || undefined
    }))
    if (!items.length) {
      ElMessage.warning('请至少勾选一名居民')
      return
    }
    saving.value = true
    try {
      const res = await batchSaveOrdinaryNpcs(projectId, items)
      ElMessage.success(`已入库 ${res.saved || 0} 名居民`)
      preview.visible = false
      gen.visible = false
      await reloadPage()
      await reloadStats()
      await reloadEnv()
    } catch (e) {
      ElMessage.error(e.message || '入库失败')
    } finally {
      saving.value = false
    }
  }

  return { gen, preview, saving, openGen, startGen, confirmGen }
}
