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

package com.holzyn.actor.domain.world.model;

import com.holzyn.actor.shared.view.WorldCategory;
import com.holzyn.actor.shared.view.WorldMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 世界类别（固定八类）与世界模式（日常/正常两档）的判定口径测试。
 *
 * <p>这两个枚举是"世界设定边界"的唯一权威：类别决定生成口径，模式决定宏观层要不要跑、
 * 创意发散走哪套工作流、初始化有没有宏观步骤、提示词要不要加边界段。它们被前端下拉、
 * 文件解析、导入、迁移脚本共同依赖，所以错一个关键字就会让世界跑到另一套设定上——
 * 用测试把口径钉死。</p>
 */
@DisplayName("世界类别与世界模式：固定枚举口径")
class WorldModeTest {

    @Test
    @DisplayName("类别：八个固定标签本身原样返回（幂等）")
    void labelsAreIdempotent() {
        for (String label : WorldCategory.labels()) {
            assertEquals(label, WorldCategory.normalize(label), "固定标签必须原样返回：" + label);
        }
        assertEquals(8, WorldCategory.labels().size(), "固定八类，不能增减");
    }

    @Test
    @DisplayName("类别：历史自由文本按关键字归一（仙侠/末世优先于宽泛类别）")
    void normalizesLegacyFreeText() {
        assertEquals("仙侠", WorldCategory.normalize("东方修仙世界"));
        assertEquals("末世", WorldCategory.normalize("废土幸存者据点"));
        assertEquals("科幻", WorldCategory.normalize("赛博朋克近未来"));
        // "海岛小镇生活模拟" 既含岛屿又含小镇：必须落在「日常」而不是「都市」
        assertEquals("日常", WorldCategory.normalize("治愈系海岛小镇生活模拟"));
        assertEquals("悬疑", WorldCategory.normalize("密室推理"));
        // 子类型词：实测「蒸汽朋克」落不进八类，世界观确认直接 400，整局作废
        assertEquals("奇幻", WorldCategory.normalize("蒸汽朋克"));
        assertEquals("奇幻", WorldCategory.normalize("柴油朋克"));
        assertEquals("悬疑", WorldCategory.normalize("克苏鲁小镇"));
    }

    @Test
    @DisplayName("类别：英文题材（en-US 世界）同样归一到八个固定标签")
    void normalizesEnglishGenres() {
        // 这条来自实测：英文世界生成出的题材是 English 短语，中文映射表返回空串 → 保存 400
        assertEquals("日常", WorldCategory.normalize("slice of life"));
        assertEquals("日常", WorldCategory.normalize("A cozy seaside village story"));
        assertEquals("奇幻", WorldCategory.normalize("high fantasy"));
        assertEquals("科幻", WorldCategory.normalize("cyberpunk"));
        assertEquals("末世", WorldCategory.normalize("post-apocalyptic wasteland"));
        assertEquals("仙侠", WorldCategory.normalize("xianxia cultivation"));
        assertEquals("悬疑", WorldCategory.normalize("detective mystery"));
        assertEquals("历史", WorldCategory.normalize("medieval dynasty"));
        assertEquals("都市", WorldCategory.normalize("modern urban romance"));
        assertEquals("奇幻", WorldCategory.normalize("STEAMPUNK"), "英文匹配要忽略大小写");
        assertEquals("", WorldCategory.normalize("a story about nothing in particular"),
                "英文也照旧：认不出就返回空串，不硬塞默认类别");
    }

    @Test
    @DisplayName("类别：映射不到时返回空串（不猜），require 则抛 IllegalArgumentException")
    void unmappableStaysEmpty() {
        assertEquals("", WorldCategory.normalize("某种说不清的东西"), "不认识就不能硬塞一个默认类别");
        assertEquals("", WorldCategory.normalize(null));
        assertEquals("", WorldCategory.normalize("  "));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> WorldCategory.require("某种说不清的东西"));
        assertTrue(e.getMessage().contains("八类"), "错误信息要告诉用户只能从八类里选");
    }

    @Test
    @DisplayName("类别：机器写下的题材归一失败时保留原值，不抛异常")
    void narrowOrKeepNeverRejectsMachineText() {
        assertEquals("奇幻", WorldCategory.narrowOrKeep("蒸汽朋克", null));
        assertEquals("末世", WorldCategory.narrowOrKeep("废土幸存者据点", "日常"));
        assertEquals("日常", WorldCategory.narrowOrKeep("某种说不清的东西", "日常"),
                "认不出就沿用世界原有类别，而不是把已落库的选择丢掉");
        assertNull(WorldCategory.narrowOrKeep("某种说不清的东西", null),
                "本来就没有类别时留空，不硬塞默认值");
        assertEquals("科幻", WorldCategory.narrowOrKeep(null, "科幻"), "模型没给题材就不动");
        assertEquals("科幻", WorldCategory.narrowOrKeep("  ", "科幻"));
    }

    @Test
    @DisplayName("模式：只有两档，编码是稳定契约")
    void onlyTwoModes() {
        assertEquals(2, WorldMode.values().length, "两档，不能增减");
        assertEquals(java.util.List.of("daily", "normal"), WorldMode.codes(), "顺序即创建页展示顺序");
        assertEquals("daily", WorldMode.DAILY.code());
        assertEquals("normal", WorldMode.NORMAL.code());
        assertEquals("日常", WorldMode.DAILY.label());
        assertEquals("正常", WorldMode.NORMAL.label());
    }

    @Test
    @DisplayName("模式：空值/未知一律回落到正常（历史世界零回归）")
    void unknownFallsBackToNormal() {
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode(null));
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode(""));
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("不存在的档位"));
        assertTrue(WorldMode.find(null).isEmpty(), "find 用于判断是否显式设置过");
        assertTrue(WorldMode.find("不存在的档位").isEmpty());
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("daily"));
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("NORMAL"), "编码大小写不敏感");
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("日常"), "中文标签同样可读");
    }

    @Test
    @DisplayName("模式：旧四档世界程度按语义映射到两档")
    void legacyToneMapsToMode() {
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("casual"), "休闲 → 日常");
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("light"), "轻度 → 日常");
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("休闲"));
        assertEquals(WorldMode.DAILY, WorldMode.ofCode("轻度"));
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("standard"), "标准 → 正常");
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("hard"), "硬核 → 正常");
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("标准"));
        assertEquals(WorldMode.NORMAL, WorldMode.ofCode("硬核"));
    }

    @Test
    @DisplayName("模式：日常关掉宏观与势力链，正常全部保留")
    void macroGateFollowsMode() {
        assertTrue(WorldMode.DAILY.macroDisabled(), "日常档整个宏观层不调度");
        assertTrue(WorldMode.DAILY.factionDisabled(), "日常档不跑势力/战争链");
        assertTrue(WorldMode.DAILY.skipsMacroTemplate(), "日常档初始化没有宏观社会模板这一步");
        assertFalse(WorldMode.DAILY.macroContextVisible(), "宏观快照不能进日常世界的提示词");

        assertFalse(WorldMode.NORMAL.macroDisabled(), "正常档 = 改造前行为，必须照常调度");
        assertFalse(WorldMode.NORMAL.factionDisabled());
        assertFalse(WorldMode.NORMAL.skipsMacroTemplate());
        assertTrue(WorldMode.NORMAL.macroContextVisible());
    }

    @Test
    @DisplayName("模式：日常的边界段是硬禁令，正常的边界段为空（提示词零回归）")
    void boundaryFollowsMode() {
        assertEquals("", WorldMode.NORMAL.boundary(),
                "正常档不能带任何边界段，否则等于偷偷改了所有历史世界的输入");
        String daily = WorldMode.DAILY.boundary();
        assertTrue(daily.contains("日常"), "边界段要自报模式");
        assertTrue(daily.contains("不要写势力斗争"), "势力斗争必须是明写的禁令");
        assertTrue(daily.contains("战争"), "战争必须在禁列");
    }

    @Test
    @DisplayName("模式：各自绑定一套创意发散工作流，互不复用")
    void workflowFollowsMode() {
        assertEquals("worldgen_build_daily_v1", WorldMode.DAILY.workflowCode());
        assertEquals("worldgen_build_v1", WorldMode.NORMAL.workflowCode());
        assertNotEquals(WorldMode.DAILY.workflowCode(), WorldMode.NORMAL.workflowCode(),
                "同一套工作流就无法从源头禁掉势力维度");
    }

    @Test
    @DisplayName("模式：每档都有给创建卡片用的短说明")
    void everyModeHasSummary() {
        for (WorldMode m : WorldMode.values()) {
            assertTrue(m.summary() != null && !m.summary().isBlank(), "缺短说明：" + m.code());
            assertTrue(m.label() != null && !m.label().isBlank());
        }
    }
}
