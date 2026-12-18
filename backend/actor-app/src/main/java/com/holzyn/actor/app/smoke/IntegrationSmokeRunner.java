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

import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.shared.dto.item.EquipmentView;
import com.holzyn.actor.domain.equip.service.EquipmentService;
import com.holzyn.actor.domain.item.config.ItemProperties;
import com.holzyn.actor.domain.item.api.ItemController;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.domain.item.provision.service.ItemProvisionService;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.domain.item.wear.WearProperties;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.world.adjudicate.model.ActionVerdict;
import com.holzyn.actor.domain.world.adjudicate.model.AdjudicationContext;
import com.holzyn.actor.domain.world.adjudicate.model.EffectOp;
import com.holzyn.actor.domain.world.adjudicate.model.IntentKind;
import com.holzyn.actor.domain.world.adjudicate.model.Verdict;
import com.holzyn.actor.domain.world.adjudicate.service.DefaultActionAdjudicator;
import com.holzyn.actor.domain.world.dialog.model.DialogClaim;
import com.holzyn.actor.domain.world.dialog.service.DialogDigestService;
import com.holzyn.actor.domain.world.effect.model.EffectContext;
import com.holzyn.actor.domain.world.effect.model.EffectReport;
import com.holzyn.actor.domain.world.effect.model.EffectResult;
import com.holzyn.actor.domain.world.effect.service.EffectApplier;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.world.WorldFactPort;
import com.holzyn.actor.domain.worldstore.WorldContext;
import com.holzyn.actor.domain.worldstore.WorldLifecycleService;
import com.holzyn.actor.domain.worldstore.WorldRegistryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
 * M by I integration smoke test against a real database, enabled only by the i4i-smoke profile.
 *
 * It verifies the closed loops that only a real database can prove:
 *
 * 1. The opening supply really lands in the holder stacks, through the V216 definitions, the idempotency key, and
 *    dressing.
 * 2. The perception section really reads the carried items, so the carried items block appears in the decision
 *    prompt.
 * 3. Eating really consumes the item from the inventory, from R-REST-01 through inventory.consume to the reduced
 *    quantity.
 * 4. Taking stock really rewrites the stock:* facts, so the remaining quantity that others read changes with it.
 * 5. Worn armour really reduces damage, as armorAbsorbed of combat.strike reports.
 * 6. A gift offered in dialogue really transfers the item, from the GIFT claim through inventory.transfer.
 * 7. The read-only API really returns the inventory and the equipment, through ItemController.
 *
 * Safety boundary: it runs only on the copy named by HOLOZYN_ACTOR_DATA_DIR, conventionally tmp/i4i-smoke/data, and
 * never touches a real save. Evidence is written to target/assertion-baseline/i4i/smoke-<ts>.json.
 */
@Slf4j
@Component
@Order(2)
@ConditionalOnProperty(name = "holzyn.actor.i4i-smoke.enabled", havingValue = "true")
public class IntegrationSmokeRunner implements ApplicationRunner {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Virtual starting point for the smoke run, kept far from the real clock so that it never mixes with a real save timeline. */
    private static final long GS = 500_000L;

    private final WorldRegistryService registry;

    private final WorldLifecycleService lifecycle;

    private final InventoryService inventory;

    private final InventoryPort port;

    private final EquipmentService equipment;

    private final EffectApplier effectApplier;

    /** Combat resolution, because the armour assertion reads CombatResult. */
    private final com.holzyn.actor.domain.combat.service.CombatService combat;

    private final WorldFactPort factQuery;

    private final ItemProvisionService provisionService;

    private final PerceptionService perceptionService;

    private final DefaultActionAdjudicator adjudicator;

    private final DialogDigestService digestService;

    private final ItemController itemController;

    private final ActorCharacterRepository characterRepository;

    private final ItemProperties itemProperties;

    private final WearProperties wearProperties;

    private final JdbcTemplate jdbc;

    /**
     * Creates the runner. Constructor injection is allowed here because the smoke runner is a new class.
     *
     * The dependencies cover the world index and lifecycle, the inventory writer and its port, the equipment writer,
     * the effect entry point, the fact query, the opening supply, perception assembly, rule adjudication, dialogue
     * extraction that lands gifts, the read-only item API, the character repository, the item and wear configuration,
     * and the routed datasource.
     */
    public IntegrationSmokeRunner(WorldRegistryService registry, WorldLifecycleService lifecycle,
                                  InventoryService inventory, InventoryPort port, EquipmentService equipment,
                                  EffectApplier effectApplier,
                                  com.holzyn.actor.domain.combat.service.CombatService combat,
                                  WorldFactPort factQuery,
                                  ItemProvisionService provisionService, PerceptionService perceptionService,
                                  DefaultActionAdjudicator adjudicator, DialogDigestService digestService,
                                  ItemController itemController, ActorCharacterRepository characterRepository,
                                  ItemProperties itemProperties, WearProperties wearProperties,
                                  JdbcTemplate jdbc) {
        this.registry = registry;
        this.lifecycle = lifecycle;
        this.inventory = inventory;
        this.port = port;
        this.equipment = equipment;
        this.effectApplier = effectApplier;
        this.combat = combat;
        this.factQuery = factQuery;
        this.provisionService = provisionService;
        this.perceptionService = perceptionService;
        this.adjudicator = adjudicator;
        this.digestService = digestService;
        this.itemController = itemController;
        this.characterRepository = characterRepository;
        this.itemProperties = itemProperties;
        this.wearProperties = wearProperties;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        long worldId = resolveWorldId();
        log.info("[I4I-SMOKE] 开始：worldId={}", worldId);
        WorldLifecycleService.OpenOutcome opened = lifecycle.open(worldId);
        log.info("[I4I-SMOKE] 世界已打开：uid={} newlyOpened={} 耗时={}ms",
                opened.worldUid(), opened.newlyOpened(), opened.elapsedMs());
        try {
            Map<String, Object> report = WorldContext.callAsWorld(() -> runScenarios(worldId, opened.worldUid()));
            writeReport(report);
        } finally {
            try {
                lifecycle.close(worldId);
            } catch (RuntimeException e) {
                log.warn("[I4I-SMOKE] 关闭世界失败（不影响证据）：{}", e.toString());
            }
        }
    }

    // ==================== Scenarios ====================

    private Map<String, Object> runScenarios(long worldId, String worldUid) {
        List<Map<String, Object>> steps = new ArrayList<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, location from act.profile where project_id = ? and deleted = false "
                        + "order by importance desc, id asc limit 3", worldId);
        if (rows.size() < 2) {
            throw new IllegalStateException("I4I 冒烟需要至少 2 个角色，实际 " + rows.size());
        }
        String smith = "npc:" + ((Number) rows.get(0).get("id")).longValue();
        String other = "npc:" + ((Number) rows.get(1).get("id")).longValue();
        String smithPlace = rows.get(0).get("location") == null ? null
                : String.valueOf(rows.get(0).get("location"));

        // 1. Migrations and definitions: V216 registers the keys the supply needs as proper definitions.
        steps.add(check("V216 迁移已应用", 1,
                count("select count(*) from flyway_schema_history where version = '216' and success = true")));
        steps.add(check("全局定义：coin=currency", "currency",
                defCategory(worldId, "coin")));
        steps.add(check("全局定义：水=drink", "drink", defCategory(worldId, "水")));
        steps.add(check("全局定义：铁锤=weapon", "weapon", defCategory(worldId, "铁锤")));

        // 2. Opening supply: it already ran when the world was opened, and running it again proves idempotency.
        int stacksAfterOpen = count("select count(*) from eco.item_stack where project_id = ?", worldId);
        steps.add(check("开世界后已有持有栈（供给生效）", true, stacksAfterOpen > 0));
        ItemProvisionService.ProvisionReport again = provisionService.provision(worldId, GS);
        int stacksAfterAgain = count("select count(*) from eco.item_stack where project_id = ?", worldId);
        steps.add(check("供给幂等：重跑不新增持有栈", stacksAfterAgain, stacksAfterOpen));

        List<ItemView> smithItems = port.list(worldId, smith);
        steps.add(check("铁匠有随身物品", true, !smithItems.isEmpty()));
        steps.add(check("铁匠穿着粗布衣（body 槽）", true,
                equipment.equipmentOf(worldId, smith).stream()
                        .anyMatch(e -> "body".equalsIgnoreCase(e.slot()))));
        int shops = count("select count(distinct holder_identity_code) from eco.item_stack "
                + "where project_id = ? and holder_identity_code like 'loc:%'", worldId);
        steps.add(check("至少一个货架有货", true, shops > 0));
        steps.add(check("供给账本 reason=spawn", true,
                count("select count(*) from eco.item_ledger where project_id = ? and reason = 'spawn'", worldId) > 0));

        // 3. Perception: the decision prompt really reads the carried items.
        String perception = perceptionService.buildPerceptionText(worldId, smith, GS);
        steps.add(check("感知含【What you carry】段", true, perception != null && perception.contains("【What you carry】")));
        steps.add(check("感知写到「worn:」", true, perception != null && perception.contains("worn:")));

        // 4. Eating: R-REST-01 names the bread in the inventory and the quantity drops by one.
        String foodKey = firstFoodOf(smithItems);
        if (foodKey != null) {
            int before = port.quantityOf(worldId, smith, foodKey);
            ActionVerdict verdict = adjudicator.adjudicate(AdjudicationContext.builder()
                    .projectId(worldId).intent(IntentKind.REST).gameSecond(GS)
                    .inventory(port.list(worldId, smith)).inventoryKnown(true)
                    .decision(action("吃随身的" + foodKey + "充饥"))
                    .build());
            steps.add(check("R-REST-01 判成功", Verdict.SUCCESS, verdict.verdict()));
            steps.add(check("R-REST-01 产出消耗效果", true, !verdict.effects().isEmpty()));
            if (!verdict.effects().isEmpty()) {
                EffectReport report = effectApplier.applyWithReport(verdict.effects(),
                        new EffectContext(worldId, null, null, smith, null, null, GS));
                steps.add(check("消耗效果已落地", EffectResult.APPLIED, report.get(0).status()));
                steps.add(check("吃完少一件", before - 1, port.quantityOf(worldId, smith, foodKey)));
                steps.add(check("消耗账本 reason=consume", true,
                        count("select count(*) from eco.item_ledger where project_id = ? "
                                + "and reason = 'consume' and item_key = ?", worldId, foodKey) > 0));
            }
        } else {
            steps.add(check("铁匠身上有吃的（供给应给面包）", true, false));
        }

        // 5. Facts: taking one item from a shelf updates the remaining quantity of the stock:* fact.
        String shelf = jdbc.queryForList("select holder_identity_code from eco.item_stack "
                + "where project_id = ? and holder_identity_code like 'loc:%' group by holder_identity_code "
                + "order by count(*) desc limit 1", String.class, worldId).stream().findFirst().orElse(null);
        if (shelf != null) {
            List<ItemView> shelfItems = port.list(worldId, shelf);
            String key = shelfItems.isEmpty() ? null : shelfItems.get(0).itemKey();
            if (key != null) {
                int beforeQty = port.quantityOf(worldId, shelf, key);
                ObjectNode body = MAPPER.createObjectNode();
                body.put("itemKey", key);
                body.put("qty", 1);
                body.put("from", shelf);
                body.put("to", other);
                body.put("reason", "trade");
                effectApplier.applyWithReport(List.of(new EffectOp("inventory.transfer", body, "i4i:take:1")),
                        new EffectContext(worldId, null, null, other, null, null, GS));
                steps.add(check("货架少一件", beforeQty - 1, port.quantityOf(worldId, shelf, key)));
                WorldFactView stock = factQuery.byKey(worldId, "stock:" + shelf + ":" + key);
                steps.add(check("stock 事实已更新", true, stock != null));
                steps.add(check("stock 事实余量 = " + (beforeQty - 1), true,
                        stock != null && stock.getStateText() != null
                                && stock.getStateText().contains(String.valueOf(beforeQty - 1))));
            }
        }

        // 6. Armour: the target is dressed, so a strike absorbs part of the damage.
        if (foodKey != null) {
            // Give the attacker a knife under its own idempotency key.
            inventory.add(worldId, "柴刀", 1, smith, "initial", null, GS, "i4i:seed:knife");
            equipment.equip(worldId, smith, "hand", "柴刀", GS);
            List<EquipmentView> targetEq = equipment.equipmentOf(worldId, other);
            boolean armored = targetEq.stream().anyMatch(e -> "body".equalsIgnoreCase(e.slot()));
            steps.add(check("被打的人穿着衣服（供给发的粗布衣）", true, armored));
            // Distance gate: both characters must be in the same place for a strike to land. The I4 smoke run ran
            // into this, so the positions are set explicitly here.
            if (smithPlace != null) {
                jdbc.update("update act.profile set location = ? where id = ?", smithPlace, idOf(other));
            }
            int healthBefore = healthOf(worldId, other);
            com.holzyn.actor.domain.combat.model.CombatResult strike = combat.strike(
                    new com.holzyn.actor.domain.combat.model.CombatRequest(
                            worldId, smith, other, "柴刀", GS + 60, 9001L, "i4i:strike:1"));
            steps.add(check("一击打成了", true, strike.landed()));
            steps.add(check("护具挡下了一部分伤害", true, strike.armorAbsorbed() > 0));
            steps.add(check("伤害小于基准 8", true, strike.damage() < 8));
            steps.add(check("血确实掉了", true, healthOf(worldId, other) < healthBefore));
            steps.add(check("被打的人记住了这一下", true, memoryCount(worldId, other) > 0));
        }

        // 7. Gifts: an offer in dialogue really transfers the item.
        if (foodKey != null) {
            int before = port.quantityOf(worldId, smith, foodKey);
            if (before > 0) {
                com.holzyn.actor.domain.world.dialog.model.DialogDigestRequest req =
                        com.holzyn.actor.domain.world.dialog.model.DialogDigestRequest.builder()
                                .channel("dialogue").projectId(worldId).userId(1L).sessionId(9L)
                                .sessionKey("smoke:gift").participantRefs(List.of(smith, other))
                                .locationName("冒烟地点").gameSecond(GS).eventId(1L)
                                .lastMessageId(1L).newDialogue(true).build();
                DialogClaim gift = new DialogClaim("GIFT", smith, other, foodKey,
                        foodKey, "把东西递过去", null, null, null, 1);
                int applied = digestService.applyClaims(req, List.of(gift), List.of());
                steps.add(check("GIFT 声明已落地", 1, applied));
                steps.add(check("赠予后送礼者少一件", before - 1, port.quantityOf(worldId, smith, foodKey)));
                steps.add(check("赠予后收礼者多一件", true, port.quantityOf(worldId, other, foodKey) > 0));
                steps.add(check("赠予账本 reason=gift", true,
                        count("select count(*) from eco.item_ledger where project_id = ? and reason = 'gift'",
                                worldId) > 0));
            }
        }

        // 8. Read-only API: the panel can read the inventory and the equipment.
        List<Map<String, Object>> holders = itemController.holders(worldId).getData();
        steps.add(check("API holders 非空", true, holders != null && !holders.isEmpty()));
        Map<String, Object> detail = itemController.holder(worldId, smith).getData();
        steps.add(check("API 背包条目非空", true, detail != null
                && detail.get("items") instanceof List<?> list && !list.isEmpty()));
        steps.add(check("API 装备字段存在", true, detail != null && detail.containsKey("equipment")));
        steps.add(check("API 流水可读", true, itemController.ledger(worldId, smith, 20).getData() != null));

        // 9. Switches and closing invariants.
        steps.add(check("物品域开关为真", true, itemProperties.isEnabled()));
        steps.add(check("损耗域开关为真", true, wearProperties.isEnabled()));
        steps.add(check("没有负库存", 0,
                count("select count(*) from eco.item_stack where project_id = ? and quantity < 0", worldId)));
        steps.add(check("没有悬空装备行", 0,
                count("select count(*) from eco.item_equipment e where e.project_id = ? and not exists ("
                        + "select 1 from eco.item_stack s where s.project_id = e.project_id "
                        + "and s.holder_identity_code = e.holder_identity_code and s.item_key = e.item_key)", worldId)));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("worldId", worldId);
        report.put("worldUid", worldUid);
        report.put("gameSecond", GS);
        report.put("steps", steps);
        long failed = steps.stream().filter(s -> !Boolean.TRUE.equals(s.get("ok"))).count();
        report.put("passed", steps.size() - failed);
        report.put("failed", failed);
        report.put("generatedAt", LocalDateTime.now().toString());
        log.info("[I4I-SMOKE] 完成：passed={} failed={}", steps.size() - failed, failed);
        return report;
    }

    // ==================== Utilities ====================

    private long resolveWorldId() {
        String forced = System.getenv("HOLOZYN_I4I_SMOKE_WORLD_ID");
        if (forced != null && !forced.isBlank()) {
            return Long.parseLong(forced.trim());
        }
        List<com.holzyn.actor.domain.worldstore.WorldSummaryVO> worlds = registry.list().stream()
                .filter(w -> w.mountable() || w.mounted())
                .toList();
        if (worlds.isEmpty()) {
            throw new IllegalStateException("没有可打开的世界（mountable/mounted 均为空）");
        }
        if (worlds.size() > 1) {
            log.warn("[I4I-SMOKE] 有 {} 个可打开世界，默认取第一个；可用 HOLOZYN_I4I_SMOKE_WORLD_ID 指定",
                    worlds.size());
        }
        return worlds.get(0).id();
    }

    private static String firstFoodOf(List<ItemView> items) {
        for (ItemView item : items) {
            if (item != null && item.foodLike() && item.quantity() > 0) {
                return item.itemKey();
            }
        }
        return null;
    }

    private Long idOf(String ref) {
        int colon = ref.indexOf(':');
        return colon < 0 ? null : Long.valueOf(ref.substring(colon + 1));
    }

    private tools.jackson.databind.JsonNode action(String text) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("action", text);
        return node;
    }

    private String defCategory(long worldId, String itemKey) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select category from eco.item_def where project_id = 0 and item_key = ?", itemKey);
        return rows.isEmpty() || rows.get(0).get("category") == null
                ? null : String.valueOf(rows.get(0).get("category"));
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? -1 : n;
    }

    /** Current health of the target, where a missing state row counts as 100. */
    private int healthOf(long worldId, String ref) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select health from act.state where project_id = ? and identity_code = ?", worldId, ref);
        if (rows.isEmpty() || rows.get(0).get("health") == null) {
            return 100;
        }
        return ((Number) rows.get(0).get("health")).intValue();
    }

    /** Number of entries a character remembers, counting both L1 working memory and long-term memory. */
    private int memoryCount(long worldId, String ref) {
        return count("select (select count(*) from mnd.memory where project_id = ? and identity_code = ?) "
                + "+ (select count(*) from mnd.memory_working where project_id = ? and identity_code = ?)",
                worldId, ref, worldId, ref);
    }

    private static Map<String, Object> check(String name, Object expected, Object actual) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("name", name);
        step.put("expected", expected);
        step.put("actual", actual);
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        step.put("ok", ok);
        if (!ok) {
            log.warn("[I4I-SMOKE] 断言失败：{} 期望={} 实际={}", name, expected, actual);
        }
        return step;
    }

    private void writeReport(Map<String, Object> report) {
        try {
            Path dir = Path.of("target", "assertion-baseline", "i4i");
            Files.createDirectories(dir);
            Path file = dir.resolve("smoke-" + LocalDateTime.now().format(TS) + ".json");
            Files.writeString(file, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report),
                    StandardCharsets.UTF_8);
            log.info("[I4I-SMOKE] 报告：{}", file.toAbsolutePath());
        } catch (Exception e) {
            log.warn("[I4I-SMOKE] 报告写入失败：{}", e.toString());
        }
    }
}
