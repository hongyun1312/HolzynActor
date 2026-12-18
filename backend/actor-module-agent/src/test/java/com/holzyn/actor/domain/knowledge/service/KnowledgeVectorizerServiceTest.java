package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.shared.port.memory.KnowledgeVectorPort;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * KnowledgeVectorizerService 单元测试（重写）。
 *
 * <p><b>为什么整篇重写</b>：向量化的批大小、{@code embedAll} 分批、向量与分块的对应关系、
 * {@code scene=embedding} 的 trace 与用量记账， 起全部下沉到
 * {@code KnowledgeVectorPort} 的实现（infra-ai 侧 {@code KnowledgeVectorAdapter}）。
 * 本类现在只保留三件文档语义的事：embedding 供应商在不在、怎么分块、缓存何时失效——
 * 测试也只该断言这三件（再断言批次就是替适配器抄一遍实现）。</p>
 *
 * <p>职责：①embedding 未配置 → 静默跳过且仍然失效检索缓存；②已配置 → 分块后交给端口，
 * 缓存失效；③端口抛异常（入库失败）→ 异常照传，但缓存仍失效（finally 语义）；
 * ④removeDoc 委托端口并失效缓存。</p>
 */
class KnowledgeVectorizerServiceTest {

    private final KnowledgeVectorPort vectorPort = mock(KnowledgeVectorPort.class);
    private final KnowledgeRetrievalService retrievalService = mock(KnowledgeRetrievalService.class);

    private final KnowledgeVectorizerService svc = newVectorizer();

    /** 构造被测服务并把缓存失效钩子回填（该字段是可选注入，单测不加载 Spring 上下文）。 */
    private KnowledgeVectorizerService newVectorizer() {
        KnowledgeVectorizerService service = new KnowledgeVectorizerService(vectorPort);
        ReflectionTestUtils.setField(service, "retrievalService", retrievalService);
        return service;
    }

    /**
     * 未配置 embedding 供应商：静默跳过向量化，但检索缓存必须失效（文档已落库、内容可能已变）。
     */
    @Test
    void noEmbeddingConfigSkipsSilently() {
        when(vectorPort.embeddingAvailable(1L, 2L)).thenReturn(false);

        svc.vectorize(1L, 2L, 10L, "标题", null, "第一句。第二句。");

        verify(vectorPort, never()).vectorize(any(), any(), anyLong(), any(), any(), anyList());
        verify(retrievalService).invalidate(2L);
    }

    /**
     * 成功路径：分块后整批交给端口，缓存失效。
     */
    @Test
    void successDelegatesChunksToPort() {
        when(vectorPort.embeddingAvailable(1L, 2L)).thenReturn(true);

        svc.vectorize(1L, 2L, 10L, "标题", 3L, "第一句。第二句。第三句。");

        List<String> chunks = capturedChunks();
        assertTrue(chunks.size() == 1, "3 句合成 1 块（<500 字），实际 " + chunks.size());
        assertTrue(chunks.get(0).contains("第一句"), "分块正文必须保留原文");
        verify(vectorPort).vectorize(eq(1L), eq(2L), eq(10L), eq("标题"), eq(3L), eq(chunks));
        verify(retrievalService).invalidate(2L);
    }

    /**
     * 空内容：无分块 → 不调用端口，缓存仍失效。
     */
    @Test
    void blankContentSkipsPort() {
        when(vectorPort.embeddingAvailable(1L, 2L)).thenReturn(true);

        svc.vectorize(1L, 2L, 10L, "标题", null, "   ");

        verify(vectorPort, never()).vectorize(any(), any(), anyLong(), any(), any(), anyList());
        verify(retrievalService).invalidate(2L);
    }

    /**
     * 端口抛异常（入库失败）：异常照传，但缓存仍在 finally 里失效。
     */
    @Test
    void portFailureStillInvalidatesCache() {
        when(vectorPort.embeddingAvailable(1L, 2L)).thenReturn(true);
        doThrow(new RuntimeException("api down")).when(vectorPort)
                .vectorize(eq(1L), eq(2L), eq(10L), anyString(), isNull(), anyList());

        assertThrows(RuntimeException.class,
                () -> svc.vectorize(1L, 2L, 10L, "标题", null, "第一句。第二句。"));

        verify(retrievalService).invalidate(2L);
    }

    /**
     * removeDoc：委托端口清理并失效缓存。
     */
    @Test
    void removeDocDelegatesToStore() {
        svc.removeDoc(2L, 10L);

        verify(vectorPort).removeDoc(2L, 10L);
        verify(retrievalService).invalidate(2L);
    }

    /** 取出端口收到的分块列表（未调用时为空列表）。 */
    @SuppressWarnings("unchecked")
    private List<String> capturedChunks() {
        ArgumentCaptor<List<String>> cap = ArgumentCaptor.forClass(List.class);
        // docId 是原始 long：用 anyLong()，用 any() 会拆箱 null 直接 NPE
        verify(vectorPort, org.mockito.Mockito.atMost(1))
                .vectorize(any(), any(), anyLong(), any(), any(), cap.capture());
        List<String> value = cap.getAllValues().isEmpty() ? null : cap.getValue();
        return value == null ? List.of() : value;
    }
}
