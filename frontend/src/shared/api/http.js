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

// 共享 HTTP 客户端：axios 实例 + 统一响应解包（R 格式 { code, message, data }）
import axios from 'axios'
import { t } from '@/i18n'
import { withLanguageHeader } from './language'

/**
 * AI 生成类请求的超时（300s）。
 *
 * <p>为什么单独给一个常量而不是改全局默认：全局 10s 是「列表/详情」的快速失败线，
 * 调大它会让真正的网络故障也要等 5 分钟才报错；而 AI 生成是长任务，本机/自托管的
 * 大模型单次输出常到 60~120s，角色卡这类长结构化输出偶尔超过 2 分钟——旧的 60/120s
 * 会在生成仍在进行时把请求掐断，用户看到「超时」但服务端其实成功（白付一次费用）。
 * 后端读超时本来就是 300s（application.yml timeout-read-seconds: 300），前端与之对齐。</p>
 */
export const AI_TIMEOUT = 300000

const http = axios.create({ baseURL: '/', timeout: 10000 })
// 后端文案（工作流名 / 初始化日志 / 状态标签）按请求语言渲染，见 language.js。
http.interceptors.request.use(withLanguageHeader)
http.interceptors.response.use(
  (resp) => {
    const body = resp.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) return body.data
      return Promise.reject(new Error(body.message || t('shared.api.requestFailed')))
    }
    return body
  },
  (err) => {
    // HTTP 非 2xx：后端统一返回 { code, message, data }，但 axios 只会给出
    // "Request failed with status code 409" 这类英文状态码文案。这里把后端的人话
    // 换进 err.message（如「已有其它世界挂载…（WORLD_BUSY）」），同时保留
    // err.response / err.status，既有读 e.response.data.message 的调用点不受影响。
    const body = err && err.response && err.response.data
    if (body && typeof body === 'object' && typeof body.message === 'string' && body.message) {
      err.message = body.message
      if (body.code != null) err.bizCode = body.code
    }
    return Promise.reject(err)
  }
)

export default http
