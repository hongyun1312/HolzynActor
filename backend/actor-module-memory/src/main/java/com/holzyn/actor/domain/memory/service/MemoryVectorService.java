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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.AiProviderConfig;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.port.EmbeddingPort;
import com.holzyn.actor.shared.util.MemoryDedup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 记忆向量服务。
 * <p>职责：L1 short_term 短期事件记忆的<b>向量化 + 模糊噪声 + 混合检索分</b>——
 * 检索难度维度（设计 §3.1.2/§3.2 ③）：对记忆向量施加随 fuzz_level 增长的确定性高斯噪声
 * σ=fuzz_level×max-noise（seed=记忆 id+gameSecond 可复现），噪声越大向量相似度越低=越难命中。</p>
 * <ul>
 * <li><b>向量存储</b>：每项目一个 JSON 文件 {@code data/vector-store/<project>/memory-vectors.json}
 * （{memoryWorkingId: [float...]}），原子写（临时文件 + ATOMIC_MOVE）+ 进程锁，与知识向量库
 * 隔离（记忆向量不走 VectorStoreService 的文档分块语义，docId 即 memory_working.id）；</li>
 * <li><b>embedding 调用</b>：复用 ModelApiService.resolveEmbeddingProvider + DynamicEmbeddingModelFactory
 * （qwen3-embedding）；未配置供应商/调用失败 → 返回 null 零阻断（检索自动回退纯 Dice）；
 * 每次调用落 scene=embedding trace + 用量日志（对齐 KnowledgeVectorizerService 口径）；</li>
 * <li><b>模糊噪声</b>：{@link #applyNoiseAndStore}——对当前模糊文本重新向量化后叠加高斯噪声
 * （确定性种子），归一化后落盘；噪声幅度记录于 fuzz_state.embedding_noise；</li>
 * （默认 0.6/0.4 可配置；向量缺失自动退纯 Dice）。</li>
 * </ul>
 * <p>设计依据：《HolzynActor 记忆内核扩展_L1动态模糊与跨层级巩固_设计方案》§3.2 ③ +
 * 用户 决策 「必须引入 embedding 向量噪声」。</p>
 */
@Slf4j
@Service
public class MemoryVectorService {

    /** 向量文件名 */
    private static final String FILE_NAME = "memory-vectors.json";

    /** 混合分中向量相似度权重（默认 0.6；其余 0.4 给 Dice 文本重叠） */
    @Value("${holzyn.actor.memory.vector.hybrid-vec-weight:0.6}")
    private double hybridVecWeight;

    /** 文本向量化端口（模型调用 / 追踪 / 用量 / 同文本复用全部在实现侧） */
    private final EmbeddingPort embeddingPort;

    /** 本地数据目录（application.yml holzyn.actor.data-dir） */
    private final String dataDir;

    /** 向量库根目录覆盖（application.yml holzyn.actor.ai.vector-store-dir；空=数据目录/vector-store） */
    private final String vectorStoreDirOverride;

    /** 内存缓存：projectId → (memoryWorkingId → 向量)（懒加载，与文件同步） */
    private final Map<Long, Map<Long, float[]>> cache = new ConcurrentHashMap<>();

    /** 进程锁：projectId → 读写/落盘串行化 */
    private final Map<Long, ReentrantLock> locks = new ConcurrentHashMap<>();

    public MemoryVectorService(EmbeddingPort embeddingPort,
                               @Value("${holzyn.actor.data-dir:./data}") String dataDir,
                               @Value("${holzyn.actor.ai.vector-store-dir:}") String vectorStoreDirOverride) {
        this.embeddingPort = embeddingPort;
        this.dataDir = dataDir;
        this.vectorStoreDirOverride = vectorStoreDirOverride;
    }

    /**
     * 确定性随机源（R4b-B2；P150）：噪声流的唯一来源。
     *
     * <p><b>为什么用 setter 注入</b>：构造器已有 3 个参数且被 {@code MemoryVectorServiceTest}
     * 直接 new——改签名会让「只测噪声」的用例被迫补依赖。setter 注入不新增 {@code @Autowired}
     * 字段（ArchUnit R03 冻结库零增长），未装配时噪声路径 fail-closed 返回 false（零阻断）。</p>
     */
    private com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 注入确定性随机源（R4b-B2）。
     *
     * @param deterministicRandom 容器随机源（可空=未装配）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeterministicRandom(com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.deterministicRandom = deterministicRandom;
    }

    // ==================== 写入：向量化 + 落盘（写时向量化 original_content） ====================

    /**
     * 为一条 L1 short_term 记忆写入向量（写入路径调用：原始内容向量化）。
     *
     * @param userId 用户 ID（embedding 凭据归属；null 回退 1）
     *
     * @param projectId 项目 ID
     *
     * @param memoryWorkingId 记忆工作项 id（docId 语义）
     *
     * @param content 记忆文本（写入时=original_content）
     *
     * @return true=向量已写入；false=未配置供应商/调用失败（零阻断）
     */
    public boolean addVector(Long userId, Long projectId, Long memoryWorkingId, String content) {
        if (projectId == null || memoryWorkingId == null || content == null || content.isBlank()) {
            return false;
        }
        float[] vec = embed(userId, projectId, content);
        if (vec == null) {
            return false;
        }
        withLock(projectId, () -> {
            Map<Long, float[]> m = cache.computeIfAbsent(projectId, k -> new ConcurrentHashMap<>());
            m.put(memoryWorkingId, vec);
            persist(projectId);
        });
        return true;
    }

    /**
     * 模糊后重向量化 + 施加确定性高斯噪声并落盘（检索难度上升维度）。
     * 可复现（同一条记忆同一时刻噪声相同）。</p>
     *
     * @return true=已写入带噪向量；false=embedding 失败（保留旧向量，零阻断）
     */
    public boolean applyNoiseAndStore(Long userId, Long projectId, Long memoryWorkingId,
                                      String fuzzyContent, double sigma, long seed) {
        if (projectId == null || memoryWorkingId == null || fuzzyContent == null || fuzzyContent.isBlank()) {
            return false;
        }
        if (deterministicRandom == null) {
            // R4b-B2：没有容器随机源就不造噪声——宁可这条记忆保持原向量（零阻断），
            // 也不 new Random() 造出「同一条记忆两次重算不同」的不可复现向量。
            log.warn("[记忆向量] 未装配确定性随机源，跳过噪声重向量化（R4b-B2；检查 actor-runtime 装配）");
            return false;
        }
        float[] base = embed(userId, projectId, fuzzyContent);
        if (base == null) {
            return false;
        }
        float[] noisy = noise(base, Math.max(0.0, sigma), deterministicRandom.randomOf(seed));
        withLock(projectId, () -> {
            Map<Long, float[]> m = cache.computeIfAbsent(projectId, k -> new ConcurrentHashMap<>());
            m.put(memoryWorkingId, noisy);
            persist(projectId);
        });
        return true;
    }

    /**
     * 移除一条记忆向量（记忆删除/睡眠清洗琐事合并清理时同步清理，防检索命中陈旧向量）。
     */
    public void removeVector(Long projectId, Long memoryWorkingId) {
        if (projectId == null || memoryWorkingId == null) {
            return;
        }
        withLock(projectId, () -> {
            Map<Long, float[]> m = cache.get(projectId);
            if (m != null && m.remove(memoryWorkingId) != null) {
                persist(projectId);
            }
        });
    }

    // ==================== 读取：向量 + 混合检索分（检索路径调用） ====================

    /**
     * 取一条记忆向量（懒加载项目文件；缺失返回 null）。
     */
    public float[] vectorOf(Long projectId, Long memoryWorkingId) {
        if (projectId == null || memoryWorkingId == null) {
            return null;
        }
        Map<Long, float[]> m = cache.computeIfAbsent(projectId, k -> load(projectId));
        return m.get(memoryWorkingId);
    }

    /**
     * 混合检索分：relevance = vecWeight×cosine(query, mem) + (1−vecWeight)×Dice(query, content)。
     * <p>向量缺失（未配置供应商/未向量化）自动回退纯 Dice——零阻断；cosine 与 Dice 均 0~1。</p>
     */
    public double hybridRelevance(float[] queryVec, float[] memVec, String query, String content) {
        double vecScore = 0.0;
        if (queryVec != null && memVec != null) {
            vecScore = cosine(queryVec, memVec);
        }
        double diceScore = MemoryDedup.overlapScore(query, content);
        return clamp01(hybridVecWeight * vecScore + (1.0 - hybridVecWeight) * diceScore);
    }

    /** 余弦相似度（任一 null/维度不一致返回 0）。 */
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return 0.0;
        }
        double dot = 0.0, na = 0.0, nb = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na <= 0 || nb <= 0) {
            return 0.0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    /**
     * 高斯噪声叠加 + 归一化（确定性种子：同 seed 同输出）。
     *
     * <p><b>R4b-B2：随机流改为入参</b>。原来方法体里自建 {@code new Random(seed)}——静态方法
     * 拿不到容器随机源，只能就地造流，于是这一类就地造流点成了 {@code RandomSourceGuardTest}
     * 永远清不掉的白名单项。流由调用方（本类实例方法）从容器随机源派生，本方法退化成纯函数：
     * 同一条流同输出，测试传 {@code new Random(seed)} 即可复现改造前的值。</p>
     *
     * @param base 基准向量
     *
     * @param sigma 噪声强度（≥0）
     *
     * @param rnd 随机流（非空）
     *
     * @return 归一化后的带噪向量
     */
    static float[] noise(float[] base, double sigma, Random rnd) {
        float[] out = new float[base.length];
        double sumSq = 0.0;
        for (int i = 0; i < base.length; i++) {
            out[i] = base[i] + (float) (rnd.nextGaussian() * sigma);
            sumSq += out[i] * out[i];
        }
        if (sumSq > 0) {
            double norm = Math.sqrt(sumSq);
            for (int i = 0; i < out.length; i++) {
                out[i] = (float) (out[i] / norm);
            }
        }
        return out;
    }

    // ==================== embedding 调用（实现在 EmbeddingPortAdapter） ====================

    /**
     * 单条文本向量化：直接转发端口（未配置供应商 / 调用失败 → {@code null}，调用方回退纯 Dice）。
     *
     * <p>保留这层私有转发而不是把 6 个调用点改成 {@code embeddingPort.embed(...)}：
     * 「记忆侧怎么用向量」的语义留在这里（uid 归一化、零阻断），实现细节在适配器。</p>
     */
    private float[] embed(Long userId, Long projectId, String text) {
        return embeddingPort.embed(userId == null ? 1L : userId, projectId, text);
    }

    // ==================== 持久化（每项目一个 JSON：{memoryWorkingId: [float...]}，原子写） ====================

    /**
     * 懒加载某项目记忆向量（文件缺失/损坏回退空 Map——零阻断）。
     */
    private Map<Long, float[]> load(Long projectId) {
        Path file = fileOf(projectId);
        if (!Files.exists(file)) {
            return new ConcurrentHashMap<>();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            Map<Long, float[]> out = new ConcurrentHashMap<>();
            tools.jackson.databind.JsonNode root = new tools.jackson.databind.ObjectMapper().readTree(json);
            tools.jackson.databind.JsonNode arr = root.path("vectors");
            if (arr.isObject()) {
                for (var e : arr.properties()) {
                    try {
                        Long id = Long.parseLong(e.getKey());
                        tools.jackson.databind.JsonNode v = e.getValue();
                        float[] vec = new float[v.size()];
                        for (int i = 0; i < v.size(); i++) {
                            vec[i] = (float) v.get(i).asDouble(0.0);
                        }
                        out.put(id, vec);
                    } catch (Exception ignored) {
                        // 单条损坏跳过
                    }
                }
            }
            log.debug("[记忆向量] 加载项目 {} 记忆向量：{} 条", projectId, out.size());
            return out;
        } catch (Exception e) {
            log.warn("[记忆向量] 项目 {} 向量文件损坏/读取失败，回退空（零阻断）: {}", projectId, e.getMessage());
            return new ConcurrentHashMap<>();
        }
    }

    /**
     * 原子落盘（临时文件 + ATOMIC_MOVE）。
     */
    private void persist(Long projectId) {
        Path file = fileOf(projectId);
        try {
            Map<Long, float[]> m = cache.getOrDefault(projectId, Map.of());
            tools.jackson.databind.ObjectMapper om = new tools.jackson.databind.ObjectMapper();
            tools.jackson.databind.node.ObjectNode root = om.createObjectNode();
            tools.jackson.databind.node.ObjectNode vecs = om.createObjectNode();
            for (Map.Entry<Long, float[]> e : m.entrySet()) {
                tools.jackson.databind.node.ArrayNode arr = om.createArrayNode();
                for (float f : e.getValue()) {
                    arr.add(f);
                }
                vecs.set(String.valueOf(e.getKey()), arr);
            }
            root.set("vectors", vecs);
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, om.writeValueAsString(root), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            log.warn("[记忆向量] 项目 {} 落盘失败（内存态继续可用）: {}", projectId, e.getMessage());
        }
    }

    /** 记忆向量文件路径（与知识向量库同根目录，独立文件名隔离）。 */
    private Path fileOf(Long projectId) {
        String root = (vectorStoreDirOverride == null || vectorStoreDirOverride.isBlank())
                ? Path.of(dataDir, "vector-store").toString() : vectorStoreDirOverride;
        return Path.of(root).resolve(String.valueOf(projectId)).resolve(FILE_NAME);
    }

    /** 进程锁内执行。 */
    private void withLock(Long projectId, Runnable action) {
        ReentrantLock lock = locks.computeIfAbsent(projectId, k -> new ReentrantLock());
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }

    /** 钳制 0~1。 */
    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
