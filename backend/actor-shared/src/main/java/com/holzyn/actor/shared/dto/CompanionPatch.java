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
 * 更新陪伴角色的补丁：<b>字段为 {@code null} 表示本次不改</b>。
 *
 * <p><b>为什么不复用创建请求</b>：创建时"没填"意味着"用默认值"，更新时"没填"必须意味着"保持原样"。
 * 同一个 record 承担两种相反的缺省语义，是"保存后称呼被清空"这类事故的直接来源——
 * 因此这里刻意分成两个类型，让编译器替调用方区分这两件事。</p>
 *
 * <p><b>为什么没有 {@code projectId}</b>：把角色从陪伴空间挂到某个项目（或反向）不是"改一个字段"，
 * 它牵动入场记录、记忆分域与列表归属。这类操作要有自己的语义与校验，不能混在普通编辑里。</p>
 *
 * @param name 新名字；{@code null} 不改，去空白后为空则拒绝
 *
 * @param callSign 新称呼；{@code null} 不改，空串表示恢复默认称呼
 *
 * @param avatarUrl 新头像地址；{@code null} 不改，空串表示清除头像
 *
 * @param personaJson 新人设 JSON（整份替换）；{@code null} 不改，空串表示恢复模板人设
 *
 * @param systemPrompt 新补充设定；{@code null} 不改，空串表示清空（不追加）
 *
 * @param timeZone 新时区 ID；{@code null} 不改，无法识别则拒绝
 */
public record CompanionPatch(
        String name,
        String callSign,
        String avatarUrl,
        String personaJson,
        String systemPrompt,
        String timeZone
) {
}
