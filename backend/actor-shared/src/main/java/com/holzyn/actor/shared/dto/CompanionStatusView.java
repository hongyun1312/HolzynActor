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

import com.holzyn.actor.shared.util.CompanionPhase;

import java.util.List;

/**
 * 陪伴角色的当前状态（界面状态条一次读全）。
 *
 * <p><b>为什么把心情、作息、未读、日记标记放在一个视图里</b>：它们都是"她现在什么样"的一部分，
 * 界面上是同一处状态条。拆成三个接口会让状态条一次渲染发三个请求，且三者可能读到不同时刻的快照
 * （心情已经回归、相位还是上一分钟的），看起来像界面在自我矛盾。</p>
 *
 * <p><b>心情为什么是「基调 + 瞬态」两段</b>：基调是一个 0–100 的慢变量，表示"她最近总体怎么样"，
 * 会按半衰期几小时慢慢回到平常值；瞬态是若干条会很快散掉的短情绪（开心、想念、吃醋…）。
 * 只给基调会丢掉"她刚才那句话让她有点害羞"这种细节；只给瞬态则看不出她这阵子到底过得好不好。</p>
 *
 * @param companionId 角色 ID
 *
 * @param phase 当前作息相位（非空）
 *
 * @param woken 是否刚被吵醒（睡着后 25 分钟内为真）；用于选择"迷迷糊糊"的回复语气，
 *        它不是第五个相位——相位此时仍是 {@link CompanionPhase#ASLEEP}
 *
 * @param mood 心情基调 0–100（会随时间向基线回归）
 *
 * @param moodLabel 基调的中文标签（如"挺开心"），由提供方按阈值给出，避免前端各写一套分档
 *
 * @param moodEmoji 基调的表情符号
 *
 * @param dims 当前仍有值的瞬态情绪（按强度倒序；已散尽的项不返回，避免界面显示一排 0）
 *
 * @param moodReason 最近一次心情变化的原因（第一人称的一句话，可空）
 *
 * @param moodUpdatedAtEpochMilli 最近一次心情变化的时刻（Unix 毫秒）
 *
 * @param energy 精力 0–1
 *
 * @param intimacyRatio 亲密度 0–1（= 养成表里的亲密度 / 100；与 {@code GET /bond} 的 0–100 是同一个值，
 *        字段名带 Ratio 就是为了不再出现"0.33 与 33 并存、看不出谁是准的"）
 *
 * @param unreadCount 用户未读的她发来的消息条数
 *
 * @param diaryWrittenToday 今天的日记是否已经写过（界面据此决定是否显示"今天还没写"）
 *
 * @param lastTickEpochMilli 最近一次个人层节拍的时刻（Unix 毫秒）；0 表示从未推进
 */
public record CompanionStatusView(
        long companionId,
        CompanionPhase phase,
        boolean woken,
        int mood,
        String moodLabel,
        String moodEmoji,
        List<CompanionMoodDimView> dims,
        String moodReason,
        long moodUpdatedAtEpochMilli,
        double energy,
        double intimacyRatio,
        int unreadCount,
        boolean diaryWrittenToday,
        long lastTickEpochMilli
) {
}
