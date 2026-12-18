/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.app.smoke;

import com.holzyn.actor.domain.item.wear.WearProperties;
import com.holzyn.actor.domain.combat.model.CombatRequest;
import com.holzyn.actor.domain.combat.model.CombatResult;
import com.holzyn.actor.domain.combat.service.CombatService;
import com.holzyn.actor.shared.dto.item.EquipmentView;
import com.holzyn.actor.domain.equip.service.EquipmentService;
import com.holzyn.actor.domain.item.config.ItemDbProviderCondition;
import com.holzyn.actor.shared.dto.item.DurabilityChange;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.domain.world.adjudicate.model.EffectOp;
import com.holzyn.actor.domain.world.effect.model.EffectContext;
import com.holzyn.actor.domain.world.effect.model.EffectReport;
import com.holzyn.actor.domain.world.effect.model.EffectResult;
import com.holzyn.actor.domain.world.effect.model.EffectOps;
import com.holzyn.actor.domain.world.effect.service.EffectApplier;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.world.WorldFactPort;
import com.holzyn.actor.domain.worldstore.WorldContext;
import com.holzyn.actor.domain.worldstore.WorldLifecycleService;
import com.holzyn.actor.domain.worldstore.WorldRegistryService;
import com.holzyn.actor.domain.worldstore.WorldSummaryVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * I4 smoke test against a real database, enabled only by the i4-smoke profile.
 *
 * It verifies what only a real database can prove: durability layering through unique indexes that include durability,
 * wear, breaking, and repair, decay driven by decay_hours, equipment rows and the equip:* facts, the whole strike chain
 * of damage, wear, and drawing the weapon, and idempotent replay at the effect layer, all under a real H2 file database
 * and real Flyway. Unique indexes, seeded migrations, the fact ledger, and transaction boundaries all need a real
 * database.
 *
 * Safety boundary: it runs only on the copy named by HOLOZYN_ACTOR_DATA_DIR, conventionally tmp/i4-smoke/data, and
 * never touches a real save. Evidence is written to target/assertion-baseline/i4/smoke-<ts>.json.
 *
 * To enable it, run mvn spring-boot:run -Dspring-boot.run.profiles=i4-smoke with HOLOZYN_ACTOR_DATA_DIR pointing at
 * that copy, HOLOZYN_ACTOR_ITEM_ENABLED=true, HOLOZYN_ACTOR_WEAR_ENABLED=true, and
 * HOLOZYN_ACTOR_SERVER_PORT=18085.
 */
@Slf4j
@Component
@Profile("i4-smoke")
@Order(Ordered.LOWEST_PRECEDENCE)
@Conditional(ItemDbProviderCondition.class)
public class WearSmokeRunner implements ApplicationRunner {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Virtual starting point for the smoke run, kept far from the real clock so that its timeline never mixes with a real save. */
    private static final long GS = 300_000L;

    /** Number of game seconds in one hour. */
    private static final long HOUR = 3600L;

    private final WorldRegistryService registry;

    private final WorldLifecycleService lifecycle;

    /** Single inventory write entry point, used to stock items and to settle decay. */
    private final InventoryService inventory;

    /** Production goes through the port, which effects and adjudication read. */
    private final InventoryPort port;

    /** Single equipment write entry point. */
    private final EquipmentService equipment;

    /** Combat resolution. */
    private final CombatService combat;

    /** Single effect entry point, used to verify that combat.strike really lands and that replay is idempotent. */
    private final EffectApplier effectApplier;

    private final WearProperties wearProperties;

    private final WorldFactPort factQuery;

    private final JdbcTemplate jdbc;

    /**
     * Creates the runner with the world index, the lifecycle open and close entry point, the inventory writer, the
     * inventory port, the equipment writer, combat resolution, the effect entry point, the wear configuration whose
     * switch is asserted to be effective, the fact query used for the equipment fact assertion, and the routed
     * JdbcTemplate.
     */
    public WearSmokeRunner(WorldRegistryService registry, WorldLifecycleService lifecycle,
                           InventoryService inventory, InventoryPort port, EquipmentService equipment,
                           CombatService combat, EffectApplier effectApplier,
                           WearProperties wearProperties, WorldFactPort factQuery, JdbcTemplate jdbc) {
        this.registry = registry;
        this.lifecycle = lifecycle;
        this.inventory = inventory;
        this.port = port;
        this.equipment = equipment;
        this.combat = combat;
        this.effectApplier = effectApplier;
        this.wearProperties = wearProperties;
        this.factQuery = factQuery;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        long worldId = resolveWorldId();
        log.info("[I4-SMOKE] 开始：worldId={}", worldId);
        WorldLifecycleService.OpenOutcome opened = lifecycle.open(worldId);
        log.info("[I4-SMOKE] 世界已打开：uid={} newlyOpened={} 耗时={}ms",
                opened.worldUid(), opened.newlyOpened(), opened.elapsedMs());
        try {
            Map<String, Object> report = WorldContext.callAsWorld(() -> runScenarios(worldId, opened.worldUid()));
            writeReport(report);
        } finally {
            try {
                WorldLifecycleService.CloseOutcome closed = lifecycle.close(worldId);
                log.info("[I4-SMOKE] 世界已关闭：uid={} 耗时={}ms", closed.worldUid(), closed.elapsedMs());
            } catch (RuntimeException e) {
                log.warn("[I4-SMOKE] 关闭世界失败（不影响证据）：{}", e.toString());
            }
        }
    }

    // ==================== Scenarios ====================

    private Map<String, Object> runScenarios(long worldId, String worldUid) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, location from act.profile where project_id = ? and deleted = false "
                        + "order by importance desc, id asc limit 3", worldId);
        if (rows.size() < 2) {
            throw new IllegalStateException("I4 冒烟需要至少 2 个角色，实际 " + rows.size()
                    + "（世界 " + worldUid + "）");
        }
        String smith = "npc:" + ((Number) rows.get(0).get("id")).longValue();
        String other = "npc:" + ((Number) rows.get(1).get("id")).longValue();
        String place = rows.get(0).get("location") == null ? null
                : String.valueOf(rows.get(0).get("location"));

        List<Map<String, Object>> locations = jdbc.queryForList(
                "select id, name from wld.world_location where project_id = ? order by id asc limit 1", worldId);
        String locationName = locations.isEmpty() ? place : String.valueOf(locations.get(0).get("name"));

        List<Map<String, Object>> steps = new ArrayList<>();

        // 1. Migrations and catalog: V215 created the equipment table and upgraded the knife and the bread into real
        // definitions.
        steps.add(check("V215 迁移已应用", 1,
                count("select count(*) from flyway_schema_history where version = '215' and success = true")));
        steps.add(check("装备表存在", 1,
                count("select count(*) from information_schema.tables "
                        + "where upper(table_schema)='ECO' and lower(table_name)='eco.item_equipment'")));
        steps.add(check("全局定义：柴刀=weapon/hand", "weapon/hand", defTraits(worldId, "柴刀")));
        steps.add(check("全局定义：面包=food/72h", "food/72", defTraits(worldId, "面包")));
        steps.add(check("耐久列已收紧为 not null", "NO",
                columnNullable("ITEM_STACK", "DURABILITY")));

        // 2. Stock: two knives for the smith at the same state layer, and three loaves of bread for the other
        // character.
        inventory.add(worldId, "柴刀", 2, smith, "initial", null, GS, "i4:seed:knife");
        inventory.add(worldId, "面包", 3, other, "initial", null, GS, "i4:seed:bread");
        steps.add(check("备料：柴刀 2 把", 2, port.quantityOf(worldId, smith, "柴刀")));
        steps.add(check("备料：面包 3 个", 3, port.quantityOf(worldId, other, "面包")));
        steps.add(check("新刀耐久 100", 100, maxDurability(worldId, smith, "柴刀")));

        // 3. Wear: only one knife is worn, so the layer splits into 100 and 98 while the total stays the same.
        DurabilityChange worn = port.wear(worldId, smith, "柴刀", 2, null, GS + 10, "i4:wear:1");
        steps.add(check("磨损前耐久 100", 100, worn.before()));
        steps.add(check("磨损后耐久 98", 98, worn.after()));
        steps.add(check("磨损没有打断", false, worn.broke()));
        steps.add(check("总数仍是 2（只磨一件）", 2, port.quantityOf(worldId, smith, "柴刀")));
        steps.add(check("库里出现 2 个状态层", 2, stackLayers(worldId, smith, "柴刀")));
        steps.add(check("最低耐久 98", 98, minDurability(worldId, smith, "柴刀")));
        steps.add(check("磨损账本记 0 差额", 1,
                count("select count(*) from eco.item_ledger where project_id = ? "
                        + "and idempotency_key = 'i4:wear:1' and qty_delta = 0 and reason = 'wear'", worldId)));

        // 4. Wear until it breaks: the freshest knife at 100 is broken and the total falls from two to one.
        DurabilityChange broke = port.wear(worldId, smith, "柴刀", 200, null, GS + 20, "i4:wear:2");
        steps.add(check("打断前耐久 100", 100, broke.before()));
        steps.add(check("打断后耐久 0", 0, broke.after()));
        steps.add(check("判定为打断", true, broke.broke()));
        steps.add(check("断掉一把后剩 1", 1, port.quantityOf(worldId, smith, "柴刀")));
        steps.add(check("断裂账本记 -1", 1,
                count("select count(*) from eco.item_ledger where project_id = ? "
                        + "and idempotency_key = 'i4:wear:2' and qty_delta = -1 and reason = 'break'", worldId)));

        // 5. Wear idempotency: replaying the same key deducts no further durability.
        DurabilityChange replay = port.wear(worldId, smith, "柴刀", 2, null, GS + 30, "i4:wear:1");
        steps.add(check("重放被识别", true, replay.replayed()));
        steps.add(check("重放后耐久不变（仍 98）", 98, maxDurability(worldId, smith, "柴刀")));

        // 6. Equipping: taking the knife produces one equipment row and one equip:* fact.
        EquipmentView equipped = equipment.equip(worldId, smith, "hand", "柴刀", GS + 40);
        steps.add(check("装备槽位 hand", "hand", equipped.slot()));
        steps.add(check("装备成色 98", 98, equipped.condition()));
        steps.add(check("装备行 1 条", 1,
                count("select count(*) from eco.item_equipment where project_id = ? and holder_identity_code = ?",
                        worldId, smith)));
        WorldFactView equipFact = factQuery.byKey(worldId, EquipmentService.FACT_KEY_PREFIX + smith);
        steps.add(check("equip 事实已落", true, equipFact != null));
        steps.add(check("事实里写着手上是柴刀", true, equipFact != null && equipFact.getAttributesJson() != null
                && equipFact.getAttributesJson().contains("\"hand\":\"柴刀\"")));
        steps.add(check("装备事实类型 equip", "equip",
                equipFact == null ? "-" : equipFact.getFactType()));

        // 7. Re-equipping: a slot keeps a single row, which the unique index enforces.
        equipment.equip(worldId, smith, "hand", "柴刀", GS + 50);
        steps.add(check("同槽位仍只有 1 行", 1,
                count("select count(*) from eco.item_equipment where project_id = ? and holder_identity_code = ?",
                        worldId, smith)));

        // 8. Repair: durability goes from 98 to 100, which is the cap, and the ledger records a repair.
        DurabilityChange fixed = port.restore(worldId, smith, "柴刀", 25, null, GS + 60, "i4:fix:1");
        steps.add(check("修复前 98", 98, fixed.before()));
        steps.add(check("修复后 100（封顶）", 100, fixed.after()));
        steps.add(check("修复账本 reason=repair", 1,
                count("select count(*) from eco.item_ledger where project_id = ? "
                        + "and idempotency_key = 'i4:fix:1' and reason = 'repair'", worldId)));

        // 9. Decay: three loaves lose half their quality after 36 hours and disappear once spoiled after 72 hours.
        InventoryService.DecayReport half = inventory.decayTick(worldId, GS + 36 * HOUR);
        steps.add(check("腐坏 36 小时：有降质层", true, half.movedLayers() >= 1));
        steps.add(check("面包品质掉到 50", 50, qualityOf(worldId, other, "面包")));
        InventoryService.DecayReport gone = inventory.decayTick(worldId, GS + 72 * HOUR);
        steps.add(check("腐坏 72 小时：有烂透层", true, gone.spoiledLayers() >= 1));
        steps.add(check("面包已消失", 0, port.quantityOf(worldId, other, "面包")));
        steps.add(check("腐坏账本 reason=decay", true,
                count("select count(*) from eco.item_ledger where project_id = ? "
                        + "and reason = 'decay' and qty_delta < 0", worldId) >= 1));

        // 10. One strike through the real effect path: both characters are first placed together, because the strike
        // only lands when they share a location and the save cannot be assumed to have them there.
        long otherId = ((Number) rows.get(1).get("id")).longValue();
        String here = locationName == null || locationName.isBlank() ? "冒烟测试地" : locationName;
        String far = "城外（冒烟摆位）";
        jdbc.update("update act.profile set location = ? where id in (?, ?)", here,
                ((Number) rows.get(0).get("id")).longValue(), otherId);
        int healthBefore = healthOf(worldId, other);

        ObjectNode strike = MAPPER.createObjectNode();
        strike.put("attacker", smith);
        strike.put("target", other);
        EffectContext strikeCtx = new EffectContext(worldId, null, "i4-smoke", smith, null, here, GS + 100);

        // 10-1. Distance gate: moving the target away makes the strike miss and the health stays the same, which is
        // the "within one tile" rule of R-ATTACK-01.
        jdbc.update("update act.profile set location = ? where id = ?", far, otherId);
        EffectReport tooFar = effectApplier.applyWithReport(
                List.of(new EffectOp(EffectOps.COMBAT_STRIKE, strike, "i4:strike:far")), strikeCtx);
        steps.add(check("效果落地 applied（距离门控）", EffectResult.APPLIED,
                tooFar.results().get(0).status()));
        steps.add(check("不在跟前打不着（血量未变）", healthBefore, healthOf(worldId, other)));

        // 10-2. Move the target back and strike for real: damage, weapon wear, and drawing the weapon.
        jdbc.update("update act.profile set location = ? where id = ?", here, otherId);
        EffectReport report = effectApplier.applyWithReport(
                List.of(new EffectOp(EffectOps.COMBAT_STRIKE, strike, "i4:strike:1")), strikeCtx);
        steps.add(check("效果落地 applied", EffectResult.APPLIED, report.results().get(0).status()));
        int healthAfter = healthOf(worldId, other);
        steps.add(check("目标掉血了", true, healthAfter < healthBefore));
        steps.add(check("掉血量 = 基准 8（满成色）", 8, healthBefore - healthAfter));
        steps.add(check("武器被磨了（100→98）", 98, maxDurability(worldId, smith, "柴刀")));
        // Memory may land in L2 (mnd.memory) or first in L1 (mnd.memory_working), so both are counted.
        int memoryRows = count("select count(*) from mnd.memory where project_id = ? "
                + "and identity_code = ? and content like '%砍伤%'", worldId, other)
                + count("select count(*) from mnd.memory_working where project_id = ? "
                + "and identity_code = ? and content like '%砍伤%'", worldId, other);
        steps.add(check("被打的人记住了", true, memoryRows >= 1));

        // 11. Strike idempotency: replaying the same key takes no further health.
        effectApplier.applyWithReport(
                List.of(new EffectOp(EffectOps.COMBAT_STRIKE, strike, "i4:strike:1")), strikeCtx);
        steps.add(check("重放后血量不变", healthAfter, healthOf(worldId, other)));

        // 12. Database-level invariants.
        steps.add(check("全库无负库存", 0,
                count("select count(*) from eco.item_stack where project_id = ? and quantity < 0", worldId)));
        steps.add(check("耐久都在 0..100", 0,
                count("select count(*) from eco.item_stack where project_id = ? "
                        + "and (durability < 0 or durability > 100)", worldId)));
        steps.add(check("没有悬空装备行（物品还在）", 0,
                count("select count(*) from eco.item_equipment e where e.project_id = ? "
                        + "and not exists (select 1 from eco.item_stack s where s.project_id = e.project_id "
                        + "and s.holder_identity_code = e.holder_identity_code and s.item_key = e.item_key and s.quantity > 0)", worldId)));

        long passed = steps.stream().filter(s -> Boolean.TRUE.equals(s.get("pass"))).count();
        long failed = steps.size() - passed;
        log.info("[I4-SMOKE] 场景完成：{} 通过 / {} 失败", passed, failed);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ts", LocalDateTime.now().toString());
        result.put("worldId", worldId);
        result.put("worldUid", worldUid);
        result.put("smith", smith);
        result.put("other", other);
        result.put("location", locationName);
        result.put("wearEnabled", wearProperties.isEnabled());
        result.put("passed", passed);
        result.put("failed", failed);
        result.put("steps", steps);
        return result;
    }

    // ==================== Helpers ====================

    /** The two key traits of an item definition, namely its category with its equipment slot or its decay hours. */
    private String defTraits(long worldId, String itemKey) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select category, equip_slot, decay_hours from eco.item_def "
                        + "where project_id = 0 and item_key = ?", itemKey);
        if (rows.isEmpty()) {
            return "-";
        }
        Map<String, Object> row = rows.get(0);
        Object decay = row.get("decay_hours");
        return row.get("category") + "/" + (decay != null ? decay : row.get("equip_slot"));
    }

    /** The nullable marker of a column, which is YES or NO. */
    private String columnNullable(String table, String column) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select is_nullable from information_schema.columns "
                        + "where upper(table_schema)='ECO' and upper(table_name) = ? and upper(column_name) = ?",
                table, column);
        return rows.isEmpty() ? "-" : String.valueOf(rows.get(0).get("is_nullable"));
    }

    private int maxDurability(long worldId, String holder, String itemKey) {
        Integer value = jdbc.queryForObject(
                "select coalesce(max(durability), -1) from eco.item_stack "
                        + "where project_id = ? and holder_identity_code = ? and item_key = ?",
                Integer.class, worldId, holder, itemKey);
        return value == null ? -1 : value;
    }

    private int minDurability(long worldId, String holder, String itemKey) {
        Integer value = jdbc.queryForObject(
                "select coalesce(min(durability), -1) from eco.item_stack "
                        + "where project_id = ? and holder_identity_code = ? and item_key = ?",
                Integer.class, worldId, holder, itemKey);
        return value == null ? -1 : value;
    }

    private int qualityOf(long worldId, String holder, String itemKey) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select quality from eco.item_stack where project_id = ? and holder_identity_code = ? "
                        + "and item_key = ? order by quality asc", worldId, holder, itemKey);
        return rows.isEmpty() ? -1 : ((Number) rows.get(0).get("quality")).intValue();
    }

    private int stackLayers(long worldId, String holder, String itemKey) {
        return count("select count(*) from eco.item_stack where project_id = ? "
                + "and holder_identity_code = ? and item_key = ?", worldId, holder, itemKey);
    }

    private int healthOf(long worldId, String npcRef) {
        // The state table is act.state for the ActorNpcState entity, not actor_npc_state
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select health from act.state where project_id = ? and identity_code = ?", worldId, npcRef);
        return rows.isEmpty() || rows.get(0).get("health") == null
                ? -1 : ((Number) rows.get(0).get("health")).intValue();
    }

    /**
     * Runs a counting query. Callers supply the arguments in placeholder order, because this method deliberately does
     * not inject projectId: injecting it would add a surplus argument to queries without placeholders and H2 would
     * then fail with an illegal parameterIndex.
     */
    private Integer count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private static Map<String, Object> check(String name, Object expected, Object actual) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("name", name);
        step.put("expected", expected);
        step.put("actual", actual);
        step.put("pass", expected == null ? actual == null : expected.equals(actual));
        if (!Boolean.TRUE.equals(step.get("pass"))) {
            log.error("[I4-SMOKE] 断言失败：{} 期望={} 实际={}", name, expected, actual);
        }
        return step;
    }

    private long resolveWorldId() {
        String forced = System.getenv("HOLOZYN_I4_SMOKE_WORLD_ID");
        if (forced != null && !forced.isBlank()) {
            return Long.parseLong(forced.trim());
        }
        List<WorldSummaryVO> worlds = registry.list().stream()
                .filter(w -> w.mountable() || w.mounted())
                .toList();
        if (worlds.isEmpty()) {
            throw new IllegalStateException("没有可打开的世界（mountable/mounted 均为空）");
        }
        if (worlds.size() > 1) {
            log.warn("[I4-SMOKE] 有 {} 个可打开世界，默认取第一个；可用 HOLOZYN_I4_SMOKE_WORLD_ID 指定",
                    worlds.size());
        }
        return worlds.get(0).id();
    }

    private static void writeReport(Map<String, Object> report) {
        try {
            Path dir = Path.of("target", "assertion-baseline", "i4");
            Files.createDirectories(dir);
            Path file = dir.resolve("smoke-" + LocalDateTime.now().format(TS) + ".json");
            Files.writeString(file, MAPPER.writeValueAsString(report), StandardCharsets.UTF_8);
            log.info("[I4-SMOKE] 证据已写入：{}", file.toAbsolutePath());
        } catch (Exception e) {
            log.error("[I4-SMOKE] 写证据失败：{}", e.toString());
        }
    }
}
