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

export default {
  header: {
    title: '更新与版本',
    descPortable: '便携版需手动下载新版本',
    descAuto: '自动检查并安装新版本',
    descBrowser: '在浏览器中查看当前版本、手动检查更新并阅读更新说明'
  },
  check: {
    title: '检查更新',
    descPortable: '通过自有网站更新源检查版本',
    descAuto: '启动时自动检查，安装前由你确认',
    descBrowser: '通过自有网站更新源手动检查版本',
    currentVersion: '当前版本',
    devUnlockTitle: '连点 5 次可打开开发者模式',
    betaTag: 'beta 预发布',
    stableTag: 'stable 正式',
    portableTag: '便携版',
    devTag: '开发模式',
    devModeLabel: '开发者模式',
    devModeDesc: '直连引擎与数据库，仅用于开发调试',
    devOpenTitle: '桌面端打开独立窗口；浏览器在新标签页打开（快捷键 Ctrl+Shift+D）',
    open: '打开',
    button: '检查更新',
    notAvailableTitle: '已是最新版本',
    notAvailableDesc: '您正在使用当前最新版本 v{version}，世界已处于最真实的状态。',
    availableDownloadingTitle: '发现新版本，正在下载…',
    availableBrowserTitle: '发现新版本',
    availableBrowserDesc: 'v{version} 已发布，可前往官方下载页获取新版本。',
    portableAvailableDesc: '请前往下载页获取最新便携包：关闭本应用后，解压覆盖原目录即可完成更新（世界数据不受影响）。',
    availableDesc: 'v{version} 已找到，正在后台下载（下载完成后由您确认安装）。',
    downloading: '正在下载 v{version}',
    readyTitle: '新版本已就绪',
    readyDesc: 'v{version} 已下载完成。确认后将：保存世界 → 优雅退出 → 备份数据 → 自动安装并重启。',
    errorTitle: '检查更新失败',
    errorDesc: '网络不可用或更新源异常，可稍后重试。',
    unconfiguredTitle: '更新服务尚未配置',
    unconfiguredDesc: '尚未配置自有网站更新源，当前版本仍可正常使用。',
    preparingTitle: '正在准备更新…',
    preparingDesc: '正在保存世界并备份数据，应用即将重启进入新版本。',
    installButton: '下载并重启更新',
    installHint: '更新前会自动备份 data + uploads（滚动保留 3 份）',
    downloadPage: '打开下载页',
    portableHint: '下载最新便携包后：关闭本应用 → 解压覆盖原目录即可；世界数据在 %LOCALAPPDATA% 不受影响',
    mockHint:
      '⚠️ 开发冒烟模式（HOLZYN_UPDATER_MOCK=1）：本次检查/下载为模拟数据，确认安装仅演练「备份」流程，不真正退出应用。'
  },
  whatsNew: {
    title: '本次「世界更真实」',
    desc: '每次发布都会在官方更新说明中写明「世界真实性」的进化点：角色决策更贴近真实动机、记忆更连贯、群聊更自然…',
    loading: '正在拉取更新说明…',
    noBody: '（暂无正文）',
    empty: '尚无已发布的更新说明；可前往官方发布页查看完整发布记录。',
    refresh: '刷新说明',
    openReleases: '前往官方发布页…'
  },
  data: {
    title: '数据与安全',
    beforePath: '您的世界数据位于 ',
    afterPath: '（与安装目录分离），更新天然不丢数据；更新前还会自动全量备份 ',
    betweenSources: ' + ',
    afterSources: ' 到 ',
    afterBackups: '（保留最近 3 份）；新版本启动失败时自动恢复备份，并引导手动重装上一版本。',
    openDataDir: '打开数据目录',
    openReleasePage: '下载页 / 版本记录…'
  },
  preferences: {
    title: '更新偏好',
    autoCheckLabel: '启动时自动检查更新',
    autoCheckOn: '每次启动后在后台静默检查，不打断您与世界连接',
    autoCheckOff: '关闭后仅手动检查',
    channelLabel: '更新通道',
    channelStable: 'stable 正式（默认）',
    channelBeta: 'beta 预发布',
    channelBetaHint: 'beta 通道会收到预发布版本（可能不稳定），让您更早体验「世界真实性」的新进展',
    channelStableHint: '仅接收正式版本，稳定优先，绝不用不稳定版本打断世界',
    betaAlertTitle: '已开启 beta 预发布通道',
    betaAlertDesc:
      '将收到尚未正式发布的版本，可能包含不稳定的新特性；切换回 stable 属「降级」，数据不受影响（更新前仍会自动备份）。'
  },
  background: {
    title: '后台运行',
    desc: '关闭窗口后程序可驻留系统托盘，世界继续在后台推进（无人值守 · 世界不停止）；随时点击系统托盘图标回到主界面，从托盘菜单「退出」才真正结束程序。',
    closeBehaviorLabel: '关闭窗口时',
    closeTray: '最小化到托盘（后台运行）',
    closeQuit: '直接退出程序',
    trayHint: '关闭窗口后世界继续在后台运行；点击托盘图标回到主界面，托盘菜单「退出」结束程序',
    quitHint: '关闭窗口即退出程序（世界停止）；如需后台运行请切回「最小化到托盘」',
    browserAlertTitle: '该设置仅在桌面端生效',
    browserAlertDesc: '当前为浏览器/开发环境，无系统托盘；安装版（Setup）中此设置才会生效。'
  },
  messages: {
    traySaved: '已开启后台运行：关闭窗口后将最小化到系统托盘，世界继续运行',
    quitSaved: '已关闭后台运行：关闭窗口将直接退出程序',
    closeFailed: '保存后台运行设置失败，请重试',
    autoCheckEnabled: '已开启启动自动检查',
    autoCheckDisabled: '已关闭启动自动检查',
    switchTitle: '切换更新通道',
    betaConfirm:
      '切换到 beta 预发布通道后，将收到尚未正式发布的版本（可能不稳定），以便更早体验「世界真实性」新进展。是否继续？',
    stableConfirm:
      '切换回 stable 正式通道后，将只接收正式版本。若当前版本高于 stable 最新版，会进入「降级」流程（更新前仍自动备份数据，不影响您的世界）。是否继续？',
    switchConfirm: '切换',
    cancel: '取消',
    switchedToBeta: '已切换到 beta 预发布通道，正在检查该通道的更新…',
    switchedToStable: '已切换回 stable 正式通道，正在检查正式更新…',
    tapAgain: '再点击 1 次…',
    devUnlockTitle: '⚠️ 解锁开发者模式',
    devUnlockBody:
      '开发者模式会解锁「参数直改、数据库直读、AI 调用原文、后端一键重启」等高危能力：\n· 修改参数会立即改变世界运行（角色行为、需求衰减、AI 路由）\n· 部分操作会触发真实 AI 调用并产生费用\n· 错误取值可能导致世界数据不一致\n\n入口会一直保留在设置页下方，可随时「隐藏开发者入口」移除。是否解锁？',
    devUnlockConfirm: '我已知晓风险，解锁',
    devUnlocked: '开发者模式已解锁：入口在下方',
    installTitle: '确认更新',
    installBody: '应用将保存当前世界并优雅退出，随后自动备份数据、安装新版本并重启。是否继续？',
    installConfirm: '保存并更新',
    installLater: '稍后',
    smokeDone: '冒烟演练完成：备份已生成（{dir}）。开发模式不执行真实安装。',
    installFailed: '更新未能启动：{reason}',
    unknownReason: '未知原因',
    reasons: {
      desktopUnavailable: '桌面壳不可用',
      callFailed: '调用失败'
    }
  }
}
