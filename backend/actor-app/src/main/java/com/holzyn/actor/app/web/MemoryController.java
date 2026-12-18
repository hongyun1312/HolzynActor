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

package com.holzyn.actor.app.web;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.domain.memory.service.CoreMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryArchiveService;
import com.holzyn.actor.domain.memory.service.MemoryConsolidationService;
import com.holzyn.actor.domain.memory.service.MemoryHealthService;
import com.holzyn.actor.domain.memory.vo.ArchiveVO;
import com.holzyn.actor.domain.memory.vo.CoreBlockVO;
import com.holzyn.actor.domain.memory.vo.CoreMemoryVO;
import com.holzyn.actor.domain.memory.vo.MemoryVO;
import com.holzyn.actor.shared.error.PageResult;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.vo.MemoryWorkingVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Long-term memory controller.
 *
 * Exposes the memory list at project and character scope, soft deletion, and manual extraction. Ownership
 * is resolved from the current user by the service layer, and every response uses the R envelope.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MemoryController {

    /** Memory component. The previous MemoryService was removed and AgentMemoryService is used directly. */
    private final AgentMemoryService memoryService;

    /** L3 core memory component. */
    private final CoreMemoryService coreMemoryService;

    /** Archive component. */
    private final MemoryArchiveService archiveService;

    /** Memory consolidation orchestration. */
    private final MemoryConsolidationService consolidationService;

    /** Memory governance health. */
    private final MemoryHealthService healthService;

    /** L1 fuzzification engine for fuzz state listing, detail, and manual triggering; field-injected to keep the constructor unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.memory.service.L1FuzzificationService fuzzService;

    /** Cross-tier distillation service that builds the reverse memory lineage chain. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.memory.service.MemoryDistillService distillService;

    /** Budgeted injection router used for injection route previews and trace replay. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.memory.service.MemoryInjectionRouter injectionRouter;

    /**
     * Lists memories with ownership validation. characterRef takes precedence over characterId, and an empty
     * character filter means every memory of the project. The page starts at 1 and the size defaults to 20.
     */
    @GetMapping("/worlds/{projectId}/memories")
    public R<PageResult<MemoryVO>> list(@PathVariable("projectId") Long projectId,
                                        @RequestParam(value = "characterId", required = false) Long characterId,
                                        @RequestParam(value = "characterRef", required = false) String characterRef,
                                        @RequestParam(value = "page", defaultValue = "1") int page,
                                        @RequestParam(value = "size", defaultValue = "20") int size) {
        return R.ok(memoryService.list(projectId, characterId, characterRef, page, size));
    }

    /**
     * Lists working memories, meaning L1 items, filtered by status active, consolidated, or expired, where
     * an empty status means all of them. characterRef takes precedence over characterId, and an empty
     * character filter means project-level items.
     */
    @GetMapping("/worlds/{projectId}/working-memories")
    public R<PageResult<MemoryWorkingVO>> listWorking(@PathVariable("projectId") Long projectId,
                                                      @RequestParam(value = "characterId", required = false) Long characterId,
                                                      @RequestParam(value = "characterRef", required = false) String characterRef,
                                                      @RequestParam(value = "status", required = false) String status,
                                                      @RequestParam(value = "page", defaultValue = "1") int page,
                                                      @RequestParam(value = "size", defaultValue = "20") int size) {
        return R.ok(memoryService.listWorking(projectId, characterId, characterRef, status, page, size));
    }

    /**
     * Returns the L3 core memory detail, namely the read-only static baseline plus the dynamic core blocks
     * ordered by descending importance.
     */
    @GetMapping("/worlds/{projectId}/core-memories")
    public R<CoreMemoryVO> coreDetail(@PathVariable("projectId") Long projectId,
                                      @RequestParam(value = "characterId", required = false) Long characterId,
                                      @RequestParam(value = "characterRef", required = false) String characterRef) {
        String ref = resolveRef(projectId, characterId, characterRef);
        return R.ok(coreMemoryService.detail(projectId, ref));
    }

    /**
     * Creates a core block after checking that the block key is legal, the content is bounded, and the
     * character holds at most eight blocks.
     */
    @PostMapping("/worlds/{projectId}/core-memories")
    public R<CoreBlockVO> createCoreBlock(@PathVariable("projectId") Long projectId,
                                          @RequestBody Map<String, Object> body) {
        String ref = requireString(body, "characterRef");
        String blockKey = requireString(body, "blockKey");
        String blockName = asString(body.get("blockName"));
        String content = requireString(body, "content");
        Integer importance = asInt(body.get("importance"));
        Integer editableByAgent = asInt(body.get("editableByAgent"));
        return R.ok(coreMemoryService.createBlock(projectId, ref, blockKey, blockName, content,
                importance, editableByAgent));
    }

    /**
     * Updates a core block and returns the new version.
     */
    @PutMapping("/worlds/{projectId}/core-memories/{blockId}")
    public R<CoreBlockVO> updateCoreBlock(@PathVariable("projectId") Long projectId,
                                          @PathVariable("blockId") Long blockId,
                                          @RequestBody Map<String, Object> body) {
        String blockName = asString(body.get("blockName"));
        String content = requireString(body, "content");
        Integer importance = asInt(body.get("importance"));
        Integer editableByAgent = asInt(body.get("editableByAgent"));
        return R.ok(coreMemoryService.updateBlock(projectId, blockId, blockName, content,
                importance, editableByAgent));
    }

    /**
     * Deletes a core block.
     */
    @DeleteMapping("/worlds/{projectId}/core-memories/{blockId}")
    public R<Map<String, Object>> deleteCoreBlock(@PathVariable("projectId") Long projectId,
                                                  @PathVariable("blockId") Long blockId) {
        coreMemoryService.deleteBlock(projectId, blockId);
        return R.ok(Map.of("id", blockId, "deleted", true));
    }

    /**
     * Resolves the owning character reference with the same rule as listWorking: characterRef wins, then
     * characterId mapped through special:{id}, and otherwise null for project scope.
     */
    private String resolveRef(Long projectId, Long characterId, String characterRef) {
        if (characterRef != null && !characterRef.isBlank()) {
            return characterRef.trim();
        }
        if (characterId != null) {
            return com.holzyn.actor.shared.util.NpcRefs.of(characterId);
        }
        return null;
    }

    // ==================== Archiving (design section 8: triggering, version chain, restore, search, export, age scan) ====================

    /**
     * Lists archives for a project with optional filters on character, type, reason, and keyword.
     */
    @GetMapping("/worlds/{projectId}/archives")
    public R<PageResult<ArchiveVO>> listArchives(@PathVariable("projectId") Long projectId,
                                                 @RequestParam(value = "characterRef", required = false) String characterRef,
                                                 @RequestParam(value = "type", required = false) String type,
                                                 @RequestParam(value = "reason", required = false) String reason,
                                                 @RequestParam(value = "keyword", required = false) String keyword,
                                                 @RequestParam(value = "page", defaultValue = "1") int page,
                                                 @RequestParam(value = "size", defaultValue = "20") int size) {
        return R.ok(archiveService.list(projectId, characterRef, type, reason, keyword, page, size));
    }

    /**
     * Archives entries manually in a batch, dispatching on the source table, where memory means long-term
     * memory and core means core blocks, and writing one archive entry plus a soft delete per row. The body
     * carries sourceTable as actor_memory or actor_memory_core and ids as a list; the core table was renamed
     * from actor_core_memory to actor_memory_core by the nine-module normalization.
     */
    @PostMapping("/worlds/{projectId}/archives/manual")
    public R<Map<String, Object>> manualArchive(@PathVariable("projectId") Long projectId,
                                                @RequestBody Map<String, Object> body) {
        String sourceTable = requireString(body, "sourceTable");
        List<Long> ids = parseIdList(body.get("ids"));
        int archived = archiveService.batchArchive(projectId, sourceTable, ids);
        return R.ok(Map.of("sourceTable", sourceTable, "archived", archived));
    }

    /**
     * Restores an archive entry by recreating the row in its source table, marking it restored, and
     * skipping duplicates.
     */
    @PostMapping("/archives/{archiveId}/restore")
    public R<Map<String, Object>> restoreArchive(@PathVariable("archiveId") Long archiveId) {
        return R.ok(archiveService.restore(archiveId));
    }

    /**
     * Triggers the age-based archive scan manually.
     */
    @PostMapping("/worlds/{projectId}/archives/scan-age")
    public R<Map<String, Object>> scanAge(@PathVariable("projectId") Long projectId) {
        int archived = archiveService.scanAgeArchiving(projectId);
        return R.ok(Map.of("projectId", projectId, "archived", archived));
    }

    /**
     * Downloads the archive export as json or markdown, json by default, with a Content-Disposition
     * attachment header.
     */
    @GetMapping("/worlds/{projectId}/archives/export")
    public ResponseEntity<byte[]> exportArchives(@PathVariable("projectId") Long projectId,
                                                 @RequestParam(value = "characterRef", required = false) String characterRef,
                                                 @RequestParam(value = "format", defaultValue = "json") String format) {
        String content = archiveService.export(projectId, characterRef, format);
        boolean md = "markdown".equalsIgnoreCase(format);
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        String filename = "memory-archive-" + projectId + (md ? ".md" : ".json");
        try {
            filename = URLEncoder.encode(filename, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // Encoding failure keeps the default name.
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(md ? MediaType.TEXT_PLAIN : MediaType.APPLICATION_JSON)
                .body(bytes);
    }

    /**
     * Soft-deletes an archive entry.
     */
    @DeleteMapping("/archives/{archiveId}")
    public R<Map<String, Object>> deleteArchive(@PathVariable("archiveId") Long archiveId) {
        archiveService.softDeleteArchive(archiveId);
        return R.ok(Map.of("id", archiveId, "deleted", true));
    }

    /**
     * Updates an L2 memory.
     *
     * The endpoint corrects or evolves a single fact, so a later read that hits the old version resolves to
     * the newest one, which mitigates confident errors. The body carries content, which is required, and an
     * optional importance.
     */
    @PutMapping("/memories/{memoryId}")
    public R<MemoryVO> updateMemory(@PathVariable("memoryId") Long memoryId,
                                    @RequestBody Map<String, Object> body) {
        Long projectId = asLong(body.get("projectId"));
        String content = requireString(body, "content");
        Integer importance = asInt(body.get("importance"));
        if (projectId == null) {
            throw new com.holzyn.actor.shared.error.BizException(400, "projectId 不能为空");
        }
        var next = archiveService.updateL2Memory(projectId, memoryId, content, importance);
        return R.ok(MemoryVO.of(next));
    }

    // ==================== Retrieval injection and consolidation (design sections 9, 10, and 11.3) ====================

    /**
     * Previews the injection composition for a scenario, one of dialog, decision, perception, or reflection,
     * and returns the structured result with each segment text, the scores of the matched memories, and the
     * token budget, for the debug frontend injection page and the main frontend preview dialog.
     */
    @GetMapping("/worlds/{projectId}/memory-injection/preview")
    public R<Map<String, Object>> injectionPreview(@PathVariable("projectId") Long projectId,
                                                   @RequestParam(value = "characterRef", required = false) String characterRef,
                                                   @RequestParam(value = "scenario", defaultValue = "dialog") String scenario,
                                                   @RequestParam(value = "query", required = false) String query) {
        String ref = resolveRef(projectId, null, characterRef);
        if (ref == null) {
            throw new com.holzyn.actor.shared.error.BizException(400, "characterRef 不能为空（需指定角色）");
        }
        var result = memoryService.buildInjection(projectId, ref, scenario, query, List.of());
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("characterRef", ref);
        out.put("scenario", result.scenario());
        out.put("totalTokens", result.totalTokens());
        List<Map<String, Object>> segments = new ArrayList<>();
        for (var seg : result.segments().values()) {
            Map<String, Object> sm = new java.util.LinkedHashMap<>();
            sm.put("key", seg.key());
            sm.put("title", seg.title());
            sm.put("text", seg.text());
            sm.put("tokens", seg.tokens());
            sm.put("hits", seg.hits());
            segments.add(sm);
        }
        out.put("segments", segments);
        return R.ok(out);
    }

    /**
     * Reports memory governance health: archive volume by total, reason, source, and restored count, the
     * version chain counts for L2 and L3, and the tier distribution across L1, L2, and L3.
     */
    @GetMapping("/worlds/{projectId}/memory-health")
    public R<Map<String, Object>> memoryHealth(@PathVariable("projectId") Long projectId,
                                               @RequestParam(value = "characterRef", required = false) String characterRef) {
        return R.ok(healthService.health(projectId, characterRef));
    }

    /**
     * Triggers the unified consolidation orchestration manually, for debugging and as an API fallback. It
     * consolidates a conversation and runs unified maintenance that covers L1 maintenance and archiving
     * maintenance, with the scene=memory_manage trace carried through. The body carries an optional
     * sessionKey to consolidate and an optional maintenance flag.
     */
    @PostMapping("/memory/consolidate")
    public R<Map<String, Object>> consolidate(@RequestBody(required = false) Map<String, Object> body) {
        String sessionKey = body == null ? null : asString(body.get("sessionKey"));
        boolean maintenance = body != null && Boolean.TRUE.equals(body.get("maintenance"));
        int consolidated = 0;
        int steps = 0;
        if (sessionKey != null && !sessionKey.isBlank()) {
            consolidated = consolidationService.consolidateConversation(sessionKey);
        }
        if (maintenance) {
            steps = consolidationService.maintenance();
        }
        return R.ok(Map.of("consolidated", consolidated, "maintenanceSteps", steps));
    }

    private static List<Long> parseIdList(Object v) {
        if (!(v instanceof List<?> raw)) {
            return List.of();
        }
        List<Long> out = new ArrayList<>();
        for (Object o : raw) {
            if (o == null) {
                continue;
            }
            try {
                out.add(Long.parseLong(o.toString().trim()));
            } catch (Exception ignored) {
                // Skip an illegal id.
            }
        }
        return out;
    }

    private static Long asLong(Object v) {
        if (v == null) {
            return null;
        }
        try {
            return Long.parseLong(v.toString().trim());
        } catch (Exception e) {
            return null;
        }
    }    /** Required string; a missing or blank value raises 400. */
    private static String requireString(Map<String, Object> body, String key) {
        Object v = body == null ? null : body.get(key);
        if (v == null || v.toString().isBlank()) {
            throw new com.holzyn.actor.shared.error.BizException(400, key + " 不能为空");
        }
        return v.toString().trim();
    }

    /** Optional string, where null stays null. */
    private static String asString(Object v) {
        return v == null ? null : v.toString().trim();
    }

    /** Optional integer, where a null or illegal value yields null. */
    private static Integer asInt(Object v) {
        if (v == null) {
            return null;
        }
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (Exception e) {
            return null;
        }
    }


    /**
     * Deletes a single memory as a soft delete with ownership validation.
     */
    @DeleteMapping("/memories/{id}")
    public R<Map<String, Object>> delete(@PathVariable("id") Long id) {
        memoryService.delete(id);
        return R.ok(Map.of("id", id, "deleted", true));
    }

    /**
     * Triggers extraction manually for debugging or backfilling by pulling new facts once from the recent
     * conversations the character took part in.
     */
    @PostMapping("/characters/{id}/memories/extract")
    public R<Map<String, Object>> extract(@PathVariable("id") Long id) {
        int added = memoryService.extractForCharacter(id);
        return R.ok(Map.of("characterId", id, "added", added));
    }

    // ==================== Memory core extension endpoints ====================

    /**
     * Lists L1 fuzz states, optionally filtered by character reference or by status active, distilled, or
     * archived.
     */
    @GetMapping("/worlds/{projectId}/memories/fuzz")
    public R<List<Map<String, Object>>> listFuzz(@PathVariable("projectId") Long projectId,
                                                 @RequestParam(value = "characterRef", required = false) String characterRef,
                                                 @RequestParam(value = "status", required = false) String status) {
        if (fuzzService == null) {
            return R.ok(List.of());
        }
        return R.ok(fuzzService.listFuzz(projectId, characterRef, status).stream()
                .map(this::fuzzVo).toList());
    }

    /**
     * Returns a single fuzz state detail.
     */
    @GetMapping("/worlds/{projectId}/memories/fuzz/{workingId}")
    public R<Map<String, Object>> fuzzDetail(@PathVariable("projectId") Long projectId,
                                             @PathVariable("workingId") Long workingId) {
        if (fuzzService == null) {
            return R.ok(Map.of());
        }
        var vo = fuzzService.fuzzDetail(projectId, workingId);
        return vo == null ? R.ok(Map.of()) : R.ok(fuzzVo(vo));
    }

    /**
     * Triggers fuzzification for a single working memory.
     */
    @PostMapping("/worlds/{projectId}/memories/fuzz/trigger")
    public R<Map<String, Object>> triggerFuzz(@PathVariable("projectId") Long projectId,
                                              @RequestBody(required = false) Map<String, Object> body) {
        if (fuzzService == null) {
            return R.ok(Map.of("triggered", false, "reason", "模糊引擎未装配"));
        }
        Long workingId = asLong(body == null ? null : body.get("memoryWorkingId"));
        if (workingId == null) {
            throw new com.holzyn.actor.shared.error.BizException(400, "memoryWorkingId 不能为空");
        }
        boolean ok = fuzzService.triggerFuzz(projectId, workingId, null);
        return R.ok(Map.of("memoryWorkingId", workingId, "triggered", ok));
    }

    /**
     * Returns the memory lineage.
     */
    @GetMapping("/worlds/{projectId}/memories/lineage")
    public R<List<Map<String, Object>>> lineage(@PathVariable("projectId") Long projectId,
                                                @RequestParam("targetMemoryId") Long targetMemoryId) {
        if (distillService == null) {
            return R.ok(List.of());
        }
        return R.ok(distillService.lineageOf(projectId, targetMemoryId).stream()
                .map(hop -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("sourceMemoryId", hop.sourceMemoryId());
                    m.put("sourceTier", hop.sourceTier());
                    m.put("targetMemoryId", hop.targetMemoryId());
                    m.put("targetTier", hop.targetTier());
                    m.put("consolidateType", hop.consolidateType());
                    m.put("gameSecond", hop.gameSecond());
                    m.put("reductionRatio", hop.reductionRatio());
                    m.put("sourceTokens", hop.sourceTokens());
                    m.put("targetTokens", hop.targetTokens());
                    m.put("sourceContent", hop.sourceContent());
                    return m;
                }).toList());
    }

    /**
     * Previews the injection route.
     */
    @GetMapping("/worlds/{projectId}/memories/inject-route")
    public R<Map<String, Object>> injectRoutePreview(@PathVariable("projectId") Long projectId,
                                                     @RequestParam(value = "characterRef", required = false) String characterRef,
                                                     @RequestParam(value = "scenario", defaultValue = "dialog") String scenario,
                                                     @RequestParam(value = "query", required = false) String query,
                                                     @RequestParam(value = "urgency", required = false) Integer urgency) {
        if (injectionRouter == null) {
            return R.ok(Map.of("enabled", false));
        }
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("enabled", true);
        m.put("preview", injectionRouter.preview(projectId, characterRef, scenario, query, urgency));
        return R.ok(m);
    }

    /**
     * Replays the recorded injection route traces.
     */
    @GetMapping("/worlds/{projectId}/memories/inject-route/trace")
    public R<List<Map<String, Object>>> injectRouteTrace(@PathVariable("projectId") Long projectId,
                                                         @RequestParam(value = "characterRef", required = false) String characterRef) {
        if (injectionRouter == null) {
            return R.ok(List.of());
        }
        return R.ok(injectionRouter.recentTraces(projectId, characterRef).stream()
                .map(t -> {
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("seq", t.seq());
                    m.put("projectId", t.projectId());
                    m.put("characterRef", t.characterRef());
                    m.put("scenario", t.scenario());
                    m.put("gameDay", t.gameDay());
                    m.put("tier", t.tier());
                    m.put("reason", t.reason());
                    m.put("urgency", t.urgency());
                    m.put("layers", t.layers().values().stream().map(l -> {
                        Map<String, Object> lm = new java.util.LinkedHashMap<>();
                        lm.put("layer", l.layer());
                        lm.put("count", l.count());
                        lm.put("tokens", l.tokens());
                        return lm;
                    }).toList());
                    return m;
                }).toList());
    }

    /** Converts a fuzz state VO into a map that serializes cleanly to JSON. */
    private Map<String, Object> fuzzVo(com.holzyn.actor.domain.memory.service.L1FuzzificationService.FuzzStateVO vo) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", vo.id());
        m.put("memoryWorkingId", vo.memoryWorkingId());
        m.put("characterRef", vo.characterRef());
        m.put("originalContent", vo.originalContent());
        m.put("currentContent", vo.currentContent());
        m.put("fuzzLevel", vo.fuzzLevel());
        m.put("lastFuzzGameSecond", vo.lastFuzzGameSecond());
        m.put("nextFuzzGameSecond", vo.nextFuzzGameSecond());
        m.put("fuzzCount", vo.fuzzCount());
        m.put("fuzzHistory", vo.fuzzHistory());
        m.put("retrievalCount", vo.retrievalCount());
        m.put("importanceScore", vo.importanceScore());
        m.put("embeddingNoise", vo.embeddingNoise());
        m.put("status", vo.status());
        m.put("distilledMemoryId", vo.distilledMemoryId());
        return m;
    }
}
