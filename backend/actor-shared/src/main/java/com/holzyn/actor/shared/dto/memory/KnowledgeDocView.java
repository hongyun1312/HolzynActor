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

package com.holzyn.actor.shared.dto.memory;

/**
 * 角色知识文档视图（P119）。
 *
 * <p><b>为什么只有标题和正文</b>：growth 侧的两个消费点（人格渲染投影、知识文档回写）
 * 只关心「这篇文档叫什么、内容是什么」。状态位、项目 id、向量化标记都是知识模块自己的
 * 记账字段——把它们塞进契约，等于让 growth 有权（也有责任）去理解这些字段的含义。</p>
 *
 * @param title 文档标题（同角色下唯一）
 *
 * @param content 文档正文（可空）
 */
public record KnowledgeDocView(String title, String content) {
}
