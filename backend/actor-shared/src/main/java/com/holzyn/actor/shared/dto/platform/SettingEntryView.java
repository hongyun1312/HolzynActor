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
 * 一条设置项（{@link com.holzyn.actor.shared.port.platform.SettingsStorePort}）。
 *
 * <p><b>为什么没有 id 与时间戳</b>：设置页与调参面只按 {@code setting_key} 读写；把代理主键
 * 带进契约会诱使调用方用 id 做「同键多行」的分支，而 {@code actor_setting.setting_key}
 * 上本来就有一条唯一索引。</p>
 *
 * @param key 设置键（含命名空间前缀，如 {@code npc.state.*}）
 *
 * @param value 设置值原文（数值/布尔都按文本存，取值方自己转换）
 */
public record SettingEntryView(
        String key,
        String value) {
}
