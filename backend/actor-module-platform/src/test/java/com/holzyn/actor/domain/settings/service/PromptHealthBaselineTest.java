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

package com.holzyn.actor.domain.settings.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the baseline of generated characters: most are sound and comfortable.
 *
 * The old prompts required a failing sense and an extreme tolerance from every character, and
 * illustrated property only with a poor household, which is what made every person ill and every
 * family ruined. These assertions keep those requirements from creeping back in.
 */
class PromptHealthBaselineTest {

    @Test
    void personaDimensionPromptsNoLongerDemandDefects() throws IOException, URISyntaxException {
        String dims = read("persona_dim_generate");
        assertFalse(dims.contains("at least one of the five senses clearly low"),
                "不得再要求每个角色有感官缺陷");
        assertFalse(dims.contains("dare to go below 2 or above 8"),
                "不得再要求体感必须极端");
        assertTrue(dims.contains("an ordinary body is not a defect"),
                "应明确普通身体不是缺陷");
        assertTrue(dims.contains("extremes only where age or the trade explains them"),
                "体感极端只在年龄或营生解释得通时写");
        assertTrue(dims.contains("do not copy its illnesses or its poverty"),
                "示例段应声明范例落在难处一端、不得照抄");
    }

    @Test
    void bootstrapPromptsPreferWorkMarksToAilments() throws IOException, URISyntaxException {
        String fillA = read("persona_bootstrap_fill_a");
        assertFalse(fillA.contains("failing sight"), "不得再拿视力衰退当细节范例");
        assertTrue(fillA.contains("the callus of the trade"), "细节范例改为营生留下的痕迹");
        assertTrue(fillA.contains("usually empty - most people are sound"), "illnesses 应注明通常为空");

        String fillB = read("persona_bootstrap_fill_b");
        assertFalse(fillB.contains("at least one or two should dare"), "体感不得再强制极端");
    }

    @Test
    void cardAndResidentPromptsDefaultToSoundBodies() throws IOException, URISyntaxException {
        assertTrue(read("character_card_gen").contains("usually none - most people are sound"));
        String residents = read("ordinary_npc_gen");
        assertTrue(residents.contains("usually empty - most residents are sound"));
        assertTrue(residents.contains("callus of the trade"), "居民范例应改为营生痕迹");
        assertFalse(residents.contains("Scars, failing sight"), "居民范例不得以病痛起头");
    }

    @Test
    void depthPromptAllowsAnOrdinaryLife() throws IOException, URISyntaxException {
        assertTrue(read("worldgen_character_depth").contains("empty when the life has none"),
                "深度档案的 trauma 允许为空");
    }

    @Test
    void noPromptStillUsesThePoorHouseholdAsTheOnlyReference() throws IOException, URISyntaxException {
        Path root = promptRoot();
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                assertFalse(text.contains("a poor household should not"),
                        "贫富对照已改为双向: " + root.relativize(file));
            }
        }
    }

    private static String read(String promptName) throws IOException, URISyntaxException {
        Path file = promptRoot().resolve(promptName).resolve("user.md");
        assertTrue(Files.isRegularFile(file), "缺少模板: " + promptName);
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static Path promptRoot() throws URISyntaxException {
        return Paths.get(Objects.requireNonNull(
                PromptHealthBaselineTest.class.getClassLoader().getResource("prompts"),
                "prompts 目录不在测试类路径上").toURI());
    }
}
