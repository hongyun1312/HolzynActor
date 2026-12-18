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

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.entity.ActorScene;
import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.domain.world.repository.ActorSceneRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 场景/地点服务。
 * <p>职责：承载 /api/worlds/{id}/scenes 系列接口——项目场景（地点）的增删改查，
 * 供世界演化「选择指定场景（地点）」与时间线事件关联使用。场景背景设定作为演化 AI 注入源。</p>
 * <p>新增：AI 自动填充场景（aiGenerate）——以「世界观设定 + 角色档案 + 已有场景」
 * 为数据源调用 AI 生成一批场景，每个场景记录 source（来源依据），保证有来源、逻辑自洽。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SceneService {

    /** 场景仓库 */
    private final ActorSceneRepository sceneRepository;

    /** 项目仓库 */
    private final com.holzyn.actor.shared.port.project.ProjectPort projectRepository;

    /** 世界观设定仓库（AI 自动填充数据源） */
    private final ActorWorldSettingRepository worldSettingRepository;

    /** 角色仓库（AI 自动填充数据源） */
    private final CharacterQueryPort characterQueryPort;

    /** AI Provider 路由（AI 自动填充调用） */
    private final AiGateway aiChatGateway;
    private final TraceContextPort traceContextPort;

    /** Prompt 模板服务（渲染 scene_generate 模板） */
    private final PromptCatalog promptTemplateService;

    /** 用量日志服务（记录 AI 调用消耗） */
    private final UsageMeter usageLogService;

    /** 当前用户解析器 */
    private final IdentityPort currentUserProvider;

    /** AI 场景生成温度（低温度保证结构稳定） */
    private static final double GEN_TEMPERATURE = 0.8;

    /** AI 场景生成最大输出 token */
    private static final int GEN_MAX_TOKENS = 2048;

    /** 单个角色档案送入 AI 的最大长度（控制输入 token 成本） */
    private static final int CHAR_DETAIL_LIMIT = 300;

    /**
     * 查询项目场景列表（启用优先、ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 场景视图列表
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Long projectId) {
        requireProject(projectId);
        return sceneRepository.findByProjectIdOrderByEnabledDescIdAsc(projectId).stream()
                .map(this::toVO).toList();
    }

    /**
     * 场景。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参：{name 必填, description, location, background}
     *
     * @return 新增后的场景视图
     */
    @Transactional
    public Map<String, Object> create(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String name = body == null ? null : str(body.get("name"));
        if (name == null || name.isBlank()) {
            throw new BizException(400, "场景名称不能为空");
        }
        ActorScene scene = new ActorScene();
        scene.setProjectId(projectId);
        scene.setName(name.trim());
        scene.setDescription(str(body.get("description")));
        scene.setLocation(str(body.get("location")));
        scene.setBackground(str(body.get("background")));
        scene.setSource(str(body.get("source")));
        scene = sceneRepository.save(scene);
        log.info("[场景] 新增：项目={} 场景={} 名称={}", projectId, scene.getId(), scene.getName());
        return toVO(scene);
    }

    /**
     * 编辑场景。
     *
     * @param id 场景主键
     *
     * @param body 入参
     *
     * @return 更新后的场景视图
     */
    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body) {
        ActorScene scene = requireScene(id);
        if (body.containsKey("name")) {
            String name = str(body.get("name"));
            if (name == null || name.isBlank()) {
                throw new BizException(400, "场景名称不能为空");
            }
            scene.setName(name.trim());
        }
        if (body.containsKey("description")) scene.setDescription(str(body.get("description")));
        if (body.containsKey("location")) scene.setLocation(str(body.get("location")));
        if (body.containsKey("background")) scene.setBackground(str(body.get("background")));
        if (body.containsKey("source")) scene.setSource(str(body.get("source")));
        if (body.containsKey("enabled")) {
            scene.setEnabled(Boolean.TRUE.equals(body.get("enabled")) ? 1 : 0);
        }
        scene = sceneRepository.save(scene);
        return toVO(scene);
    }

    /**
     * 删除场景。
     *
     * @param id 场景主键
     */
    @Transactional
    public void delete(Long id) {
        ActorScene scene = requireScene(id);
        sceneRepository.delete(scene);
        log.info("[场景] 删除：场景={} 项目={}", id, scene.getProjectId());
    }

    /**
     * AI 自动填充场景：以「世界观设定 + 角色档案 + 已有场景」为数据源调用 AI 生成一批场景。
     * <p>要求：每个场景带 source（来源依据，取自世界观/角色的哪部分设定），保证有来源、逻辑自洽；
     * 与已有场景不重复。AI 失败或输出无有效场景时抛出 BizException（用户可见中文提示）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param userId 归属用户 ID（AI 调用凭据归属）
     *
     * @param body 入参：{count? 生成数量 1~10，默认 3}
     *
     * @return 本次新增的场景视图列表
     */
    @Transactional
    public List<Map<String, Object>> aiGenerate(Long projectId, Long userId, Map<String, Object> body) {
        requireProject(projectId);
        int count = body == null ? 3 : (body.get("count") instanceof Number n ? n.intValue() : 3);
        count = Math.max(1, Math.min(count, 10));

        // ① 组装 AI 输入：世界观设定 + 角色档案 + 已有场景（防重复）
        String worldSetting = buildWorldSettingText(projectId);
        String charactersText = buildCharactersText(projectId);
        String existingScenes = sceneRepository.findByProjectIdOrderByEnabledDescIdAsc(projectId).stream()
                .map(ActorScene::getName).collect(Collectors.joining(", "));
        if (existingScenes.isBlank()) {
            existingScenes = "(none yet)";
        }

        // ② 渲染 scene_generate 模板并调用 AI（json_object 结构化输出）
        String prompt = promptTemplateService.render(userId, projectId, PromptCatalog.CODE_SCENE_GENERATE,
                PromptVars.fromMap(Map.of("count", String.valueOf(count),
                        "world_setting", worldSetting,
                        "characters", charactersText,
                        "existing_scenes", existingScenes)));
        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                new AiChatRequest.ChatMessage("user", prompt)), GEN_TEMPERATURE, GEN_MAX_TOKENS, true);
        long startMs = System.currentTimeMillis();
        AiChatResult result;
        try {
            // AI 调用埋点（调试前端）：scene=world_event（场景批量生成）
            result = traceContextPort.traceAiCall("world_event", null, () ->
                    aiChatGateway.chatCompletion(userId, projectId, null, req));
        } catch (Exception e) {
            // AI 不可用（未配置 API / 调用失败）：给出友好提示
            throw new BizException(400, "AI 生成失败：" + (e.getMessage() == null ? "请检查模型 API 配置" : e.getMessage()));
        }
        usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(), result.model(),
                "action", result.promptTokens(), result.completionTokens(),
                result.cacheHitTokens(), result.cacheMissTokens(),
                (int) (System.currentTimeMillis() - startMs)));

        // ③ 解析 AI 输出并落库（逐条校验名称，缺失跳过）
        List<Map<String, Object>> parsed = parseGenerated(result.content(), count);
        if (parsed.isEmpty()) {
            throw new BizException(400, "AI 未能生成有效场景，请重试或调整模型配置");
        }
        List<Map<String, Object>> created = new ArrayList<>();
        for (Map<String, Object> p : parsed) {
            ActorScene scene = new ActorScene();
            scene.setProjectId(projectId);
            scene.setName(str(p.get("name")));
            scene.setLocation(str(p.get("location")));
            scene.setDescription(str(p.get("description")));
            scene.setBackground(str(p.get("background")));
            scene.setSource(str(p.get("source")));
            if (scene.getName() == null || scene.getName().isBlank()) {
                continue;
            }
            scene = sceneRepository.save(scene);
            created.add(toVO(scene));
            log.info("[场景] AI 自动填充：项目={} 场景={} 名称={}", projectId, scene.getId(), scene.getName());
        }
        if (created.isEmpty()) {
            throw new BizException(400, "AI 输出无有效场景（名称缺失），请重试");
        }
        return created;
    }

    /**
     * Assemble the world-setting text (structured fields plus the free-form remainder) that feeds
     * scene generation.
     */
    private String buildWorldSettingText(Long projectId) {
        return worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(this::worldText)
                .orElse("(no world setting provided)");
    }

    /**
     * Render the world setting for the scene prompt through the shared digest.
     *
     * The stage used to build its own labelled copy, so a scene could be staged in an age the world
     * had not declared. Scene tier keeps the place and the customs without the whole backstory.
     */
    private String worldText(ActorWorldSetting w) {
        String body = com.holzyn.actor.shared.util.WorldSettingDigest.render(
                WorldSettingViews.of(w), com.holzyn.actor.shared.util.WorldSettingDigest.Budget.SCENE);
        return body.isEmpty() ? "(no world setting fields are filled in)" : body;
    }

    /** Assemble the character roster (name, title, home base, profile excerpt) used by scene generation. */
    private String buildCharactersText(Long projectId) {
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId);
        if (chars.isEmpty()) {
            return "(no characters yet)";
        }
        StringBuilder sb = new StringBuilder();
        for (CharacterProfileView ch : chars) {
            sb.append("- ").append(ch.name());
            if (ch.title() != null && !ch.title().isBlank()) {
                sb.append(" (").append(ch.title()).append(')');
            }
            if (ch.location() != null && !ch.location().isBlank()) {
                sb.append(", based at ").append(ch.location());
            }
            String detail = ch.detail();
            if (detail != null && !detail.isBlank()) {
                sb.append("\n  profile: ").append(clip(detail, CHAR_DETAIL_LIMIT));
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    /**
     * 解析 AI 生成的场景数组（静态纯逻辑，可单测）。
     * <p>规则：提取 JSON 数组 → 逐条取 name/location/description/background/source；
     * 名称缺失的条目跳过；最多取 count 条。</p>
     *
     * @param json AI 输出文本
     *
     * @param count 期望数量上限
     *
     * @return 解析出的场景列表（无有效数组返回空）
     */
    public static List<Map<String, Object>> parseGenerated(String json, int count) {
        if (json == null || count <= 0) {
            return List.of();
        }
        try {
            String extracted = JsonUtil.extractJson(json);
            if (extracted == null) {
                return List.of();
            }
            JsonNode node = new ObjectMapper().readTree(extracted);
            if (!node.isArray()) {
                return List.of();
            }
            List<Map<String, Object>> out = new ArrayList<>();
            for (JsonNode item : node) {
                if (out.size() >= count) {
                    break;
                }
                String name = item.path("name").asText("").trim();
                if (name.isBlank()) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", name);
                m.put("location", item.path("location").asText("").trim());
                m.put("description", item.path("description").asText("").trim());
                m.put("background", item.path("background").asText("").trim());
                m.put("source", item.path("source").asText("").trim());
                out.add(m);
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Truncate long text (null becomes an empty string). */
    private String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    /**
     * 场景实体 → 视图 Map。
     *
     * @param scene 场景实体
     *
     * @return 视图 Map
     */
    private Map<String, Object> toVO(ActorScene scene) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", scene.getId());
        m.put("projectId", scene.getProjectId());
        m.put("name", scene.getName());
        m.put("description", scene.getDescription());
        m.put("location", scene.getLocation());
        m.put("background", scene.getBackground());
        m.put("source", scene.getSource());
        m.put("enabled", scene.getEnabled());
        m.put("createdAt", scene.getCreatedAt());
        m.put("updatedAt", scene.getUpdatedAt());
        return m;
    }

    /**
     * 按主键查询场景（归属校验）。
     *
     * @param id 场景主键
     *
     * @return 场景实体
     */
    public ActorScene requireScene(Long id) {
        ActorScene scene = sceneRepository.findById(id)
                .orElseThrow(() -> new BizException(404, "场景不存在或无权访问"));
        requireProject(scene.getProjectId());
        return scene;
    }

    /**
     * 校验项目归属当前用户（越权抛 404）。
     *
     * @param projectId 项目 ID
     */
    private void requireProject(Long projectId) {
        Long userId = currentUserProvider.currentUserId();
        if (projectId == null || userId == null || !projectRepository.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }

    /**
     * 取值辅助：Object 转字符串。
     *
     * @param v 原始对象
     *
     * @return 字符串（null 返回 null）
     */
    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
