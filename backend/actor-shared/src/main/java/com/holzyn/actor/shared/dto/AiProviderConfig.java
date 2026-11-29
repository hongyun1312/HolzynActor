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

package com.holzyn.actor.shared.dto;

/**
 * AI 供应商运行时配置快照。
 *
 * <p>字段与 B1 之前 legacy 的 {@code ai.ProviderConfig} 完全一致：网关调用外部模型需要
 * baseUrl / key / model / 是否可流式，少了任何一个都无法发起请求。
 * 它替换的是<b>同一个进程内的参数传递</b>，不是 HTTP 响应体。</p>
 *
 * <p><b>安全红线</b>：{@code apiKey} 是已解密的明文密钥，只允许在进程内从 platform 传给 infra-ai；
 * 禁止序列化到任何响应、日志、事件或持久化结构。断言位置：{@code AiProviderConfigTest}。</p>
 *
 * @param id 供应商配置主键（用量日志关联 provider_id）
 *
 * @param baseUrl API Base URL（已去尾部斜杠）
 *
 * @param apiKey 已解密的明文 API Key
 *
 * @param model 默认模型名（可空）
 *
 * @param streamable 是否支持流式
 */
public record AiProviderConfig(Long id, String baseUrl, String apiKey, String model, boolean streamable) {
}
