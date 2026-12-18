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

import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation of the narrative director configuration.
 *
 * <p>The repository has no test that loads the whole context, so a mistyped yml key is only found
 * on a real start. This test loads the yml files directly, binds the section, and pins the defaults
 * the director relies on: the layer is on, both model calls are on, and the manual advance endpoint
 * stays closed.</p>
 */
class NarrativeYamlTest {

    /** Loads both configuration files merged into a standard environment, so placeholders resolve. */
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

    private static String strAt(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "缺失或键名拼错：" + key);
        return raw.trim();
    }

    private static NarrativeProperties bind(StandardEnvironment env) {
        return Binder.get(env)
                .bind("holzyn.actor.narrative", Bindable.of(NarrativeProperties.class))
                .orElseThrow(() -> new AssertionError("NarrativeProperties 绑定失败（narrative 段缺失或键名拼错）"));
    }

    @Test
    @DisplayName("默认：导演层开启，两处 AI 开启，手动推进关闭")
    void defaultsBind() throws IOException {
        StandardEnvironment env = env();
        assertEquals("true", strAt(env, "holzyn.actor.narrative.enabled"));
        assertEquals("true", strAt(env, "holzyn.actor.narrative.beat-ai-enabled"));
        assertEquals("true", strAt(env, "holzyn.actor.narrative.render-ai-enabled"));
        assertEquals("false", strAt(env, "holzyn.actor.narrative.dev-advance-enabled"));

        NarrativeProperties props = bind(env);
        assertTrue(props.isEnabled());
        assertTrue(props.isBeatAiEnabled());
        assertTrue(props.isRenderAiEnabled());
        assertFalse(props.isDevAdvanceEnabled());
    }

    @Test
    @DisplayName("节拍/线/钩子参数与默认口径一致")
    void tuningDefaultsResolve() throws IOException {
        StandardEnvironment env = env();
        assertEquals("stimulus-and-goal", strAt(env, "holzyn.actor.narrative.intervention-level"));
        assertEquals("3", strAt(env, "holzyn.actor.narrative.beat-target-count"));
        assertEquals("2", strAt(env, "holzyn.actor.narrative.stall-days"));
        assertEquals("7", strAt(env, "holzyn.actor.narrative.archive-days"));
        assertEquals("3", strAt(env, "holzyn.actor.narrative.hook-limit"));
        assertEquals("5", strAt(env, "holzyn.actor.narrative.evidence-limit"));
        assertEquals("10", strAt(env, "holzyn.actor.narrative.main-continuity-bonus"));
        assertEquals("3", strAt(env, "holzyn.actor.narrative.recent-event-days"));

        NarrativeProperties props = bind(env);
        assertEquals("stimulus-and-goal", props.getInterventionLevel());
        assertEquals(3, props.getBeatTargetCount());
        assertEquals(2, props.getStallDays());
        assertEquals(7, props.getArchiveDays());
        assertEquals(3, props.getHookLimit());
        assertEquals(5, props.getEvidenceLimit());
        assertEquals(10, props.getMainContinuityBonus());
        assertEquals(3, props.getRecentEventDays());
    }
}
