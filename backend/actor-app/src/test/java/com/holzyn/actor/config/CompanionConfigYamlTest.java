package com.holzyn.actor.config;

import com.holzyn.actor.domain.companion.plugin.CompanionPluginConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
 * 陪伴插件配置校验（沿 {@code WorldConfigYamlTest} 先例，直载 yml 不启 Spring 上下文）。
 *
 * <p><b>为什么必须有这个测试</b>：陪伴的两个开关都是<b>带默认值</b>的占位符
 * （{@code ${...:true}} / {@code ${...:jingjing}} / {@code ${...:5}}）。键名写错时 Spring 不会报错，
 * 只会安静地取默认值——而默认值恰好等于"正确配置"，于是"配置根本没生效"这件事永远不会显形。
 * 这里做两件事：把 yml 里的键读出来，并<b>用装配类自己的常量</b>当键去读——常量与 yml 一旦漂移就红。</p>
 *
 * <p>锁定内容：插件开关（{@code holzyn.actor.plugins.companion.*}）在 {@code application.yml}，
 * 陪伴业务参数（{@code holzyn.actor.companion.*}）在 {@code application-actor.yml}；
 * 两类都必须能被环境变量覆盖（松弛绑定：连字符直接删除）。</p>
 */
class CompanionConfigYamlTest {

    /** 合并加载 application.yml + application-actor.yml（与真实启动的配置合并顺序一致）。 */
    private static StandardEnvironment env() throws IOException {
        List<PropertySource<?>> main = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        assertTrue(!main.isEmpty(), "application.yml 加载结果为空");
        List<PropertySource<?>> actor = new YamlPropertySourceLoader()
                .load("application-actor", new ClassPathResource("application-actor.yml"));
        assertTrue(!actor.isEmpty(), "application-actor.yml 加载结果为空");
        StandardEnvironment environment = new StandardEnvironment();
        main.forEach(environment.getPropertySources()::addLast);
        actor.forEach(environment.getPropertySources()::addLast);
        return environment;
    }

    private static String strAt(StandardEnvironment env, String key) {
        String raw = env.getProperty(key);
        assertNotNull(raw, "缺失或键名拼错：" + key);
        return raw.trim();
    }

    @Test
    @DisplayName("插件开关：装配类读的三个键都能在 yml 里解析到（默认值兜不住键名写错）")
    void pluginSwitchKeysResolveThroughAssemblyConstants() throws IOException {
        StandardEnvironment env = env();

        assertEquals("true", strAt(env, CompanionPluginConfiguration.ENABLED_PROPERTY),
                "插件总开关必须显式写在 yml 里：缺键时 matchIfMissing=true 会让"
                        + "「配置没生效」和「配置就是 true」看起来完全一样");
        assertEquals(CompanionPluginConfiguration.TEMPLATE_JINGJING,
                strAt(env, CompanionPluginConfiguration.TEMPLATE_PROPERTY),
                "默认模板键必须与内置模板常量一致，否则新建角色套不到默认人设");
    }

    @Test
    @DisplayName("换日时刻：默认 5 点，且可被 HOLOZYN_ACTOR_COMPANION_ROTATE_HOUR 覆盖")
    void rotateHourResolvesAndIsOverridable() throws IOException {
        String key = CompanionPluginConfiguration.DAY_ROTATE_HOUR_PROPERTY;

        assertEquals(String.valueOf(CompanionPluginConfiguration.DEFAULT_DAY_ROTATE_HOUR), strAt(env(), key),
                "换日时刻默认必须与装配常量一致（两处各写一份就会出现「日记切日与代码不一致」）");

        System.setProperty("HOLOZYN_ACTOR_COMPANION_ROTATE_HOUR", "7");
        try {
            assertEquals("7", strAt(env(), key), "环境变量未覆盖换日时刻（松弛绑定：连字符直接删除）");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_ROTATE_HOUR");
        }
        assertEquals(String.valueOf(CompanionPluginConfiguration.DEFAULT_DAY_ROTATE_HOUR), strAt(env(), key),
                "清理后应回到默认值");
    }

    @Test
    @DisplayName("插件整体可关闭：HOLOZYN_ACTOR_PLUGIN_COMPANION_ENABLED=false 能被解析")
    void pluginCanBeDisabledByEnvironment() throws IOException {
        System.setProperty("HOLOZYN_ACTOR_PLUGIN_COMPANION_ENABLED", "false");
        try {
            assertEquals("false", strAt(env(), CompanionPluginConfiguration.ENABLED_PROPERTY),
                    "关闭开关必须能被环境变量覆盖：陪伴是可选能力，排障时要能一键关掉");
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_PLUGIN_COMPANION_ENABLED");
        }
    }

    @Test
    @DisplayName("对话节奏：打字速度/上下限/停顿/上限都在 yml 里，且与装配常量同源")
    void rhythmKeysResolveThroughAssemblyConstants() throws IOException {
        StandardEnvironment env = env();

        assertEquals("5", strAt(env, CompanionPluginConfiguration.TYPING_CPS_PROPERTY),
                "打字速度缺键时会静默取默认值，而默认值恰好等于「配置正确」——键名写错永远不会显形");
        assertEquals("900", strAt(env, CompanionPluginConfiguration.TYPING_MIN_MS_PROPERTY));
        assertEquals("9000", strAt(env, CompanionPluginConfiguration.TYPING_MAX_MS_PROPERTY));
        assertEquals("0.25", strAt(env, CompanionPluginConfiguration.JITTER_PROPERTY));
        assertEquals("600", strAt(env, CompanionPluginConfiguration.SEGMENT_PAUSE_MIN_PROPERTY));
        assertEquals("1600", strAt(env, CompanionPluginConfiguration.SEGMENT_PAUSE_MAX_PROPERTY));
        assertEquals("15000", strAt(env, CompanionPluginConfiguration.MAX_DELAY_PROPERTY));
        assertEquals("3", strAt(env, CompanionPluginConfiguration.MAX_SEGMENTS_PROPERTY));
        assertEquals("true", strAt(env, CompanionPluginConfiguration.SILENT_REPLY_PROPERTY));
        assertEquals("on-seen", strAt(env, CompanionPluginConfiguration.READ_MODE_PROPERTY));
    }

    @Test
    @DisplayName("对话节奏可被环境变量覆盖（松弛绑定：点→下划线、连字符删除）")
    void rhythmCanBeOverriddenByEnvironment() throws IOException {
        System.setProperty("HOLOZYN_ACTOR_COMPANION_RHYTHM_TYPING_CPS", "8");
        System.setProperty("HOLOZYN_ACTOR_COMPANION_RHYTHM_MAX_SEGMENTS", "5");
        try {
            StandardEnvironment env = env();
            assertEquals("8", strAt(env, CompanionPluginConfiguration.TYPING_CPS_PROPERTY));
            assertEquals("5", strAt(env, CompanionPluginConfiguration.MAX_SEGMENTS_PROPERTY));
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_RHYTHM_TYPING_CPS");
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_RHYTHM_MAX_SEGMENTS");
        }
    }

    @Test
    @DisplayName("个人层与主动：节拍 / 心情 / 自习 / 日记 / 掷骰参数都能按装配常量读到")
    void lifeAndProactiveKeysResolveThroughAssemblyConstants() throws IOException {
        StandardEnvironment env = env();

        assertEquals("60000", strAt(env, CompanionPluginConfiguration.LIFE_TICK_MS_PROPERTY),
                "节拍间隔缺键会静默取默认值：它决定她多久检查一次作息，写错就是「她不动」");
        assertEquals("3", strAt(env, CompanionPluginConfiguration.LIFE_MAX_OFFLINE_EVENTS_PROPERTY));
        assertEquals("72", strAt(env, CompanionPluginConfiguration.LIFE_MAX_SETTLE_HOURS_PROPERTY),
                "离线补算上限：没有它，回来一天就要补一整周的起床睡觉事件");
        assertEquals("65", strAt(env, CompanionPluginConfiguration.LIFE_MOOD_BASE_PROPERTY));
        assertEquals("8", strAt(env, CompanionPluginConfiguration.LIFE_MOOD_HALF_LIFE_PROPERTY));
        assertEquals("2", strAt(env, CompanionPluginConfiguration.LIFE_SELF_TIME_DAILY_MAX_PROPERTY));
        assertEquals("true", strAt(env, CompanionPluginConfiguration.LIFE_DIARY_ENABLED_PROPERTY),
                "日记默认开：关掉之后「她过完一天会写点什么」这条产品承诺就静默消失了");

        assertEquals("true", strAt(env, CompanionPluginConfiguration.PROACTIVE_ENABLED_PROPERTY));
        assertEquals("4", strAt(env, CompanionPluginConfiguration.PROACTIVE_DAILY_CAP_PROPERTY));
        assertEquals("0.3", strAt(env, CompanionPluginConfiguration.PROACTIVE_BASE_CHANCE_PROPERTY));
        assertEquals("0.9", strAt(env, CompanionPluginConfiguration.PROACTIVE_CAP_PROPERTY));
        assertEquals("45", strAt(env, CompanionPluginConfiguration.PROACTIVE_ROLL_INTERVAL_PROPERTY));
        assertEquals("30", strAt(env, CompanionPluginConfiguration.PROACTIVE_MIN_SILENCE_PROPERTY));
        assertEquals("23", strAt(env, CompanionPluginConfiguration.PROACTIVE_QUIET_START_PROPERTY));
        assertEquals("8", strAt(env, CompanionPluginConfiguration.PROACTIVE_QUIET_END_PROPERTY));
        assertEquals("0.5", strAt(env, CompanionPluginConfiguration.PROACTIVE_NOTE_SHARE_CHANCE_PROPERTY));
    }

    @Test
    @DisplayName("上下文压缩：窗口 / 四成水位 / 保留条数 / 空闲阈值都能按装配常量读到")
    void contextCompressionKeysResolveThroughAssemblyConstants() throws IOException {
        StandardEnvironment env = env();

        assertEquals("64000", strAt(env, CompanionPluginConfiguration.CONTEXT_WINDOW_TOKENS_PROPERTY),
                "窗口缺键会静默取默认值，而默认值恰好等于「配置正确」——压缩永远不触发也不会有人发现");
        assertEquals("0.4", strAt(env, CompanionPluginConfiguration.CONTEXT_THRESHOLD_RATIO_PROPERTY),
                "四成水位是产品默认值：调大等于允许上下文更满，调小会让摘要频繁重写");
        assertEquals("12", strAt(env, CompanionPluginConfiguration.CONTEXT_KEEP_TAIL_PROPERTY));
        assertEquals("8", strAt(env, CompanionPluginConfiguration.CONTEXT_IDLE_HOURS_PROPERTY));
        assertEquals("6", strAt(env, CompanionPluginConfiguration.CONTEXT_MIN_SPAN_MESSAGES_PROPERTY));
    }

    @Test
    @DisplayName("主动可以一键关掉，安静时段可以被改（她半夜不该来找你，但规则得能调）")
    void proactiveCanBeTunedAndDisabled() throws IOException {
        System.setProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_ENABLED", "false");
        System.setProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_QUIET_START", "22");
        System.setProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_QUIET_END", "7");
        try {
            StandardEnvironment env = env();
            assertEquals("false", strAt(env, CompanionPluginConfiguration.PROACTIVE_ENABLED_PROPERTY),
                    "关掉主动必须能被环境变量覆盖：排障时要能让她只在被问时说话");
            assertEquals("22", strAt(env, CompanionPluginConfiguration.PROACTIVE_QUIET_START_PROPERTY));
            assertEquals("7", strAt(env, CompanionPluginConfiguration.PROACTIVE_QUIET_END_PROPERTY));
        } finally {
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_ENABLED");
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_QUIET_START");
            System.clearProperty("HOLOZYN_ACTOR_COMPANION_PROACTIVE_QUIET_END");
        }
    }
}
