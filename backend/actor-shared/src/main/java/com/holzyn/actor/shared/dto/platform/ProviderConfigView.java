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
 * 模型 API 配置的脱敏视图（P132）。
 *
 * <p><b>没有 Key 字段是刻意的</b>：明文与密文都不在返回类型里，「漏下发明文」这件事
 * 在编译期就不可能发生，而不是靠调用方记得打码。</p>
 *
 * @param id 主键
 *
 * @param name 配置名
 *
 * @param baseUrl 接入地址
 *
 * @param model 文本模型名
 *
 * @param purpose 用途（text/decision/embedding 等）
 *
 * @param embeddingModel 向量模型名（可空）
 *
 * @param isDefault 是否默认（0/1）
 *
 * @param enabled 是否启用（0/1）
 *
 * @param supportsStream 是否支持流式（0/1）
 *
 * @param projectId 项目级归属（可空=用户级）
 *
 * @param userId 用户归属
 */
public record ProviderConfigView(Long id, String name, String baseUrl, String model, String purpose,
                                 String embeddingModel, Integer isDefault, Integer enabled,
                                 Integer supportsStream, Long projectId, Long userId) {
}
