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
 * 她这段时间里发生的一件事（离线结算与个人时间线的共同条目）。
 *
 * <p>已知 {@code kind} 取值：{@code sleep}（睡了）、{@code wake}（醒了）、{@code mood}（心情明显变化）、
 * {@code diary}（写了日记）、{@code proactive}（主动找你）、{@code care}（惦记到点）、
 * {@code note}（自己的时间里记了点什么）。新增取值不需要改契约——列表展示只依赖
 * {@link #summary()}，{@code kind} 用于分组与图标。</p>
 *
 * @param kind 事件类别（稳定标识，见类注释）
 *
 * @param atEpochMilli 发生时刻（Unix 毫秒，真实时间）
 *
 * @param summary 一句话摘要（第一人称或客观陈述，直接可展示）
 */
public record CompanionEventView(String kind, long atEpochMilli, String summary) {
}
