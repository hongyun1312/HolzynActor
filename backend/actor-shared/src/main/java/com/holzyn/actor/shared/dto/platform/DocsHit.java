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
 * 文档向量检索命中（P130 {@link com.holzyn.actor.shared.port.platform.DocsRagPort#search} 的返回元素）。
 *
 * @param text 命中切片正文（非空）
 *
 * @param title 来源标题（相对路径 + 章节；可空=实现未写入元数据）
 *
 * @param score 相关度（越大越相关；实现未给出时为 0）
 */
public record DocsHit(String text, String title, double score) {
}
