package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.character.vo.RelationDraftVO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import com.holzyn.actor.domain.character.service.CharacterRelationService;
import com.holzyn.actor.domain.character.service.CharacterService;

/**
 * Unit tests of the AI relation output parsing in CharacterRelationService.
 *
 * They verify parseDrafts across a top-level array, an object wrapper and a Markdown code block, and cover self-loop
 * filtering, duplicate removal, the default type, field truncation and the empty-input boundary.
 */
class CharacterRelationServiceTest {

    /** Top-level JSON array. */
    @Test
    void parseDraftsReadsTopLevelArray() {
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(
                "[{\"from\":\"奶糖\",\"to\":\"暖阳\",\"relationType\":\"师徒\",\"description\":\"传剑\"},"
                        + "{\"from\":\"雪球\",\"to\":\"奶糖\",\"relationType\":\"挚友\",\"description\":\"互相扶持\"}]");
        assertEquals(2, drafts.size());
        assertEquals("奶糖", drafts.get(0).from());
        assertEquals("暖阳", drafts.get(0).to());
        assertEquals("师徒", drafts.get(0).relationType());
        assertEquals("传剑", drafts.get(0).description());
    }

    /** Top-level object holding a relations array, as some models return {relations:[...]}. */
    @Test
    void parseDraftsReadsRelationsFieldObject() {
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(
                "{\"relations\":[{\"from\":\"林晚\",\"to\":\"沈夜\",\"relationType\":\"师徒\",\"description\":\"传剑\"}]}");
        assertEquals(1, drafts.size());
        assertEquals("林晚", drafts.get(0).from());
    }

    /** A Markdown code block wrapper with explanatory text before and after it. */
    @Test
    void parseDraftsStripsCodeFenceAndSurroundingText() {
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(
                "以下是识别到的关系：\n```json\n[{\"from\":\"奶糖\",\"to\":\"雪球\",\"relationType\":\"挚友\",\"description\":\"\"}]\n```\n完毕");
        assertEquals(1, drafts.size());
        assertEquals("挚友", drafts.get(0).relationType());
    }

    /** Self-loops where from equals to are filtered, drafts missing from or to are filtered, and duplicates of the same pair and type are removed. */
    @Test
    void parseDraftsFiltersSelfLoopAndDeduplicates() {
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(
                "[{\"from\":\"奶糖\",\"to\":\"奶糖\",\"relationType\":\"自我\",\"description\":\"自环\"},"
                        + "{\"from\":\"奶糖\",\"to\":\"暖阳\",\"relationType\":\"师徒\",\"description\":\"a\"},"
                        + "{\"from\":\"奶糖\",\"to\":\"暖阳\",\"relationType\":\"师徒\",\"description\":\"b\"},"
                        + "{\"from\":\"\",\"to\":\"暖阳\",\"relationType\":\"师徒\",\"description\":\"缺from\"},"
                        + "{\"from\":\"雪球\",\"to\":\"暖阳\",\"relationType\":\"\",\"description\":\"缺类型\"}]");
        assertEquals(2, drafts.size());
        // After deduplication the first entry is kept
        assertEquals("a", drafts.get(0).description());
        // A missing type falls back to the unknown-relation default
        assertEquals("未知关系", drafts.get(1).relationType());
    }

    /** Over-long relation types and descriptions are truncated, the type at 50 characters and the description at 255. */
    @Test
    void parseDraftsTruncatesOverlongFields() {
        String longType = "非".repeat(80);
        String longDesc = "描".repeat(400);
        List<RelationDraftVO> drafts = CharacterRelationService.parseDrafts(
                "[{\"from\":\"奶糖\",\"to\":\"暖阳\",\"relationType\":\"" + longType + "\",\"description\":\"" + longDesc + "\"}]");
        assertEquals(1, drafts.size());
        assertEquals(50, drafts.get(0).relationType().length());
        assertEquals(255, drafts.get(0).description().length());
    }

    /** Empty input, illegal JSON and an empty array all yield an empty list. */
    @Test
    void parseDraftsHandlesEmptyAndInvalidInput() {
        assertTrue(CharacterRelationService.parseDrafts(null).isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("").isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("   ").isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("不是 JSON").isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("[]").isEmpty());
        assertTrue(CharacterRelationService.parseDrafts("{\"relations\":[]}").isEmpty());
    }

    // ==================== D1 F6: parsing of the relation_refine AI output ====================

    /** Top-level JSON object: affinity, trust, relationState and description are all parsed. */
    @Test
    void parseRefineResultReadsTopLevelObject() {
        tools.jackson.databind.JsonNode node = CharacterRelationService.parseRefineResult(
                "{\"affinity\":45,\"trust\":60,\"relationState\":\"friend\",\"description\":\"相互扶持的挚友\",\"reason\":\"多次共同行动\"}");
        assertEquals(45, node.path("affinity").asInt());
        assertEquals(60, node.path("trust").asInt());
        assertEquals("friend", node.path("relationState").asText());
        assertEquals("相互扶持的挚友", node.path("description").asText());
    }

    /** Illegal JSON or a non-object output yields an empty object node without throwing, and the caller clamps the missing fields. */
    @Test
    void parseRefineResultFallsBackToEmptyObject() {
        tools.jackson.databind.JsonNode empty = CharacterRelationService.parseRefineResult("不是 JSON");
        assertTrue(empty.isObject());
        assertTrue(empty.isEmpty());
        tools.jackson.databind.JsonNode array = CharacterRelationService.parseRefineResult("[{\"a\":1}]");
        assertTrue(array.isEmpty(), "顶层数组视为解析失败");
    }

    // ==================== Governance batch 0, card 5: the widowed-partner guard (G-REMARRY-02) ====================

    /**
     * G-REMARRY-02, the widowed-partner guard of card 5, whose starting state is unknown and therefore run first and
     * decided later: a ROMANTIC relation must be filtered before it is set for a widowed character on the AI refine or
     * draft write path.
     *
     * The method under test is CharacterRelationService.batchSave, the path that applies AI drafts, which previously had
     * no coverage. The drafts hold npc:1 to npc:2 as ROMANTIC for a widowed character and npc:1 to npc:3 as ROMANTIC for
     * a living one, and the hard assertion is that the widowed candidate is rejected so no ROMANTIC row is written while
     * the living candidate is stored normally.
     */
    @Test
    void refineDraft_deadSpouseRejectedFromRomanticCandidate() {
        // ===== Build the real service by hand over an in-memory relation table fake =====
        com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository relationRepository =
                org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository.class);
        List<com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation> store = new java.util.ArrayList<>();
        org.mockito.Mockito.lenient().when(relationRepository.save(any()))
                .thenAnswer(inv -> {
                    com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation r = inv.getArgument(0);
                    if (r.getId() == null) {
                        r.setId((long) (store.size() + 1));
                    }
                    store.removeIf(x -> x.getId().equals(r.getId()));
                    store.add(r);
                    return r;
                });
        org.mockito.Mockito.lenient().doAnswer(inv -> {
            store.removeAll(inv.getArgument(0));
            return null;
        }).when(relationRepository).deleteAll(any());
        com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository characterRepository =
                org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
        com.holzyn.actor.domain.npc.profile.entity.ActorCharacter dead = new com.holzyn.actor.domain.npc.profile.entity.ActorCharacter();
        dead.setId(2L); dead.setProjectId(1L); dead.setName("白小满"); dead.setType("special");
        dead.setStage(com.holzyn.actor.domain.growth.stage.GrowthStage.DECEASED.name());
        com.holzyn.actor.domain.npc.profile.entity.ActorCharacter alive = new com.holzyn.actor.domain.npc.profile.entity.ActorCharacter();
        alive.setId(3L); alive.setProjectId(1L); alive.setName("李翠花"); alive.setType("common");
        alive.setStage(com.holzyn.actor.domain.growth.stage.GrowthStage.YOUTH.name());
        org.mockito.Mockito.lenient().when(characterRepository.findById(2L)).thenReturn(Optional.of(dead));
        org.mockito.Mockito.lenient().when(characterRepository.findById(3L)).thenReturn(Optional.of(alive));
        CharacterRelationService svc = new CharacterRelationService(
                org.mockito.Mockito.mock(CharacterService.class),
                relationRepository,
                characterRepository,
                org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.worldgen.WorldSeedPort.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class),
                org.mockito.Mockito.mock(com.holzyn.actor.ai.spring.AiSpringChatGateway.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.PromptCatalog.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRelationPort.class),
                org.mockito.Mockito.mock(com.holzyn.actor.shared.port.TraceContextPort.class));

        // ===== Trigger an AI draft import holding both the widowed ROMANTIC candidate and the living one =====
        var dto = new com.holzyn.actor.domain.character.dto.RelationBatchDTO("supplement", null, null,
                List.of(
                        new com.holzyn.actor.domain.character.vo.RelationDraftVO("npc:1", "npc:2", "ROMANTIC", "旧情难忘"),
                        new com.holzyn.actor.domain.character.vo.RelationDraftVO("npc:1", "npc:3", "ROMANTIC", "新相识")));

        svc.batchSave(1L, dto);

        // Hard assertion: the widowed candidate is rejected and no ROMANTIC row is written, while the living candidate
        // is stored normally
        assertEquals(1, store.size(), "亡偶候选被拒绝，生者候选正常");
        assertEquals("npc:3", store.get(0).getToRef(), "仅生者候选落库");
        assertEquals("ROMANTIC", store.get(0).getRelationType());
    }

    // ==================== Idempotent init relations: P2-3 removed the duplication in supplement mode ====================

    /** Builds the real service by hand over an in-memory relation table whose findByProjectId returns the live store, so deduplication can be compared against it. */
    private static class RelationHarness {
        final com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository relationRepository;
        final com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository characterRepository;
        final List<com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation> store =
                new java.util.ArrayList<>();
        final CharacterRelationService svc;

        RelationHarness() {
            relationRepository =
                    org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository.class);
            characterRepository =
                    org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class);
            org.mockito.Mockito.lenient().when(relationRepository.findByProjectId(any())).thenAnswer(inv -> store);
            org.mockito.Mockito.lenient().when(relationRepository.save(any()))
                    .thenAnswer(inv -> {
                        com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation r = inv.getArgument(0);
                        if (r.getId() == null) {
                            r.setId((long) (store.size() + 1));
                        }
                        store.removeIf(x -> x.getId() != null && x.getId().equals(r.getId()));
                        store.add(r);
                        return r;
                    });
            org.mockito.Mockito.lenient().doAnswer(inv -> {
                store.removeAll(inv.getArgument(0));
                return null;
            }).when(relationRepository).deleteAll(any());
            org.mockito.Mockito.lenient().when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any()))
                    .thenReturn(java.util.List.of());
            svc = new CharacterRelationService(
                    org.mockito.Mockito.mock(CharacterService.class),
                    relationRepository,
                    characterRepository,
                    org.mockito.Mockito.mock(com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.worldgen.WorldSeedPort.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.ai.spring.AiSpringChatGateway.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.UsageMeter.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.PromptCatalog.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.agent.AgentRelationPort.class),
                    org.mockito.Mockito.mock(com.holzyn.actor.shared.port.TraceContextPort.class));
        }

        /** A ghost endpoint relation row: id=0 and a name only. */
        com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation ghostRow(
                String from, String to, String type) {
            com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation r =
                    new com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation();
            r.setId((long) (store.size() + 1));
            r.setProjectId(1L);
            r.setFromCharacterId(0L);
            r.setToCharacterId(0L);
            r.setFromName(from);
            r.setToName(to);
            r.setRelationType(type);
            return r;
        }

        /** Invokes the supplement import with a draft list and receives added, skipped and total. */
        Map<String, Object> batch(List<com.holzyn.actor.domain.character.vo.RelationDraftVO> drafts) {
            return svc.batchSave(1L, new com.holzyn.actor.domain.character.dto.RelationBatchDTO(
                    "supplement", null, null, drafts));
        }

        static com.holzyn.actor.domain.character.vo.RelationDraftVO draft(String from, String to, String type) {
            return new com.holzyn.actor.domain.character.vo.RelationDraftVO(from, to, type, "描述");
        }
    }

    /** Supplement mode is idempotent: an existing pair of the same type and endpoints is skipped, giving added=0, skipped=1 and an unchanged table. */
    @Test
    void batchSaveSupplement_dedupsExistingPairType() {
        RelationHarness h = new RelationHarness();
        h.store.add(h.ghostRow("沈砚秋", "李翠花", "师徒"));

        Map<String, Object> result = h.batch(List.of(RelationHarness.draft("沈砚秋", "李翠花", "师徒")));

        assertEquals(0, result.get("added"), "已存在同对同类型 → 不重复入库");
        assertEquals(1, result.get("skipped"), "去重跳过 1 条");
        assertEquals(1, h.store.size(), "库中仍 1 条（重跑 init 收敛到同一状态）");
    }

    /** Supplement mode is idempotent across direction: A to B and B to A share the same key. */
    @Test
    void batchSaveSupplement_directionFlipTolerated() {
        RelationHarness h = new RelationHarness();
        h.store.add(h.ghostRow("沈砚秋", "李翠花", "师徒"));

        Map<String, Object> result = h.batch(List.of(RelationHarness.draft("李翠花", "沈砚秋", "师徒")));

        assertEquals(0, result.get("added"), "方向翻转不产生重复行");
        assertEquals(1, result.get("skipped"));
    }

    /** Supplement mode is idempotent only per type: different types may coexist, so mentor and neighbour are both legal. */
    @Test
    void batchSaveSupplement_differentTypeKept() {
        RelationHarness h = new RelationHarness();
        h.store.add(h.ghostRow("沈砚秋", "李翠花", "师徒"));

        Map<String, Object> result = h.batch(List.of(RelationHarness.draft("沈砚秋", "李翠花", "邻居")));

        assertEquals(1, result.get("added"), "不同类型非重复 → 正常新增");
        assertEquals(0, result.get("skipped"));
        assertEquals(2, h.store.size());
    }

    /** Supplement mode deduplicates within one batch, so the same draft appearing twice writes a single row. */
    @Test
    void batchSaveSupplement_withinBatchDedup() {
        RelationHarness h = new RelationHarness();

        Map<String, Object> result = h.batch(List.of(
                RelationHarness.draft("沈砚秋", "李翠花", "师徒"),
                RelationHarness.draft("沈砚秋", "李翠花", "师徒")));

        assertEquals(1, result.get("added"));
        assertEquals(1, result.get("skipped"), "批内第二次视为重复");
        assertEquals(1, h.store.size());
    }

    /** Supplement mode deduplicates across shapes, so a ghost row with id=0 and a formal endpoint of the same name and type after the character is profiled count as one. */
    @Test
    void batchSaveSupplement_ghostAndSpecialSameNameDedup() {
        RelationHarness h = new RelationHarness();
        h.store.add(h.ghostRow("张三", "李四", "邻居"));
        // Profiling the character turns Zhang San into special id=5 with the same name, so the draft resolves to the
        // formal endpoint
        com.holzyn.actor.domain.npc.profile.entity.ActorCharacter zhangSan =
                new com.holzyn.actor.domain.npc.profile.entity.ActorCharacter();
        zhangSan.setId(5L);
        zhangSan.setProjectId(1L);
        zhangSan.setName("张三");
        zhangSan.setType("special");
        org.mockito.Mockito.lenient().when(h.characterRepository.findByProjectIdAndDeletedOrderByIdAsc(1L, 0))
                .thenReturn(java.util.List.of(zhangSan));

        Map<String, Object> result = h.batch(List.of(RelationHarness.draft("张三", "李四", "邻居")));

        assertEquals(0, result.get("added"), "幽灵与正式端点同名同类型 → 视为同一关系");
        assertEquals(1, result.get("skipped"));
        assertEquals(1, h.store.size(), "不产生重复行（角色建档后重跑补充收敛）");
    }

    /** Rebuild mode clears the related range before writing, which is idempotent by nature and unaffected by deduplication. */
    @Test
    void batchSaveRebuild_clearsAndWritesAll() {
        RelationHarness h = new RelationHarness();
        h.store.add(h.ghostRow("旧关系", "旧目标", "师徒"));
        List<com.holzyn.actor.domain.character.vo.RelationDraftVO> drafts = List.of(
                RelationHarness.draft("沈砚秋", "李翠花", "师徒"),
                RelationHarness.draft("沈砚秋", "李翠花", "师徒"),
                RelationHarness.draft("林晚", "沈夜", "挚友"));

        Map<String, Object> result = h.svc.batchSave(1L,
                new com.holzyn.actor.domain.character.dto.RelationBatchDTO("rebuild", null, null, drafts));

        assertEquals(2, result.get("added"), "清空后写入（批内重复仍去重）");
        assertEquals(1, result.get("skipped"), "批内重复跳过");
        assertEquals(2, h.store.size(), "旧行已清空，只剩新写入");
        assertEquals(3, result.get("total"));
    }
}
