package com.holzyn.actor.app.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard requiring that every table of the world database except the seven dictionary and engineering metadata
 * tables carries a game second column.
 *
 * The rule needs its own guard because the game second of a row is the only ordering key for every timeline query
 * after the schema split, including the world chronicle, memory decay, and journal replay. A missing column turns
 * no test red; it only makes one feature quietly fall back to ordering by real time, so the timeline keeps moving
 * in a paused world, which is exactly the shape of the historical incident where two time sources diverged by
 * about 120 game days.
 *
 * The seven exempt tables are the user, local account, model provider, field dictionary, schema metadata, map
 * asset type, and project tables. The project table does have a game second column already, but its meaning is the
 * snapshot taken when the world last closed rather than a timeline position, so the test only requires it to
 * exist and not to be mandatory.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GameSecondCoverageTest {

    private static final String DB = "r5_game_second";

    /** Exempt tables, which carry no timeline column. */
    private static final List<String> EXEMPT = List.of(
            "sys.sys_user", "sys.local_account", "sys.model_provider", "act.field_dict",
            "sys.schema_meta", "spc.map_asset_type", "sys.project");

    private static String url() {
        return R5Baseline.worldUrl(DB);
    }

    @BeforeAll
    void migrate() {
        R5Baseline.migrateWorld(DB);
    }

    @Test
    @DisplayName("非字典表 100% 有 game_second，且类型 bigint、约束 not null")
    void everyNonDictionaryTableHasGameSecond() {
        String in = R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS);
        List<String> tables = R5Baseline.rows(url(), "select table_schema || '.' || table_name "
                + "from information_schema.tables where lower(table_schema) in (" + in + ") "
                + "and lower(table_name) not like 'flyway%'");

        List<String> missing = new ArrayList<>();
        List<String> wrongType = new ArrayList<>();
        List<String> nullable = new ArrayList<>();
        for (String table : tables) {
            String schema = table.substring(0, table.indexOf('.'));
            String name = table.substring(table.indexOf('.') + 1);
            String qualified = schema + "." + name;
            if (EXEMPT.contains(qualified)) {
                continue;
            }
            long columns = R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                    + "where lower(table_schema) = '" + schema + "' and lower(table_name) = '" + name + "' "
                    + "and lower(column_name) = 'game_second'");
            if (columns == 0) {
                missing.add(qualified);
                continue;
            }
            if (R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                    + "where lower(table_schema) = '" + schema + "' and lower(table_name) = '" + name + "' "
                    + "and lower(column_name) = 'game_second' and data_type = 'BIGINT'") == 0) {
                wrongType.add(qualified);
            }
            if (R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                    + "where lower(table_schema) = '" + schema + "' and lower(table_name) = '" + name + "' "
                    + "and lower(column_name) = 'game_second' and is_nullable = 'NO'") == 0) {
                nullable.add(qualified);
            }
        }
        assertTrue(missing.isEmpty(), "以下非字典表缺 game_second（时间线无法排序）：" + new TreeSet<>(missing));
        assertTrue(wrongType.isEmpty(), "以下表的 game_second 不是 bigint：" + new TreeSet<>(wrongType));
        assertTrue(nullable.isEmpty(), "以下表的 game_second 允许为空（NULL 会被当成纪元起点）：" + new TreeSet<>(nullable));
    }

    @Test
    @DisplayName("豁免表：6 张完全没有该列，project 只保留「关闭时快照」列")
    void exemptTablesAreNotTimelineRows() {
        for (String qualified : EXEMPT) {
            String schema = qualified.substring(0, qualified.indexOf('.'));
            String name = qualified.substring(qualified.indexOf('.') + 1);
            long columns = R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                    + "where lower(table_schema) = '" + schema + "' and lower(table_name) = '" + name + "' "
                    + "and lower(column_name) = 'game_second'");
            if ("sys.project".equals(qualified)) {
                assertEquals(1, columns, "sys.project.game_second 是关闭时快照列，必须保留");
            } else {
                assertEquals(0, columns, qualified + " 是豁免表，不应有 game_second");
            }
        }
    }

    @Test
    @DisplayName("目录库：与世界库同名表列集一致（共用实体映射，少一列就是运行期 Column not found）")
    void registryMirrorsStayIsomorphic() {
        R5Baseline.migrateRegistry(DB);
        String worldIn = R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS);
        String registryIn = R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS);

        java.util.Set<String> worldWithSeconds = new java.util.HashSet<>(R5Baseline.rows(url(),
                "select distinct lower(table_schema) || '.' || lower(table_name) from information_schema.columns "
                        + "where lower(table_schema) in (" + worldIn + ") and lower(column_name) = 'game_second'"));
        java.util.Set<String> registryWithSeconds = new java.util.HashSet<>(R5Baseline.rows(
                R5Baseline.registryUrl(DB),
                "select distinct lower(table_schema) || '.' || lower(table_name) from information_schema.columns "
                        + "where lower(table_schema) in (" + registryIn + ") and lower(column_name) = 'game_second'"));

        java.util.Set<String> worldTables = new java.util.HashSet<>(R5Baseline.rows(url(),
                "select lower(table_schema) || '.' || lower(table_name) from information_schema.tables "
                        + "where lower(table_schema) in (" + worldIn + ") and lower(table_name) not like 'flyway%'"));
        java.util.Set<String> mismatch = new java.util.TreeSet<>();
        for (String table : R5Baseline.rows(R5Baseline.registryUrl(DB),
                "select lower(table_schema) || '.' || lower(table_name) from information_schema.tables "
                        + "where lower(table_schema) in (" + registryIn + ") and lower(table_name) not like 'flyway%'")) {
            // Catalog-only tables are not mirrors of a world table, so there is nothing to keep in sync.
            if (!worldTables.contains(table)) {
                continue;
            }
            boolean inWorld = worldWithSeconds.contains(table);
            boolean inRegistry = registryWithSeconds.contains(table);
            if (inWorld != inRegistry) {
                mismatch.add(table + "（世界库=" + (inWorld ? "有" : "无") + "，目录库=" + (inRegistry ? "有" : "无") + "）");
            }
        }
        assertTrue(mismatch.isEmpty(), "目录库镜像表与世界库列集不一致（同一套实体映射会读不到列）：" + mismatch);
    }
}
