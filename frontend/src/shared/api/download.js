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
// 文件下载小工具（世界包与陪伴档案共用）。
//
// 为什么要单独一层：下载响应有两个不属于业务 API 的琐事——从 Content-Disposition 里取文件名、
// 把 blob 交给浏览器存盘。它们与「哪个域」无关，放进任一业务 api 文件都会让另一个域反向 import。
//

/**
 * 从 `Content-Disposition` 里取文件名。
 *
 * <p>后端写法是 `attachment; filename*=UTF-8''<urlencoded>`（名字含中文，不能用裸 filename），
 * 这里优先解 `filename*`，再退 `filename`。</p>
 *
 * @param {string} [header] 响应头
 * @returns {string} 文件名；解析不出时为空串
 */
export function fileNameFromDisposition(header) {
  if (!header) return ''
  const star = /filename\*=UTF-8''([^;]+)/i.exec(header)
  if (star && star[1]) {
    try {
      return decodeURIComponent(star[1].trim())
    } catch (_) {
      return star[1].trim()
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(header)
  return plain && plain[1] ? plain[1].trim() : ''
}

/**
 * 把 blob 存成文件（不经过后端）。
 *
 * @param {Blob} blob     响应体
 * @param {string} fileName 文件名（缺失时给一个兜底名）
 */
export function saveBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName || 'download.bin'
  document.body.appendChild(link)
  link.click()
  link.remove()
  // 立即 revoke 会让部分浏览器来不及开始下载；下一轮事件循环再释放
  setTimeout(() => URL.revokeObjectURL(url), 0)
}
