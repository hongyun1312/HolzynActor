package com.holzyn.actor.domain.worldstore;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that the mirror table list matches the world baselines.
 *
 * Two kinds of mistakes actually hurt, and this test catches both: a misspelled name (for example
 * {@code sys.setting} written as {@code sys.settings}, so the sync reads a table that does not exist) and a
 * table missing from the world baseline (after mount, every query joining on it silently returns empty).
 *
 * Module: test/domain/worldstore.
 */
class MirrorTablesContractTest {

    /** World baselines, one per schema; the file name is the schema followed by the baseline suffix. */
    private static final List<String> BASELINES = List.of(
            "act/V1__act_baseline.sql", "eco/V1__eco_baseline.sql",
            "mnd/V1__mnd_baseline.sql", "ops/V1__ops_baseline.sql",
            "per/V1__per_baseline.sql", "sct/V1__sct_baseline.sql",
            "soc/V1__soc_baseline.sql", "spc/V1__spc_baseline.sql",
            "sys/V1__sys_baseline.sql", "wld/V1__wld_baseline.sql");

    @Test
    @DisplayName("清单成对：12 条、两侧名字各自唯一、世界库表名不带 actor_ 前缀")
    void entriesArePairedAndUnique() {
        List<MirrorTables.Entry> entries = MirrorTables.ENTRIES;
        assertEquals(12, entries.size(), "镜像表应为 12 张");
        assertEquals(MirrorTables.COUNT, entries.size());

        Set<String> registry = new TreeSet<>();
        Set<String> world = new TreeSet<>();
        for (MirrorTables.Entry e : entries) {
            assertTrue(registry.add(e.registryTable().toLowerCase(Locale.ROOT)),
                    "目录库表名重复：" + e.registryTable());
            assertTrue(world.add(e.worldTable().toLowerCase(Locale.ROOT)),
                    "世界库表名重复：" + e.worldTable());
            String name = e.worldTable().substring(e.worldTable().indexOf('.') + 1);
            assertFalse(name.startsWith("actor_"),
                    "世界库表名不应带 actor_ 前缀：" + e.worldTable());
        }
        Set<String> qualified = new TreeSet<>();
        for (MirrorTables.Entry e : entries) {
            qualified.add(e.registryTable().toLowerCase(Locale.ROOT));
        }
        assertTrue(MirrorTables.REGISTRY_NAMES.containsAll(qualified),
                "REGISTRY_NAMES 必须包含全部限定名：" + qualified);
        assertEquals(qualified, MirrorTables.ENTRIES.stream()
                .map(e -> e.worldTable().toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new)),
                "两侧共用同一个限定名（目录库也进了 schema 体系）");
    }

    @Test
    @DisplayName("世界库表名都是 schema.table，且 schema 在 10 schema 白名单内")
    void worldTablesAreSchemaQualified() {
        for (MirrorTables.Entry e : MirrorTables.ENTRIES) {
            String t = e.worldTable();
            int dot = t.indexOf('.');
            assertTrue(dot > 0, "世界库表名应带 schema 前缀：" + t);
            String schema = t.substring(0, dot).toLowerCase(Locale.ROOT);
            assertTrue(WorldSchemas.ALL.contains(schema), "schema 不在白名单：" + t);
            assertTrue(t.substring(dot + 1).matches("[a-z0-9_]+"), "表名应为小写标识符：" + t);
            assertEquals(t, e.registryTable(), "镜像两侧现在是同一个限定名：" + e.registryTable());
        }
    }

    @Test
    @DisplayName("sys.project 是『只镜像自己那一行』的特例，且排在最后")
    void ownRowTableIsPartOfMirrorSet() {
        assertEquals("sys.project", MirrorTables.OWN_ROW.registryTable());
        assertEquals("sys.project", MirrorTables.OWN_ROW.worldTable());
        assertEquals(MirrorTables.OWN_ROW, MirrorTables.ENTRIES.get(MirrorTables.ENTRIES.size() - 1),
                "sys.project 必须最后同步：先有字典/provider，再有引用它们的 project 行");

        assertTrue(MirrorTables.REGISTRY_NAMES.contains("sys.project"));
        assertTrue(MirrorTables.REGISTRY_NAMES.contains("project"), "裸表名也要能判定（写守卫解析时去 schema）");
        assertTrue(MirrorTables.isMirror("sys.project"));
        assertTrue(MirrorTables.isMirror("SYS.PROJECT"), "判定应大小写不敏感");
        assertTrue(MirrorTables.isMirror("sys.prompt_template"));
        assertFalse(MirrorTables.isMirror("act.profile"), "世界自有表不应被当成镜像");
        assertFalse(MirrorTables.isMirror(null));
    }

    @Test
    @DisplayName("每张镜像表都出现在世界库 V1 基线里（缺表会让挂载后查询静默为空）")
    void everyMirrorTableExistsInBaseline() throws IOException {
        String sql = baselineSql().toLowerCase(Locale.ROOT);
        for (MirrorTables.Entry e : MirrorTables.ENTRIES) {
            String schema = e.worldTable().substring(0, e.worldTable().indexOf('.'));
            String name = e.worldTable().substring(e.worldTable().indexOf('.') + 1);
            assertTrue(sql.contains("create table " + schema + "." + name + " ("),
                    "世界库基线缺少镜像表：" + e.worldTable());
        }
    }

    private static String baselineSql() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String rel : BASELINES) {
            ClassPathResource res = new ClassPathResource("db/migration/world/" + rel);
            assertTrue(res.exists(), "缺少世界库基线：" + rel);
            try (var in = res.getInputStream()) {
                sb.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return sb.toString();
    }
}
