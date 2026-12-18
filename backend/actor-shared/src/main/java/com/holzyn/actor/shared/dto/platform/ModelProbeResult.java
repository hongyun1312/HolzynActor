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

package com.holzyn.actor.shared.dto.platform;

/**
 * 模型连通性探测结果（P134）。
 *
 * <p>字段与设置页既有响应体一一对应（前端零改动）：{@code connected/method/status/message/latencyMs}。</p>
 *
 * @param connected 是否连通
 *
 * @param method 探测方式（固定 {@code chat}）
 *
 * @param status HTTP 语义状态（成功 200，失败 0）
 *
 * @param message 人类可读结果
 *
 * @param latencyMs 耗时毫秒
 */
public record ModelProbeResult(boolean connected, String method, int status, String message, long latencyMs) {
}
