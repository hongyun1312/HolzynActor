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

package com.holzyn.actor.config;

import com.holzyn.actor.domain.agent.conversation.autoplay.service.AutoPlayService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation of the auto-play configuration.
 *
 * The service reads its four knobs through Value placeholders with defaults, so a mistyped yml key never fails:
 * the field silently keeps the code default and nobody notices until a performance costs more than expected.
 * This test loads the yml without starting a context and cross-checks both sides, that the keys resolve and that
 * the default written in the annotation equals the default written in the yml.
 */
class AutoPlayYamlTest {

    /** Prefix shared by every knob of the loop. */
    private static final String PREFIX = "holzyn.actor.roleplay.auto-play.";

    /** Loads application.yml and application-actor.yml merged, so placeholders resolve. */
    private static StandardEnvironment env() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        assertFalse(sources.isEmpty(), "application.yml 加载结果为空");
        List<PropertySource<?>> actorSources = new YamlPropertySourceLoader()
                .load("application-actor", new ClassPathResource("application-actor.yml"));
        assertFalse(actorSources.isEmpty(), "application-actor.yml 加载结果为空");
        StandardEnvironment environment = new StandardEnvironment();
        sources.forEach(environment.getPropertySources()::addLast);
        actorSources.forEach(environment.getPropertySources()::addLast);
        return environment;
    }

    /** Reads every Value placeholder of the service as key to default, so the two sides cannot drift apart. */
    private static Map<String, String> annotationDefaults() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Field field : AutoPlayService.class.getDeclaredFields()) {
            Value value = field.getAnnotation(Value.class);
            if (value == null) {
                continue;
            }
            String expression = value.value().trim();
            assertTrue(expression.startsWith("${") && expression.endsWith("}"),
                    "占位符格式异常：" + field.getName() + " = " + expression);
            String body = expression.substring(2, expression.length() - 1);
            int colon = body.indexOf(':');
            assertTrue(colon > 0, "占位符缺少默认值：" + field.getName() + " = " + expression);
            out.put(body.substring(0, colon).trim(), body.substring(colon + 1).trim());
        }
        return out;
    }

    @Test
    @DisplayName("四个键都能解析，且注解默认值与 yml 默认值一致")
    void keysResolveAndDefaultsMatch() throws IOException {
        StandardEnvironment env = env();
        Map<String, String> defaults = annotationDefaults();
        assertEquals(4, defaults.size(), "自动演出应有四个可调参数，实际：" + defaults.keySet());

        for (Map.Entry<String, String> entry : defaults.entrySet()) {
            String key = entry.getKey();
            assertTrue(key.startsWith(PREFIX), "键名必须在 " + PREFIX + " 下：" + key);
            String resolved = env.getProperty(key);
            assertNotNull(resolved, "缺失或键名拼错：" + key);
            assertEquals(entry.getValue(), resolved.trim(),
                    "yml 默认值与注解默认值不一致（" + key + "），改一处必须同步另一处");
        }
    }

    @Test
    @DisplayName("默认：开启 / 轮间 2 秒 / 12 段 / 10 分钟")
    void documentedDefaults() throws IOException {
        StandardEnvironment env = env();
        assertEquals("true", env.getProperty(PREFIX + "enabled"));
        assertEquals("2000", env.getProperty(PREFIX + "interval-ms"));
        assertEquals("12", env.getProperty(PREFIX + "max-turns"));
        assertEquals("600000", env.getProperty(PREFIX + "max-wall-ms"));
    }

    @Test
    @DisplayName("环境变量覆盖：占位符名精确匹配")
    void overridableByEnvironment() throws IOException {
        List<String> keys = new ArrayList<>();
        for (Field field : AutoPlayService.class.getDeclaredFields()) {
            Value value = field.getAnnotation(Value.class);
            if (value != null) {
                String body = value.value().trim();
                keys.add(body.substring(2, body.indexOf(':')).trim());
            }
        }
        System.setProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_ENABLED", "false");
        System.setProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_INTERVAL_MS", "500");
        System.setProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_MAX_TURNS", "3");
        System.setProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_MAX_WALL_MS", "60000");
        try {
            StandardEnvironment env = env();
            assertFalse(keys.isEmpty(), "服务未声明任何 Value 占位符");
            assertEquals("false", env.getProperty(PREFIX + "enabled"));
            assertEquals("500", env.getProperty(PREFIX + "interval-ms"));
            assertEquals("3", env.getProperty(PREFIX + "max-turns"));
            assertEquals("60000", env.getProperty(PREFIX + "max-wall-ms"));
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_ENABLED");
            System.clearProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_INTERVAL_MS");
            System.clearProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_MAX_TURNS");
            System.clearProperty("HOLOZYN_ACTOR_ROLEPLAY_AUTO_PLAY_MAX_WALL_MS");
        }
        assertEquals("true", env().getProperty(PREFIX + "enabled"), "清理后应回到默认 true");
    }
}
