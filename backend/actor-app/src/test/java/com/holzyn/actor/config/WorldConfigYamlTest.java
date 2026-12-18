package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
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

/**
 * Validation of the world barrier and cognitive attention configuration, adapted after the configuration files were
 * split.
 * The test is mandatory because this repository has no test that loads the whole context, so a mistyped yml key or a
 * broken placeholder is not discovered by the existing suites, and following the precedent of the routing test it
 * loads the yml directly without starting a Spring context.
 * After the split the base configuration lives in application.yml, which imports the feature file, and the world and
 * growth sections checked here belong to the feature file, so both files are loaded merged, which also validates the
 * syntax and key layout of both.
 *
 * The locked content is as follows. The dispatch wait default is 1100 rather than the former fixed 180, since a fixed
 * value that did not scale with the rate was the single cause of hourly character decisions being deferred, and it can
 * be overridden by its environment variable. The attention parameters all resolve and bind to the production
 * properties class, covering the participation window and step, the per-tier memory rows, and the camera thresholds.
 * The whole file parses with the Spring YAML loader, which proves the flow style maps are valid.
 * The class belongs to the configuration tests of the config test module.
 */
class WorldConfigYamlTest {

    /** Loads both configuration files merged into a standard environment, so that placeholders resolve. */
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

    private static String strAt(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "缺失或键名拼错：" + key);
        return raw.trim();
    }

    @Test
    @DisplayName("P0-01 根治：tick 队列容量默认 604800（7 游戏天）且可被环境变量覆盖")
    void tickQueueCapacityResolvesAndOverridable() throws IOException {
        // The key path follows the way production reads it, through the world engine's value injection of the tick
        // queue capacity.
        assertEquals(604800, Integer.parseInt(strAt(env(), "holzyn.actor.world.tick-queue-capacity-game-seconds")),
                "默认 604800=7 游戏天（rate=24 覆盖约 7 真实小时离线）");
        System.setProperty("HOLOZYN_ACTOR_WORLD_TICK_QUEUE_CAPACITY_GAME_SECONDS", "86400");
        try {
            assertEquals(86400, Integer.parseInt(strAt(env(), "holzyn.actor.world.tick-queue-capacity-game-seconds")),
                    "环境变量未覆盖 tick-queue-capacity-game-seconds");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLD_TICK_QUEUE_CAPACITY_GAME_SECONDS");
        }
        assertEquals(604800, Integer.parseInt(strAt(env(), "holzyn.actor.world.tick-queue-capacity-game-seconds")),
                "清理后应回到默认 604800");
    }

    @Test
    @DisplayName("P0-1：dispatch-wait-seconds 默认 1100（180→1100 收口），且可被环境变量覆盖")
    void dispatchWaitSecondsResolvedAndOverridable() throws IOException {
        // The key path follows the way production reads it, through the world engine's value injection of the
        // dispatch wait, which sits beside the barrier keys at the same level.
        assertEquals(1100, Integer.parseInt(strAt(env(), "holzyn.actor.world.dispatch-wait-seconds")),
                "P0-1 未落地：应为 1100（rate=4 全认知档要求日边界全量 ≈1012s）");
        System.setProperty("HOLOZYN_ACTOR_WORLD_DISPATCH_WAIT_SECONDS", "180");
        try {
            assertEquals(180, Integer.parseInt(strAt(env(), "holzyn.actor.world.dispatch-wait-seconds")),
                    "环境变量未覆盖 dispatch-wait-seconds");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLD_DISPATCH_WAIT_SECONDS");
        }
        assertEquals(1100, Integer.parseInt(strAt(env(), "holzyn.actor.world.dispatch-wait-seconds")),
                "清理后应回到默认 1100");
    }

    @Test
    @DisplayName("N6：growth.attention 参与度/相机配置可解析（默认值与 yml 一致）")
    void attentionN6KeysResolve() throws IOException {
        StandardEnvironment env = env();
        assertEquals("true", strAt(env, "holzyn.actor.growth.attention.participation-enabled"));
        assertEquals("6", strAt(env, "holzyn.actor.growth.attention.participation-window-game-hours"));
        assertEquals("2", strAt(env, "holzyn.actor.growth.attention.participation-level-step"));
        assertEquals("true", strAt(env, "holzyn.actor.growth.attention.memory-weight-enabled"));
        assertEquals("true", strAt(env, "holzyn.actor.growth.attention.camera-focus-enabled"));
        assertEquals("50", strAt(env, "holzyn.actor.growth.attention.camera-mid-meters"));
        assertEquals("100", strAt(env, "holzyn.actor.growth.attention.camera-far-meters"));
        // Flow style map, whose keys are readable one by one for the three attention levels.
        assertEquals("5", strAt(env, "holzyn.actor.growth.attention.memory-l1-cap-by-tier.focus"));
        assertEquals("2", strAt(env, "holzyn.actor.growth.attention.memory-l1-cap-by-tier.dormant"));
        assertEquals("4", strAt(env, "holzyn.actor.growth.attention.memory-l2-top-k-by-tier.focus"));
        assertEquals("2", strAt(env, "holzyn.actor.growth.attention.memory-l2-top-k-by-tier.dormant"));
        assertEquals("3", strAt(env, "holzyn.actor.growth.attention.space-memory-top-k-by-tier.focus"));
        assertEquals("1", strAt(env, "holzyn.actor.growth.attention.space-memory-top-k-by-tier.dormant"));
    }

    @Test
    @DisplayName("绑定路径：GrowthProperties 能从 yml 绑定 N6 注意力配置（生产实际读取方式）")
    void binderProducesAttentionConfig() throws IOException {
        GrowthProperties props = Binder.get(env())
                .bind("holzyn.actor.growth", Bindable.of(GrowthProperties.class))
                .orElseThrow(() -> new AssertionError("GrowthProperties 绑定失败"));
        assertTrue(props.getAttention().isMemoryWeightEnabled());
        assertTrue(props.getAttention().isParticipationEnabled());
        assertEquals(6, props.getAttention().getParticipationWindowGameHours());
        assertEquals(2, props.getAttention().getParticipationLevelStep());
        assertEquals(Integer.valueOf(5), props.getAttention().getMemoryL1CapByTier().get("focus"));
        assertEquals(Integer.valueOf(2), props.getAttention().getMemoryL1CapByTier().get("dormant"));
        assertEquals(Integer.valueOf(4), props.getAttention().getMemoryL2TopKByTier().get("focus"));
        assertEquals(Integer.valueOf(2), props.getAttention().getMemoryL2TopKByTier().get("dormant"));
        assertEquals(Integer.valueOf(3), props.getAttention().getSpaceMemoryTopKByTier().get("focus"));
        assertEquals(Integer.valueOf(1), props.getAttention().getSpaceMemoryTopKByTier().get("dormant"));
        assertEquals(50.0, props.getAttention().getCameraMidMeters(), 1e-9);
        assertEquals(100.0, props.getAttention().getCameraFarMeters(), 1e-9);
        // The existing keys still bind unchanged.
        assertEquals(2, props.getAttention().getPeriodTicks());
    }

    @Test
    @DisplayName("R1：world.lookahead 默认值可解析且可被环境变量覆盖（引擎 @Value 键路径）")
    void lookaheadKeysResolveAndOverridable() throws IOException {
        // The key path follows the way production reads it, through the world engine's value injection of the
        // lookahead switch and lead time.
        assertEquals("true", strAt(env(), "holzyn.actor.world.lookahead.enabled"));
        assertEquals("15", strAt(env(), "holzyn.actor.world.lookahead.game-minutes"));
        // Environment override, where relaxed binding deletes the hyphens outright, so the variable name carries the
        // key without separators.
        System.setProperty("HOLOZYN_ACTOR_WORLD_LOOKAHEAD_GAMEMINUTES", "20");
        try {
            assertEquals("20", strAt(env(), "holzyn.actor.world.lookahead.game-minutes"),
                    "环境变量未覆盖 lookahead.game-minutes");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLD_LOOKAHEAD_GAMEMINUTES");
        }
        System.setProperty("HOLOZYN_ACTOR_WORLD_LOOKAHEAD_ENABLED", "false");
        try {
            assertEquals("false", strAt(env(), "holzyn.actor.world.lookahead.enabled"),
                    "环境变量未覆盖 lookahead.enabled");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLD_LOOKAHEAD_ENABLED");
        }
        assertEquals("15", strAt(env(), "holzyn.actor.world.lookahead.game-minutes"),
                "清理后应回到默认 15");
        assertEquals("true", strAt(env(), "holzyn.actor.world.lookahead.enabled"),
                "清理后应回到默认 true");
    }

    @Test
    @DisplayName("P0-2 遗留根治②：learning.reflection.budget-per-cycle 默认 0（自动浮动）且可被环境变量覆盖")
    void reflectionBudgetKeyResolvesAndOverridable() throws IOException {
        // The key path follows the way production reads it, through the reflection service value injection of the
        // per cycle budget, where the default of 0 floats automatically as the number of special NPCs times the daily
        // ceiling.
        assertEquals("0", strAt(env(), "holzyn.actor.learning.reflection.budget-per-cycle"),
                "默认 0=自动浮动预算（世界人数多时自动放大，无需改配置）");
        // Environment override, where relaxed binding deletes the hyphens outright, so the documented variable keeps
        // its underscores between the words of the key.
        System.setProperty("HOLOZYN_ACTOR_LEARNING_REFLECTION_BUDGET_PER_CYCLE", "7");
        try {
            assertEquals("7", strAt(env(), "holzyn.actor.learning.reflection.budget-per-cycle"),
                    "环境变量未覆盖 budget-per-cycle");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_LEARNING_REFLECTION_BUDGET_PER_CYCLE");
        }
        assertEquals("0", strAt(env(), "holzyn.actor.learning.reflection.budget-per-cycle"),
                "清理后应回到默认 0");
    }

    @Test
    @DisplayName("worldgen 配置契约：max-tokens 8192 / parallelism 3 / roster-limit 20 / story-character-limit 12 且可被环境变量覆盖")
    void worldgenKeysResolveAndOverridable() throws IOException {
        // The key path follows the way production reads it, through the world generation properties binding. The output
        // ceiling was raised to align with the tool routing tier, and the parallelism, roster limit, and story
        // character limit were added later.
        assertEquals("8192", strAt(env(), "holzyn.actor.worldgen.max-tokens"),
                "max-tokens 默认应 8192（tool 档位对齐，防复杂维度截断）");
        assertEquals("3", strAt(env(), "holzyn.actor.worldgen.parallelism"),
                "parallelism 默认应 3（前 3 维并行）");
        assertEquals("20", strAt(env(), "holzyn.actor.worldgen.roster-limit"),
                "roster-limit 默认应 20（character 阵容上限）");
        assertEquals("12", strAt(env(), "holzyn.actor.worldgen.story-character-limit"),
                "story-character-limit 默认应 12（story-plan 角色摘要注入上限）");
        // Environment override: the yml key is a placeholder whose name matches the environment variable exactly. A
        // smoke run once failed both routes at once, because the key was missing from the yml and only a
        // hyphen-stripped variable name had been set, while binding the properties also requires that stripped form,
        // so both fell back to the default of 20; adding the key made the placeholder route work again.
        System.setProperty("HOLOZYN_ACTOR_WORLDGEN_ROSTER_LIMIT", "5");
        try {
            assertEquals("5", strAt(env(), "holzyn.actor.worldgen.roster-limit"),
                    "环境变量未覆盖 roster-limit");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLDGEN_ROSTER_LIMIT");
        }
        System.setProperty("HOLOZYN_ACTOR_WORLDGEN_MAX_TOKENS", "16384");
        try {
            assertEquals("16384", strAt(env(), "holzyn.actor.worldgen.max-tokens"),
                    "环境变量未覆盖 max-tokens");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLDGEN_MAX_TOKENS");
        }
        System.setProperty("HOLOZYN_ACTOR_WORLDGEN_STORY_CHARACTER_LIMIT", "4");
        try {
            assertEquals("4", strAt(env(), "holzyn.actor.worldgen.story-character-limit"),
                    "环境变量未覆盖 story-character-limit");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLDGEN_STORY_CHARACTER_LIMIT");
        }
        assertEquals("20", strAt(env(), "holzyn.actor.worldgen.roster-limit"),
                "清理后应回到默认 20");
        assertEquals("12", strAt(env(), "holzyn.actor.worldgen.story-character-limit"),
                "清理后应回到默认 12");
    }

    @Test
    @DisplayName("玩家化身：心跳超时默认 300000 毫秒，且可被环境变量覆盖")
    void avatarHeartbeatKeyResolvesAndOverridable() throws IOException {
        assertEquals("300000", strAt(env(), "holzyn.actor.world.avatar.heartbeat-timeout-ms"),
                "心跳超时缺键时会静默取默认值，而默认值恰好等于「配置正确」——键名写错永远不会显形");

        System.setProperty("HOLOZYN_ACTOR_WORLD_AVATAR_HEARTBEAT_TIMEOUT_MS", "60000");
        try {
            assertEquals("60000", strAt(env(), "holzyn.actor.world.avatar.heartbeat-timeout-ms"),
                    "环境变量未覆盖心跳超时（松弛绑定：点→下划线、连字符删除）");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_WORLD_AVATAR_HEARTBEAT_TIMEOUT_MS");
        }
        assertEquals("300000", strAt(env(), "holzyn.actor.world.avatar.heartbeat-timeout-ms"),
                "清理后应回到默认 300000");
    }
}
