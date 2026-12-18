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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.LocationTypes;
import com.holzyn.actor.domain.world.dto.WorldLocationDTO;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.vo.WorldLocationVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 世界观地点表服务。
 * <p>职责：承载 /api/worlds/{id}/world-locations 全部业务逻辑——
 * ① 项目级地点 CRUD（列表/新增/修改/删除/编辑模式全量保存）；
 * ② AI 地点提取：从世界观「地理设定」文本识别地点并生成名称/类型/简介/重要度
 * （供新建项目解析流程与「地点详情」手动重新提取复用）。</p>
 * <p>数据来源：geography 文本（AI 提取）+ 手动维护；归属项目级（随 .holzyn 导入导出）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldLocationService {

    /** AI 提取输出最大 token（50 个地点 × 200 字简介 ≈ 10K+ token，故放宽） */
    private static final int EXTRACT_MAX_TOKENS = 16384;

    /** 提取失败最大重试次数 */
    private static final int MAX_RETRY = 2;

    /** 单次提取最大地点数（提升：适配 50K+ 字详细世界观的批量地点） */
    private static final int MAX_LOCATIONS = 50;

    /** 送入 AI 的地理文本最大长度（字符） */
    private static final int GEO_SOURCE_MAX = 8000;

    /** 字段长度上限（与 DTO 校验一致，服务层兜底截断） */
    private static final int NAME_MAX = 100;
    private static final int TYPE_MAX = 50;
    private static final int INTRO_MAX = 2000;

    private final WorldLocationRepository repository;
    private final ActorWorldSettingRepository worldSettingRepository;
    private final AiGateway aiChatGateway;
    private final TraceContextPort traceContextPort;
    private final UsageMeter usageLogService;
    private final ObjectMapper objectMapper;

    /**
     * 地图运行面（T4 回填用：地图要素覆盖）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.MapRuntimePort mapRuntimePort;

    /**
     * 从地图要素回填地点中心坐标（1.1.3-beta.1 · T4）。
     *
     * <p><b>为什么要回填</b>：地图生成（S1~S4）只写 {@code actor_map_feature}，不写这张地点表；
     * 于是 mapgen 世界的地点 9 行 {@code center_x/center_z} 全是 null，所有「按中心圆反查区域」
     * 的调用方（区域描述、附近角色、目标落点解析）都只会拿到 null。地图要素本来就有坐标，
     * 差的只是把两边的同一样东西接起来。</p>
     *
     * <p><b>只按名字精确匹配</b>：不做模糊匹配，因为「把 A 地的坐标安给 B 地」比没有坐标更糟——
     * 前者会让人被派到一个名字对、位置错的地方，后者只是少一句区域描述（区域反查还有要素兜底）。</p>
     *
     * <p><b>只填空值</b>：已有中心的地点是人工/AI 编辑过的，绝不覆盖。</p>
     *
     * <p><b>为什么不做整方法事务</b>：这是尽力而为的回填——每行独立、只补 null、可重复执行。
     * 若包在一个事务里，任何一次查询/写入失败都会把事务标记成 rollback-only，即使这里
 * catch 了异常，方法返回时仍会抛 {@code UnexpectedRollbackException}（实测：
     * 开世界路径被 actor_world_map 缺失刷成 rollback-only）。逐行提交更符合“能补多少补多少”。</p>
     *
     * @param projectId 项目 ID
     * @return 回填的行数（0 = 没有可回填的，属正常：多数世界的地点名与要素名不同源）
     */
    public int backfillCentersFromMap(Long projectId) {
        if (projectId == null ) {
            return 0;
        }
        try {
            List<com.holzyn.actor.shared.dto.map.MapFeatureFootprint> features =
                    mapRuntimePort.featuresOfProject(projectId);
            if (features.isEmpty()) {
                return 0;
            }
            List<ActorWorldLocation> rows = repository.findByProjectIdOrderBySortOrderAscIdAsc(projectId);
            if (rows == null || rows.isEmpty()) {
                return 0;
            }
            java.util.Map<String, com.holzyn.actor.shared.dto.map.MapFeatureFootprint> byName =
                    new java.util.HashMap<>();
            for (com.holzyn.actor.shared.dto.map.MapFeatureFootprint f : features) {
                if (f == null || f.name() == null || f.name().isBlank()) {
                    continue;
                }
                byName.putIfAbsent(f.name().trim(), f);
            }
            if (byName.isEmpty()) {
                return 0;
            }
            int filled = 0;
            for (ActorWorldLocation loc : rows) {
                if (loc == null || loc.getName() == null) {
                    continue;
                }
                if (loc.getCenterX() != null && loc.getCenterZ() != null) {
                    continue;
                }
                com.holzyn.actor.shared.dto.map.MapFeatureFootprint f = byName.get(loc.getName().trim());
                if (f == null) {
                    continue;
                }
                loc.setCenterX(f.posX());
                loc.setCenterZ(f.posZ());
                if (loc.getRadius() == null) {
                    double w = f.sizeW() == null ? 0 : f.sizeW();
                    double d = f.sizeD() == null ? 0 : f.sizeD();
                    double r = Math.max(w, d) / 2.0 + 8.0;
                    loc.setRadius(Math.max(12.0, Math.min(60.0, r)));
                }
                repository.save(loc);
                filled++;
            }
            if (filled > 0) {
                log.info("[worldlocation] 地点中心回填完成：project={} 回填 {} / {} 行", projectId, filled, rows.size());
            } else {
                log.info("[worldlocation] 地点中心回填：project={} 无同名要素（{} 行地点），区域反查走要素兜底",
                        projectId, rows.size());
            }
            return filled;
        } catch (Exception e) {
            log.warn("[worldlocation] 地点中心回填失败（不影响世界运行）：project={} : {}", projectId, e.toString());
            return 0;
        }
    }

    /**
     * 查询某项目全部地点（排序稳定）。
     *
     * @param projectId 项目 ID
     *
     * @return 地点视图列表
     */
    public List<WorldLocationVO> list(Long projectId) {
        return repository.findByProjectIdOrderBySortOrderAscIdAsc(projectId).stream().map(this::toVO).toList();
    }

    /**
     * 地点。
     *
     * @param projectId 项目 ID
     *
     * @param dto 地点数据（名称必填）
     *
     * @return 新增后的视图
     */
    @Transactional
    public WorldLocationVO create(Long projectId, WorldLocationDTO dto) {
        if (dto == null || dto.getName() == null || dto.getName().isBlank()) {
            throw new BizException(400, "地点名称不能为空");
        }
        ActorWorldLocation entity = toEntity(projectId, dto);
        // 默认排到末尾
        int maxSort = repository.findByProjectId(projectId).stream()
                .mapToInt(l -> l.getSortOrder() == null ? 0 : l.getSortOrder()).max().orElse(0);
        if (entity.getSortOrder() == null) entity.setSortOrder(maxSort + 1);
        return toVO(repository.save(entity));
    }

    /**
     * 地点。
     *
     * @param projectId 项目 ID
     *
     * @param id 地点主键
     *
     * @param dto 地点数据（名称必填）
     *
     * @return 更新后的视图
     */
    @Transactional
    public WorldLocationVO update(Long projectId, Long id, WorldLocationDTO dto) {
        ActorWorldLocation entity = requireOwned(projectId, id);
        if (dto == null || dto.getName() == null || dto.getName().isBlank()) {
            throw new BizException(400, "地点名称不能为空");
        }
        entity.setName(truncate(dto.getName(), NAME_MAX));
        entity.setType(truncate(LocationTypes.normalize(dto.getName(), dto.getType()), TYPE_MAX));
        entity.setIntro(truncate(dto.getIntro(), INTRO_MAX));
        if (dto.getImportance() != null) entity.setImportance(clampImportance(dto.getImportance()));
        if (dto.getSortOrder() != null) entity.setSortOrder(dto.getSortOrder());
        return toVO(repository.save(entity));
    }

    /**
     * 删除地点。
     *
     * @param projectId 项目 ID
     *
     * @param id 地点主键
     */
    @Transactional
    public void delete(Long projectId, Long id) {
        ActorWorldLocation entity = requireOwned(projectId, id);
        repository.delete(entity);
    }

    /**
     * 编辑模式全量保存（增删改查一体）：按列表顺序整体替换该项目地点。
     * <p>前端「修改」进入编辑后，本地维护增删改，点保存时提交全量列表（排序=数组顺序）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param items 全量地点列表（含新增/修改/删除后的最终态）
     *
     * @return 保存后的全部地点视图
     */
    @Transactional
    public List<WorldLocationVO> batchReplace(Long projectId, List<WorldLocationDTO> items) {
        repository.findByProjectId(projectId).forEach(repository::delete);
        repository.flush();
        List<ActorWorldLocation> saved = new ArrayList<>();
        int i = 0;
        for (WorldLocationDTO dto : items) {
            if (dto == null || dto.getName() == null || dto.getName().isBlank()) {
                continue; // 跳过空名称行
            }
            ActorWorldLocation entity = toEntity(projectId, dto);
            entity.setSortOrder(i++);
            saved.add(repository.save(entity));
        }
        log.info("[地点表] 项目 {} 编辑模式全量保存 {} 条", projectId, saved.size());
        return saved.stream().map(this::toVO).toList();
    }

    /**
     * 从世界观文本 AI 提取地点（不落库，供解析流程/预览使用）。
     * <p>充日志：任务开始 + 每条地点提取成功各输出一行，便于观察进度与排查。</p>
     *
     * <p>入参是<b>用于提取地点的世界观文本</b>，不限于「地理设定」一节：场所名常出现在势力/历史/
     * 常识分节里（实测「开药铺的陈家」写在势力分节，只喂地理就永远提不出这间药铺）。
     * 标题字段仍叫 geography 是历史命名，改签名会牵动契约与既有调用方。</p>
     *
     * @param userId 归属用户 ID（AI 用量归属）
     *
     * @param geography 世界观设定文本（地理设定为主，可含其余分节）
     *
     * @return 地点列表（已清洗：去重/截断/重要度归一）
     */
    public List<WorldLocationDTO> extractFromGeography(Long userId, String geography) {
        if (geography == null || geography.isBlank()) {
            return List.of();
        }
        long start = System.currentTimeMillis();
        log.info("[地点提取] 任务开始：输入 {} 字", geography.length());
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                String prompt = buildExtractPrompt(truncate(geography, GEO_SOURCE_MAX));
                // jsonMode=false：顶层数组场景禁用 response_format=json_object。
                // 实测 judge-model 在 json_object 约束下会把「JSON 数组」折叠成单个对象
                //（只回一个地点），关掉后稳定返回 9 元数组；提示词本身已要求严格 JSON。
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.2, EXTRACT_MAX_TOKENS, false);
                AiChatResult result = traceContextPort.traceAiCall("location_extract", null, () ->
                        aiChatGateway.chatCompletion(userId, null, null, req));
                usageLogService.record(new AiUsageRecord(userId, null, null, result.providerId(),
                        result.model(), "location_extract", result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - start)));
                List<WorldLocationDTO> locations = parseLocationText(result.content());
                logLocations(locations);
                log.info("[地点提取] 第 {} 次成功：耗时 {}ms，提取地点 {} 个", attempt, System.currentTimeMillis() - start, locations.size());
                if (locations.isEmpty() && attempt < MAX_RETRY) {
                    // 空结果不算成功：空数组通常是模型没读懂地理设定，重试一次再判定失败
                    log.warn("[地点提取] 第 {} 次返回 0 个地点，重试", attempt);
                    continue;
                }
                return locations;
            } catch (Exception e) {
                lastError = e;
                log.warn("[地点提取] 第 {} 次失败: {}", attempt, e.getMessage());
            }
        }
        log.warn("[地点提取] 任务失败：{}", lastError == null ? "未知错误" : lastError.getMessage());
        throw new BizException(400, "地点提取失败：" + friendlyError(lastError) + "，请稍后重试或手动添加");
    }

    /**
     * 逐条输出地点提取日志（任务开始后，每生成一条地点输出一行）。
     *
     * @param locations 已解析的地点列表
     */
    private void logLocations(List<WorldLocationDTO> locations) {
        for (int i = 0; i < locations.size(); i++) {
            WorldLocationDTO d = locations.get(i);
            log.info("[地点提取] 已提取地点 #{}：名称={}，类型={}，重要度={}",
                    i + 1, d.getName(), d.getType(), d.getImportance());
        }
    }

    /**
     * AI 重新提取并合并（世界详情「地点详情」手动提取按钮）：
     * 基于已存地理文本提取新地点，仅追加「名称不存在」的地点，不删除手动维护的数据。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 合并后的全部地点
     */
    @Transactional
    public List<WorldLocationVO> extractAndMerge(Long userId, Long projectId) {
        String geography = worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(w -> w.getGeography()).orElse("");
        if (geography == null || geography.isBlank()) {
            throw new BizException(400, "当前项目暂无「地理设定」文本，无法 AI 提取；请先在世界观中填写地理设定");
        }
        List<WorldLocationDTO> extracted = extractFromGeography(userId, geography);
        if (extracted.isEmpty()) {
            throw new BizException(400, "地理设定中未识别到明确地点（AI 返回空），可手动添加");
        }
        // 合并：跳过与现有地点重名的（去重），追加到末尾
        Set<String> existing = new LinkedHashSet<>();
        repository.findByProjectId(projectId).forEach(l -> existing.add(norm(l.getName())));
        List<WorldLocationDTO> toAdd = extracted.stream()
                .filter(dto -> !existing.contains(norm(dto.getName())))
                .toList();
        if (toAdd.isEmpty()) {
            return list(projectId);
        }
        int maxSort = repository.findByProjectId(projectId).stream()
                .mapToInt(l -> l.getSortOrder() == null ? 0 : l.getSortOrder()).max().orElse(0);
        int i = 0;
        for (WorldLocationDTO dto : toAdd) {
            ActorWorldLocation entity = toEntity(projectId, dto);
            entity.setSortOrder(maxSort + 1 + i++);
            repository.save(entity);
        }
        log.info("[地点提取] 项目 {} 合并新增 {} 条（已有 {} 条）", projectId, toAdd.size(), existing.size());
        return list(projectId);
    }

    /**
     * 地点 AI 流式提取并合并（SSE 用，「AI 提取」按钮主路径）：
     * 基于已存地理文本，流式调用 AI 并<b>逐条回调</b>每条已提取地点（后端逐条日志 + 前端逐条显示），
     * 完成后与现有地点按名称去重合并入库。
     *
     * @param userId 归属用户 ID（AI 用量归属）
     *
     * @param projectId 项目 ID
     *
     * @param progress 进度回调（可为 null）：onStart / onLocation(每条) / onDone(新增数, 提取总数)
     */
    public void extractAndMergeStream(Long userId, Long projectId, LocationProgress progress) {
        String geography = worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(ActorWorldSetting::getGeography).orElse("");
        if (geography == null || geography.isBlank()) {
            throw new BizException(400, "当前项目暂无「地理设定」文本，无法 AI 提取；请先在世界观中填写地理设定");
        }
        log.info("[地点提取] 任务开始：项目={}，输入地理文本 {} 字", projectId, geography.length());
        if (progress != null) progress.onStart();
        long start = System.currentTimeMillis();
        List<WorldLocationDTO> extracted = extractStream(userId, geography, progress);
        if (extracted.isEmpty()) {
            log.warn("[地点提取] 任务结束：项目={}，AI 未识别到明确地点", projectId);
            if (progress != null) progress.onDone(0, 0);
            return;
        }
        // 与现有地点按名称去重，追加到末尾（流内重复项已在提取阶段去重）
        Set<String> existing = new LinkedHashSet<>();
        repository.findByProjectId(projectId).forEach(l -> existing.add(norm(l.getName())));
        int maxSort = repository.findByProjectId(projectId).stream()
                .mapToInt(l -> l.getSortOrder() == null ? 0 : l.getSortOrder()).max().orElse(0);
        int i = 0;
        int added = 0;
        for (WorldLocationDTO dto : extracted) {
            if (!existing.add(norm(dto.getName()))) {
                log.info("[地点提取] 跳过重复地点：{}（已存在）", dto.getName());
                continue;
            }
            ActorWorldLocation entity = toEntity(projectId, dto);
            entity.setSortOrder(maxSort + 1 + i++);
            repository.save(entity);
            added++;
            log.info("[地点提取] 已入库地点：{}（类型={}，重要度={}）", dto.getName(), dto.getType(), dto.getImportance());
        }
        log.info("[地点提取] 任务结束：项目={}，提取 {} 个，新增 {} 个，耗时 {}ms",
                projectId, extracted.size(), added, System.currentTimeMillis() - start);
        if (progress != null) progress.onDone(added, extracted.size());
    }

    /**
     * 流式 AI 提取地点（不落库）：使用 chatCompletionStream 逐 token 接收，
     * 通过 {@link IncrementalJsonArrayParser} 识别<b>完整的地点对象</b>并逐条回调 + 逐条日志，
     * 实现「生成一条就输出一条」；结束后以完整流式文本权威重解析兜底（补全可能遗漏的元素）。
     *
     * @param userId 归属用户 ID
     *
     * @param geography 世界观「地理设定」文本
     *
     * @param progress 进度回调（可为 null）
     *
     * @return 提取的地点列表（已去重）
     */
    public List<WorldLocationDTO> extractStream(Long userId, String geography, LocationProgress progress) {
        if (geography == null || geography.isBlank()) {
            return List.of();
        }
        // 注意：任务开始事件由调用方（extractAndMergeStream）统一发出，此处不再重复 onStart，避免 start 事件重复
        long start = System.currentTimeMillis();
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                String prompt = buildExtractPrompt(truncate(geography, GEO_SOURCE_MAX));
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ARRAY_ONLY),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.2, EXTRACT_MAX_TOKENS, false);
                List<WorldLocationDTO> collected = new ArrayList<>();
                Set<String> seen = new LinkedHashSet<>();
                StringBuilder fullText = new StringBuilder();
                AtomicInteger seq = new AtomicInteger(0);
                int[] tokens = new int[4]; // 0=prompt 1=completion 2=cacheHit 3=cacheMiss
                IncrementalJsonArrayParser parser = new IncrementalJsonArrayParser(elementRaw -> {
                    try {
                        WorldLocationDTO dto = parseLocationObject(elementRaw);
                        if (dto == null || dto.getName() == null || dto.getName().isBlank()) {
                            return;
                        }
                        if (!seen.add(norm(dto.getName()))) {
                            return; // 流内同名去重
                        }
                        collected.add(dto);
                        int n = seq.incrementAndGet();
                        log.info("[地点提取] 已提取地点 #{}：名称={}，类型={}，重要度={}",
                                n, dto.getName(), dto.getType(), dto.getImportance());
                        if (progress != null) progress.onLocation(dto);
                    } catch (Exception ex) {
                        log.warn("[地点提取] 流式元素解析跳过：{}", ex.getMessage());
                    }
                });
                traceContextPort.traceAiCall("location_extract", null, () -> {
                    aiChatGateway.chatCompletionStream(userId, null, null, req,
                            delta -> {
                                fullText.append(delta);
                                parser.feed(delta);
                            },
                            usage -> {
                                tokens[0] = usage.promptTokens();
                                tokens[1] = usage.completionTokens();
                                tokens[2] = usage.cacheHitTokens();
                                tokens[3] = usage.cacheMissTokens();
                            });
                    return null;
                });
                usageLogService.record(new AiUsageRecord(userId, null, null, null, null, "location_extract",
                        tokens[0], tokens[1], tokens[2], tokens[3],
                        (int) (System.currentTimeMillis() - start)));
                // 权威兜底：以完整流式文本重解析，补齐增量解析器可能遗漏的元素（如末尾未闭合对象/异常格式）
                try {
                    for (WorldLocationDTO dto : parseLocationText(fullText.toString())) {
                        if (seen.add(norm(dto.getName()))) {
                            collected.add(dto);
                            int n = seq.incrementAndGet();
                            log.info("[地点提取] 补全地点 #{}：名称={}，类型={}，重要度={}",
                                    n, dto.getName(), dto.getType(), dto.getImportance());
                            if (progress != null) progress.onLocation(dto);
                        }
                    }
                } catch (Exception e) {
                    log.warn("[地点提取] 权威重解析跳过（流式文本可能被截断）：{}", e.getMessage());
                }
                log.info("[地点提取] 流式第 {} 次成功：耗时 {}ms，提取地点 {} 个，token {}/{}",
                        attempt, System.currentTimeMillis() - start, collected.size(), tokens[0], tokens[1]);
                return collected;
            } catch (Exception e) {
                lastError = e;
                log.warn("[地点提取] 流式第 {} 次失败: {}", attempt, e.getMessage());
            }
        }
        log.warn("[地点提取] 流式任务失败：{}", lastError == null ? "未知错误" : lastError.getMessage());
        throw new BizException(400, "地点提取失败：" + friendlyError(lastError) + "，请稍后重试或手动添加");
    }

    /**
     * 地点提取进度回调（供 SSE 流式推送：任务开始 / 每条地点 / 完成）。
     */
    public interface LocationProgress {
        /**
         * 任务开始（AI 即将生成）。
         */
        default void onStart() {
        }

        /**
         * 每提取完一个地点回调一次。
         *
         * @param dto 已提取并清洗后的地点
         */
        void onLocation(WorldLocationDTO dto);

        /**
         * 全部完成。
         *
         * @param added 本次新增（入库）地点数
         *
         * @param extracted 本次提取地点总数
         */
        default void onDone(int added, int extracted) {
        }
    }

    /**
     * 流式 JSON 数组增量元素解析器：从模型逐 token 输出中识别<b>完整数组元素</b>（对象）并回调。
     * <p>目标输出形态：[ {...}, {...} ]。当某个元素的花括号配对闭合时，将该元素原始文本回调给
     * 业务层解析并逐条输出（后端逐条日志 + 前端逐条显示）。
     * 已处理：字符串内的花括号/转义、嵌套对象与嵌套数组、Markdown 代码块前后缀、顶层数组结尾。</p>
     */
    public static final class IncrementalJsonArrayParser {
        private final Consumer<String> onElement;
        private final StringBuilder buf = new StringBuilder();
        private boolean started;   // 是否已开始收集元素内容
        private boolean arrayEnded; // 顶层数组已结束（不再接收）
        private int braceDepth = 0; // 当前元素内花括号嵌套深度
        private int arrayDepth = 0; // 数组嵌套深度（含顶层）
        private boolean inString;
        private boolean escaped;

        /**
         * @param onElement 每识别到一个完整数组元素（JSON 对象文本）时的回调
         */
        public IncrementalJsonArrayParser(Consumer<String> onElement) {
            this.onElement = onElement;
        }

        /**
         * 喂入一段流式增量文本。
         *
         * @param chunk 模型增量输出（可拆行/拆字符，任意切分均可）
         */
        public void feed(String chunk) {
            if (arrayEnded || chunk == null || chunk.isEmpty()) {
                return;
            }
            for (int i = 0; i < chunk.length(); i++) {
                char c = chunk.charAt(i);
                if (arrayEnded) {
                    return;
                }
                if (inString) {
                    buf.append(c);
                    if (escaped) {
                        escaped = false;
                    } else if (c == '\\') {
                        escaped = true;
                    } else if (c == '"') {
                        inString = false;
                    }
                    continue;
                }
                switch (c) {
                    case '"' -> {
                        buf.append(c);
                        inString = true;
                        if (!started) started = true;
                    }
                    case '{' -> {
                        braceDepth++;
                        buf.append(c);
                        started = true;
                    }
                    case '}' -> {
                        braceDepth--;
                        buf.append(c);
                        if (braceDepth == 0 && started) {
                            emitElement();
                        }
                    }
                    case '[' -> {
                        arrayDepth++;
                        if (arrayDepth > 1 && started) {
                            // 元素内的嵌套数组：内容进入缓冲
                            buf.append(c);
                        }
                        // 顶层数组开始（arrayDepth==1）不进入缓冲
                    }
                    case ']' -> {
                        arrayDepth--;
                        if (arrayDepth <= 0 && started) {
                            // 顶层数组结束：丢弃未闭合残留
                            arrayEnded = true;
                            buf.setLength(0);
                            return;
                        }
                        if (started) {
                            buf.append(c);
                        }
                    }
                    default -> {
                        if (started) {
                            buf.append(c);
                        }
                    }
                }
            }
        }

        /** 当前元素已完整闭合：回调其文本并复位，准备收集下一个元素 */
        private void emitElement() {
            String raw = buf.toString().trim();
            buf.setLength(0);
            started = false;
            braceDepth = 0;
            if (!raw.isEmpty()) {
                onElement.accept(raw);
            }
        }
    }

    /**
     * 解析单个地点对象文本（流式增量元素的容错解析）。
     *
     * @param raw 单个 JSON 对象文本（如 {"name":...,"type":...,"intro":...,"importance":3}）
     *
     * @return 清洗后的地点 DTO；文本非法或名称缺失时返回 null
     */
    private WorldLocationDTO parseLocationObject(String raw) {
        try {
            JsonNode n = objectMapper.readTree(raw.trim());
            if (n == null || !n.isObject()) {
                return null;
            }
            String name = n.path("name").asText("").trim();
            if (name.isBlank()) {
                return null;
            }
            WorldLocationDTO dto = new WorldLocationDTO();
            dto.setName(truncate(name, NAME_MAX));
            dto.setType(truncate(LocationTypes.normalize(name, n.path("type").asText("")), TYPE_MAX));
            dto.setIntro(truncate(n.path("intro").asText(""), INTRO_MAX));
            dto.setImportance(clampImportance(n.path("importance").asInt(3)));
            return dto;
        } catch (Exception e) {
            return null;
        }
    }

    // ==================== 内部工具 ====================

    /** Build the extraction prompt: an explicit JSON schema plus constraints keep malformed output rare. */
    private String buildExtractPrompt(String worldText) {
        return """
                You are a world geographer. From the world setting below (its sections cover geography,
                factions, rules, customs, history and common sense), identify every explicitly named place
                and produce for each:
                - name: the place name (taken from the source text, never invented)
                - type: the place type, written in the same language as the name. Use one canonical value
                  from the matching list, or the closest one that applies.
                  Chinese names: 城市/城镇/村庄/街市/院落/店铺/作坊/酒馆/药铺/粮仓/森林/山脉/河流/湖泊/
                  王国/港口/码头/渡口/河渠/水井/学府/医馆/集市/广场/场馆/衙署/工场/车站/桥梁/楼宇/
                  遗迹/地标/盐田/平原/山地/林地.
                  English names: City/Town/Village/Street/Courtyard/Shop/Workshop/Inn/Temple/Warehouse/
                  Forest/Mountain/River/Lake/Harbour/Wharf/Ford/Channel/Well/School/Infirmary/Market/
                  Plaza/Library/Office/Factory/Station/Bridge/Building/Ruins/Landmark/Saltworks/Plain/
                  Hill/Woodland.
                  A built facility is typed as the facility, not as the landform it stands on: a station
                  beside a river is a station, a school is a school.
                - intro: a detailed introduction of 80-200 characters (where it is, how it looks, what it
                  is for, how it relates to the world), in the same language as the name
                - importance: an integer 1-5; 5 = vital to the world or its main plot, 3 = an ordinary place,
                  1 = minor

                Scope (none of these may be skipped):
                1. Natural features and administrative areas: mountains, rivers, roads, towns, villages, harbors,
                   ferries;
                2. Public buildings: ancestral halls, temples, government offices, academies, bridges, markets,
                   granaries;
                3. Operated places: shops, workshops, clinics, inns and taverns named after a house name - for
                   example "the Chen family that runs a pharmacy" becomes the entry 陈家药铺, preferring the
                   house name used in the source text;
                4. Residences, back courtyards and docks that characters treat as places to stay.

                Output a strict JSON array of at most 50 entries:
                [ { "name": "place name", "type": "type word", "intro": "introduction", "importance": 3 } ]

                Rules: output the JSON array itself only, with no Markdown fence and no text before or after it;
                output [] when the text names no place; when names collide keep only the most important entry;
                every place named anywhere in the source sections counts, so do not drop one merely because it
                appears only under factions or history.

                Variety: each entry must be a place with its own role. Do not list several variants of the
                same facility (east wharf / west wharf / old wharf): keep at most two of one kind, and only
                when the source text gives each a different function. A town of nine entries should read as
                nine different kinds of place, not as one wharf four times.

                —— World setting ——
                %s
                """.formatted(worldText);
    }

    /**
     * 解析 AI 输出为地点列表（增强容错：剥离说明/代码块、清洗尾部逗号、跳过空名、去重）。
     *
     * @param content 模型输出文本
     *
     * @return 地点列表（≤30）
     */
    private List<WorldLocationDTO> parseLocationText(String content) {
        String json = JsonUtil.extractJson(content);
        if (json == null) {
            throw new BizException("AI 未返回有效 JSON");
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(json);
        } catch (Exception e) {
            node = objectMapper.readTree(stripTrailingComma(json));
        }
        // 兼容「数组」「{locations:[...]}」「单个地点对象」三种输出形态
        JsonNode arr = node.isArray() ? node : node.path("locations");
        if (!arr.isArray() && node.isObject() && node.hasNonNull("name")) {
            arr = objectMapper.createArrayNode().add(node); // 模型只回了一个地点对象
        }
        List<WorldLocationDTO> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (arr != null && arr.isArray()) {
            for (JsonNode n : arr) {
                String name = n.path("name").asText("").trim();
                if (name.isBlank() || !seen.add(norm(name))) {
                    continue; // 跳过空名与重名
                }
                WorldLocationDTO dto = new WorldLocationDTO();
                dto.setName(truncate(name, NAME_MAX));
                dto.setType(truncate(LocationTypes.normalize(name, n.path("type").asText("")), TYPE_MAX));
                dto.setIntro(truncate(n.path("intro").asText(""), INTRO_MAX));
                dto.setImportance(clampImportance(n.path("importance").asInt(3)));
                out.add(dto);
                if (out.size() >= MAX_LOCATIONS) {
                    break;
                }
            }
        }
        return limitVariants(out);
    }

    /**
     * Types where a second entry rarely adds anything: four wharves and three bridges read as one
     * place written four times. Shops and dwellings are deliberately not capped - a market street
     * with six shopfronts is a real street, not a defect.
     */
    private static final Set<String> VARIANT_TYPES = Set.of(
            "码头", "港口", "渡口", "车站", "桥梁", "广场", "园林", "河渠");

    /** Keeps at most two entries of a variant-prone type, dropping the rest with a log line. */
    private static List<WorldLocationDTO> limitVariants(List<WorldLocationDTO> in) {
        Map<String, Integer> perType = new LinkedHashMap<>();
        List<WorldLocationDTO> out = new ArrayList<>();
        for (WorldLocationDTO dto : in) {
            String type = dto.getType() == null ? "" : dto.getType();
            if (!VARIANT_TYPES.contains(type)) {
                out.add(dto);
                continue;
            }
            int seen = perType.merge(type, 1, Integer::sum);
            if (seen <= 2) {
                out.add(dto);
            } else {
                log.info("[地点提取] 同类变体过多，丢弃「{}」（类型 {} 已有 2 处）", dto.getName(), type);
            }
        }
        return out;
    }

    /** 清洗 JSON 尾部多余逗号（如 [{...},] / {"a":1,}） */
    private static String stripTrailingComma(String json) {
        return json.replaceAll(",\\s*\\]", "]").replaceAll(",\\s*\\}", "}");
    }

    /** DTO → 实体（新建） */
    private ActorWorldLocation toEntity(Long projectId, WorldLocationDTO dto) {
        ActorWorldLocation entity = new ActorWorldLocation();
        entity.setProjectId(projectId);
        entity.setName(truncate(dto.getName(), NAME_MAX));
        entity.setType(truncate(LocationTypes.normalize(dto.getName(), dto.getType()), TYPE_MAX));
        entity.setIntro(truncate(dto.getIntro(), INTRO_MAX));
        entity.setImportance(clampImportance(dto.getImportance() == null ? 3 : dto.getImportance()));
        entity.setSortOrder(dto.getSortOrder() == null ? 0 : dto.getSortOrder());
        return entity;
    }

    /** 实体 → 视图 */
    private WorldLocationVO toVO(ActorWorldLocation e) {
        WorldLocationVO vo = new WorldLocationVO();
        vo.setId(e.getId());
        vo.setProjectId(e.getProjectId());
        vo.setName(e.getName());
        vo.setType(e.getType());
        vo.setIntro(e.getIntro());
        vo.setImportance(e.getImportance());
        vo.setSortOrder(e.getSortOrder());
        vo.setCreatedAt(e.getCreatedAt());
        vo.setUpdatedAt(e.getUpdatedAt());
        return vo;
    }

    /** 按项目+主键定位实体（不存在返回 404） */
    private ActorWorldLocation requireOwned(Long projectId, Long id) {
        return repository.findById(id)
                .filter(l -> projectId.equals(l.getProjectId()))
                .orElseThrow(() -> new BizException(404, "地点不存在或无权访问"));
    }

    /** 重要度归一（1-5） */
    private static int clampImportance(int v) {
        return Math.max(1, Math.min(5, v));
    }

    /** 名称归一（去空格/大小写，用于去重） */
    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    /** 字符串截断（null 安全） */
    private String truncate(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    /** 异常用户友好提示 */
    private String friendlyError(Exception e) {
        if (e instanceof BizException be) return be.getMessage();
        if (e instanceof com.holzyn.actor.shared.error.AiCallException ae) return ae.getMessage();
        return e.getMessage() == null ? "未知错误" : e.getMessage();
    }
}
