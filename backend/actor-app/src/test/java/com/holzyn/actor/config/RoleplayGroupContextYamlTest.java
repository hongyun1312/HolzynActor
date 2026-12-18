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

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RoleplayGroupContextYamlTest {

    private static StandardEnvironment env() throws Exception {
        List<PropertySource<?>> base = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        List<PropertySource<?>> actor = new YamlPropertySourceLoader()
                .load("application-actor", new ClassPathResource("application-actor.yml"));
        assertFalse(base.isEmpty());
        assertFalse(actor.isEmpty());
        StandardEnvironment environment = new StandardEnvironment();
        base.forEach(environment.getPropertySources()::addLast);
        actor.forEach(environment.getPropertySources()::addLast);
        return environment;
    }

    private static String value(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "missing key: " + key);
        return raw.trim();
    }

    @Test
    void groupContextAndAutonomousDefaultsBind() throws Exception {
        StandardEnvironment env = env();
        assertEquals("60", value(env, "holzyn.actor.roleplay.group-context.history-max-turns"));
        assertEquals("8000", value(env, "holzyn.actor.roleplay.group-context.history-max-chars"));
        assertEquals("1500", value(env, "holzyn.actor.roleplay.group-context.memory-max-chars"));
        assertEquals("800", value(env, "holzyn.actor.roleplay.group-context.goal-max-chars"));
        assertEquals("group", value(env, "holzyn.actor.roleplay.group-context.social-profile"));
        assertEquals("12", value(env, "holzyn.actor.roleplay.autonomous-chat.max-beats"));
    }

    @Test
    void decisionReadTimeoutDefaultsToSixtySeconds() throws Exception {
        StandardEnvironment env = env();
        assertEquals("60", value(env, "holzyn.actor.ai.decision.timeout-read-seconds"));
    }
}
