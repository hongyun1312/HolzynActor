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

package com.holzyn.actor.life.memory.recall;

/**
 * 从一段话里抽出的"未完成"草稿（尚未落库）。
 *
 * @param kind  类型：promise / debt / invitation / secret / grudge
 *
 * @param withName 对方名字（可空=不知道具体是谁）
 *
 * @param what  一句话描述
 *
 * @param dueGameSecond 约定时刻（可空=没约时间）
 *
 * @param salience 显著度 0~1
 */
public record LifeOpenLoopDraft(
        String kind,
        String withName,
        String what,
        Long dueGameSecond,
        double salience) {
}
