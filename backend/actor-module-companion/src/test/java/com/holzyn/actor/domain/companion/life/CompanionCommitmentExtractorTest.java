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

import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 从一句话里认出惦记：认得出来才叫"记得"，认错了就是半夜吵人。
 */
class CompanionCommitmentExtractorTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static ZonedDateTime now() {
        return LocalDateTime.of(2026, 11, 22, 21, 0).atZone(ZONE);
    }

    @Test
    @DisplayName("「明早八点叫我」→ owner 类，落在明天 08:00")
    void ownerReminder() {
        List<CompanionCommitmentExtractor.Detected> detected =
                CompanionCommitmentExtractor.detect("明早八点叫我起床", now());
        assertEquals(1, detected.size());
        assertEquals(CompanionCommitment.KIND_OWNER, detected.get(0).kind());
        assertEquals(LocalDateTime.of(2026, 11, 23, 8, 0), detected.get(0).dueAt());
    }

    @Test
    @DisplayName("「明天面试」→ care 类，明天中午问一句")
    void careEvent() {
        List<CompanionCommitmentExtractor.Detected> detected =
                CompanionCommitmentExtractor.detect("明天要面试，有点紧张", now());
        assertEquals(1, detected.size());
        assertEquals(CompanionCommitment.KIND_CARE, detected.get(0).kind());
        assertEquals(LocalDateTime.of(2026, 11, 23, 12, 0), detected.get(0).dueAt());
    }

    @Test
    @DisplayName("有事件词但没有明天：不记（她可以只是顺着聊）")
    void eventWithoutTomorrowIsIgnored() {
        assertTrue(CompanionCommitmentExtractor.detect("今天面试挺顺利的", now()).isEmpty());
    }

    @Test
    @DisplayName("让她提醒但没有时间：不记（不猜时间）")
    void remindWithoutTimeIsIgnored() {
        assertTrue(CompanionCommitmentExtractor.detect("记得提醒我", now()).isEmpty());
    }

    @Test
    @DisplayName("普通闲聊：什么都不记")
    void chitChatIsIgnored() {
        assertTrue(CompanionCommitmentExtractor.detect("在干嘛呢", now()).isEmpty());
        assertTrue(CompanionCommitmentExtractor.detect("", now()).isEmpty());
        assertTrue(CompanionCommitmentExtractor.detect(null, now()).isEmpty());
    }

    @Test
    @DisplayName("提醒类不与 care 类重复：一句话只生成一条")
    void ownerAndCareDoNotBothFire() {
        List<CompanionCommitmentExtractor.Detected> detected =
                CompanionCommitmentExtractor.detect("明早八点叫我，明天要面试", now());
        assertEquals(1, detected.size());
        assertEquals(CompanionCommitment.KIND_OWNER, detected.get(0).kind());
    }
}
