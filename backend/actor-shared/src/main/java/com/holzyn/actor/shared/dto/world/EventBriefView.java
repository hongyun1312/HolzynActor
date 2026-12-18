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
 * 世界事件摘要视图（P08 的只读投影）。
 *
 * @param eventId 事件 ID
 *
 * @param title 标题（可空）
 *
 * @param content 正文（可空）
 *
 * @param importance 重要度 1~5（可空=未评估）
 */
public record EventBriefView(Long eventId, String title, String content, Integer importance) {
}
