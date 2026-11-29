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

// HolzynActor · Markdown 渲染（对话 AI 气泡等）
// 对齐 DeepSeek Harness 排版：正文 16px/28px、代码块高亮、链接识别
// highlight.js 按需注册常用语言（避免全量引入导致对话页包过大）
import MarkdownIt from 'markdown-it'
import hljs from 'highlight.js/lib/core'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import python from 'highlight.js/lib/languages/python'
import json from 'highlight.js/lib/languages/json'
import xml from 'highlight.js/lib/languages/xml'
import bash from 'highlight.js/lib/languages/bash'
import java from 'highlight.js/lib/languages/java'
import cpp from 'highlight.js/lib/languages/cpp'
import csharp from 'highlight.js/lib/languages/csharp'
import sql from 'highlight.js/lib/languages/sql'
import go from 'highlight.js/lib/languages/go'
import rust from 'highlight.js/lib/languages/rust'
import css from 'highlight.js/lib/languages/css'
import markdown from 'highlight.js/lib/languages/markdown'
import 'highlight.js/styles/github-dark.css'

hljs.registerLanguage('javascript', javascript)
hljs.registerLanguage('typescript', typescript)
hljs.registerLanguage('python', python)
hljs.registerLanguage('json', json)
hljs.registerLanguage('xml', xml)
hljs.registerLanguage('html', xml)
hljs.registerLanguage('bash', bash)
hljs.registerLanguage('shell', bash)
hljs.registerLanguage('java', java)
hljs.registerLanguage('cpp', cpp)
hljs.registerLanguage('c', cpp)
hljs.registerLanguage('csharp', csharp)
hljs.registerLanguage('sql', sql)
hljs.registerLanguage('go', go)
hljs.registerLanguage('rust', rust)
hljs.registerLanguage('css', css)
hljs.registerLanguage('markdown', markdown)
hljs.registerLanguage('md', markdown)

const md = new MarkdownIt({
  html: false, // 禁止原始 HTML，防止 XSS
  linkify: true, // 自动识别链接
  breaks: true, // 换行即 <br>（贴合对话流阅读）
  typographer: false,
  highlight(str, lang) {
    if (lang && hljs.getLanguage(lang)) {
      try {
        return (
          `<pre><code class="hljs language-${md.utils.escapeHtml(lang)}">` +
          hljs.highlight(str, { language: lang, ignoreIllegals: true }).value +
          `</code></pre>`
        )
      } catch (_) {
        /* 高亮失败走默认转义 */
      }
    }
    return `<pre><code class="hljs">` + md.utils.escapeHtml(str) + `</code></pre>`
  }
})

/**
 * 渲染 Markdown 文本为安全 HTML。
 *
 * @param {string} src 原始 Markdown
 *
 * @returns {string} HTML（配合 .markdown-body 样式使用）
 */
export function renderMarkdown(src) {
  return md.render(src || '')
}

/**
 * 把 Markdown 的标题层级整体下沉指定级数。
 *
 * <p>用途：一段 Markdown 片段要被嵌入页面上已有的标题之下时（例如把某个分节的正文
 * 挂在它自己的章节标题里），片段自带的 {@code #} 会与宿主标题同级、破坏文档大纲。
 * 下沉后大纲保持「宿主标题 → 片段一级标题 → 片段二级标题」的正确顺序。</p>
 *
 * @param {string} src 原始 Markdown
 * @param {number} levels 下沉级数（正整数，默认 1；最多下沉到六级标题）
 *
 * @returns {string} 下沉后的 Markdown
 */
export function demoteHeadings(src, levels = 1) {
  const step = Math.max(1, Math.min(5, Number(levels) || 1))
  return String(src || '').replace(/^(#{1,6})([ \t]+)/gm, (whole, hashes, space) => {
    const depth = Math.min(6, hashes.length + step)
    return '#'.repeat(depth) + space
  })
}

export default md
