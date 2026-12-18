package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.domain.knowledge.entity.ActorKnowledgeDoc;
import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for WorldKnowledgeSyncService (knowledge base RAG adaptation, _03).
 *
 * Verifies the sync from a world setting to project level knowledge documents: (1) draft assembly (section mapping,
 * overview format, location gazetteer concatenation, blank section skipping); (2) the create path (saveAndFlush plus
 * vectorize); (3) idempotency, where unchanged content is not re-vectorized; (4) content change, which updates and
 * re-vectorizes; (5) zero work without a setting or locations; (6) existing character level documents stay untouched.
 */
class WorldKnowledgeSyncServiceTest {

    private final com.holzyn.actor.shared.port.worldgen.WorldSeedPort worldSettingRepository =
            mock(com.holzyn.actor.shared.port.worldgen.WorldSeedPort.class);
    private final com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository =
            mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
    private final ActorKnowledgeDocRepository docRepository = mock(ActorKnowledgeDocRepository.class);
    private final KnowledgeVectorizerService vectorizerService = mock(KnowledgeVectorizerService.class);

    private final WorldKnowledgeSyncService svc = new WorldKnowledgeSyncService(
            worldSettingRepository, locationRepository, docRepository, vectorizerService);

    /** Counter that hands out ids for newly created documents; the saveAndFlush mock writes them back as primary keys. */
    private int counter = 1000;

    private com.holzyn.actor.shared.dto.world.WorldSettingView setting() {
        return setting("青禾村坐落在青岳山东麓、灵溪河畔。", "① 沈氏宗族：村长一脉。", "灵气、灵脉、吐纳。",
                "完整世界观自由文本。");
    }

    private com.holzyn.actor.shared.dto.world.WorldSettingView setting(String geography, String factions,
                                                                String magicSystem, String freeText) {
        return new com.holzyn.actor.shared.dto.world.WorldSettingView(1L, 1L, 1, "青禾村 · 灵溪河畔的仙凡村落",
                "仙侠 / 东方玄幻", null, "大雍朝", geography, factions, magicSystem,
                "四季农时与节气物候。", "百年建村史。", freeText, null, null, 1, null, null, null);
    }

    private com.holzyn.actor.shared.dto.world.WorldLocationView location(Long id, String name, String type,
                                                                  String intro) {
        return new com.holzyn.actor.shared.dto.world.WorldLocationView(id, name, type, intro, null, null,
                null, null, null, null);
    }

    // ==================== Pure logic: draft assembly ====================

    /** Full assembly: six setting sections plus the location gazetteer yield seven drafts, each title mapping to one source section. */
    @Test
    void buildDraftsFullMapping() {
        // Overview fallback: an empty freeText does not matter as long as name, genre and era are present
        var ws = setting("青禾村坐落在青岳山东麓、灵溪河畔。", "① 沈氏宗族：村长一脉。", "灵气、灵脉、吐纳。", "");
        List<com.holzyn.actor.shared.dto.world.WorldLocationView> locs = List.of(
                location(1L, "云来茶馆", "茶馆", "临街二层小楼，茶香四溢。"),
                location(2L, "济世医馆", "医馆", "悬壶济世。"));
        Map<String, String> drafts = WorldKnowledgeSyncService.buildDrafts(ws, locs);
        assertEquals(7, drafts.size());
        // The first line of every body is the title anchor lead sentence followed by the raw text (anchor observation item, _07)
        assertStartsWithAnchor(drafts.get(WorldKnowledgeSyncService.TITLE_GEOGRAPHY),
                WorldKnowledgeSyncService.ANCHOR_GEOGRAPHY, "青禾村坐落在青岳山东麓、灵溪河畔。");
        assertStartsWithAnchor(drafts.get(WorldKnowledgeSyncService.TITLE_FACTIONS),
                WorldKnowledgeSyncService.ANCHOR_FACTIONS, "① 沈氏宗族：村长一脉。");
        assertStartsWithAnchor(drafts.get(WorldKnowledgeSyncService.TITLE_RULES),
                WorldKnowledgeSyncService.ANCHOR_RULES, "灵气、灵脉、吐纳。");
        assertStartsWithAnchor(drafts.get(WorldKnowledgeSyncService.TITLE_CULTURE),
                WorldKnowledgeSyncService.ANCHOR_CULTURE, "四季农时与节气物候。");
        assertStartsWithAnchor(drafts.get(WorldKnowledgeSyncService.TITLE_HISTORY),
                WorldKnowledgeSyncService.ANCHOR_HISTORY, "百年建村史。");
        // Overview: anchor lead sentence, name, genre and era, then freeText (omitted when blank)
        String overview = drafts.get(WorldKnowledgeSyncService.TITLE_OVERVIEW);
        assertTrue(overview.startsWith(WorldKnowledgeSyncService.ANCHOR_OVERVIEW));
        assertTrue(overview.contains("青禾村 · 灵溪河畔的仙凡村落"));
        assertTrue(overview.contains("题材：仙侠 / 东方玄幻"));
        assertTrue(overview.contains("时代：大雍朝"));
        assertFalse(overview.contains("完整世界观自由文本"));
    }

    /**
     * Anchor observation item: the first line of all seven bodies carries the title anchor lead sentence, and a body
     * that contains its own title anchor improves recall on both the vector and the topic word path.
     */
    @Test
    void buildDraftsAllDocsContainTitleAnchor() {
        var ws = setting();
        List<com.holzyn.actor.shared.dto.world.WorldLocationView> locs = List.of(location(1L, "云来茶馆", "茶馆", "临街二层小楼。"));
        Map<String, String> drafts = WorldKnowledgeSyncService.buildDrafts(ws, locs);
        assertEquals(7, drafts.size());
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_OVERVIEW).startsWith(WorldKnowledgeSyncService.ANCHOR_OVERVIEW));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_GEOGRAPHY).startsWith(WorldKnowledgeSyncService.ANCHOR_GEOGRAPHY));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_FACTIONS).startsWith(WorldKnowledgeSyncService.ANCHOR_FACTIONS));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_RULES).startsWith(WorldKnowledgeSyncService.ANCHOR_RULES));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_CULTURE).startsWith(WorldKnowledgeSyncService.ANCHOR_CULTURE));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_HISTORY).startsWith(WorldKnowledgeSyncService.ANCHOR_HISTORY));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_LOCATIONS).startsWith(WorldKnowledgeSyncService.ANCHOR_LOCATIONS));
        // The anchor itself appears (factions, geography, location gazetteer, and so on), direct evidence that the body contains its title anchor
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_FACTIONS).contains("势力"));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_GEOGRAPHY).contains("地理"));
        assertTrue(drafts.get(WorldKnowledgeSyncService.TITLE_LOCATIONS).contains("地点志"));
        // A line break follows the anchor line and the raw text is preserved verbatim
        String factions = drafts.get(WorldKnowledgeSyncService.TITLE_FACTIONS);
        assertTrue(factions.startsWith(WorldKnowledgeSyncService.ANCHOR_FACTIONS + "\n① 沈氏宗族：村长一脉。"));
    }

    private void assertStartsWithAnchor(String content, String anchor, String raw) {
        assertTrue(content.startsWith(anchor), "正文应以锚词引导句开头");
        assertTrue(content.indexOf(raw) > anchor.length(), "原文应保留在锚词行之后");
    }

    /** When the overview has freeText, the field injected from the knowledge base source, it is appended at the tail. */
    @Test
    void buildDraftsOverviewIncludesFreeText() {
        Map<String, String> drafts = WorldKnowledgeSyncService.buildDrafts(setting(), List.of());
        String overview = drafts.get(WorldKnowledgeSyncService.TITLE_OVERVIEW);
        assertTrue(overview.contains("完整世界观自由文本"));
        assertTrue(overview.indexOf("完整世界观自由文本") > overview.indexOf("时代："));
    }

    /** Location gazetteer concatenation writes one "name (type): intro" line per location and keeps the original order. */
    @Test
    void buildDraftsLocationsTextFormat() {
        List<com.holzyn.actor.shared.dto.world.WorldLocationView> locs = List.of(
                location(1L, "云来茶馆", "茶馆", "临街二层小楼。"),
                location(2L, "村口石牌坊", null, "百年石牌坊。"));
        String text = WorldKnowledgeSyncService.locationsText(locs);
        assertEquals("云来茶馆（茶馆）：临街二层小楼。\n村口石牌坊：百年石牌坊。", text);
    }

    /** Blank section skipping: a blank section produces no document, and a wholly empty setting produces no drafts. */
    @Test
    void buildDraftsSkipsBlankSegments() {
        var ws = setting("  ", null, "", "完整世界观自由文本。");
        Map<String, String> drafts = WorldKnowledgeSyncService.buildDrafts(ws, List.of());
        assertFalse(drafts.containsKey(WorldKnowledgeSyncService.TITLE_GEOGRAPHY));
        assertFalse(drafts.containsKey(WorldKnowledgeSyncService.TITLE_FACTIONS));
        assertFalse(drafts.containsKey(WorldKnowledgeSyncService.TITLE_RULES));
        assertTrue(drafts.containsKey(WorldKnowledgeSyncService.TITLE_OVERVIEW));
        assertTrue(drafts.containsKey(WorldKnowledgeSyncService.TITLE_CULTURE));

        var empty = new com.holzyn.actor.shared.dto.world.WorldSettingView(null, 1L, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertTrue(WorldKnowledgeSyncService.buildDrafts(empty, List.of()).isEmpty());
    }

    // ==================== Orchestration: sync ====================

    /** No world setting and no locations means zero work: no document lookup and no vectorization. */
    @Test
    void syncWithoutSettingAndLocationsIsNoop() {
        when(worldSettingRepository.latestSetting(1L)).thenReturn(null);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of());
        assertEquals(0, svc.syncWorldSetting(1L, 1L));
        verify(docRepository, never()).findByProjectIdOrderByIdAsc(anyLong());
        verifyNoInteractions(vectorizerService);
    }

    /** Create path: all seven documents are created (saveAndFlush supplies the primary keys), each is vectorized with a null character id, and the call returns 7. */
    @Test
    void syncCreatesAllDocsAndVectorizes() {
        when(worldSettingRepository.latestSetting(1L)).thenReturn(setting());
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(
                location(1L, "云来茶馆", "茶馆", "临街二层小楼。")));
        // Existing documents: only a character level one, whose characterId is non-null, so the project level set is brand new
        ActorKnowledgeDoc charDoc = new ActorKnowledgeDoc();
        charDoc.setId(100L);
        charDoc.setProjectId(1L);
        charDoc.setCharacterId(5L);
        charDoc.setTitle("知识领域");
        charDoc.setContent("农业、草药");
        when(docRepository.findByProjectIdOrderByIdAsc(1L)).thenReturn(List.of(charDoc));
        when(docRepository.saveAndFlush(any(ActorKnowledgeDoc.class))).thenAnswer(inv -> {
            ActorKnowledgeDoc d = inv.getArgument(0);
            if (d.getId() == null) d.setId(200L + counter++);
            return d;
        });

        int synced = svc.syncWorldSetting(7L, 1L);

        assertEquals(7, synced);
        verify(docRepository, times(7)).saveAndFlush(any(ActorKnowledgeDoc.class));
        // Every vectorization is project level, so characterId is null
        verify(vectorizerService, times(7))
                .vectorize(eq(7L), eq(1L), anyLong(), anyString(), isNull(), anyString());
        // The existing character level document stays untouched: it is neither saved nor vectorized
        verify(docRepository, never()).save(charDoc);
    }

    /** Idempotency: when no document content changed nothing is re-vectorized, so the call returns 0 and spends no embedding. */
    @Test
    void syncIdempotentSkipsUnchangedContent() {
        when(worldSettingRepository.latestSetting(1L)).thenReturn(setting());
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(
                location(1L, "云来茶馆", "茶馆", "临街二层小楼。")));
        // The existing project level documents match the setting source exactly: same content, anchor lead sentence included
        ActorKnowledgeDoc geo = doc(10L, WorldKnowledgeSyncService.TITLE_GEOGRAPHY,
                WorldKnowledgeSyncService.ANCHOR_GEOGRAPHY + "\n青禾村坐落在青岳山东麓、灵溪河畔。");
        ActorKnowledgeDoc fac = doc(11L, WorldKnowledgeSyncService.TITLE_FACTIONS,
                WorldKnowledgeSyncService.ANCHOR_FACTIONS + "\n① 沈氏宗族：村长一脉。");
        ActorKnowledgeDoc rules = doc(12L, WorldKnowledgeSyncService.TITLE_RULES,
                WorldKnowledgeSyncService.ANCHOR_RULES + "\n灵气、灵脉、吐纳。");
        ActorKnowledgeDoc cul = doc(13L, WorldKnowledgeSyncService.TITLE_CULTURE,
                WorldKnowledgeSyncService.ANCHOR_CULTURE + "\n四季农时与节气物候。");
        ActorKnowledgeDoc his = doc(14L, WorldKnowledgeSyncService.TITLE_HISTORY,
                WorldKnowledgeSyncService.ANCHOR_HISTORY + "\n百年建村史。");
        ActorKnowledgeDoc overview = doc(15L, WorldKnowledgeSyncService.TITLE_OVERVIEW,
                WorldKnowledgeSyncService.ANCHOR_OVERVIEW
                        + "\n【青禾村 · 灵溪河畔的仙凡村落】题材：仙侠 / 东方玄幻；时代：大雍朝\n完整世界观自由文本。");
        ActorKnowledgeDoc locs = doc(16L, WorldKnowledgeSyncService.TITLE_LOCATIONS,
                WorldKnowledgeSyncService.ANCHOR_LOCATIONS + "\n云来茶馆（茶馆）：临街二层小楼。");
        when(docRepository.findByProjectIdOrderByIdAsc(1L))
                .thenReturn(List.of(geo, fac, rules, cul, his, overview, locs));

        int synced = svc.syncWorldSetting(7L, 1L);

        assertEquals(0, synced);
        verify(docRepository, never()).saveAndFlush(any(ActorKnowledgeDoc.class));
        verifyNoInteractions(vectorizerService);
    }

    /** Content change: only the changed document is updated and re-vectorized while unchanged documents are skipped. */
    @Test
    void syncUpdatesOnlyChangedDocs() {
        when(worldSettingRepository.latestSetting(1L)).thenReturn(setting());
        when(locationRepository.locationsOf(1L)).thenReturn(List.of());
        // Existing state: the geography content is stale because the setting source moved on, while the culture content still matches (anchor lead sentence included)
        ActorKnowledgeDoc geo = doc(10L, WorldKnowledgeSyncService.TITLE_GEOGRAPHY, "旧地理设定。");
        ActorKnowledgeDoc cul = doc(13L, WorldKnowledgeSyncService.TITLE_CULTURE,
                WorldKnowledgeSyncService.ANCHOR_CULTURE + "\n四季农时与节气物候。");
        ActorKnowledgeDoc overview = doc(15L, WorldKnowledgeSyncService.TITLE_OVERVIEW,
                WorldKnowledgeSyncService.ANCHOR_OVERVIEW
                        + "\n【青禾村 · 灵溪河畔的仙凡村落】题材：仙侠 / 东方玄幻；时代：大雍朝\n完整世界观自由文本。");
        ActorKnowledgeDoc fac = doc(11L, WorldKnowledgeSyncService.TITLE_FACTIONS,
                WorldKnowledgeSyncService.ANCHOR_FACTIONS + "\n① 沈氏宗族：村长一脉。");
        ActorKnowledgeDoc rules = doc(12L, WorldKnowledgeSyncService.TITLE_RULES,
                WorldKnowledgeSyncService.ANCHOR_RULES + "\n灵气、灵脉、吐纳。");
        ActorKnowledgeDoc his = doc(14L, WorldKnowledgeSyncService.TITLE_HISTORY,
                WorldKnowledgeSyncService.ANCHOR_HISTORY + "\n百年建村史。");
        when(docRepository.findByProjectIdOrderByIdAsc(1L))
                .thenReturn(List.of(geo, fac, rules, cul, his, overview));
        when(docRepository.saveAndFlush(any(ActorKnowledgeDoc.class))).thenAnswer(inv -> inv.getArgument(0));

        int synced = svc.syncWorldSetting(7L, 1L);

        // Only geography is updated, so one document syncs, while the other five match and are skipped
        assertEquals(1, synced);
        verify(docRepository, times(1)).saveAndFlush(any(ActorKnowledgeDoc.class));
        verify(vectorizerService, times(1))
                .vectorize(eq(7L), eq(1L), eq(10L), eq(WorldKnowledgeSyncService.TITLE_GEOGRAPHY), isNull(),
                        eq(WorldKnowledgeSyncService.ANCHOR_GEOGRAPHY + "\n青禾村坐落在青岳山东麓、灵溪河畔。"));
    }

    /** A vectorization failure does not block the sync: the document is already persisted and falls back to text, and the remaining documents keep going. */
    @Test
    void syncContinuesWhenVectorizeThrows() {
        when(worldSettingRepository.latestSetting(1L)).thenReturn(setting());
        when(locationRepository.locationsOf(1L)).thenReturn(List.of());
        when(docRepository.findByProjectIdOrderByIdAsc(1L)).thenReturn(List.of());
        when(docRepository.saveAndFlush(any(ActorKnowledgeDoc.class))).thenAnswer(inv -> {
            ActorKnowledgeDoc d = inv.getArgument(0);
            if (d.getId() == null) d.setId(500L + counter++);
            return d;
        });
        org.mockito.Mockito.doThrow(new RuntimeException("embedding 供应商不可用"))
                .when(vectorizerService).vectorize(eq(7L), eq(1L), anyLong(), anyString(), isNull(), anyString());

        int synced = svc.syncWorldSetting(7L, 1L);

        // All six setting sections are persisted even though vectorization fails, because the text fallback does not block
        assertEquals(6, synced);
        verify(docRepository, times(6)).saveAndFlush(any(ActorKnowledgeDoc.class));
    }

    private ActorKnowledgeDoc doc(Long id, String title, String content) {
        ActorKnowledgeDoc d = new ActorKnowledgeDoc();
        d.setId(id);
        d.setProjectId(1L);
        d.setTitle(title);
        d.setContent(content);
        d.setStatus(1);
        return d;
    }
}
