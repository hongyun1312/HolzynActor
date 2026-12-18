package com.holzyn.actor.ai.route;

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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Guards the scene routing table: the YAML has to load, the env-overridable placeholders have to
// keep working, and every tier/scene budget has to resolve to its agreed value.
//
// Nothing else in the repository loads application.yml, so a misspelled key or a broken placeholder
// would only surface at real startup. This test feeds the file through Spring's own YAML loader into
// a StandardEnvironment (application.yml plus application-actor.yml, mimicking the merged runtime
// view), with no context, no H2 and no AI call, so it belongs in the regular suite.
//
// Locked invariants: the seven tier budgets resolve and stay overridable via same-named system
// properties; every budget falls in (0, 8192]; temperatures are untouched, because only output
// ceilings were in scope.
class RoutingYamlMaxTokensTest {

    private static final String P = "holzyn.actor.ai.routing.";

    // Both files merged, so placeholders resolve the way they do at runtime.
    private static StandardEnvironment env() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        assertTrue(!sources.isEmpty(), "application.yml 加载结果为空");
        List<PropertySource<?>> actorSources = new YamlPropertySourceLoader()
                .load("application-actor", new ClassPathResource("application-actor.yml"));
        assertTrue(!actorSources.isEmpty(), "application-actor.yml 加载结果为空");
        StandardEnvironment environment = new StandardEnvironment();
        sources.forEach(environment.getPropertySources()::addLast);
        actorSources.forEach(environment.getPropertySources()::addLast);
        return environment;
    }

    private static int intAt(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "缺失或键名拼错：" + key);
        return Integer.parseInt(raw.trim());
    }

    private static double dblAt(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "缺失或键名拼错：" + key);
        return Double.parseDouble(raw.trim());
    }

    @Test
    @DisplayName("yml 可加载：档位 max-tokens 解析为分档值（含 flow 风格占位符引号写法）")
    void tierMaxTokensResolveFromYaml() throws IOException {
        StandardEnvironment env = env();
        assertEquals(4096, intAt(env, P + "default-tier.max-tokens"));
        assertEquals(4096, intAt(env, P + "tiers.decision.max-tokens"));
        assertEquals(2048, intAt(env, P + "tiers.dialog.max-tokens"));
        assertEquals(3072, intAt(env, P + "tiers.memory.max-tokens"));
        assertEquals(4096, intAt(env, P + "tiers.world.max-tokens"));
        assertEquals(2048, intAt(env, P + "tiers.crowd.max-tokens"));
        assertEquals(8192, intAt(env, P + "tiers.tool.max-tokens"));
    }

    @Test
    @DisplayName("yml 可加载：逐场景 max-tokens 分档值（含 growth_space_generate 重点护栏）")
    void sceneMaxTokensResolveFromYaml() throws IOException {
        StandardEnvironment env = env();
        assertEquals(8192, intAt(env, P + "scenes.persona_bootstrap_fill_a.max-tokens"));
        assertEquals(8192, intAt(env, P + "scenes.persona_bootstrap_fill_b.max-tokens"));
        assertEquals(4096, intAt(env, P + "scenes.growth_space_generate.max-tokens"));
        assertEquals(2048, intAt(env, P + "scenes.growth_persona_shift_eval.max-tokens"));
        assertEquals(2048, intAt(env, P + "scenes.growth_wedding_narrative.max-tokens"));
        assertEquals(2048, intAt(env, P + "scenes.space_trigger.max-tokens"));
        assertEquals(2048, intAt(env, P + "scenes.agent_decision.max-tokens"));
        // Map pipeline stages: unregistered scenes inherited the 4096 default tier, which overrode
        // the callers' ceilings, so the asset library was truncated and fell back to a pre-industrial
        // kit. These four entries are the effective budget and must stay registered here.
        assertEquals(4096, intAt(env, P + "scenes.world_map_profile.max-tokens"));
        assertEquals(4096, intAt(env, P + "scenes.world_map_brief.max-tokens"));
        assertEquals(8192, intAt(env, P + "scenes.world_map_assets.max-tokens"));
        assertEquals(6144, intAt(env, P + "scenes.world_map_roads.max-tokens"));
        assertEquals(6144, intAt(env, P + "scenes.persona_dim_generate.max-tokens"));
        // Dialogue scenes were pinned explicitly for the same reason: they had fallen into
        // default-tier's 4096, and the oversized replies pushed context past the upstream stream limit.
        assertEquals(260, intAt(env, P + "scenes.dialogue_reply.max-tokens"));
        assertEquals(160, intAt(env, P + "scenes.dialogue_greeting.max-tokens"));
        assertEquals(300, intAt(env, P + "scenes.dialogue_group_reply.max-tokens"));
        assertEquals(300, intAt(env, P + "scenes.dialogue_summary.max-tokens"));
        assertEquals(512, intAt(env, P + "scenes.dialogue_consolidation.max-tokens"));
    }

    @Test
    @DisplayName("不变量：所有 max-tokens ∈ (0, 8192]（12288/16384 已收敛，且无 0/负值）且温度未被改动")
    void allMaxTokensBoundedAndTemperaturesUnchanged() throws IOException {
        StandardEnvironment env = env();
        for (String key : new String[]{"default-tier", "tiers.decision", "tiers.dialog", "tiers.memory",
                "tiers.world", "tiers.crowd", "tiers.tool"}) {
            int v = intAt(env, P + key + ".max-tokens");
            assertTrue(v > 0 && v <= 8192, key + " max-tokens 越界：" + v);
        }
        // Temperatures are locked per entry because only output ceilings may move.
        assertEquals(0.5, dblAt(env, P + "default-tier.temperature"), 1e-9);
        assertEquals(0.3, dblAt(env, P + "tiers.decision.temperature"), 1e-9);
        assertEquals(0.8, dblAt(env, P + "tiers.dialog.temperature"), 1e-9);
        assertEquals(0.2, dblAt(env, P + "tiers.memory.temperature"), 1e-9);
        assertEquals(0.7, dblAt(env, P + "tiers.world.temperature"), 1e-9);
        assertEquals(0.6, dblAt(env, P + "tiers.crowd.temperature"), 1e-9);
        assertEquals(0.5, dblAt(env, P + "tiers.tool.temperature"), 1e-9);
        assertEquals(0.4, dblAt(env, P + "scenes.persona_bootstrap_fill_a.temperature"), 1e-9);
        assertEquals(0.5, dblAt(env, P + "scenes.persona_bootstrap_fill_b.temperature"), 1e-9);
        for (String scene : new String[]{"agent_decision", "agent_learning", "attention", "growth_space_generate",
                "mask_breach", "micro_decision", "decision_sample", "relation_delta", "social_willingness",
                "space_decision", "space_trigger"}) {
            assertEquals(0.5, dblAt(env, P + "scenes." + scene + ".temperature"), 1e-9,
                    scene + " 温度被改动（本轮只允许改 max-tokens）");
        }
    }

    @Test
    @DisplayName("环境变量覆盖：*_MAX_TOKENS 可整体抬高上限（云端 reasoning 回合的无代码逃生门）")
    void maxTokensOverridableByEnvName() throws IOException {
        System.setProperty("HOLOZYN_ACTOR_AI_ROUTING_DIALOG_MAX_TOKENS", "8192");
        System.setProperty("HOLOZYN_ACTOR_AI_ROUTING_DECISION_MAX_TOKENS", "8192");
        try {
            StandardEnvironment env = env();
            assertEquals(8192, intAt(env, P + "tiers.dialog.max-tokens"), "环境变量未覆盖 dialog 档位");
            assertEquals(8192, intAt(env, P + "tiers.decision.max-tokens"), "环境变量未覆盖 decision 档位");
            // Tiers without the override still read the YAML default.
            assertEquals(3072, intAt(env, P + "tiers.memory.max-tokens"));
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_AI_ROUTING_DIALOG_MAX_TOKENS");
            System.clearProperty("HOLOZYN_ACTOR_AI_ROUTING_DECISION_MAX_TOKENS");
        }
        // Clearing the override must restore the default for the rest of the JVM.
        assertEquals(2048, intAt(env(), P + "tiers.dialog.max-tokens"));
    }

    @Test
    @DisplayName("绑定路径：SceneRoutingProperties 能绑定出 Integer 分档值（生产实际读取方式）")
    void binderProducesIntegerTiers() throws IOException {
        SceneRoutingProperties props = Binder.get(env())
                .bind(P.substring(0, P.length() - 1), Bindable.of(SceneRoutingProperties.class))
                .orElseThrow(() -> new AssertionError("SceneRoutingProperties 绑定失败"));
        assertEquals(4096, props.getDefaultTier().getMaxTokens());
        assertEquals(4096, props.getTiers().get("decision").getMaxTokens());
        assertEquals(2048, props.getTiers().get("dialog").getMaxTokens());
        assertEquals(3072, props.getTiers().get("memory").getMaxTokens());
        assertEquals(8192, props.getTiers().get("tool").getMaxTokens());
        assertEquals(4096, props.getScenes().get("growth_space_generate").getMaxTokens());
        assertEquals(8192, props.getScenes().get("persona_bootstrap_fill_a").getMaxTokens());
        // Category mapping untouched here; asserted so the binding really read category-map.
        assertEquals("world", props.getCategoryMap().get("world_frame_daily"));
        assertEquals("decision", props.getCategoryMap().get("plan_day"));
        // worldgen rides the tool tier; the executor default already matches its 8192.
        assertEquals("tool", props.getCategoryMap().get("worldgen"));
        assertEquals("tool", props.getCategoryMap().get("world_time_infer"));
    }
}
