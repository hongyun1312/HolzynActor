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

package com.holzyn.actor.domain.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 世界观设定保存请求（项目模块的 HTTP 入参； 剩余次批）。
 *
 * <p><b>为什么要有这个类</b>：原本 Controller 直接绑定世界域的 {@code WorldSettingDTO}——
 * 一个 HTTP 请求体长在世界领域包里，等于「前端表单字段」与「世界表结构」共用一份类型，
 * 改一处动两端。收尾把请求体裁剪到项目模块，转成 {@code shared.dto.WorldSettingCommand}
 * 再交给 {@code WorldSeedPort}：字段校验留在入口（HTTP 400 在这里产生），落库语义留在 world。</p>
 *
 * <p><b>字段与校验与旧 DTO 完全一致</b>：名称必填 ≤100、题材 ≤50、模式 ≤16、时代 ≤50、
 * 自由文本 ≤5000——校验规则是接口契约的一部分，迁移不改判据。</p>
 *
 * @param name 世界观名称
 *
 * @param genre 题材（固定八类之一）
 *
 * @param worldMode 世界模式（daily/normal；空=正常；创建后不可更改）
 *
 * @param contentLanguage 世界输出语言（zh-CN/en-US；空=沿用已存值，非法值 400）
 *
 * @param era 时代背景
 *
 * @param geography 地理/地图设定
 *
 * @param factions 势力/阵营
 *
 * @param magicSystem 规则体系
 *
 * @param culture 文化/风俗
 *
 * @param history 历史背景
 *
 * @param freeText 完整世界观自由文本
 */
public record WorldSettingRequest(
        @NotBlank(message = "世界观名称不能为空") @Size(max = 100, message = "世界观名称最长 100 字符") String name,
        @Size(max = 50, message = "题材最长 50 字符") String genre,
        @Size(max = 16, message = "世界模式取值非法") String worldMode,
        @Size(max = 16, message = "世界输出语言取值非法") String contentLanguage,
        @Size(max = 50, message = "时代背景最长 50 字符") String era,
        String geography,
        String factions,
        String magicSystem,
        String culture,
        String history,
        @Size(max = 5000, message = "自由文本最长 5000 字符") String freeText
) {
}
