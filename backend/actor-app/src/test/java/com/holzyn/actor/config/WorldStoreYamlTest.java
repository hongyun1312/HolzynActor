package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.worldstore.WorldStoreProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation of the world save storage configuration.
 *
 * The test is mandatory because this repository has no test that loads the whole context, so a mistyped yml key, a
 * broken placeholder, or an inverted default is not discovered by the existing suites and only fails on a real start or
 * when a save is really moved. Following the precedent of the world configuration test, only the yml is loaded and no
 * Spring context starts.
 *
 * The locked content is as follows. All storage keys exist and their defaults match the design: the root and archive
 * directories stay empty and are derived, the registry file name, the pool size of 12, compaction on close, and legacy
 * migration are as designed. Multiple mounting must be false, since a single active world is the premise of routing
 * safely even after losing context, and turning it on would void the whole safety argument. Flyway auto-configuration
 * must be off and the catalog location must come from the registry schema constant, because switching back to
 * auto-configuration would fork the catalog path away from the path resolver. The section binds to the storage
 * properties class the way production reads it.
 *
 * The class belongs to the configuration tests of the config test module.
 */
class WorldStoreYamlTest {

    /** Loads both configuration files merged, in the same order as a real startup merges them. */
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
    @DisplayName("world-store 键位齐全：默认 root-dir 派生、registry-file=holzyn-registry、pool-size=12")
    void worldStoreKeysResolveToDesignDefaults() throws IOException {
        StandardEnvironment env = env();

        // An empty root directory is derived as a worlds directory under the data directory, since a hard-coded
        // absolute path would make saves immovable.
        String rootDir = env.getProperty("holzyn.actor.world-store.root-dir");
        assertTrue(rootDir == null || rootDir.isBlank(),
                "root-dir 默认必须留空（派生 <data-dir>/worlds），实际=" + rootDir);

        assertEquals("holzyn-registry", strAt(env, "holzyn.actor.world-store.registry-file"));
        // A real run showed that four connections are consumed by the parallel transactions of one tick, which wait
        // the full timeout and then lose the schema prefix in the generated SQL, and that a character was skipped by
        // the daily check and stayed in the ancient stage because of it. This assertion locks the effective value,
        // since the previous round changed only the Java default while the yml value kept overriding it, and the
        // problem therefore stayed broken on real machines.
        assertEquals("12", strAt(env, "holzyn.actor.world-store.pool-size"));
        assertEquals("true", strAt(env, "holzyn.actor.world-store.compact-on-close"));
        assertEquals("true", strAt(env, "holzyn.actor.world-store.mirror-refresh-on-open"));
        String archiveDir = env.getProperty("holzyn.actor.world-store.archive-dir");
        assertTrue(archiveDir == null || archiveDir.isBlank(),
                "archive-dir 默认必须留空（派生 <data-dir>/archive），实际=" + archiveDir);
    }

    @Test
    @DisplayName("安全前提：allow-multi-mount 必须为 false（单活动世界模型）")
    void allowMultiMountMustStayFalse() throws IOException {
        StandardEnvironment env = env();
        assertEquals("false", strAt(env, "holzyn.actor.world-store.allow-multi-mount"),
                "allow-multi-mount 必须为 false：它是「路由上下文丢失也写不错库」的唯一前提");
    }

    @Test
    @DisplayName("R5：Flyway 自动装配关闭，目录库改程序化迁移（7 schema：db/migration/registry）")
    void flywayIsProgrammaticOnRegistryLocation() throws IOException {
        StandardEnvironment env = env();
        assertEquals("false", strAt(env, "spring.flyway.enabled"),
                "spring.flyway.enabled 必须为 false：自动装配只认 spring.datasource.url，"
                        + "与 WorldPaths 单一派生目录库位置相冲突（会造成世界与索引分处两个目录）");

        // The programmatic location must point at the catalog baseline root and every schema baseline file must really
        // exist, since changing the string without changing the directory fails at startup and this assertion is the
        // early warning for that failure.
        assertEquals("classpath:db/migration/registry",
                com.holzyn.actor.domain.worldstore.RegistrySchema.LOCATION);
        for (String schema : com.holzyn.actor.domain.worldstore.RegistrySchema.SCHEMAS) {
            Path dir = Path.of("actor-module-project/src/main/resources/db/migration/registry/" + schema);
            assertTrue(Files.isDirectory(dir), "目录库基线目录缺失：" + dir.toAbsolutePath());
            try (var files = Files.list(dir)) {
                assertTrue(files.anyMatch(p -> p.getFileName().toString().endsWith(".sql")),
                        "schema " + schema + " 没有任何基线 SQL");
            }
        }

        // The datasource URL is now only a fallback but must still point at the catalog database, since pointing it at
        // the legacy database would treat that database as the catalog.
        String url = strAt(env, "spring.datasource.url");
        assertTrue(url.contains("holzyn-registry"),
                "spring.datasource.url 作为兜底也必须指向 holzyn-registry，实际=" + url);
        assertFalse(url.contains("holzyn-actor"), "兜底 URL 不允许再指向旧单库，实际=" + url);
    }

    @Test
    @DisplayName("绑定：holzyn.actor.world-store 能被 WorldStoreProperties 按生产方式绑定")
    void propertiesBindFromYaml() throws IOException {
        StandardEnvironment env = env();
        WorldStoreProperties props = Binder.get(env)
                .bind("holzyn.actor.world-store", WorldStoreProperties.class)
                .orElseThrow(() -> new AssertionError("world-store 段无法绑定到 WorldStoreProperties"));

        assertEquals("holzyn-registry", props.getRegistryFile());
        // The bound value must be 12, since this is where the yml override of the Java default takes effect; the
        // previous round changed only the Java field default, the binding still produced 4, and the problem therefore
        // stayed broken on real machines.
        assertEquals(12, props.getPoolSize());
        assertTrue(props.isCompactOnClose());
        assertTrue(props.isMirrorRefreshOnOpen());
        assertFalse(props.isAllowMultiMount(), "allow-multi-mount 绑定结果必须为 false");
        assertTrue(props.getArchiveDir() == null || props.getArchiveDir().isBlank(),
                "archive-dir 绑定后应为空串（派生），实际=" + props.getArchiveDir());
        assertTrue(props.getRootDir() == null || props.getRootDir().isBlank(),
                "root-dir 绑定后应为空串（派生），实际=" + props.getRootDir());
    }
}
