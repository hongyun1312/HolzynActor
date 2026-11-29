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

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.chat.CompanionChatService;
import com.holzyn.actor.domain.companion.chat.CompanionChatTimer;
import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 主动找你的判定：抑制清单先短路，再算概率。
 *
 * <p>这里只测纯函数（输入 → 概率/原因），不碰库也不真调模型：抑制清单与概率是产品语义，
 * 一旦被"跑一遍看看"替代，改参数之后就没有任何东西能挡住"她半夜开始发消息"。</p>
 */
class CompanionProactiveServiceTest {

    private static CompanionProactiveService.Inputs inputs(boolean asleep, boolean quiet, int used, int cap,
                                                           long silent, int miss, int bored, boolean sleepy,
                                                           boolean mealSlot, boolean mealAsked) {
        return new CompanionProactiveService.Inputs(true, true, asleep, quiet, used, cap, silent, 30,
                miss, bored, sleepy, mealSlot, mealAsked, false, false, 0.3, 0.9);
    }

    @Test
    @DisplayName("抑制清单：睡着 / 安静时段 / 今日已够 / 刚聊过，各给出可读原因")
    void suppressionList() {
        assertEquals("安静时段", CompanionProactiveService.suppressedBy(
                inputs(false, true, 0, 4, 600, 0, 0, false, false, false)));
        assertEquals("今天找够了", CompanionProactiveService.suppressedBy(
                inputs(false, false, 4, 4, 600, 0, 0, false, false, false)));
        assertEquals("刚聊过", CompanionProactiveService.suppressedBy(
                inputs(false, false, 0, 4, 10, 0, 0, false, false, false)));
        assertNull(CompanionProactiveService.suppressedBy(
                inputs(false, false, 0, 4, 600, 0, 0, false, false, false)));
    }

    @Test
    @DisplayName("睡着就先不找：相位不是时钟，午睡与早睡都不落在 23–8 的安静时段里")
    void asleepIsSuppressedHere() {
        // 只靠安静时段拦不住「她睡着还来找你」：14:07 就寝、白天补觉都发生在安静时段之外
        assertEquals("她睡着了", CompanionProactiveService.suppressedBy(
                inputs(true, false, 0, 4, 600, 0, 0, false, false, false)));
    }

    @Test
    @DisplayName("沉默越久概率越大：2h / 4h / 8h 三档")
    void silenceBoosts() {
        double fresh = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, false, false, false));
        double twoHours = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 150, 0, 0, false, false, false));
        double fourHours = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 300, 0, 0, false, false, false));
        double eightHours = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 500, 0, 0, false, false, false));
        assertEquals(0.3, fresh, 1e-9);
        assertTrue(twoHours > fresh && fourHours > twoHours && eightHours > fourHours,
                "沉默越久概率应越大：" + fresh + " / " + twoHours + " / " + fourHours + " / " + eightHours);
    }

    @Test
    @DisplayName("想他与无聊会加成；饭点再加 0.25（同一时段只加一次）")
    void moodAndMealBonus() {
        double base = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, false, false, false));
        double withMiss = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 100, 0, false, false, false));
        assertEquals(base + 0.5, withMiss, 1e-9, "想念 100 的加成应为 0.5（100/200）");
        double meal = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, false, true, false));
        assertEquals(base + 0.25, meal, 1e-9);
        double mealAgain = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, false, true, true));
        assertEquals(base, mealAgain, 1e-9, "同一时段问过就不再加成");
    }

    @Test
    @DisplayName("犯困时概率打对折")
    void sleepyHalves() {
        double awake = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, false, false, false));
        double sleepy = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 60, 0, 0, true, false, false));
        assertEquals(awake * 0.5, sleepy, 1e-9);
    }

    @Test
    @DisplayName("概率有上限：再想他也不会变成「每次必中」")
    void probabilityIsCapped() {
        double capped = CompanionProactiveService.probability(
                inputs(false, false, 0, 4, 600, 100, 100, false, true, false));
        assertEquals(0.9, capped, 1e-9);
    }

    @Test
    @DisplayName("被抑制时概率为 0（不是「很小」）")
    void suppressedIsZero() {
        assertEquals(0.0, CompanionProactiveService.probability(
                inputs(false, true, 0, 4, 600, 100, 100, false, true, false)), 1e-9);
    }

    @Test
    @DisplayName("安静时段支持跨午夜（23–8）")
    void quietWindowCrossesMidnight() {
        CompanionProactiveSettings settings = new CompanionProactiveSettings(true, 4, 0.3, 0.9, 45, 30, 23, 8, 0.5);
        assertTrue(settings.quietAt(23));
        assertTrue(settings.quietAt(3));
        assertTrue(settings.quietAt(7));
        assertEquals(false, settings.quietAt(8));
        assertEquals(false, settings.quietAt(12));
    }

    @Test
    @DisplayName("参数越界在装配期就失败：base-chance 大于 cap 会让上限形同虚设")
    void settingsValidation() {
        assertThrows(IllegalArgumentException.class, () ->
                new CompanionProactiveSettings(true, 4, 0.95, 0.9, 45, 30, 23, 8, 0.5));
        assertThrows(IllegalArgumentException.class, () ->
                new CompanionProactiveSettings(true, 0, 0.3, 0.9, 45, 30, 23, 8, 0.5));
        assertThrows(IllegalArgumentException.class, () ->
                new CompanionProactiveSettings(true, 4, 0.3, 0.9, 1, 30, 23, 8, 0.5));
        assertThrows(IllegalArgumentException.class, () ->
                new CompanionProactiveSettings(true, 4, 0.3, 0.9, 45, 30, 24, 8, 0.5));
    }

    @Test
    @DisplayName("模型不可用时降级为「没说出口」：不把 503 抛给节拍器与界面")
    void staysSilentWhenModelIsUnavailable() {
        // 14:00（不在安静时段），掷骰恒中；chat 抛业务异常（未配置模型）
        long nowMs = ZonedDateTime.of(2026, 11, 22, 14, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();

        CompanionMessageService messages = mock(CompanionMessageService.class);
        when(messages.last(anyLong())).thenReturn(Optional.empty());
        when(messages.countProactiveSince(anyLong(), org.mockito.ArgumentMatchers.any())).thenReturn(0L);

        CompanionNoteService notes = mock(CompanionNoteService.class);
        when(notes.shareCandidate(anyLong())).thenReturn(Optional.empty());

        CompanionChatService chat = mock(CompanionChatService.class);
        when(chat.proactive(anyLong(), anyString(), anyString()))
                .thenThrow(new BizException(503, "未配置可用的文本模型"));

        CompanionLifeService life = mock(CompanionLifeService.class);
        when(life.status(anyLong(), anyLong())).thenReturn(new CompanionStatusView(
                1L, CompanionPhase.AWAKE, false, 65, "平静", "",
                List.of(), null, nowMs, 80.0, 0.0, 0, false, nowMs));
        when(life.bondSnapshot(anyLong())).thenReturn(new CompanionBondService.Snapshot(
                "初识", 0, 0, 1, null));

        CompanionChatTimer timer = mock(CompanionChatTimer.class);
        when(timer.nextDouble()).thenReturn(0.0);

        CompanionProactiveService service = new CompanionProactiveService(messages, notes, chat, life,
                new CompanionProactiveSettings(true, 4, 0.3, 0.9, 45, 30, 23, 8, 0.5), timer);

        CompanionProfile profile = new CompanionProfile();
        profile.setId(1L);
        profile.setCallSign("主人");
        profile.setTimezone("Asia/Shanghai");

        CompanionProactiveService.Outcome outcome = service.trigger(profile, nowMs).orElseThrow();
        assertTrue(outcome.degraded(), "模型不可用必须标成降级，否则界面会误报成「她忍住了」");
        assertFalse(outcome.spoken());
        assertNull(outcome.messageId());
    }
}
