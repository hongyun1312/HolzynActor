package com.holzyn.actor.app.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over identity convergence: one main table, an identity code covering every character reference column, and
 * no remaining generic reference columns.
 *
 * The old structure referred to the same person in four different ways depending on the table, and every new table
 * meant guessing again which form to use. The convergence rule is to call the column identity code everywhere and
 * to prefix it when the role matters, leaving the reference suffix only on a short allow list. This guard exists so
 * that the name guessing does not come back.
 *
 * The character identifier columns are neither renamed nor retyped in this round, since switching to a numeric
 * identity column with a foreign key comes later, so they are registered here as a pending list: a change in their
 * count means someone started switching, and this guard and the design document must then be updated together
 * instead of drifting silently.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IdentityUniquenessTest {

    private static final String DB = "r5_identity";

    /** Total number of identity code columns after the convergence: 42 plain ones plus 18 role prefixed ones. */
    private static final long EXPECTED_IDENTITY_CODES = 60;

    /** Columns allowed to keep the reference suffix, which are not character references. */
    private static final List<String> ALLOWED_REFS = List.of(
            "provenance_ref", "aggregate_ref", "source_ref", "place_ref", "owner_home_ref", "facility_ref",
            "external_ref");

    /** Pending switch: the character identifier column, deferred and later replaced by a numeric identity column with a foreign key. */
    private static final long PENDING_CHARACTER_ID_COLUMNS = 17;

    private static String url() {
        return R5Baseline.worldUrl(DB);
    }

    @BeforeAll
    void migrate() {
        R5Baseline.migrateWorld(DB);
    }

    @Test
    @DisplayName("唯一身份主表：act.identity 存在，且 (world_id, code) 唯一、kind 有取值约束")
    void identityMasterTable() {
        assertEquals(1, R5Baseline.scalar(url(), "select count(*) from information_schema.tables "
                + "where lower(table_schema) = 'act' and lower(table_name) = 'identity'"),
                "act.identity 是身份主表，必须存在且只有一张");

        List<String> columns = R5Baseline.rows(url(), "select lower(column_name) "
                + "from information_schema.columns where lower(table_schema) = 'act' and lower(table_name) = 'identity' "
                + "order by ordinal_position");
        assertTrue(columns.containsAll(List.of("id", "world_id", "kind", "code", "display_name",
                        "game_second", "created_at", "updated_at", "row_version")),
                "act.identity 的标准列不齐：" + columns);

        assertTrue(R5Baseline.scalar(url(), "select count(*) from information_schema.columns "
                        + "where lower(table_schema) = 'act' and lower(table_name) = 'identity' "
                        + "and lower(column_name) = 'code' and is_nullable = 'NO'") == 1,
                "code 是身份编码本体，不能为空");

        // Unique constraints are read from the table constraints view, because H2 renames the index behind a
        // constraint and the index view shows the generated name instead.
        assertTrue(R5Baseline.scalar(url(), "select count(*) from information_schema.table_constraints "
                        + "where lower(table_schema) = 'act' and lower(table_name) = 'identity' "
                        + "and lower(constraint_name) = 'uk_identity_world_code' "
                        + "and constraint_type = 'UNIQUE'") == 1,
                "缺 (world_id, code) 唯一约束——两个角色拿到同一个编码就是这么发生的");

        assertTrue(R5Baseline.scalar(url(), "select count(*) from information_schema.table_constraints "
                        + "where lower(table_schema) = 'act' and lower(table_name) = 'identity' "
                        + "and lower(constraint_name) = 'ck_identity_kind'") == 1,
                "缺 kind 取值约束（PLAYER/NPC/AGENT/CROWD）");
    }

    @Test
    @DisplayName("identity_code 覆盖：72 列，且没有残留的身份语义 *_ref 列")
    void identityCodeCoversRoleReferences() {
        List<String> codes = R5Baseline.rows(url(), "select table_schema || '.' || table_name || '.' || column_name "
                + "from information_schema.columns where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and lower(column_name) like '%identity\\_code' escape '\\'");
        assertEquals(EXPECTED_IDENTITY_CODES, codes.size(),
                "身份编码列数变了：新增角色引用列必须走 identity_code 口径");

        List<String> strayRefs = new java.util.ArrayList<>();
        for (String column : R5Baseline.rows(url(), "select distinct lower(column_name) "
                + "from information_schema.columns where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and lower(column_name) like '%\\_ref' escape '\\'")) {
            if (!ALLOWED_REFS.contains(column)) {
                strayRefs.add(column);
            }
        }
        assertTrue(strayRefs.isEmpty(), "以下 *_ref 列不在白名单，说明又出现了第二套身份写法："
                + new TreeSet<>(strayRefs));
    }

    @Test
    @DisplayName("待切清单：character_id 仍是 17 列 bigint（切列必须同批改本守卫与施工图）")
    void pendingCharacterIdColumns() {
        assertEquals(PENDING_CHARACTER_ID_COLUMNS, R5Baseline.scalar(url(),
                "select count(*) from information_schema.columns where lower(table_schema) in ("
                        + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                        + "and lower(column_name) = 'character_id' and data_type = 'BIGINT'"),
                "character_id 列数变了：若这是 identity_id 切列的产物，请同批更新施工图 §4.3 D3 与本守卫");
    }

    @Test
    @DisplayName("没有第二张身份主表（旧 actor_identity / npc 表不得复活）")
    void noCompetingIdentityTable() {
        List<String> tables = R5Baseline.rows(url(), "select table_schema || '.' || table_name "
                + "from information_schema.tables where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and lower(table_name) like '%identity%'");
        assertEquals(List.of("act.identity"), tables.stream().sorted().toList(),
                "身份主表只允许 act.identity 一张");
    }
}
