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

// 生成客户端的唯一适配层（施工图 §4.3.4）。
//
// 三件事只允许在这里做，别处重复实现就会语义漂移：
//   ① basePath：空字符串。契约里的 path 已经带 /api/v1（prefix-v1.mjs 重写），
//      所以生成的 URL 直接落在版本化入口上，不需要再拼前缀。
//      注：生成类里 `configuration.basePath ?? BASE_PATH`（空串保留，不会退回 http://localhost）。
//   ② 解包：后端统一返回 R = { code, message, data }，页面只认 data。
//      这一条与旧 http.js 的响应拦截器逐字等价——121 个 .vue 的调用点因此零改动。
//   ③ 错误：HTTP 非 2xx 时用后端 message 覆盖 axios 的英文文案，并保留 bizCode。
//      旧行为是「err.message 变成人话、err.response 仍在」，这里保持。
//
// 另有一件不显眼但必须在这里做的事：**默认超时的宿主换人**。
// 旧 http.js 是 `axios.create({ timeout: 10000 })`，切到生成客户端后每个请求走的是
// `axios.request(...)`（generated/common.ts 只合并 `options`，不读 configuration.baseOptions），
// 所以 10s 兜底会静默消失。生成客户端用的是同一个 axios 模块（`import globalAxios from 'axios'`），
// 因此这里设一次 defaults 即可恢复旧语义，且显式 `{ timeout: 0 }` / AI_TIMEOUT 仍然覆盖它。
import axios from 'axios'
import { t } from '@/i18n'
import { Configuration } from './generated/configuration'
import { withLanguageHeader } from './language'

/** 恢复旧 http.js 的 10s 默认超时（见上文）。 */
axios.defaults.timeout = 10000

// 生成客户端走全局 axios，旧实例走 http.js——两条链路都要带界面语言，否则
// 后端只能按默认中文渲染（工作流名 / 初始化日志 / 状态标签）。
axios.interceptors.request.use(withLanguageHeader)

/** 生成客户端共享配置。 */
export const configuration = new Configuration({ basePath: '' })

/**
 * 解包响应并统一错误语义。
 *
 * @param {Promise<import('axios').AxiosResponse>} request 生成客户端方法返回的 Promise
 * @returns {Promise<any>} 后端 R.data；无 R 包裹时返回原始 body
 */
export function unwrap(request) {
  return request.then(
    (response) => {
      const body = response && response.data
      if (body && typeof body === 'object' && 'code' in body) {
        if (body.code === 200) return body.data
        throw new Error(body.message || t('shared.api.requestFailed'))
      }
      return body
    },
    (error) => {
      const body = error && error.response && error.response.data
      if (body && typeof body === 'object' && typeof body.message === 'string' && body.message) {
        error.message = body.message
        if (body.code != null) error.bizCode = body.code
      }
      throw error
    }
  )
}
