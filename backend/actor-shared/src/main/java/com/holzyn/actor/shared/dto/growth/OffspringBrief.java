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

package com.holzyn.actor.shared.dto.growth;

/**
 * 新生儿落库结果（入边批次；P109 的载荷）。
 *
 * <p><b>谁提供</b>：{@code growth} 插件（{@code OffspringGenerator#createOffspring} 的返回值翻译）。
 * <b>谁消费</b>：{@code ops} 的开发者控制台「强制分娩」——它只需要回一句
 * 「生了谁」，以及把这个引用交给谱系查询。</p>
 *
 * <p><b>为什么只带两列</b>：生成器返回的是完整档案实体（30 多列），但控制台只拿它做两件事——
 * 拼响应里的 {@code childRef}/{@code childName}、把引用传回谱系服务。为两列暴露一整行
 * 会把「新生儿档案长什么样」变成跨模块契约，而它随时会随建档规则变。</p>
 *
 * @param childRef 新生儿引用（{@code npc:{id}}）
 *
 * @param childName 新生儿姓名
 */
public record OffspringBrief(
        String childRef,
        String childName
) {
}
