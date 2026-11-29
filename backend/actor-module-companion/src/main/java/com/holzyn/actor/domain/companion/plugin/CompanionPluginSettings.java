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

package com.holzyn.actor.domain.companion.plugin;

/**
 * 陪伴插件的开关与默认值（本构件内唯一的配置读数处）。
 *
 * <p><b>为什么"关掉插件"也要有这个 Bean</b>：关闭不是"什么都不存在"，而是"入口隐藏、接口返回
 * 不可用、世界入场不可用"。要表达后者，就必须有人在关闭状态下仍然知道自己被关闭了——
 * 若整个配置类随开关一起不装配，调用方只能看到"Bean 不存在"，分不清"插件关了"和"装配坏了"。</p>
 *
 * <p><b>为什么默认模板是个键而不是一段文本</b>：模板决定人设骨架与默认参数集（称呼、作息、
 * 心情基线、主动频率），它们是<b>一组</b>互相配合的值。把默认人设拆成散落的几个字段，
 * 用户改一处就会得到"作息是鲸鲸、称呼是别的模板"的拼接怪。</p>
 *
 * @param enabled 插件是否启用；关闭时陪伴入口隐藏、陪伴接口返回不可用
 *
 * @param defaultTemplate 创建角色时未指定模板则使用的模板键
 */
public record CompanionPluginSettings(boolean enabled, String defaultTemplate) {
}
