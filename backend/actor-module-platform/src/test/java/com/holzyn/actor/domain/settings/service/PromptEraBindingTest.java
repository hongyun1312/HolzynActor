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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps the prompt templates from quietly deciding what age the world is.
 *
 * Templates used to carry concrete illustrations - a village of fishermen, the eve of steam - and the
 * model follows an example far more reliably than it follows a rule. A world that declared mains
 * power, telephones and aeroplanes came back as a pre-industrial hamlet, and no test noticed because
 * the templates were only ever checked for their placeholder count.
 *
 * Two properties are enforced here, both cheap and both load-bearing. A template that decides what
 * the world contains must actually receive the world setting, otherwise the era profile never reaches
 * it. And no template may state a specific piece of technology as a bare fact; a conditional
 * sentence is fine, because that is what "depends on the declared era" looks like.
 */
class PromptEraBindingTest {

    /** Module-relative location of the prompt resources; surefire runs with the module as the base directory. */
    private static final Path PROMPTS = Path.of("src", "main", "resources", "prompts");

    /**
     * Templates whose output describes the physical or behavioural reality of a world.
     *
     * Every one of these has to receive the world setting, because that text is the only carrier of
     * the declared era and technology profile.
     */
    private static final List<String> ERA_SENSITIVE = List.of(
            "world_map_profile", "world_map_brief", "world_map_assets", "world_map_roads",
            "world_map_generate", "world_common_knowledge", "world_frame_daily",
            "persona_bootstrap_fill_b", "persona_dim_generate", "character_card_gen",
            "ordinary_npc_gen", "crowd_category_gen", "crowd_schedule_project",
            "scene_generate", "relation_gen", "world_event");

    /**
     * Technology words that bind a text to one age.
     *
     * None of them belongs in a template that serves every age; the user's premise or the world
     * setting supplies them at run time.
     */
    private static final List<String> ERA_BOUND_NOUNS = List.of(
            "蒸汽机", "电灯", "自来水", "汽车", "电话", "手机", "互联网", "电梯",
            "摩天", "霓虹", "火车", "飞机", "轮船", "空调", "冰箱", "电视");

    /** Words that turn a statement into a conditional one, which is the shape a template must use. */
    private static final List<String> CONDITIONAL_MARKERS = List.of(
            "if ", "when ", "unless ", "whether", "depending", "declared", "declare",
            "whatever", "according", "modern", "era ", "age ", "现代", "时代");

    @Test
    @DisplayName("决定世界形态的模板必须收到 world_setting，否则声明过的时代到不了提示词")
    void eraSensitivePromptsReceiveTheWorldSetting() throws IOException {
        List<String> missing = new ArrayList<>();
        for (String code : ERA_SENSITIVE) {
            Path file = PROMPTS.resolve(code).resolve("user.md");
            assertTrue(Files.isRegularFile(file), code + " 的 user.md 不存在：" + file);
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!text.contains("{{world_setting}}")) {
                missing.add(code);
            }
        }
        assertTrue(missing.isEmpty(), "以下模板没有注入 {{world_setting}}，声明过的时代与技术档案到不了模型：" + missing);
    }

    @Test
    @DisplayName("模板不得把某件具体技术写成无条件事实（示例会被模型当成规则）")
    void templatesDoNotHardcodeAnAge() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(PROMPTS)) {
            List<Path> markdown = files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .toList();
            assertFalse(markdown.isEmpty(), "没有找到任何提示词模板，扫描路径失效：" + PROMPTS.toAbsolutePath());
            for (Path file : markdown) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String hit = eraBoundNounIn(line);
                    if (hit != null) {
                        violations.add(PROMPTS.relativize(file) + "：「" + hit + "」→ " + line.trim());
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "模板把具体技术写成了无条件事实，等于把世界钉死在一个时代：\n"
                + String.join("\n", violations));
    }

    /** Returns the era-bound noun a line states unconditionally, or null when the line is conditional. */
    private static String eraBoundNounIn(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        String noun = ERA_BOUND_NOUNS.stream().filter(line::contains).findFirst().orElse(null);
        if (noun == null) {
            return null;
        }
        String lower = line.toLowerCase(Locale.ROOT);
        boolean conditional = CONDITIONAL_MARKERS.stream().anyMatch(lower::contains);
        return conditional ? null : noun;
    }
}
