package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.memory.KnowledgeVectorPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.knowledge.entity.ActorKnowledgeDoc;
import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.knowledge.vo.KnowledgeDocVO;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.knowledge.service.KnowledgeService;

/**
 * Unit tests of the four-state VO of a knowledge page in KnowledgeService, from of the AI access layer refactor, where
 * the state is judged against the vector store and the VO and front-end presentation structure were changed.
 *
 * They verify the four states decided by toVO. EMPTY when the content is empty. NOT_CONFIGURED when no embedding provider
 * is configured. VECTORIZED when the vector store holds a chunk for the document, with chunkCount above 0 and the
 * embedding model shown. FAILED when a provider is configured but the vector store holds nothing for the document, which
 * means vectorisation failed or never landed. All four take their evidence from VectorStoreService.docChunkCount rather
 * than the old embedding column.
 */
class KnowledgeServiceStoreStateTest {

    private final ActorKnowledgeDocRepository docRepository = mock(ActorKnowledgeDocRepository.class);
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort =
            mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
    private final ActorCharacterRepository characterRepository = mock(ActorCharacterRepository.class);
    private final IdentityPort currentUserProvider = mock(IdentityPort.class);
    private final KnowledgeRetrievalService retrievalService = mock(KnowledgeRetrievalService.class);
    private final KnowledgeVectorizerService vectorizerService = mock(KnowledgeVectorizerService.class);
    private final WorldKnowledgeSyncService worldKnowledgeSyncService = mock(WorldKnowledgeSyncService.class);
    private final CharacterKnowledgeCardSyncService characterKnowledgeCardSyncService =
            mock(CharacterKnowledgeCardSyncService.class);
    private final com.holzyn.actor.shared.port.memory.KnowledgeVectorPort vectorStoreService =
            mock(com.holzyn.actor.shared.port.memory.KnowledgeVectorPort.class);
    private final AiProviderPort modelApiService = mock(AiProviderPort.class);

    private KnowledgeService newService() {
        return new KnowledgeService(docRepository, projectPort,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                currentUserProvider, retrievalService, vectorizerService, worldKnowledgeSyncService,
                characterKnowledgeCardSyncService, vectorStoreService, modelApiService);
    }

    /** Base mocks: the current user, the project ownership and the embedding model name, preferring the project level and falling back to the user level. */
    private void baseMocks(boolean providerConfigured) {
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        // project ownership is decided through P17 existsForUser, so the project repository is no longer injected
        when(projectPort.existsForUser(2L, 1L)).thenReturn(true);
        if (providerConfigured) {
            when(modelApiService.embeddingProvider(1L, 2L))
                    .thenReturn(new AiProviderConfig(5L, "https://api.example.com/v1", "sk", "emb", false));
        } else {
            when(modelApiService.embeddingProvider(1L, 2L)).thenReturn(null);
        }
    }

    /** Builds a document entity. */
    private static ActorKnowledgeDoc doc(long id, String title, String content) {
        ActorKnowledgeDoc d = new ActorKnowledgeDoc();
        d.setId(id);
        d.setProjectId(2L);
        d.setCharacterId(null);
        d.setTitle(title);
        d.setContent(content);
        return d;
    }

    /**
     * 1. Empty content gives EMPTY, since there is nothing to chunk or vectorise.
     */
    @Test
    void emptyContentYieldsEmptyState() {
        baseMocks(true);
        ActorKnowledgeDoc d = doc(10L, "空文档", "   ");
        when(docRepository.findByProjectIdOrderByIdAsc(2L)).thenReturn(List.of(d));
        KnowledgeService svc = newService();
        KnowledgeDocVO vo = svc.list(2L).get(0);
        assertEquals(KnowledgeDocVO.STATE_EMPTY, vo.storeState());
        assertFalse(vo.vectorized());
        assertEquals(0, vo.chunkCount());
    }

    /**
     * 2. With no embedding provider configured the state is NOT_CONFIGURED, which the front end shows as a degradation
     * notice, and the vector store is never queried.
     */
    @Test
    void noProviderYieldsNotConfigured() {
        baseMocks(false);
        ActorKnowledgeDoc d = doc(10L, "世界规则", "禁灵咒：本世界禁止对人类使用禁灵咒。");
        when(docRepository.findByProjectIdOrderByIdAsc(2L)).thenReturn(List.of(d));
        KnowledgeService svc = newService();
        KnowledgeDocVO vo = svc.list(2L).get(0);
        assertEquals(KnowledgeDocVO.STATE_NOT_CONFIGURED, vo.storeState());
        assertFalse(vo.vectorized());
        assertNull(vo.embeddingModel());
    }

    /**
     * 3. When the vector store holds a chunk for the document the state is VECTORIZED, with chunkCount taken from the
     * vector store count and the embedding model shown.
     */
    @Test
    void storeHasDocYieldsVectorized() {
        baseMocks(true);
        ActorKnowledgeDoc d = doc(10L, "世界规则", "禁灵咒：本世界禁止对人类使用禁灵咒。");
        when(docRepository.findByProjectIdOrderByIdAsc(2L)).thenReturn(List.of(d));
        when(vectorStoreService.chunkCount(2L, 10L)).thenReturn(3);
        KnowledgeService svc = newService();
        KnowledgeDocVO vo = svc.list(2L).get(0);
        assertEquals(KnowledgeDocVO.STATE_VECTORIZED, vo.storeState());
        assertTrue(vo.vectorized());
        assertEquals(3, vo.chunkCount());
        assertEquals("emb", vo.embeddingModel());
    }

    /**
     * 4. With a provider configured but nothing in the vector store for the document the state is FAILED, meaning
     * vectorisation failed or never landed.
     */
    @Test
    void providerConfiguredButStoreMissingYieldsFailed() {
        baseMocks(true);
        ActorKnowledgeDoc d = doc(10L, "世界规则", "禁灵咒：本世界禁止对人类使用禁灵咒。");
        when(docRepository.findByProjectIdOrderByIdAsc(2L)).thenReturn(List.of(d));
        when(vectorStoreService.chunkCount(2L, 10L)).thenReturn(0);
        KnowledgeService svc = newService();
        KnowledgeDocVO vo = svc.list(2L).get(0);
        assertEquals(KnowledgeDocVO.STATE_FAILED, vo.storeState());
        assertFalse(vo.vectorized());
        assertEquals(0, vo.chunkCount());
        assertNull(vo.embeddingModel());
    }

    /**
     * A character-level document resolves characterName normally, which does not affect the four-state decision.
     */
    @Test
    void characterDocResolvesName() {
        baseMocks(true);
        ActorKnowledgeDoc d = new ActorKnowledgeDoc();
        d.setId(11L);
        d.setProjectId(2L);
        d.setCharacterId(3L);
        d.setTitle("角色设定");
        d.setContent("角色私密设定内容。");
        when(docRepository.findByProjectIdOrderByIdAsc(2L)).thenReturn(List.of(d));
        when(vectorStoreService.chunkCount(2L, 11L)).thenReturn(2);
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("罗小黑");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        KnowledgeService svc = newService();
        KnowledgeDocVO vo = svc.list(2L).get(0);
        assertEquals(KnowledgeDocVO.STATE_VECTORIZED, vo.storeState());
        assertEquals("罗小黑", vo.characterName());
        assertEquals(3L, vo.characterId());
    }
}
