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
 * 创建陪伴角色的请求。
 *
 * <p>只有一个必填项：{@link #name()}。其余字段留空时按 {@link #templateKey()} 对应的模板补默认值——
 * 「先建出来再慢慢调」比「先填七个字段才能建」更接近用户真实的使用顺序，
 * 而且默认模板本身就是一份可用的完整人设，不是占位。</p>
 *
 * @param projectId 所属项目；{@code null} 表示建在陪伴空间（之后仍可挂到项目下）
 *
 * @param name 她的名字（必填，去空白后不得为空）
 *
 * @param callSign 她怎么称呼用户；为空则用模板默认称呼
 *
 * @param avatarUrl 头像地址（可空）
 *
 * @param templateKey 人设模板键；为空则用插件配置的默认模板
 *
 * @param personaJson 自定义人设 JSON：只覆盖其中填了的维，其余仍取模板人设（为空则整份用模板）
 *
 * @param systemPrompt 补充设定（附在设定卡末尾）；为空则不追加
 *
 * @param timeZone 她的本地时区；为空则用应用默认时区
 */
public record CompanionDraft(
        Long projectId,
        String name,
        String callSign,
        String avatarUrl,
        String templateKey,
        String personaJson,
        String systemPrompt,
        String timeZone
) {
}
