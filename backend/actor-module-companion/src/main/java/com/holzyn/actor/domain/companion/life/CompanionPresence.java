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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.shared.util.CompanionPhase;

/**
 * 一次作息推导的结果。
 *
 * <p><b>为什么要把「一句话描述」算在这里</b>：相位本身（{@code asleep}）不足以进提示词——
 * 模型需要的是「在睡觉（23:30 睡的，08:00 起）」，它才知道自己为什么回得慢、语气该是什么样。
 * 这段描述依赖作息表与当前时刻，正是本记录产生的地方；让调用方各拼一遍会出现「提示词说在睡、
 * 倍率按清醒算」的分叉。</p>
 *
 * @param phase 当前相位（非空）
 *
 * @param woken 是否处于「被吵醒」的 25 分钟窗口内
 *
 * @param text 可直接进提示词的中文描述
 */
public record CompanionPresence(CompanionPhase phase, boolean woken, String text) {
}
