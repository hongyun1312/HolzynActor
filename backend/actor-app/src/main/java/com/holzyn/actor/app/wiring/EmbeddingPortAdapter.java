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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.domain.settings.service.ModelApiService;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiProviderConfig;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.port.EmbeddingPort;
import com.holzyn.actor.shared.port.UsageMeter;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@link EmbeddingPort} 的过渡实现：把 {@code MemoryVectorService} 里那 60 行
 * LangChain4j 调用整体搬到这里。
 *
 * <p><b>为什么连「同文本复用缓存」也搬过来</b>：缓存的键是「供应商 id | 模型名 | 文本」，
 * 而供应商与模型名只有在能<b>解析配置</b>的这一侧才拿得到。留在记忆侧就必须先把配置反查出来再传进来，
 * 于是契约要多出两个参数、并且每个消费方（memory / knowledge / assistant）各建一份缓存。
 * 放在这里，一次调用就能命中三家共享的缓存。</p>
 *
 * <p><b>为什么失败只 warn 不抛</b>：见契约 javadoc——向量是可选增强，未配置供应商是默认安装下的常态。</p>
 *
 * <p><b>配置键沿用 {@code holzyn.actor.memory.vector.*}</b>：这两个开关历史上属于记忆模块，
 * 改键名会让既有 yml 与校验测试失效。搬到实现侧只改「谁读」，不改「叫什么」，
 * 直到 B5 决定它们到底归哪个域。</p>
 */
@Slf4j
public class EmbeddingPortAdapter implements EmbeddingPort {

    /** embedding 供应商解析（用户级 → 项目级默认）。 */
    private final ModelApiService modelApiService;

    /** 动态 embedding 模型工厂（配置变化惰性重建）。 */
    private final DynamicEmbeddingModelFactory embeddingModelFactory;

    /** AI 调用追踪（scene=embedding）。 */
    private final AiCallTraceService aiCallTraceService;

    /** 用量记账。 */
    private final UsageMeter usageMeter;

    /** 同文本向量复用开关。 */
    private final boolean textCacheEnabled;

    /** 复用缓存容量上限（超限整体清空）。 */
    private final int textCacheMax;

    /** 文本→向量复用缓存（键=供应商 id|模型|文本）。 */
    private final Map<String, float[]> textVectorCache = new ConcurrentHashMap<>();

    /** 复用命中次数。 */
    private final AtomicLong textCacheHits = new AtomicLong();

    /** 真实嵌入次数。 */
    private final AtomicLong embedCalls = new AtomicLong();

    /**
     * 构造。
     *
     * @param modelApiService 设置域模型 API 服务
     *
     * @param embeddingModelFactory 动态 embedding 模型工厂
     *
     * @param aiCallTraceService 调用追踪服务
     *
     * @param usageMeter 用量计量端口
     *
     * @param textCacheEnabled 同文本复用开关
     *
     * @param textCacheMax 复用缓存容量上限
     */
    public EmbeddingPortAdapter(ModelApiService modelApiService,
                                DynamicEmbeddingModelFactory embeddingModelFactory,
                                AiCallTraceService aiCallTraceService,
                                UsageMeter usageMeter,
                                boolean textCacheEnabled,
                                int textCacheMax) {
        this.modelApiService = modelApiService;
        this.embeddingModelFactory = embeddingModelFactory;
        this.aiCallTraceService = aiCallTraceService;
        this.usageMeter = usageMeter;
        this.textCacheEnabled = textCacheEnabled;
        this.textCacheMax = textCacheMax;
    }

    @Override
    public float[] embed(Long userId, Long projectId, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Long uid = userId == null ? 1L : userId;
        try {
            AiProviderConfig cfg = modelApiService.resolveEmbeddingProvider(uid, projectId);
            if (cfg == null) {
                return null;
            }
            // ① 同文本复用：同供应商同模型同文本 → 直接复用向量，不再打 embedding 接口
            String cacheKey = textCacheEnabled ? (cfg.id() + "|" + cfg.model() + "|" + text) : null;
            if (cacheKey != null) {
                float[] cached = textVectorCache.get(cacheKey);
                if (cached != null) {
                    textCacheHits.incrementAndGet();
                    return cached;
                }
            }
            long startMs = System.currentTimeMillis();
            AiCallTrace trace = aiCallTraceService.beginScene(projectId, "embedding");
            try {
                trace.setBaseUrl(cfg.baseUrl());
                trace.setStream(false);
                EmbeddingModel model = embeddingModelFactory.get(cfg);
                Response<Embedding> resp = model.embed(text);
                Embedding emb = resp == null ? null : resp.content();
                if (emb == null || emb.vector() == null) {
                    throw new IllegalStateException("embedding 响应为空");
                }
                embedCalls.incrementAndGet();
                int prompt = resp.tokenUsage() == null || resp.tokenUsage().inputTokenCount() == null
                        ? 0 : resp.tokenUsage().inputTokenCount();
                trace.fillMessages(new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system",
                                "Embedding 供应商：" + cfg.baseUrl() + " 模型=" + cfg.model()),
                        new AiChatRequest.ChatMessage("user", text)), null, null));
                trace.markSuccess("向量化：维度 " + emb.dimension(), cfg.model(), prompt, 0, 0, 0, cfg.id());
                usageMeter.record(new AiUsageRecord(uid, projectId, null, null, cfg.model(), "embedding",
                        prompt, 0, 0, 0, (int) (System.currentTimeMillis() - startMs)));
                logAiCall(trace);
                // ② 写入复用缓存（同文本下次直接复用；容量超限整体清空防无界增长）
                if (cacheKey != null) {
                    if (textVectorCache.size() >= Math.max(1, textCacheMax)) {
                        textVectorCache.clear();
                    }
                    textVectorCache.put(cacheKey, emb.vector());
                }
                return emb.vector();
            } catch (Exception e) {
                trace.markFailure(e);
                logAiCall(trace);
                log.warn("[向量化] embedding 失败（零阻断，调用方回退纯文本）: project={} : {}",
                        projectId, e.getMessage());
                return null;
            } finally {
                aiCallTraceService.end(trace);
            }
        } catch (Exception e) {
            log.warn("[向量化] embedding 调用异常（零阻断）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /**
     * 实时日志（对齐 KnowledgeVectorizerService 口径）。
     *
     * @param trace 追踪句柄（非空）
     */
    private void logAiCall(AiCallTrace trace) {
        String status = trace.isDegraded() ? "degraded" : trace.getStatus();
        String err = trace.getErrorMessage() == null ? "" : " 错误=" + trace.getErrorMessage();
        log.info("[AI调用] scene=embedding project={} model={} 状态={} tokens={}/{} 耗时={}ms{}",
                trace.getProjectId(), trace.getModel() == null ? "-" : trace.getModel(), status,
                trace.getTokenIn(), trace.getTokenOut(), trace.getDurationMs(), err);
    }

    /**
     * 可观测计数（原 {@code MemoryVectorService.vectorStats} 的两项）。
     *
     * <p>故意不放进契约：没有生产调用方，只有诊断页面读它。等真有第二个读者时再决定它该长什么样。</p>
     *
     * @return 命中次数
     */
    public long textCacheHits() {
        return textCacheHits.get();
    }

    /**
     * 真实嵌入次数。
     *
     * @return 调用次数
     */
    public long embedCalls() {
        return embedCalls.get();
    }
}
