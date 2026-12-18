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

package com.holzyn.actor.shared.dto.project;

/**
 * 世界目录条目视图（P17 的只读投影）。
 *
 * <p><b>谁提供</b>：project 模块的世界索引库（{@code world_index} 的 {@code genre} / {@code tone} 两列）。
 * <b>谁消费</b>：world（世界里还没有设定时，用目录库快照决定「世界模式/主题」的兜底档）、
 * 前端画廊卡片（模式徽标）。</p>
 *
 * <p><b>为什么只有两列</b>：目录库有 20+ 列（封面、用量、初始化进度、挂载状态），world 的兜底逻辑
 * 只读「题材 + 模式」。多带一列就多一次契约变更，而其余列没有任何跨模块读者。</p>
 *
 * <p><b>为什么可空字段</b>：目录行允许只填了名字（新建世界的第一步），此时 genre/worldMode 为空；
 * 调用方各自按「正常模式 / 未分类」兜底，契约不替它选默认值——默认档属于世界侧口径。</p>
 *
 * @param genre 题材（八类之一，可空）
 *
 * @param worldMode 世界模式 code（daily/normal，可空）
 */
public record WorldIndexView(String genre, String worldMode) {
}
