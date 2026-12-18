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

import com.holzyn.actor.domain.craft.config.CraftProperties;
import com.holzyn.actor.domain.craft.entity.ActorCraftJob;
import com.holzyn.actor.shared.dto.item.CraftJobResult;
import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.domain.craft.model.CraftRejectedException;
import com.holzyn.actor.shared.dto.item.CraftStartRequest;
import com.holzyn.actor.domain.craft.model.InsufficientMaterialException;
import com.holzyn.actor.domain.craft.service.CraftService;
import com.holzyn.actor.domain.item.config.ItemDbProviderCondition;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.dto.world.WorldFactCommand;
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
 * I3 smoke test against a real database, enabled only by the i3-smoke profile.
 *
 * It verifies recipe catalog seeding, material consumption when a job starts, output at the finish
 * time, facility occupation and release, build completion recorded as a world fact, idempotent
 * replay, and rejection of a job whose owner left the site, all under a real H2 file database and
 * real Flyway. Mockito cannot prove any of this, because the unique indexes, the seeded migrations,
 * and the fact ledger all need a real database.
 *
 * Safety boundary: it runs only on the copy named by HOLOZYN_ACTOR_DATA_DIR, conventionally
 * tmp/i3-smoke/data, and never touches a real save. Evidence is written to
 * target/assertion-baseline/i3/smoke-<ts>.json.
 *
 * To enable it, run mvn spring-boot:run -Dspring-boot.run.profiles=i3-smoke with
 * HOLOZYN_ACTOR_DATA_DIR=tmp/i3-smoke/data, HOLOZYN_ACTOR_ITEM_ENABLED=true,
 * HOLOZYN_ACTOR_CRAFT_ENABLED=true, and HOLOZYN_ACTOR_SERVER_PORT=18084.
 */
@Slf4j
@Component
@Profile("i3-smoke")
@Order(Ordered.LOWEST_PRECEDENCE)
@Conditional(ItemDbProviderCondition.class)
public class CraftSmokeRunner implements ApplicationRunner {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Virtual starting point for the smoke run, kept far from the real clock so that its timeline is never confused with a real save. */
    private static final long GS = 200_000L;

    private final WorldRegistryService registry;

    private final WorldLifecycleService lifecycle;

    private final InventoryService inventory;

    /** Production goes through the port, which is what effect resolution and adjudication read, so the smoke run must use the same path. */
    private final InventoryPort port;

    private final CraftService craft;

    private final CraftProperties craftProperties;

    private final WorldFactPort factService;

    private final WorldFactPort factQuery;

    /** Hourly sweep that the world engine calls, used here to settle the build and to prove that FactDecayHook is really wired. */
    private final WorldFactPort factSweepService;

    private final JdbcTemplate jdbc;

    /**
     * Creates the runner with the world index, the lifecycle open and close entry point, the inventory
     * writer used to stock materials, the inventory port used for quantity assertions, the craft
     * writer, the craft configuration, the fact writer used to prepare the facility and to assert the
     * build output, the fact query, the hourly fact sweep that follows the engine call path, and the
     * routed JdbcTemplate that points at the world database once the world is open.
     */
    public CraftSmokeRunner(WorldRegistryService registry, WorldLifecycleService lifecycle,
                            InventoryService inventory, InventoryPort port, CraftService craft,
                            CraftProperties craftProperties, WorldFactPort factService,
                            WorldFactPort factQuery, WorldFactPort factSweepService,
                            JdbcTemplate jdbc) {
        this.registry = registry;
        this.lifecycle = lifecycle;
        this.inventory = inventory;
        this.port = port;
        this.craft = craft;
        this.craftProperties = craftProperties;
        this.factService = factService;
        this.factQuery = factQuery;
        this.factSweepService = factSweepService;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        long worldId = resolveWorldId();
        log.info("[I3-SMOKE] 开始：worldId={}", worldId);
        WorldLifecycleService.OpenOutcome opened = lifecycle.open(worldId);
        log.info("[I3-SMOKE] 世界已打开：uid={} newlyOpened={} 耗时={}ms",
                opened.worldUid(), opened.newlyOpened(), opened.elapsedMs());
        try {
            Map<String, Object> report = WorldContext.callAsWorld(() -> runScenarios(worldId, opened.worldUid()));
            writeReport(report);
        } finally {
            try {
                WorldLifecycleService.CloseOutcome closed = lifecycle.close(worldId);
                log.info("[I3-SMOKE] 世界已关闭：uid={} 耗时={}ms", closed.worldUid(), closed.elapsedMs());
            } catch (RuntimeException e) {
                log.warn("[I3-SMOKE] 关闭世界失败（不影响证据）：{}", e.toString());
            }
        }
    }

    // ==================== Scenarios ====================

    private Map<String, Object> runScenarios(long worldId, String worldUid) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, location from act.profile where project_id = ? and deleted = false "
                        + "order by importance desc, id asc limit 3", worldId);
        if (rows.size() < 2) {
            throw new IllegalStateException("I3 冒烟需要至少 2 个角色，实际 " + rows.size()
                    + "（世界 " + worldUid + "）");
        }
        String smith = "npc:" + ((Number) rows.get(0).get("id")).longValue();
        String other = "npc:" + ((Number) rows.get(1).get("id")).longValue();
        String siteName = rows.get(0).get("location") == null ? null
                : String.valueOf(rows.get(0).get("location"));

        List<Map<String, Object>> locations = jdbc.queryForList(
                "select id, name from wld.world_location where project_id = ? order by id asc limit 1", worldId);
        if (locations.isEmpty()) {
            throw new IllegalStateException("I3 冒烟需要至少 1 个地点（世界 " + worldUid + "）");
        }
        long locationId = ((Number) locations.get(0).get("id")).longValue();
        String locationName = String.valueOf(locations.get(0).get("name"));
        String facilityRef = "facility:loc:" + locationId;

        List<Map<String, Object>> steps = new ArrayList<>();

        // 1. Recipe catalog: migration V214 seeds eight global templates and this project overrides
        // none, so resolution falls back to the global rows.
        steps.add(check("全局配方目录 8 条", 8,
                count("select count(*) from eco.item_recipe where project_id = 0")));
        CraftRecipeView dagger = craft.recipeOf(worldId, "打柴刀");
        steps.add(check("回退全局模板：打柴刀 可解析", true, dagger != null));
        steps.add(check("打柴刀 产出=柴刀", "柴刀", dagger == null ? "-" : dagger.outputItemKey()));
        steps.add(check("打柴刀 要铁匠炉", "铁匠炉", dagger == null ? "-" : dagger.facilityType()));
        steps.add(check("打柴刀 耗时 60 分钟", 60, dagger == null ? -1 : dagger.durationMinutes()));

        // 2. Prepare one forge fact, because early world generation may not have produced any
        // facility fact yet.
        upsertFacility(worldId, facilityRef, "铁匠炉", true, locationId, locationName);
        WorldFactView forge = factQuery.byKey(worldId, facilityRef);
        steps.add(check("铁匠铺事实已就绪", true, forge != null));

        // 3. Stock the smith with three iron ingots and three pieces of wood; the other character
        // receives nothing.
        inventory.add(worldId, "铁锭", 3, smith, "initial", null, GS, "i3:seed:iron");
        inventory.add(worldId, "木头", 3, smith, "initial", null, GS, "i3:seed:wood");
        steps.add(check("备料：铁锭 3", 3, port.quantityOf(worldId, smith, "铁锭")));
        steps.add(check("备料：木头 3", 3, port.quantityOf(worldId, smith, "木头")));

        // 4. Start the job: materials are deducted immediately and the output does not exist yet.
        CraftJobResult job = craft.start(new CraftStartRequest(worldId, smith, "打柴刀", 1,
                facilityRef, locationId, siteName, null, GS, "i3:craft:1"));
        steps.add(check("开工返回作业 id", true, job.jobId() != null));
        steps.add(check("开工未重放", false, job.replay()));
        steps.add(check("完工 = 开工 + 60 分钟", GS + 3600L, job.finishGameSecond()));
        steps.add(check("开工即扣料：铁锭 3→2", 2, port.quantityOf(worldId, smith, "铁锭")));
        steps.add(check("开工即扣料：木头 3→2", 2, port.quantityOf(worldId, smith, "木头")));
        steps.add(check("开工后还没有产物（柴刀 0）", 0, port.quantityOf(worldId, smith, "柴刀")));
        steps.add(check("作业状态 in_progress", "in_progress", jobStatus(worldId, job.jobId())));
        steps.add(check("设施被占（occupied=true）", true, facilityOccupied(worldId, facilityRef)));
        steps.add(check("设施记了占用者", smith, facilityOccupant(worldId, facilityRef)));

        // 5. Before the finish time nothing is settled.
        steps.add(check("未到点结算 0 件", 0, craft.finishDue(worldId, GS + 60)));
        steps.add(check("未到点仍无产物", 0, port.quantityOf(worldId, smith, "柴刀")));

        // 6. At the finish time the output enters the inventory, the job completes, and the facility
        // is released.
        steps.add(check("到点结算 1 件", 1, craft.finishDue(worldId, GS + 3600L)));
        steps.add(check("到点后柴刀 1 把", 1, port.quantityOf(worldId, smith, "柴刀")));
        steps.add(check("作业状态 done", "done", jobStatus(worldId, job.jobId())));
        steps.add(check("设施已释放（occupied=false）", false, facilityOccupied(worldId, facilityRef)));
        steps.add(check("材料没有回来（铁锭仍 2）", 2, port.quantityOf(worldId, smith, "铁锭")));

        // 7. Idempotency: replaying the same key neither deducts material again nor starts a second
        // job.
        CraftJobResult replay = craft.start(new CraftStartRequest(worldId, smith, "打柴刀", 1,
                facilityRef, locationId, siteName, null, GS, "i3:craft:1"));
        steps.add(check("同幂等键重放标记 replay", true, replay.replay()));
        steps.add(check("重放后铁锭仍 2", 2, port.quantityOf(worldId, smith, "铁锭")));
        steps.add(check("同幂等键作业只有 1 条", 1, count(
                "select count(*) from eco.craft_job where project_id = ? and idempotency_key = ?",
                worldId, "i3:craft:1")));

        // 8. Insufficient material is rejected without deducting anything.
        boolean shortMaterial = false;
        try {
            craft.start(new CraftStartRequest(worldId, other, "打柴刀", 1, facilityRef, locationId,
                    siteName, null, GS, "i3:craft:poor"));
        } catch (InsufficientMaterialException e) {
            shortMaterial = true;
        }
        steps.add(check("没材料被拒绝（NO_MATERIAL）", true, shortMaterial));
        steps.add(check("拒绝后铁匠铁锭仍 2", 2, port.quantityOf(worldId, smith, "铁锭")));

        // 9. One job per character: starting another while one is still in progress is rejected with
        // BUSY.
        CraftJobResult busyJob = craft.start(new CraftStartRequest(worldId, smith, "打柴刀", 1,
                facilityRef, locationId, siteName, null, GS + 4000L, "i3:craft:2"));
        boolean busy = false;
        try {
            craft.start(new CraftStartRequest(worldId, smith, "打柴刀", 1, facilityRef, locationId,
                    siteName, null, GS + 4100L, "i3:craft:3"));
        } catch (CraftRejectedException e) {
            busy = "BUSY".equals(e.reasonCode());
        }
        steps.add(check("同时开第二件被拒（BUSY）", true, busy));

        // 10. Leaving mid-job voids the work and the materials are not refunded.
        jdbc.update("update act.profile set location = ? where project_id = ? and id = ?",
                "别处", worldId, ((Number) rows.get(0).get("id")).longValue());
        int settled = craft.finishDue(worldId, GS + 4000L + 3600L);
        steps.add(check("离场后结算 1 件（判废）", 1, settled));
        steps.add(check("离场作业 failed", "failed", jobStatus(worldId, busyJob.jobId())));
        steps.add(check("离场原因 LEFT_SITE", "LEFT_SITE", jobReason(worldId, busyJob.jobId())));
        steps.add(check("离场不产出（柴刀仍 1 把）", 1, port.quantityOf(worldId, smith, "柴刀")));
        // Restore the location, because the build scenario below must run in place.
        jdbc.update("update act.profile set location = ? where project_id = ? and id = ?",
                siteName, worldId, ((Number) rows.get(0).get("id")).longValue());

        // 11. Building: the output is not an inventory item but a facility in the world. The location
        // name must be where the character currently stands, since settlement uses it to decide
        // whether he is still there, while the location id must be the new site where the facility
        // fact lands. This is exactly the combination the adjudication layer passes to craft.make.
        inventory.add(worldId, "石头", 5, smith, "initial", null, GS, "i3:seed:stone");
        inventory.add(worldId, "铁锭", 2, smith, "initial", null, GS, "i3:seed:iron2");
        long forgeSiteId = locationId + 1000L;
        CraftJobResult build = craft.start(new CraftStartRequest(worldId, smith, "建铁匠炉", 1,
                null, forgeSiteId, siteName, null, GS + 9000L, "i3:build:1"));
        steps.add(check("建造开工后石头 5→0", 0, port.quantityOf(worldId, smith, "石头")));
        steps.add(check("建造未到点不产出设施", false,
                factQuery.byKey(worldId, "facility:loc:" + forgeSiteId) != null));
        // Go through the real engine path: at every game hour boundary factSweepService.hourly
        // calls CraftJobSweepHook, which calls finishDue. Settling through the hook rather than
        // calling craft.finishDue directly proves that the output appears when it falls due because
        // of the world clock, not because of a private method that only the smoke run calls.
        factSweepService.sweepHourly(worldId, GS + 9000L + 240 * 60L);
        WorldFactView built = factQuery.byKey(worldId, "facility:loc:" + forgeSiteId);
        steps.add(check("建造到点落成设施事实", true, built != null));
        steps.add(check("落成设施类型=铁匠炉", true,
                built != null && built.getAttributesJson() != null
                        && built.getAttributesJson().contains("\"type\":\"铁匠炉\"")));
        steps.add(check("建造产物不进背包（铁匠炉 0 件）", 0, port.quantityOf(worldId, smith, "铁匠炉")));

        // 12. Database-level invariants.
        steps.add(check("全库无负库存", 0, count(
                "select count(*) from eco.item_stack where project_id = ? and quantity < 0", worldId)));
        steps.add(check("作业表共 3 条（完工/判废/建造）", 3, count(
                "select count(*) from eco.craft_job where project_id = ?", worldId)));
        steps.add(check("没有卡在 in_progress 的作业", 0L, craft.countByStatus(worldId,
                ActorCraftJob.STATUS_IN_PROGRESS)));
        steps.add(check("制作开关已生效", true, craftProperties.isEnabled()));
        steps.add(check("V214 迁移已应用", 1, count(
                "select count(*) from flyway_schema_history where version = '214' and success = true")));

        long passed = steps.stream().filter(s -> Boolean.TRUE.equals(s.get("pass"))).count();
        long failed = steps.size() - passed;
        log.info("[I3-SMOKE] 场景完成：{} 通过 / {} 失败", passed, failed);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("ts", LocalDateTime.now().toString());
        report.put("worldId", worldId);
        report.put("worldUid", worldUid);
        report.put("smith", smith);
        report.put("other", other);
        report.put("location", locationName);
        report.put("passed", passed);
        report.put("failed", failed);
        report.put("steps", steps);
        return report;
    }

    // ==================== Helpers ====================

    private void upsertFacility(long worldId, String factKey, String type, boolean open,
                                long locationId, String locationName) {
        String attrs = "{\"type\":\"" + type + "\",\"open\":" + open + ",\"occupied\":false}";
        WorldFactCommand cmd = new WorldFactCommand(worldId, "facility", factKey, locationName + "的" + type,
                open ? "开着门" : "关着门", attrs, locationId, locationName, "public",
                "brain", GS, null, GS, null, null, 3, "i3:smoke:facility");
        factService.upsert(cmd);
    }

    private boolean facilityOccupied(long worldId, String factKey) {
        WorldFactView fact = factQuery.byKey(worldId, factKey);
        return fact != null && fact.getAttributesJson() != null
                && fact.getAttributesJson().contains("\"occupied\":true");
    }

    private String facilityOccupant(long worldId, String factKey) {
        WorldFactView fact = factQuery.byKey(worldId, factKey);
        if (fact == null || fact.getAttributesJson() == null) {
            return "-";
        }
        try {
            var attrs = MAPPER.readTree(fact.getAttributesJson());
            return attrs.path("occupiedBy").asText("-");
        } catch (RuntimeException e) {
            return "-";
        }
    }

    private String jobStatus(long worldId, Long jobId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select status from eco.craft_job where project_id = ? and id = ?", worldId, jobId);
        return rows.isEmpty() ? "-" : String.valueOf(rows.get(0).get("status"));
    }

    private String jobReason(long worldId, Long jobId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select reason from eco.craft_job where project_id = ? and id = ?", worldId, jobId);
        return rows.isEmpty() ? "-" : String.valueOf(rows.get(0).get("reason"));
    }

    /**
     * Runs a counting query. Callers supply the arguments in placeholder order, because this method
     * deliberately does not inject projectId: injecting it would add a surplus argument to queries
     * without placeholders and H2 would then fail with an illegal parameterIndex.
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
            log.error("[I3-SMOKE] 断言失败：{} 期望={} 实际={}", name, expected, actual);
        }
        return step;
    }

    private long resolveWorldId() {
        String forced = System.getenv("HOLOZYN_I3_SMOKE_WORLD_ID");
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
            log.warn("[I3-SMOKE] 有 {} 个可打开世界，默认取第一个；可用 HOLOZYN_I3_SMOKE_WORLD_ID 指定",
                    worlds.size());
        }
        return worlds.get(0).id();
    }

    private static void writeReport(Map<String, Object> report) {
        try {
            Path dir = Path.of("target", "assertion-baseline", "i3");
            Files.createDirectories(dir);
            Path file = dir.resolve("smoke-" + LocalDateTime.now().format(TS) + ".json");
            Files.writeString(file, MAPPER.writeValueAsString(report), StandardCharsets.UTF_8);
            log.info("[I3-SMOKE] 证据已写入：{}", file.toAbsolutePath());
        } catch (Exception e) {
            log.error("[I3-SMOKE] 写证据失败：{}", e.toString());
        }
    }
}
