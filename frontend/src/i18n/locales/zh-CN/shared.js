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
  account: {
    localUser: '本地用户'
  },
  dialogue: {
    innerThought: '内心活动'
  },
  replySuggestions: {
    ariaLabel: '候选回复',
    loadingTitle: '正在生成候选回复',
    refreshTitle: '换一批候选回复',
    askTitle: '让 AI 想三句可接的话',
    loading: '生成中…',
    refresh: '换一批',
    ask: '帮我想想',
    noSuggestion: '这次没想出合适的说法，再试一次',
    failed: '候选回复生成失败'
  },
  export: {
    speakerUser: '用户',
    speakerSystem: '系统',
    speakerEvent: '世界事件',
    speakerScene: '情景',
    speakerCharacter: '角色',
    defaultFileName: '对话',
    failedSuffix: '（生成中断，未写完）',
    stoppedSuffix: '（已停止，未写完）',
    line: '{speaker}：{content}{suffix}',
    exportButton: '导出',
    hintReady: '导出当前会话为 txt 文件',
    hintEmpty: '当前会话还没有可导出的对话',
    exported: '已导出 {count} 条对话',
    noMessages: '当前会话还没有可导出的对话'
  },
  companion: {
    exportFailed: '导出失败'
  },
  api: {
    requestFailed: '请求失败',
    aiFailed: 'AI 生成失败',
    noResult: '解析未返回结果',
    worldInitNoResult: '世界初始化未返回结果',
    exportFailed: '导出失败'
  },
  sse: {
    defaultError: 'SSE 连接错误',
    connectFailed: '无法建立 SSE 连接：{message}',
    disconnected: '连接已断开',
    retryGaveUp: '连接重试达上限已放弃',
    heartbeatTimeout: '心跳超时（{ms}ms 无数据）',
    generateFailed: '生成失败',
    generateDisconnected: '生成连接已断开（未完成，不自动重连）',
    generateTimeout: '生成超时（{ms}ms）',
    streamRequestFailed: '无法发起流请求：{message}',
    streamHttpFailed: '流请求失败（HTTP {status}）',
    streamExecFailed: '流执行失败',
    streamReadInterrupted: '流读取中断：{message}',
    streamTimeout: '流请求超时（{ms}ms）'
  }
}
