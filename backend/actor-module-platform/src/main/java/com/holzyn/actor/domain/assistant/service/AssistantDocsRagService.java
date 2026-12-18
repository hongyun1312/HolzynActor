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

package com.holzyn.actor.domain.assistant.service;

import com.holzyn.actor.shared.dto.platform.DocsHit;
import com.holzyn.actor.shared.port.platform.DocsRagPort;
import com.holzyn.actor.domain.assistant.config.AssistantProperties;
import com.holzyn.actor.domain.assistant.vo.AssistantSourceVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * 项目文档检索服务（docs/ 向量 RAG + 关键词降级）。
 * <p>职责：docs/ 目录 Markdown 文档的<b>向量化检索</b>（query → embedding → {@link VectorStoreService}
 * 相似度检索）与<b>关键词降级</b>（embedding 供应商未配置/向量化失败 → 本地关键词打分，
 * 并标注「检索降级」来源）。</p>
 * <p><b>索引生命周期</b>：懒加载 + 增量重建——首次检索触发全量切片+embedding，此后按文件
 * mtime 增量（新增/变更重嵌、删除清理）；向量与 embedding 经 P130 {@link DocsRagPort} 交给
 * infra-ai（每项目一个 store 的持久化 JSON），docs 使用<b>保留伪项目键 {@link #DOCS_PROJECT_ID}</b>
 * 与真实项目隔离（docs 是应用级知识，非项目级）。</p>
 * <p><b>审计</b>：检索命中标注来源 = 文档相对路径 + 章节；向量化失败即降级本地关键词打分。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantDocsRagService {

    /** docs 向量库保留伪项目键（与真实项目 id 空间隔离；真实项目 id ≥1） */
    public static final long DOCS_PROJECT_ID = -1L;

    /** 章节标题正则（Markdown 一级~四级标题）。 */
    private static final Pattern HEADING = Pattern.compile("(?m)^(#{1,4})\\s+(.+)$");

    /** 全量索引/重建互斥锁（防并发重复 embedding）。 */
    private final ReentrantLock indexLock = new ReentrantLock();

    /** 文档索引器（切片/向量化触发/增量）。 */
    private final DocsKnowledgeIndexer indexer;

    /** 文档向量端口（P130：infra-ai 的向量库与 embedding）。 */
    private final DocsRagPort docsRagPort;

    /** 助手配置。 */
    private final AssistantProperties properties;

    /**
     * 检索项目文档（向量优先，关键词降级）。
     *
     * @param projectId 项目 ID（索引/embedding 供应商解析用）
     * @param query     检索关键词或问题
     *
     * @return 命中列表（text + 来源标注）
     */
    public List<Hit> search(Long projectId, String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        if (!properties.isDocsIndexEnabled()) {
            return List.of();
        }
        try {
            indexer.ensureIndexed(projectId);
        } catch (Exception e) {
            log.warn("[助手·文档检索] docs 索引就绪失败，走关键词降级: {}", e.getMessage());
        }
        List<Hit> vectorHits = searchVector(projectId, query);
        if (!vectorHits.isEmpty()) {
            return vectorHits;
        }
        // 降级：关键词检索（标注降级来源）
        return searchKeyword(query);
    }

    /** 向量检索（embedding 供应商未配置/失败 → 空列表由上层降级关键词）。 */
    private List<Hit> searchVector(Long projectId, String query) {
        try {
            int topK = Math.max(1, properties.getDocsSearchTopK());
            List<DocsHit> hits = docsRagPort.search(1L, DOCS_PROJECT_ID, query, topK);
            List<Hit> out = new ArrayList<>(hits.size());
            for (DocsHit hit : hits) {
                String path = hit.title();
                out.add(new Hit(hit.text() == null ? "" : hit.text(),
                        new AssistantSourceVO("项目文档·向量检索",
                                (path == null || path.isBlank() ? "docs/?" : path)
                                        + "（相关度 " + String.format(Locale.ROOT, "%.2f", hit.score()) + "）")));
            }
            return out;
        } catch (Exception e) {
            log.warn("[助手·文档检索] 向量检索失败（降级关键词）: {}", e.getMessage());
            return List.of();
        }
    }

    /** 关键词降级检索（本地打分；来源标注「关键词检索·降级」）。 */
    private List<Hit> searchKeyword(String query) {
        try {
            List<DocsKnowledgeIndexer.DocChunk> chunks = indexer.chunks();
            if (chunks.isEmpty()) {
                return List.of();
            }
            List<String> terms = extractTerms(query);
            List<Map.Entry<DocsKnowledgeIndexer.DocChunk, Double>> scored = new ArrayList<>();
            for (DocsKnowledgeIndexer.DocChunk c : chunks) {
                double s = score(c.text(), terms);
                if (s > 0) {
                    scored.add(Map.entry(c, s));
                }
            }
            scored.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
            int topK = Math.max(1, properties.getDocsSearchTopK());
            return scored.stream().limit(topK)
                    .map(e -> new Hit(e.getKey().text(),
                            new AssistantSourceVO("项目文档·关键词检索（降级）",
                                    e.getKey().path())))
                    .toList();
        } catch (Exception e) {
            log.warn("[助手·文档检索] 关键词降级失败: {}", e.getMessage());
            return List.of();
        }
    }

    /** 文本关键词打分（术语包含加权 + 字符共现）。 */
    static double score(String text, List<String> terms) {
        if (text == null || text.isBlank() || terms.isEmpty()) {
            return 0;
        }
        String t = text.toLowerCase(Locale.ROOT);
        double s = 0;
        for (String term : terms) {
            if (term.length() >= 2 && t.contains(term)) {
                s += 2 + Math.min(4, count(t, term));
            }
        }
        return s;
    }

    /** 非重叠出现次数。 */
    private static int count(String text, String term) {
        int c = 0;
        int idx = 0;
        while ((idx = text.indexOf(term, idx)) >= 0) {
            c++;
            idx += term.length();
        }
        return c;
    }

    /** 抽取检索术语（空白/标点切分 → 2+ 字词；无词时退化为字符二元组）。 */
    static List<String> extractTerms(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<String> terms = new ArrayList<>();
        for (String part : q.split("[\\s，。！？、；：,.!?;:()（）\\[\\]\\{\\}“”\"'\\-—]")) {
            String p = part.trim();
            if (p.length() >= 2) {
                terms.add(p);
            }
        }
        if (terms.isEmpty() && q.length() >= 2) {
            for (int i = 0; i + 1 < q.length(); i++) {
                terms.add(q.substring(i, i + 2));
            }
        }
        return terms;
    }

    /** 索引状态（设置页/调试展示）。 */
    public Map<String, Object> status() {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("enabled", properties.isDocsIndexEnabled());
        out.put("indexDir", properties.getDocsIndexDir());
        out.put("chunkCount", indexer.chunkCount());
        out.put("docCount", indexer.docCount());
        out.put("vectorStoreChunks", docsRagPort.count(DOCS_PROJECT_ID));
        out.put("vectorBuilding", indexer.isVectorBuildRunning());
        out.put("lastError", indexer.lastError());
        return out;
    }

    /** 手动全量重建。 */
    public Map<String, Object> rebuild(Long projectId) {
        Map<String, Object> before = status();
        try {
            indexLock.lock();
            indexer.rebuild(projectId);
        } finally {
            indexLock.unlock();
        }
        Map<String, Object> after = status();
        after.put("before", before);
        return after;
    }

    /**
     * 检索命中。
     *
     * @param text    命中片段
     * @param source  来源标注（source/detail）
     */
    public record Hit(String text, AssistantSourceVO source) {
    }
}
