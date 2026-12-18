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
 * Prompt 模板的只读视图（P132）。
 *
 * @param id 主键（内置模板可能为空）
 *
 * @param code 模板编码
 *
 * @param name 显示名
 *
 * @param version 版本号
 *
 * @param enabled 是否启用（0/1）
 *
 * @param hasSystemMessage 是否带系统提示词
 *
 * @param scope 覆盖层级：{@code project} / {@code user} / {@code builtin}
 *
 * @param projectId 项目级归属（可空）
 *
 * @param userId 用户归属（0=内置）
 *
 * @param templateLength 模板正文字符数（不含正文本身）
 */
public record PromptTemplateView(Long id, String code, String name, Integer version, Integer enabled,
                                 boolean hasSystemMessage, String scope, Long projectId, Long userId,
                                 int templateLength) {
}
