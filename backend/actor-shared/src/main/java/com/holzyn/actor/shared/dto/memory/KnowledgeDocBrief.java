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
 * 知识文档检索命中（P119 加宽）。
 *
 * <p><b>与 {@link KnowledgeDocView} 的分工</b>：那个是「某角色的全部文档」（{@code title + content}，
 * 供人格投影按标题分流）；这个是「全项目关键字检索的一条命中」，必须带 ID 与归属角色，
 * 否则全局搜索的跳转链接与「项目级 / 角色 #N」标注都无从生成。</p>
 *
 * <p><b>为什么不复用实体</b>：实体带 {@code projectId}/{@code createdAt}/{@code deleted} 等列，
 * 搜索结果一个都不展示；把实体交出去只会让消费方有机会在别的事务里 flush 出一行脏数据。</p>
 *
 * @param id          文档 ID
 *
 * @param characterId 归属角色 ID（{@code null}=项目级文档）
 *
 * @param title       标题
 *
 * @param content     正文（命中片段由调用方裁剪，端口不截断）
 */
public record KnowledgeDocBrief(Long id, Long characterId, String title, String content) {
}
