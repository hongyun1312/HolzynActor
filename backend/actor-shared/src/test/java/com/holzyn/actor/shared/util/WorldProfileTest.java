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

package com.holzyn.actor.shared.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The era profile is what stops a modern world being generated as a pre-industrial village, so its
 * contract has three parts worth pinning: the block it writes, the way it reads a level back out of a
 * world setting text, and which levels unlock modern utilities.
 */
class WorldProfileTest {

    @Test
    @DisplayName("写入：三项齐全时按固定键输出，值被归一")
    void blockCarriesNormalisedValues() {
        String block = WorldProfile.block("MODERN", "plain.", "grid power, buses, phones");
        assertTrue(block.startsWith(WorldProfile.HEADER), block);
        assertTrue(block.endsWith(WorldProfile.FOOTER), block);
        assertTrue(block.contains("tech_level: modern"), block);
        assertTrue(block.contains("tone: plain"), block);
        assertTrue(block.contains("technology: grid power, buses, phones"), block);
    }

    @Test
    @DisplayName("写入：什么都没声明时输出空串，旧世界分节保持原样")
    void blockEmptyWhenNothingDeclared() {
        assertEquals("", WorldProfile.block("", null, "   "));
    }

    @Test
    @DisplayName("写入：未知取值被丢弃，不会把自由文本当成时代档写进档案")
    void blockDropsUnknownValues() {
        String block = WorldProfile.block("bronze age village", "cheerful", "rope, sail");
        assertFalse(block.contains("tech_level"), block);
        assertFalse(block.contains("tone"), block);
        assertTrue(block.contains("technology: rope, sail"), block);
    }

    @Test
    @DisplayName("读取：从世界设定正文里取回时代档与基调（跨 markdown 也认）")
    void readsProfileBack() {
        String text = "【Rules】\n[World profile]\ntech_level: modern\ntone: warm\ntechnology: phones, buses\n"
                + "[/World profile]\n\n【Power】none";
        assertEquals("modern", WorldProfile.levelOf(text));
        assertEquals("warm", WorldProfile.toneOf(text));
    }

    @Test
    @DisplayName("读取：没有档案的世界返回空串，由调用方决定默认")
    void readsNothingWithoutProfile() {
        assertEquals("", WorldProfile.levelOf("一个临河小镇，渡船一周三班"));
        assertEquals("", WorldProfile.toneOf(null));
        assertEquals("", WorldProfile.levelOf(""));
    }

    @Test
    @DisplayName("时代判据：只有 modern/future 解锁全部现代设施，industrial 只解锁工业设施")
    void levelGates() {
        assertTrue(WorldProfile.hasModernUtilities("modern"));
        assertTrue(WorldProfile.hasModernUtilities("future"));
        assertFalse(WorldProfile.hasModernUtilities("industrial"));
        assertFalse(WorldProfile.hasModernUtilities("premodern"));
        assertFalse(WorldProfile.hasModernUtilities(null));

        assertTrue(WorldProfile.hasIndustry("industrial"));
        assertTrue(WorldProfile.hasIndustry("modern"));
        assertFalse(WorldProfile.hasIndustry("premodern"));
        assertFalse(WorldProfile.hasIndustry("fantasy"));
    }
}
