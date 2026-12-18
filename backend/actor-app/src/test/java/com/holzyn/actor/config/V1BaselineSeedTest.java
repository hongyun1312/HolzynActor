package com.holzyn.actor.app.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over the global item catalog that the V1 world baseline seeds.
 *
 * Items, markets and crafting resolve "this project first, then the global catalog". Without the global
 * rows the runtime can only lazily create placeholders (material, price 0, no equipment slot), and a market
 * then trades at zero while no item can be equipped. The rows are part of the baseline, so they must exist in a
 * database built from scratch.
 */
class V1BaselineSeedTest {

    private static final String DB = "v1_seed";

    private static String url() {
        return R5Baseline.worldUrl(DB);
    }

    @BeforeAll
    static void migrate() {
        R5Baseline.migrateWorld(DB);
    }

    @Test
    @DisplayName("新库即带 25 条全局物品（project_id=0）与 6 条全局配方")
    void globalCatalogIsSeeded() {
        assertEquals(25, R5Baseline.scalar(url(),
                "select count(*) from eco.item_def where project_id = 0"), "全局物品目录条数不对");
        assertEquals(6, R5Baseline.scalar(url(),
                "select count(*) from eco.item_recipe where project_id = 0"), "全局配方条数不对");
    }

    @Test
    @DisplayName("种子内容可用：铜钱可堆叠、粗布衣带装备槽、面包有保质期、配方指向真实物品")
    void seedRowsCarryRealValues() {
        assertEquals(1, R5Baseline.scalar(url(),
                "select count(*) from eco.item_def where project_id = 0 and item_key = 'coin' and stack_max = 9999"
                        + " and equip_slot is null"), "铜钱的行内容不对");
        assertEquals(1, R5Baseline.scalar(url(),
                "select count(*) from eco.item_def where project_id = 0 and item_key = '粗布衣'"
                        + " and equip_slot = 'body'"), "粗布衣缺少装备槽");
        assertEquals(1, R5Baseline.scalar(url(),
                "select count(*) from eco.item_def where project_id = 0 and item_key = '面包' and decay_hours = 48"),
                "面包缺少保质期");
        assertTrue(R5Baseline.rows(url(), "select r.recipe_key from eco.item_recipe r"
                        + " where r.project_id = 0 and not exists (select 1 from eco.item_def d"
                        + " where d.project_id = 0 and d.item_key = r.output_item_key)").isEmpty(),
                "配方产出的物品不在全局目录里");
    }
}
