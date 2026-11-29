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

package com.holzyn.actor.domain.memory.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 记忆人称归一小工具单测（D34）。
 *
 * <p>只锁两件事：句首第三人称评价被换成「我」；叙事里的「他」不被误伤。</p>
 */
class MemoryVoiceTest {

    @Test
    @DisplayName("句首「他为人谨慎」→「我为人谨慎」")
    void thirdPersonHeadRewritten() {
        assertEquals("我为人谨慎，做事总要三思。",
                MemoryVoice.normalizeFirstPerson("他为人谨慎，做事总要三思。", null));
    }

    @Test
    @DisplayName("角色名 + 评价词开头也会被替换")
    void selfNameHeadRewritten() {
        assertEquals("我性格内敛，不爱凑热闹。",
                MemoryVoice.normalizeFirstPerson("周先生性格内敛，不爱凑热闹。", "周先生"));
    }

    @Test
    @DisplayName("叙事里的「他」不动（「他说过会帮我」不是评价）")
    void narrativePronounUntouched() {
        String text = "他说过会帮我，我记着。";
        assertEquals(text, MemoryVoice.normalizeFirstPerson(text, null));
        assertFalse(MemoryVoice.looksThirdPerson(text, null));
    }

    @Test
    @DisplayName("已是第一人称不动；空值安全")
    void alreadyFirstPersonUntouched() {
        String text = "我今早在茶馆听见掌柜说要涨米价。";
        assertEquals(text, MemoryVoice.normalizeFirstPerson(text, null));
        assertNull(MemoryVoice.normalizeFirstPerson(null, null));
        assertEquals("", MemoryVoice.normalizeFirstPerson("", null));
    }

    @Test
    @DisplayName("诊断口径：句首第三人称可识别")
    void looksThirdPersonDetects() {
        assertTrue(MemoryVoice.looksThirdPerson("该角色性格孤僻。", null));
        assertTrue(MemoryVoice.looksThirdPerson("林秀娘为人厚道。", "林秀娘"));
    }
}
