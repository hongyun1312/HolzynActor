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

package com.holzyn.actor.shared.dto.world;

/**
 * 中观组织视图（P47 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_meso_group} 的行）。<b>谁消费</b>：
 * character（关系拓扑的节点附加语义：角色属于哪个圈子）。</p>
 *
 * <p><b>为什么只有三个字段</b>：关系拓扑只画「组 ID / 组名 / 组类型」——组名是画布上的分区标题，
 * 组类型决定图标，组 ID 是幂等键。组织的描述、成立时间、影响力等列由世界图谱页（world 自己）
 * 展示，跨模块读侧没有消费方。少一个字段就少一次契约变更。</p>
 *
 * <p><b>为什么 {@code status} 不在</b>：过滤「生效组织」是 world 的写入口径（{@code active} 与
 * 空的区别只有 world 知道），契约只承诺「返回的都是生效组织」，调用方无须再判状态。</p>
 *
 * @param id 组织 ID
 *
 * @param name 组织名（可能为空串：未命名的自发成组）
 *
 * @param type 组织类型（family / cult / guild / community / adhoc）
 */
public record WorldMesoGroupView(long id, String name, String type) {
}
