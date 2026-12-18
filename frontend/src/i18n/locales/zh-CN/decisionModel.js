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
    title: '决策模型',
    desc: '本地或远程运行决策模型'
  },
  run: {
    title: '运行形态',
    desc: '本机运行：权重与运行时下载到本机数据目录，只监听 127.0.0.1，不走网络、不产生调用费用，首次启动较慢；远程 API：自己部署或已有的决策服务，填地址即可（与「API 配置」里的文本/向量模型互不影响）。',
    modes: {
      local: {
        name: '本机运行',
        desc: '权重与运行时下载到本机，离线推理，不产生调用费用'
      },
      api: {
        name: '调用远程 API',
        desc: '使用已部署的决策服务，无需下载，按请求计费'
      },
      text: {
        name: '使用默认文本模型',
        desc: '不部署决策模型，由当前默认文本模型输出候选分数并归一化，按文本 token 计费'
      }
    },
    tags: {
      localReady: '本机就绪',
      configured: '已配置',
      textReady: '文本模型可用',
      notConfigured: '未配置文本模型',
      offline: '可离线',
      noDownload: '免下载'
    },
    serviceAddress: '服务地址',
    serviceAddressHint: '决策服务的根地址（不带具体端点路径，端点由适配器自动拼接）。',
    adapter: '适配器',
    adapterOption: '{name}（{protocol}）',
    adapterHint: '决定请求/响应结构：不同开源实现的字段并不通用，选错会解析失败并回退。',
    localPort: '本机端口',
    localPortHint: '默认 {port}；被占用时换一个空闲端口即可。',
    model: '模型',
    modelOptionMissing: '{name}（未安装）',
    modelHint: '同时只驻留一个本机决策服务；切换模型会先停掉旧进程再启动新进程。',
    enableLocal: '启用本机模型',
    enableApi: '保存并启用',
    enableText: '启用文本模型决策',
    textModelHint: '当前默认文本模型：{model}。判定结果仍是 boolean / choice / score，并沿用现有采样规则。',
    textModelMissing: '尚未配置可用的默认文本模型，请先到「API 配置」添加文本模型。',
    endpointReady: '已就绪：{url}',
    endpointLocalStopped: '本机服务未运行——判定层会回退到文本模型，不会静默使用错误结果',
    endpointRemote: '远程：{url}',
    endpointMissing: '尚未填写服务地址——判定层不可用',
    endpointText: '默认文本模型：{model}',
    endpointTextMissing: '默认文本模型未就绪——文本决策不可用'
  },
  local: {
    title: '本机部署',
    desc: '下载即安装：权重来自 Hugging Face，运行时（Python 虚拟环境）装在本机数据目录，与安装包分离，卸载不留残留。国内网络优先用镜像站，两个按钮装的是同一份文件。',
    refresh: '刷新',
    disabledTitle: '本机部署已被服务端关闭',
    disabledDesc: '配置文件里 holzyn.actor.ai.decision.local.enabled=false，此时无法下载与启动。',
    loading: '正在读取模型清单…',
    running: '运行中',
    installed: '已安装',
    notInstalled: '未安装',
    size: '大小',
    protocol: '协议',
    license: '许可',
    port: '端口',
    cancel: '取消',
    start: '启动',
    stop: '停止',
    uninstall: '卸载',
    current: '当前使用',
    mirrorDownload: '国内镜像下载',
    officialDownload: '官方源下载',
    projectHome: '项目主页',
    notSupported: '该模型不支持本机部署，请改用远程 API。',
    status: {
      notInstalled: '未安装',
      downloading: '下载权重',
      verifying: '校验文件',
      provisioning: '安装运行时',
      installed: '已就绪',
      starting: '启动中',
      running: '运行中',
      stopped: '已停止',
      error: '失败'
    }
  },
  info: {
    title: '运行信息',
    desc: '下载与运行日志都留在本机数据目录，出问题先看日志尾部。',
    dataDir: '数据目录',
    diskUsage: '占位空间',
    currentMode: '当前形态',
    localMode: '本机运行',
    remoteMode: '远程 API',
    textMode: '默认文本模型',
    endpoint: '生效端点',
    endpointNotReady: '未就绪（判定层会回退）',
    textNotReady: '未配置可用的默认文本模型',
    pythonTitle: '本机部署需要本机已有 Python 3.10+',
    pythonDesc:
      '安装时会优先使用系统 Python 创建独立虚拟环境（不污染全局环境）。若找不到 Python，请先安装，或退回「远程 API」形态。首次下载约 1~5 GB，取决于所选模型。',
    detailTitle: '当前模型的安装详情与自定义命令',
    weightsDir: '权重目录',
    venvDir: '虚拟环境',
    python: 'Python',
    installState: '安装状态',
    installStateDone: '已安装',
    installStateMissing: '未安装',
    customHintLead: '自定义启动命令（留空用默认）：官方脚本改名或参数变化时，用这里拼一条能跑起来的命令兜底，形如 ',
    customHintTail: '。',
    customPlaceholder: '留空 = 使用适配器内置命令',
    saveCommand: '保存命令'
  },
  messages: {
    loadFailed: '读取决策模型清单失败',
    addressRequired: '请先填写决策服务地址（例如 https://decision.example.com/v1）',
    switchedLocal: '已切换到本机运行',
    switchedRemote: '已切换到远程 API',
    switchedText: '已切换到默认文本模型决策',
    switchFailed: '切换运行形态失败',
    officialTitle: '使用官方源下载',
    officialBody: '官方源在国内网络常连不通或很慢（可能长时间无进度）。若卡住可取消后改用「国内镜像下载」。是否继续？',
    officialContinue: '继续',
    officialUseMirror: '改用镜像',
    downloadStarted: '已开始下载 {name}，可在下方查看进度',
    downloadStartFailed: '启动下载失败',
    cancelRequested: '已请求取消，正在停止任务…',
    cancelFailed: '取消失败',
    started: '{name} 已在本机启动',
    startFailed: '启动失败',
    stopped: '已停止本机决策服务',
    stopFailed: '停止失败',
    uninstallTitle: '卸载模型',
    uninstallBody: '卸载 {name} 会删除本机权重与虚拟环境（约 {size}），之后需重新下载。是否继续？',
    uninstallConfirm: '卸载',
    cancel: '取消',
    uninstalled: '已卸载',
    uninstallFailed: '卸载失败',
    customSaved: '已保存自定义命令',
    customRestored: '已恢复默认启动命令',
    saveFailed: '保存失败',
    autoStartFailed: '{name} 已安装，但自动启动失败：{error}',
    manualStart: '请手动点「启动」',
    modelFallback: '决策模型'
  }
}
