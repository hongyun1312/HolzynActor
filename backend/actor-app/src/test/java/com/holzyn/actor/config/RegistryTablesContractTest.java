package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.worldstore.MirrorTables;
import com.holzyn.actor.domain.worldstore.RegistrySchema;
import com.holzyn.actor.domain.worldstore.RegistryTables;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 目录库表清单与基线的一致性（7 schema / 31 张表）。
 *
 * <p>为什么必须真读基线文件：{@link RegistryTables} 是运行时硬编码清单（避免"启动读文件失败"
 * 多一个失败点），而 Flyway 基线是唯一建表权威。两者一旦分叉，症状是"校验器以为某表属于目录库、
 * 库里却没有"——启动时 {@code DatabaseStructureValidator} 会把它 {@code CREATE} 出来，
 * 目录库从此混进世界表。</p>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
 */
class RegistryTablesContractTest {

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?im)^create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?([a-z0-9_]+)\\.([a-z0-9_]+)\\s*\\(");

    /** 基线目录（cwd = backend/） */
    private static final Path REGISTRY_DIR =
            Path.of("actor-module-project/src/main/resources/db/migration/registry");

    private static Set<String> baselineTables() throws IOException {
        assertTrue(Files.isDirectory(REGISTRY_DIR), "找不到目录库基线目录：" + REGISTRY_DIR.toAbsolutePath());
        Set<String> out = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(REGISTRY_DIR)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".sql")).sorted().toList()) {
                Matcher m = CREATE_TABLE.matcher(Files.readString(p, StandardCharsets.UTF_8));
                while (m.find()) {
                    out.add(m.group(1).toLowerCase(Locale.ROOT) + "." + m.group(2).toLowerCase(Locale.ROOT));
                }
            }
        }
        return out;
    }

    @Test
    @DisplayName("RegistryTables 与 7 份注册基线逐表相等（31 张，带 schema）")
    void registryTablesMatchBaseline() throws IOException {
        Set<String> inSql = baselineTables();
        assertEquals(31, inSql.size(), "目录库基线应有 31 张表，实际=" + inSql);
        assertEquals(new TreeSet<>(inSql), new TreeSet<>(RegistryTables.ALL),
                "RegistryTables 与基线不一致（多=" + minus(RegistryTables.SET, inSql)
                        + " 少=" + minus(inSql, RegistryTables.SET) + "）");
    }

    @Test
    @DisplayName("每个目录库表都在白名单 schema 内（sys/ops/soc/act/per/sct/cmp）")
    void registryTablesLiveInDeclaredSchemas() throws IOException {
        Set<String> schemas = new TreeSet<>();
        for (String table : baselineTables()) {
            schemas.add(table.substring(0, table.indexOf('.')));
        }
        assertEquals(new TreeSet<>(RegistrySchema.SCHEMAS), schemas,
                "目录库 schema 集合必须与 RegistrySchema.SCHEMAS 完全一致");
    }

    @Test
    @DisplayName("12 张镜像表全部属于目录库（镜像不可能由世界库独有）")
    void mirrorTablesAreSubsetOfRegistry() {
        Set<String> registryBare = new TreeSet<>();
        for (String table : RegistryTables.ALL) {
            registryBare.add(table.substring(table.indexOf('.') + 1));
        }
        Set<String> notInRegistry = new TreeSet<>(MirrorTables.ENTRIES.stream()
                .map(e -> e.registryTable().substring(e.registryTable().indexOf('.') + 1))
                .toList());
        notInRegistry.removeAll(registryBare);
        assertTrue(notInRegistry.isEmpty(), "镜像表不在目录库清单里：" + notInRegistry);
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.removeAll(b);
        return out;
    }

    /** 供 IDE 提示用（列表长度变化时优先看这里） */
    @SuppressWarnings("unused")
    private static final List<String> SCHEMA_ORDER = RegistrySchema.SCHEMAS;
}
