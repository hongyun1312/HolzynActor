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

package com.holzyn.actor.shared.dto.ai;

/**
 * 当前线程正在进行的 AI 调用的「供应商/模型」戳（新增；{@code TraceContextPort#currentCall} 的返回）。
 *
 * <p><b>为什么只有两列</b>：流式回复要把「这条 assistant 消息是哪个供应商哪个模型生成的」写进
 * SSE 元事件，前端据此显示来源。调用方拿不到整条 trace（那是 ops 的落库模型），
 * 只需要这两个字段——多给一个字段就多一处会被当成业务数据的观测字段。</p>
 *
 * @param providerId 供应商配置 ID（可空：未解析到供应商时）
 *
 * @param model 模型名（可空）
 */
public record AiCallStamp(Long providerId, String model) {
}
