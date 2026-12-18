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

package com.holzyn.actor.app.plugin.ai;

import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.app.wiring.EmbeddingPortAdapter;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.UsageMeter;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behaviour tests for EmbeddingPortAdapter.
 *
 * These two cases used to live in MemoryVectorServiceTest. They were written during the world run fix,
 * when the same memory text was embedded sixteen times in four minutes. Once the implementation moved into the
 * adapter, the cache moved out of the memory service with it, so the assertions moved too. Left on the service side
 * they could only verify "forwarded once", never the real promise that the same sentence is embedded only once.
 *
 * A mock model is used instead of the real interface because these tests assert the number of calls, that is whether
 * reuse works, not vector quality. A real call is slow, not reproducible, and spends real tokens.
 */
class EmbeddingPortAdapterTest {

    private static final AiProviderConfig CFG =
            new AiProviderConfig(67L, "https://x/v1", "sk", "embedding-model", false);

    private ModelApiService modelApiService;
    private DynamicEmbeddingModelFactory factory;
    private AiCallTraceService traceService;
    private UsageMeter usageMeter;
    private dev.langchain4j.model.openai.OpenAiEmbeddingModel embModel;

    @BeforeEach
    void setUp() {
        modelApiService = Mockito.mock(ModelApiService.class);
        factory = Mockito.mock(DynamicEmbeddingModelFactory.class);
        traceService = Mockito.mock(AiCallTraceService.class);
        usageMeter = Mockito.mock(UsageMeter.class);
        embModel = Mockito.mock(dev.langchain4j.model.openai.OpenAiEmbeddingModel.class);
        Mockito.when(modelApiService.resolveEmbeddingProvider(Mockito.any(), Mockito.any())).thenReturn(CFG);
        Mockito.when(factory.get(CFG)).thenReturn(embModel);
        // beginScene is never null in the real implementation, and without a stub it returns null, so the exception is
        // swallowed and the test turns falsely green.
        Mockito.when(traceService.beginScene(Mockito.any(), Mockito.anyString()))
                .thenReturn(Mockito.mock(AiCallTrace.class));
        Mockito.when(embModel.embed(Mockito.anyString()))
                .thenReturn(Response.from(new Embedding(new float[]{0.1f, 0.2f})));
    }

    private EmbeddingPortAdapter adapter(boolean cacheEnabled) {
        return new EmbeddingPortAdapter(modelApiService, factory, traceService, usageMeter, cacheEnabled, 5000);
    }

    @Test
    @DisplayName("同文本复用：同供应商同模型同文本只嵌入一次，不同文本各一次")
    void sameTextReusesVectorWithoutReembedding() {
        EmbeddingPortAdapter port = adapter(true);

        String text = "竹林茅舍 rest（歇息就寝）";
        assertArrayEquals(new float[]{0.1f, 0.2f}, port.embed(1L, 2L, text));
        assertArrayEquals(new float[]{0.1f, 0.2f}, port.embed(1L, 2L, text));
        port.embed(1L, 2L, "青禾村塾 rest（歇息就寝）");

        Mockito.verify(embModel, Mockito.times(2)).embed(Mockito.anyString());
        assertEquals(1L, port.textCacheHits(), "同文本复用命中 1 次");
        assertEquals(2L, port.embedCalls(), "真实嵌入 2 次（同文本只算一次）");
    }

    @Test
    @DisplayName("开关关闭：退回抓修前行为（每次写入都真实调用 embedding）")
    void textCacheDisabledAlwaysEmbeds() {
        EmbeddingPortAdapter port = adapter(false);

        port.embed(1L, 2L, "同一句文本");
        port.embed(1L, 2L, "同一句文本");

        Mockito.verify(embModel, Mockito.times(2)).embed(Mockito.anyString());
        assertEquals(0L, port.textCacheHits());
    }

    @Test
    @DisplayName("未配置供应商 / 空文本 → 返回 null（零阻断，调用方回退纯文本）")
    void unavailableProviderOrBlankTextReturnsNull() {
        Mockito.when(modelApiService.resolveEmbeddingProvider(Mockito.any(), Mockito.any())).thenReturn(null);

        EmbeddingPortAdapter port = adapter(true);

        assertNull(port.embed(1L, 2L, "文本"), "未配置供应商应返回 null");
        assertNull(port.embed(1L, 2L, "  "), "空文本应返回 null");
        assertTrue(port.embedCalls() == 0L);
    }
}
