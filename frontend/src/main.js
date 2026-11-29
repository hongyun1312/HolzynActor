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

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
// 组件库语言包：不传 locale 时 Element Plus 用英文（分页会显示 "Total 0 / 20/page / Go to"），
// 与全站中文界面混排（记忆归档/知识库/普通人群的分页实测）。
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from '@/shared/router'
import '@/shared/styles/fonts.css'
import '@/shared/styles/variables.css'
import '@/shared/styles/global.css'
import { initTheme } from '@/shared/theme'
import HIcon from '@/shared/components/HIcon.vue'

// 应用入口：注册 Pinia / 路由 / Element Plus（主题由 design tokens 驱动）+ HarmonyOS 图标组件
// 说明：登录/鉴权已移除，无 /login 路由；首次启动由本地账户 store 引导首次设置向导。
// 主题：启动前先应用持久化主题（深浅模式 + 主色），避免闪烁。
// 图标： 全量更换为华为鸿蒙图标（HIcon 全局组件；Element Plus 图标注册已移除，
// 所有 el-icon 内部统一用 <HIcon name="..."/>渲染）。
initTheme()

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
// 全局注册 HarmonyOS 图标组件（name 传 Element 图标名或 ic_public_xxx 文件名）
app.component('HIcon', HIcon)
app.mount('#app')

// 字体加载状态诊断：DevTools Console 直接调用 window.__holzynFontStatus()
// 逐个字重检查 HarmonyOS Sans SC 是否已加载（document.fonts.check 为 true 表示可用）。
// ⚠️ V2.0 起字体为 **unicode-range 分片 woff2**（4 字重 × 18 片，见 scripts/build-font-subsets.py）：
//    "某字重 false" 通常只表示当前页面文本用到的字还没触发该片的下载，并不代表字体损坏；
//    要确认分片加载情况请看 Network 面板里 harmonyos-sc-<字重>-<片号>.woff2 的请求。
window.__holzynFontStatus = () => {
  const weights = [
    { weight: 400, file: 'harmonyos-sc-400-*.woff2' },
    { weight: 500, file: 'harmonyos-sc-500-*.woff2' },
    { weight: 700, file: 'harmonyos-sc-700-*.woff2' },
    { weight: 900, file: 'harmonyos-sc-900-*.woff2' }
  ]
  return weights.map((w) => ({
    weight: w.weight,
    file: w.file,
    loaded: document.fonts.check(`${w.weight} 16px "HarmonyOS Sans SC"`, '中文字体')
  }))
}
