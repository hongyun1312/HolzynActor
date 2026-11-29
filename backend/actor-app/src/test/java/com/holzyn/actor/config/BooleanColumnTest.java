package com.holzyn.actor.app.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * L7-4 守卫：{@code column-rules.yaml} 里的布尔语义列，在库里必须是 {@code boolean}。
 *
 * <p>为什么守着而不是「改完一次就算」：R5 把 33 个 {@code integer} 布尔列改成 {@code boolean}，
 * Java 侧靠 {@code BooleanIntConverter} 保持 0/1 语义（API/DTO/前端零改动）。这条链上任何一环回退
 * 都不会报错：列变回 integer，转换器把 {@code true} 写成 1 也照样能跑，只是「数据库层再也拦不住
 * 2 / -1 / NULL 这种非布尔值」，而这类脏值日后会让 {@code where deleted = false} 静默漏行。</p>
 *
 * <p>判据有两层：① 规则文件里点名的 33 列逐个是 BOOLEAN；② 全库 BOOLEAN 列总数 = 44
 * （33 列由 integer 改判 + 11 列本来就是布尔）。第二层是防「规则文件被顺手删行」——只查第一层时，
 * 删掉一行规则就等于放过一列。</p>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BooleanColumnTest {

    private static final String DB = "r5_boolean";

    /** 全库布尔列总数（33 列 integer→boolean + 17 列原生 boolean + 生活记忆 4 列 + 时钟锚点 1 列）。 */
    private static final long EXPECTED_BOOLEAN_COLUMNS = 55;

    private static final Path ARCH = Paths.get("architecture", "r5");
    private static final Path RULES = ARCH.resolve("column-rules.yaml");
    private static final Path TABLE_MAP = ARCH.resolve("table-map.yaml");

    private static String url() {
        return R5Baseline.worldUrl(DB);
    }

    @BeforeAll
    void migrate() {
        R5Baseline.migrateWorld(DB);
    }

    @Test
    @DisplayName("规则文件点名的 33 个布尔列，在库里都是 BOOLEAN")
    void listedBooleanColumnsAreBoolean() throws IOException {
        Map<String, String> oldToNew = loadOldToNew();
        List<String> problems = new ArrayList<>();
        List<String> listed = booleanColumns();
        assertTrue(listed.size() >= 30, "column-rules.yaml 的布尔清单异常（解析到 " + listed.size() + " 列）");

        for (String entry : listed) {
            String oldTable = entry.substring(0, entry.indexOf('.'));
            String column = entry.substring(entry.indexOf('.') + 1);
            String qualified = oldToNew.get(oldTable);
            if (qualified == null) {
                problems.add(entry + "（旧表名在 table-map.yaml 里查不到）");
                continue;
            }
            long booleans = R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                    + "where lower(table_schema) || '.' || lower(table_name) = '" + qualified + "' "
                    + "and lower(column_name) = '" + column + "' and data_type = 'BOOLEAN'");
            if (booleans == 0) {
                problems.add(qualified + "." + column + " 不是 BOOLEAN");
            }
        }
        assertTrue(problems.isEmpty(), "以下布尔语义列没有落成 boolean：" + new TreeSet<>(problems));
    }

    @Test
    @DisplayName("全库恰好 55 个 BOOLEAN 列（50 旧结构 + 生活记忆 4 列 + 时钟锚点 1 列）")
    void totalBooleanColumnCount() {
        assertEquals(EXPECTED_BOOLEAN_COLUMNS, R5Baseline.scalar(url(),
                "select count(*) from information_schema.columns "
                        + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                        + "and lower(table_name) not like 'flyway%' and data_type = 'BOOLEAN'"),
                "布尔列总数应为 " + EXPECTED_BOOLEAN_COLUMNS
                        + "（33 列 integer→boolean + 17 列原生 boolean + 生活记忆 4 列 + 时钟锚点 1 列）");
    }

    @Test
    @DisplayName("反向：is_/has_/can_ 形态的列不得残留在整数类型上")
    void noFakeBooleansLeftAsIntegers() {
        List<String> left = R5Baseline.rows(url(), "select table_schema || '.' || table_name || '.' || column_name "
                + "from information_schema.columns where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and data_type in ('INTEGER','BIGINT','SMALLINT','TINYINT') "
                + "and (lower(column_name) like 'is\\_%' escape '\\' or lower(column_name) like 'has\\_%' escape '\\' "
                + "or lower(column_name) like 'can\\_%' escape '\\')");
        assertTrue(left.isEmpty(), "以下列看着是布尔却仍是整数类型：" + new TreeSet<>(left));
    }

    /** 读 column-rules.yaml 里 boolean_columns 段（33 行 {@code actor_xxx.column}）。 */
    private List<String> booleanColumns() throws IOException {
        List<String> out = new ArrayList<>();
        boolean inBlock = false;
        for (String raw : Files.readAllLines(RULES, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (line.startsWith("#") || line.isEmpty()) {
                continue;
            }
            if (line.startsWith("boolean_columns:")) {
                inBlock = true;
                continue;
            }
            if (!inBlock) {
                continue;
            }
            if (!line.startsWith("- ")) {
                break;
            }
            out.add(line.substring(2).strip());
        }
        return out;
    }

    /** 读 table-map.yaml：旧表名 → {@code schema.新表名}。 */
    private Map<String, String> loadOldToNew() throws IOException {
        Map<String, String> map = new TreeMap<>();
        for (String raw : Files.readAllLines(TABLE_MAP, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (!line.startsWith("- {")) {
                continue;
            }
            String schema = field(line, "schema");
            String old = field(line, "old");
            String now = field(line, "new");
            if (schema != null && old != null && now != null) {
                map.put(old, schema + "." + now);
            }
        }
        return map;
    }

    private static String field(String line, String key) {
        String marker = key + ": ";
        int start = line.indexOf(marker);
        if (start < 0) {
            return null;
        }
        start += marker.length();
        int end = start;
        while (end < line.length() && line.charAt(end) != ',' && line.charAt(end) != '}') {
            end++;
        }
        return line.substring(start, end).strip();
    }
}
