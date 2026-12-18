package com.holzyn.actor.app.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Configuration check of the shutdown phase timeout.
 *
 * This repository has no test that loads the whole context, so a mistyped yml key or a broken placeholder is not
 * discovered by the existing suites and only fails on a real start. The key added here decides whether shutdown is
 * clean: on desktop exit the world realtime SSE connection is still open, so Tomcat waits in graceful shutdown for
 * active requests, the desktop timeout kills the process tree after eight seconds, and H2 is no longer flushed
 * cleanly, which the real log shows as a shutdown request at 20:18:13 followed by a kill at 20:18:21. With the
 * phase limit reduced to three seconds, a real run went from the request at 19:28:29.223 to process exit at
 * 19:28:33.113 with exit code 0, and Hikari and H2 closed cleanly in order.
 *
 * The locked invariants are that the key exists and resolves, since a typo is caught here, and that the resolved
 * value is clearly smaller than the desktop wait timeout of eight seconds, otherwise the desktop takes the kill
 * branch again.
 *
 * The class belongs to the configuration tests of the config test module.
 */
class ShutdownYamlTimeoutTest {

    /** The Spring shutdown phase timeout key, which belongs to the application lifecycle rather than the server section. */
    private static final String KEY = "spring.lifecycle.timeout-per-shutdown-phase";

    /** The timeout the desktop waits for the backend to exit, which is eight seconds in the desktop entry point. */
    private static final long DESKTOP_EXIT_TIMEOUT_MS = 8_000L;

    /** Headroom that must be left for the desktop, covering context destruction of the connection pool, the database, and the entity manager factory, plus process exit. */
    private static final long HEADROOM_MS = 3_000L;

    /** Loads application.yml only, since the key belongs to the base configuration in the main file. */
    private static StandardEnvironment env() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        assertTrue(!sources.isEmpty(), "application.yml 加载结果为空");
        StandardEnvironment environment = new StandardEnvironment();
        sources.forEach(environment.getPropertySources()::addLast);
        return environment;
    }

    /** Parses a Spring duration such as seconds, milliseconds, or minutes, and a bare number as milliseconds, returning minus one when it cannot be parsed. */
    static long parseMillis(String raw) {
        if (raw == null) {
            return -1L;
        }
        String text = raw.trim().toLowerCase();
        if (text.isEmpty()) {
            return -1L;
        }
        try {
            if (text.endsWith("ms")) {
                return Long.parseLong(text.substring(0, text.length() - 2).trim());
            }
            if (text.endsWith("s")) {
                return Long.parseLong(text.substring(0, text.length() - 1).trim()) * 1000L;
            }
            if (text.endsWith("m")) {
                return Long.parseLong(text.substring(0, text.length() - 1).trim()) * 60_000L;
            }
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    @Test
    @DisplayName("yml 可加载：停机阶段上限存在、可解析，且比桌面端 8s 超时至少早 3s")
    void shutdownPhaseTimeoutResolvesFromYaml() throws IOException {
        StandardEnvironment env = env();
        String raw = env.getProperty(KEY);
        assertNotNull(raw, "缺失或键名拼错：" + KEY);

        long millis = parseMillis(raw);
        assertTrue(millis > 0, "无法解析停机阶段上限：" + raw);
        assertTrue(millis <= DESKTOP_EXIT_TIMEOUT_MS - HEADROOM_MS,
                "停机阶段上限 " + millis + "ms 太大：桌面端 " + DESKTOP_EXIT_TIMEOUT_MS
                        + "ms 后会强杀进程树（H2 不再干净落盘），必须 ≤ "
                        + (DESKTOP_EXIT_TIMEOUT_MS - HEADROOM_MS) + "ms");
    }

    @Test
    @DisplayName("时长解析：3s/2500ms/1m/纯数字 都按毫秒解析")
    void parseMillisHandlesSpringDurationStyles() {
        assertTrue(parseMillis("3s") == 3_000L, "3s 解析错误");
        assertTrue(parseMillis(" 2500ms ") == 2_500L, "2500ms 解析错误");
        assertTrue(parseMillis("1m") == 60_000L, "1m 解析错误");
        assertTrue(parseMillis("1500") == 1_500L, "纯数字按毫秒解析");
        assertTrue(parseMillis(null) == -1L, "null 应返回 -1");
        assertTrue(parseMillis("abc") == -1L, "非法时长应返回 -1");
    }
}
