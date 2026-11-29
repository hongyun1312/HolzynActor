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

//
// 归档包（.holzyn）通用导入（`/api/archives`）。
//
// 为什么前端只认这一个入口：包内清单（package.json）已经写明装了什么，后端按它分派到对应模块。
// 页面不需要先判断"这是世界还是角色档案"——那等于把容器格式的知识复制到每个页面。
//
import http from './http'

/**
 * 导入任意 `.holzyn` 包（世界 / 陪伴档案，后端按包内清单自动识别）。
 *
 * <p>multipart 上传列入例外清单（契约把端点建模成 JSON 请求体，生成的客户端不会发
 * `multipart/form-data`），因此这里手写传输。</p>
 *
 * @param {File} file 用户选中的包
 * @returns {Promise<object>} `{kind, world?, reports[], elapsedMs}`：
 *   `kind==='world'` 时读 `world`（世界导入结果）；
 *   `kind==='companion'` 时读 `reports[]`（`status==='CONFLICT'` 表示本机已有她、尚未写库）
 */
export const importArchive = (file) => {
  const fd = new FormData()
  fd.append('file', file, file.name || 'import.holzyn')
  return http.post('/api/v1/archives/import', fd, { timeout: 0 })
}
