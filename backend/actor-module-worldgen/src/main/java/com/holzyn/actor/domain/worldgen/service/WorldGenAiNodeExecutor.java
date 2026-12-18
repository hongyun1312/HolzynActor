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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.view.WorldMode;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.domain.worldgen.config.WorldGenProperties;
import com.holzyn.actor.domain.worldgen.model.WorkflowDefinition;
import com.holzyn.actor.domain.worldgen.model.WorkflowNode;
import com.holzyn.actor.domain.worldgen.model.WorldGenDimensions;
import com.holzyn.actor.domain.worldgen.model.WorldGenStepType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 真实 Agent 节点执行器。
 * <p>职责：对 agent 节点执行「提示词模板落库 + 局部上下文组装 + json_mode 结构化输出 +
 * Schema 校验/自动修复/定向重试」：</p>
 * <ul>
 * <li><b>提示词合并策略</b>（方案 §3.3）：模板 = 节点 first_message 扩展——本执行器把
 * {@code actor_prompt_template} 的维度模板（worldgen_*，含 role/schema/JSON 铁律）渲染后
 * 拼接到节点 first_message（已含题材创意/前序维度，由 TaskRunner 填充）之前，
 * 局部上下文 = 前序维度产物注入【前序维度】段（TaskRunner 已完成）；</li>
 * <li><b>AI 调用</b>：经 {@link AiGateway#chatCompletion}（jsonMode=true，温度/上限取节点参数或全局配置），
 * {@link TraceContextPort#inTrace}（trace_id=taskId，节点/尝试贯穿）+ {@link TraceContextPort#traceAiCall}
 * （scene=worldgen，attempt=定向重试序号）记账 + trace；用量经 {@link UsageMeter} 落库；</li>
 * <li><b>输出校验</b>：{@link WorldGenSchemaValidator} 解析/校验/自动修复；失败定向重试
 * （schema-retry 次），并把上次错误作为提示回传；</li>
 * <li><b>检查点</b>：成功后按节点 outputFilePath 写 {@code world/*.json}（开关 checkpoint-enabled）；</li>
 * <li><b>开关</b>：总开关/真实 AI 关闭时回退桩占位输出（离线/空跑环境，链仍可跑通）。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorldGenAiNodeExecutor implements WorldGenNodeExecutor {

    /** Agent 语义名 → 提示词模板编码（对齐 agents.json 的 agentType 与方案 §5 模板落点） */
    static final Map<String, String> AGENT_TYPE_TO_PROMPT_CODE = Map.ofEntries(
            Map.entry("novel-worldbuilder-corelaws", PromptCatalog.CODE_WORLDGEN_CORELAWS),
            Map.entry("novel-worldbuilder-spacetime", PromptCatalog.CODE_WORLDGEN_SPACETIME),
            Map.entry("novel-worldbuilder-society", PromptCatalog.CODE_WORLDGEN_SOCIETY),
            // 日常版第三维：人际与营生（与 society 同槽位，按世界模式二选一）
            Map.entry("novel-worldbuilder-dailylife", PromptCatalog.CODE_WORLDGEN_DAILYLIFE),
            Map.entry("novel-worldbuilder-historyculture", PromptCatalog.CODE_WORLDGEN_HISTORYCULTURE),
            Map.entry("novel-worldbuilder-existence", PromptCatalog.CODE_WORLDGEN_EXISTENCE),
            Map.entry("novel-worldbuilder-information", PromptCatalog.CODE_WORLDGEN_INFORMATION),
            // character 工作流（_05）：阵容 + 逐角色深度 + 关系网
            Map.entry("holzyn-character-roster", PromptCatalog.CODE_WORLDGEN_CHARACTER_ROSTER),
            Map.entry("holzyn-character-depth", PromptCatalog.CODE_WORLDGEN_CHARACTER_DEPTH),
            Map.entry("holzyn-relation-web", PromptCatalog.CODE_WORLDGEN_RELATION_WEB),
            // story-plan 工作流（_06）：故事引擎（三层力学·世界版）+ 风格档案（风格宪法）
            Map.entry("novel-story-planner", PromptCatalog.CODE_WORLDGEN_STORY_PLAN),
            Map.entry("novel-style-profiler", PromptCatalog.CODE_WORLDGEN_STYLE_PROFILE));

    /**
     * 日常版专用提示词模板：同一槽位维度在两档世界里的字段集不同（日常世界没有力量体系、
     * 公理铁律与世界级禁忌），只能按档取模板，否则模型会按正常版字段产出、被判「缺少必填字段」。
     */
    static final Map<String, String> DAILY_AGENT_TYPE_TO_PROMPT_CODE = Map.of(
            "novel-worldbuilder-corelaws", PromptCatalog.CODE_WORLDGEN_CORELAWS_DAILY,
            "novel-worldbuilder-dailylife", PromptCatalog.CODE_WORLDGEN_DAILYLIFE,
            "novel-worldbuilder-historyculture", PromptCatalog.CODE_WORLDGEN_HISTORYCULTURE_DAILY,
            "novel-worldbuilder-existence", PromptCatalog.CODE_WORLDGEN_EXISTENCE_DAILY);

    /**
     * 解析节点使用的提示词模板编码（日常档优先，未命中回退通用映射）。
     *
     * <p>维度档由工作流编码决定，与 {@link WorldGenDimensions#profileOf(String)} 同源；
     * 校验侧读的是同一个判据，模板侧不能自己另判一套，否则又会出现「提示词按正常版出、
     * 校验按日常版收」的错位。</p>
     *
     * @param workflowCode 工作流编码（可空，空按正常档）
     *
     * @param agentType    Agent 语义名
     *
     * @return 模板编码；两档都没有对应模板时为 null
     */
    static String promptCodeOf(String workflowCode, String agentType) {
        if (agentType == null) {
            return null;
        }
        if (WorldGenDimensions.profileOf(workflowCode) == WorldMode.DAILY) {
            String daily = DAILY_AGENT_TYPE_TO_PROMPT_CODE.get(agentType);
            if (daily != null) {
                return daily;
            }
        }
        return AGENT_TYPE_TO_PROMPT_CODE.get(agentType);
    }

    /**
     * 扫出工作流定义里「没有提示词模板」的 Agent 节点（一次列全）。
     *
     * <p>模板映射与工作流定义分居两个模块：定义可以从库里读到（历史版本/可编辑），
     * 漏配只会在跑到那个维度时才失败，而此前的维度已经付过 AI 费。这里做一次静态扫描，
     * 让漏配在任务开跑前就暴露，并一次列出全部缺失项，而不是让用户按维度逐个碰。</p>
     *
     * @param def 工作流定义（可空；空定义返回空列表）
     *
     * @return 缺失模板的节点描述（空列表=全部有模板）
     */
    public static List<String> missingPromptTemplates(WorkflowDefinition def) {
        List<String> missing = new ArrayList<>();
        if (def == null || def.getNodes() == null) {
            return missing;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (WorkflowNode node : def.getNodes()) {
            if (node == null || node.getAgentType() == null || node.getAgentType().isBlank()) {
                continue;
            }
            String agentType = node.getAgentType();
            if (promptCodeOf(def.getCode(), agentType) != null || !seen.add(agentType)) {
                continue;
            }
            String label = node.getLabel() == null || node.getLabel().isBlank() ? agentType : node.getLabel();
            missing.add(label + "（" + agentType + "）");
        }
        return missing;
    }

    /** character 阵容 Agent 语义名 */
    static final String AGENT_ROSTER = "holzyn-character-roster";

    /** character 逐角色深度 Agent 语义名（batch 节点：对阵容每角色一次 AI 调用） */
    static final String AGENT_CHARACTER_DEPTH = "holzyn-character-depth";

    /** Relation web agent type: cast-to-cast edges plus the attached people the cast is missing. */
    static final String AGENT_RELATION_WEB = "holzyn-relation-web";

    /** story-plan 故事引擎 Agent 语义名（novel-story-planner，三层力学引擎·世界版） */
    static final String AGENT_STORY_PLANNER = "novel-story-planner";

    /** story-plan 风格档案 Agent 语义名（novel-style-profiler，世界风格宪法） */
    static final String AGENT_STYLE_PROFILER = "novel-style-profiler";

    /**
     * Ceiling of one node's output budget.
     *
     * The ceiling exists so a bad node parameter cannot ask for an absurd budget; it is not the
     * budget itself. 16384 because the relation web node legitimately needs it: eight characters with
     * two to four entries each, written by a reasoning model whose thinking tokens count against the
     * same budget, exhausted 8192 and the provider answered structured_output_failed with
     * finish_reason=length. Nodes that ask for less are unaffected.
     */
    private static final int MAX_TOKENS_CAP = 16384;

    /**
     * Language label handed to {@code {{language}}} when the task carries none.
     *
     * <p>Same source as the world's declared output language, so a task created without an explicit
     * language and a task created from the world setting can never disagree.</p>
     */
    static final String DEFAULT_LANGUAGE =
            com.holzyn.actor.shared.view.ContentLanguage.DEFAULT.promptLabel();

    private final AiGateway aiChatGateway;
    private final PromptCatalog promptCatalog;
    private final IdentityPort identityPort;
    private final UsageMeter usageMeter;
    private final TraceContextPort traceContextPort;
    private final WorldGenSchemaValidator schemaValidator;
    private final LocalArchiveService archiveService;
    private final WorldGenProperties props;

    /**
     * 本执行器精确接管 agent 类型节点。
     */
    @Override
    public String supportedNodeType() {
        return WorldGenStepType.AGENT;
    }

    /**
     * 执行 agent 节点（真实 AI 或开关关闭时桩占位）。
     *
     * @param ctx 节点执行上下文
     *
     * @return 执行结果（成功=校验通过的维度 JSON + Token 账本；失败=错误信息）
     */
    @Override
    public NodeExecutionResult execute(NodeExecutionContext ctx) {
        long start = System.currentTimeMillis();
        try {
            // 模拟失败钩子
            if (ctx.simulateFailNodeIds() != null && ctx.simulateFailNodeIds().contains(ctx.node().getId())) {
                String msg = "模拟失败（simulateFailNodeIds 命中）：node=" + ctx.node().getId();
                log.info("[worldgen] {}", msg);
                return NodeExecutionResult.failure(msg);
            }
            // 总开关 / 真实 AI 关闭 → 桩占位输出（空跑冒烟/离线环境）
            if (!props.isEnabled() || !props.isAiEnabled()) {
                return stubPlaceholder(ctx, start);
            }
            // ：batch 节点（逐角色深度生成）→ 独立执行路径
            if (isBatchNode(ctx)) {
                return executeBatch(ctx, start);
            }
            String promptCode = promptCodeOf(ctx.workflowCode(), ctx.node().getAgentType());
            if (promptCode == null) {
                return NodeExecutionResult.failure("未配置维度提示词模板（agentType=" + ctx.node().getAgentType() + "）");
            }

            Long userId = identityPort.currentUserId();
            Long projectId = ctx.projectId();
            // 语言（任务输入缺省取世界默认语言；模板/首消息统一按此约束产出语言）
            String language = ctx.taskInputs() == null ? DEFAULT_LANGUAGE
                    : ctx.taskInputs().getOrDefault("language", DEFAULT_LANGUAGE);
            String languageVal = language == null || language.isBlank() ? DEFAULT_LANGUAGE : language;

            // 合并策略：模板（role/schema/JSON 铁律，渲染 {{language}}）+ 节点 first_message（题材/前序维度）
            String templatePart = promptCatalog.render(userId, projectId, promptCode,
                    PromptVars.of("language", languageVal));
            String firstMessage = ctx.filledInput() == null ? "" : ctx.filledInput();
            String systemPrompt = promptCatalog.systemMessage(userId, projectId, promptCode,
                    PromptVars.of("language", languageVal));

            // 节点模型参数（温度/输出上限；缺省取全局配置）
            double temperature = numParam(ctx.node().getNodeParams(), "temperature", props.getTemperature());
            int maxTokens = (int) Math.min(MAX_TOKENS_CAP,
                    Math.max(1024, numParam(ctx.node().getNodeParams(), "max_tokens", props.getMaxTokens())));

            // 定向重试循环：首次调用 + schemaRetry 次修复重试（重试时把上次校验错误回传提示词）
            int totalAttempts = Math.max(1, props.getSchemaRetry() + 1);
            String lastError = null;
            for (int attempt = 1; attempt <= totalAttempts; attempt++) {
                String prompt = attempt == 1 ? (templatePart + "\n\n" + firstMessage)
                        : (templatePart + "\n\n" + firstMessage
                        + "\n\n【Previous output failed validation; fix it and reply again】\n"
                        + (lastError == null ? "" : lastError));
                AiChatResult result;
                try {
                    result = callAi(userId, projectId, systemPrompt, prompt, temperature, maxTokens,
                            ctx.taskId(), attempt, start);
                } catch (RuntimeException e) {
                    // Transport failures carry no output to validate, but they are exactly the case the
                    // retry budget is for: the local endpoint answers structured_output_failed on a
                    // small share of calls and the same request succeeds when re-sent. Burning the node
                    // (and the whole world build) on one bad sample is not acceptable.
                    lastError = "AI 调用失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
                    log.warn("[worldgen] AI 调用失败（第 {}/{} 次）：task={}, node={}, error={}",
                            attempt, totalAttempts, ctx.taskId(), ctx.node().getId(), lastError);
                    if (attempt == totalAttempts) {
                        return NodeExecutionResult.failure("Agent 节点执行异常：" + lastError);
                    }
                    continue;
                }
                try {
                    String validated = validateAgentOutput(ctx, result.content(), attempt == totalAttempts);
                    // 成功：写检查点文件 + 返回成功（带 Token 账本）
                    writeCheckpoint(ctx, validated);
                    long ms = System.currentTimeMillis() - start;
                    int tokenIn = result.promptTokens() == null ? 0 : result.promptTokens();
                    int tokenOut = result.completionTokens() == null ? 0 : result.completionTokens();
                    log.info("[worldgen] 维度生成成功：task={}, node={}, attempt={}, {}ms, tokens={}/{}",
                            ctx.taskId(), ctx.node().getId(), attempt, ms, tokenIn, tokenOut);
                    return NodeExecutionResult.success(validated, tokenIn, tokenOut, ms);
                } catch (BizException e) {
                    lastError = e.getMessage();
                    log.warn("[worldgen] 维度校验失败（第 {}/{} 次）：task={}, node={}, error={}",
                            attempt, totalAttempts, ctx.taskId(), ctx.node().getId(), lastError);
                }
            }
            return NodeExecutionResult.failure("维度「" + ctx.node().getLabel() + "」输出校验失败（已重试 "
                    + (totalAttempts - 1) + " 次）：" + (lastError == null ? "未知错误" : lastError));
        } catch (Exception e) {
            log.warn("[worldgen] Agent 节点执行异常：task={}, node={}, error={}",
                    ctx.taskId(), ctx.node().getId(), e.getMessage());
            return NodeExecutionResult.failure("Agent 节点执行异常：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
        }
    }

    /**
     * 调用 AI（json_mode 结构化输出；trace_id=taskId 贯穿 + scene=worldgen 记账 + 用量落库）。
     */
    private AiChatResult callAi(Long userId, Long projectId, String systemPrompt, String prompt,
                                double temperature, int maxTokens, Long taskId, int attempt, long start) {
        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", systemPrompt),
                new AiChatRequest.ChatMessage("user", prompt)), temperature, maxTokens, true);
        // trace 贯穿：任务级 trace_id（=taskId）包住一次节点调用，内层再按 attempt 建调用上下文。
        // 用单元素数组承接返回值：契约的 inTrace 是 Runnable（不把泛型返回值放进冻结签名，
        // 否则擦除后就是 Object，违反「签名禁 Object」）。
        AiChatResult[] holder = new AiChatResult[1];
        traceContextPort.inTrace(String.valueOf(taskId), () -> holder[0] =
                traceContextPort.traceAiCall("worldgen", null, attempt, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req)));
        AiChatResult result = holder[0];
        usageMeter.record(new AiUsageRecord(userId, projectId, null, result.providerId(), result.model(),
                "worldgen", result.promptTokens(), result.completionTokens(),
                result.cacheHitTokens(), result.cacheMissTokens(),
                (int) (System.currentTimeMillis() - start)));
        return result;
    }

    /**
     * 成功产物写检查点文件（开关 checkpoint-enabled + 节点 saveOutputToFile/outputFilePath）。
     */
    private void writeCheckpoint(NodeExecutionContext ctx, String validatedJson) {
        if (!props.isCheckpointEnabled() || ctx.projectId() == null) {
            return;
        }
        Boolean saveFile = ctx.node().getSaveOutputToFile();
        String outputPath = ctx.node().getOutputFilePath();
        if (saveFile == null || !saveFile || outputPath == null || outputPath.isBlank()) {
            return;
        }
        Path workspace = archiveService.taskWorkspace(ctx.projectId(), ctx.taskId());
        archiveService.writeJson(workspace, outputPath, validatedJson);
        log.info("[worldgen] 检查点已写盘：task={}, node={}, file={}", ctx.taskId(), ctx.node().getId(), outputPath);
    }

    /**
     * 维度键（由 Agent 语义名经 {@link WorldGenDimensions} 显式映射，如
     * novel-worldbuilder-corelaws → core_laws；注意语义名末段无下划线，不可字符串切分推导）。
     */
    private String dimKeyOf(NodeExecutionContext ctx) {
        String dimKey = WorldGenDimensions.dimKeyOf(ctx.node().getAgentType());
        return dimKey != null ? dimKey : ctx.node().getId();
    }

    /**
     * 开关关闭时的桩占位输出。
     */
    private NodeExecutionResult stubPlaceholder(NodeExecutionContext ctx, long start) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("stub", true);
        out.put("dimension", ctx.node().getLabel());
        out.put("nodeId", ctx.node().getId());
        out.put("premise", ctx.taskInputs() == null ? "" : ctx.taskInputs().getOrDefault("premise", ""));
        out.put("genre", ctx.taskInputs() == null ? "" : ctx.taskInputs().getOrDefault("genre", ""));
        out.put("language", ctx.taskInputs() == null ? "" : ctx.taskInputs().getOrDefault("language", DEFAULT_LANGUAGE));
        out.put("upstreamDimensions", new java.util.ArrayList<>(ctx.upstreamOutputs().keySet()));
        out.put("outputVariable", ctx.node().getOutputVariable());
        out.put("outputFilePath", ctx.node().getOutputFilePath());
        try {
            return NodeExecutionResult.success(new tools.jackson.databind.ObjectMapper().writeValueAsString(out),
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            return NodeExecutionResult.success("{\"stub\":true}", System.currentTimeMillis() - start);
        }
    }

    /**
     * 取节点参数数值（缺省回退默认值）。
     */
    private double numParam(Map<String, Object> params, String key, double def) {
        if (params == null) {
            return def;
        }
        Object v = params.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s);
            } catch (Exception ignored) {
                // 非数值按默认
            }
        }
        return def;
    }

    // ==================== character 工作流：batch 逐角色深度生成（_05） ====================

    /**
     * 是否 batch 节点（nodeParams.batch=true：对上游阵容数组逐角色循环 AI 调用）。
     *
     * @param ctx 节点执行上下文
     *
     * @return true=batch 节点
     */
    private boolean isBatchNode(NodeExecutionContext ctx) {
        Object batch = ctx.node().getNodeParams() == null ? null : ctx.node().getNodeParams().get("batch");
        return Boolean.TRUE.equals(batch);
    }

    /**
     * Agent output validation dispatch: the character roster also passes the age plan guard and the
     * dispersion guard, build dimensions go through the dimension Schema validator, story-plan engine
     * and style go through theirs.
     *
     * <p>Order matters. The age guard may rewrite ages, so the dispersion guard must read the corrected
     * roster: the sibling pair is checked against a planned age gap, and a stale age would report a
     * violation the model never wrote.</p>
     *
     * @param ctx node execution context
     *
     * @param content raw model output
     *
     * @param lastAttempt true when no retry budget is left (the guards then correct locally or accept
     *                    instead of spending an attempt)
     *
     * @return normalized JSON text
     *
     * @throws BizException validation failed
     */
    private String validateAgentOutput(NodeExecutionContext ctx, String content, boolean lastAttempt) {
        if (AGENT_ROSTER.equals(ctx.node().getAgentType())) {
            String validated = schemaValidator.validateRoster(content);
            int castCount = AgeDemography.parseCastSize(ctx.taskInputs() == null ? null
                    : ctx.taskInputs().get("castCount"));
            String aged = WorldGenCastAgeGuard.enforce(validated, ctx.projectId(), castCount, lastAttempt);
            return WorldGenCastPlanGuard.enforce(aged, ctx.projectId(), castCount, lastAttempt);
        }
        if (AGENT_STORY_PLANNER.equals(ctx.node().getAgentType())) {
            return schemaValidator.validateStoryPlan(content);
        }
        if (AGENT_RELATION_WEB.equals(ctx.node().getAgentType())) {
            String normalized;
            try {
                normalized = schemaValidator.validateRelationWeb(content);
            } catch (BizException e) {
                // A world without a relation web is still playable, and the residents step simply has
                // nothing to fill; failing the whole cast over the last sample is the worse trade.
                if (!lastAttempt) {
                    throw e;
                }
                log.warn("[worldgen] 关系网输出不可用，末次尝试放行空关系网：task={}, error={}",
                        ctx.taskId(), e.getMessage());
                return WorldGenSchemaValidator.EMPTY_RELATION_WEB;
            }
            WebCheck check = webCheckOf(ctx, normalized);
            if (check.fallsShort() && !lastAttempt) {
                // The design asks for two to four ties per character and for the cast to know each
                // other at all; a web that fails either bar is worth one more sample, which is
                // exactly what the retry budget is for.
                throw new BizException(check.retryMessage());
            }
            if (check.fallsShort()) {
                log.warn("[worldgen] 关系网仍不达下限，末次尝试放行：task={}，不足 {} 人，核心角色边 {}/{}",
                        ctx.taskId(), check.thinAnchors(), check.castEdges(), check.requiredCastEdges());
            }
            return normalized;
        }
        if (AGENT_STYLE_PROFILER.equals(ctx.node().getAgentType())) {
            return schemaValidator.validateStyleProfile(content);
        }
        return schemaValidator.validateAndRepair(
                com.holzyn.actor.domain.worldgen.model.WorldGenDimensions.profileOf(ctx.workflowCode()),
                dimKeyOf(ctx), content);
    }

    /**
     * How far the web falls short of what the design asks for.
     *
     * Two bars exist because they fail differently: a character with fewer than two ties is thin, and
     * a cast with almost no edges between its members is a list of strangers. Both are counted from
     * the same parse, so a retry is spent once rather than twice.
     */
    private record WebCheck(int thinAnchors, int castEdges, int requiredCastEdges) {

        /** Whether a retry is warranted. */
        boolean fallsShort() {
            return thinAnchors > 0 || castEdges < requiredCastEdges;
        }

        /** Prompt for the retry, naming the bar that was missed. */
        String retryMessage() {
            String thin = "关系网有 " + thinAnchors + " 位核心角色不足 "
                    + RelationWebParser.MIN_ENTRIES_PER_ANCHOR + " 条关系";
            String cast = "核心角色之间只有 " + castEdges + " 条关系，不足 " + requiredCastEdges + " 条";
            if (thinAnchors > 0 && castEdges < requiredCastEdges) {
                return thin + "，" + cast + "，请补齐后再回答";
            }
            return (thinAnchors > 0 ? thin : cast) + "，请补齐后再回答";
        }
    }

    /**
     * Reads the two shortfalls out of the web against the roster the node already holds upstream.
     *
     * When the roster is missing the check is skipped instead of guessing a cast: a wrong cast would
     * reject a web that is actually fine.
     */
    private WebCheck webCheckOf(NodeExecutionContext ctx, String normalizedWeb) {
        String rosterJson = ctx.upstreamOutputs() == null ? null
                : ctx.upstreamOutputs().get(WorldGenCharacterService.VAR_ROSTER_OUTPUT);
        if (rosterJson == null || rosterJson.isBlank()) {
            return new WebCheck(0, 0, 0);
        }
        java.util.List<RelationWebParser.CastMember> cast = RelationWebPersistService.castOf(rosterJson);
        RelationWebParser.Parsed parsed = RelationWebParser.parse(normalizedWeb, cast);
        int required = cast.isEmpty() ? 0 : (cast.size() + 1) / 2;
        return new WebCheck(parsed.thinAnchors(), parsed.edges().size(), required);
    }

    /**
     * batch 节点执行（agent_character_depth）：对阵容（上游 batchInputVariable 输出）逐角色
     * 渲染深度提示词并调用 AI，每角色独立校验 + 检查点落盘。
     * <p>要点：</p>
     * <ul>
     * <li><b>检查点跳过</b>：角色产物文件（batchOutputPattern 模板，如 characters/{name}.json）
     * 已存在 → 该角色跳过（节点重试不重复付 AI 费，防半截重跑白付）；</li>
     * <li><b>阵容截断</b>：超出 {@code holzyn.actor.worldgen.roster-limit}（默认 20）截断；</li>
     * <li><b>定向重试</b>：每角色 schemaRetry 次修复重试（与维度节点一致）；单角色失败 → 节点失败
     * （已成功角色检查点保留，重试时自动跳过）；</li>
     * <li><b>汇总输出</b>：{@code {"characters": [{name, skipped?, depth}]}} + Token 汇总。</li>
     * </ul>
     *
     * @param ctx 节点执行上下文
     *
     * @param start 节点开始时刻（耗时记账）
     *
     * @return 执行结果
     */
    private NodeExecutionResult executeBatch(NodeExecutionContext ctx, long start) {
        Long userId = identityPort.currentUserId();
        Long projectId = ctx.projectId();
        String language = ctx.taskInputs() == null ? DEFAULT_LANGUAGE
                : ctx.taskInputs().getOrDefault("language", DEFAULT_LANGUAGE);
        String languageVal = language == null || language.isBlank() ? DEFAULT_LANGUAGE : language;
        String promptCode = AGENT_TYPE_TO_PROMPT_CODE.get(ctx.node().getAgentType());
        if (promptCode == null) {
            return NodeExecutionResult.failure("未配置 batch 提示词模板（agentType=" + ctx.node().getAgentType() + "）");
        }
        // 上游阵容（batchInputVariable 指定的输出变量）
        String rosterVar = strParam(ctx.node().getNodeParams(), "batchInputVariable", null);
        String rosterJson = rosterVar == null ? null : ctx.upstreamOutputs().get(rosterVar);
        if (rosterJson == null || rosterJson.isBlank()) {
            return NodeExecutionResult.failure("batch 节点缺少上游阵容输出（batchInputVariable=" + rosterVar + "）");
        }
        List<tools.jackson.databind.JsonNode> roster = schemaValidator.readRoster(rosterJson);
        int limit = props.getRosterLimit();
        if (limit > 0 && roster.size() > limit) {
            int before = roster.size();
            roster = roster.subList(0, limit);
            log.info("[worldgen] batch 阵容截断：task={}, 角色 {} → {}", ctx.taskId(), before, limit);
        }
        if (roster.isEmpty()) {
            return NodeExecutionResult.failure("角色阵容为空，无法生成深度档案");
        }
        String batchPattern = strParam(ctx.node().getNodeParams(), "batchOutputPattern", null);
        Path workspace = archiveService.taskWorkspace(projectId, ctx.taskId());
        String templatePart = promptCatalog.render(userId, projectId, promptCode,
                PromptVars.of("language", languageVal));
        String systemPrompt = promptCatalog.systemMessage(userId, projectId, promptCode,
                PromptVars.of("language", languageVal));
        double temperature = numParam(ctx.node().getNodeParams(), "temperature", props.getTemperature());
        int maxTokens = (int) Math.min(MAX_TOKENS_CAP,
                Math.max(1024, numParam(ctx.node().getNodeParams(), "max_tokens", props.getMaxTokens())));
        int totalAttempts = Math.max(1, props.getSchemaRetry() + 1);

        List<Map<String, Object>> results = new java.util.ArrayList<>();
        int tokenIn = 0, tokenOut = 0;
        int generated = 0, skipped = 0;
        for (tools.jackson.databind.JsonNode ch : roster) {
            String name = ch.path("name").asText("").trim();
            // 检查点跳过：角色文件已存在 → 跳过（重试防重复付 AI 费）
            String relFile = null;
            if (batchPattern != null && !batchPattern.isBlank()) {
                relFile = batchPattern.replace("{name}", safeFileName(name));
                if (props.isCheckpointEnabled() && projectId != null
                        && java.nio.file.Files.isRegularFile(archiveService.safeResolve(workspace, relFile))) {
                    results.add(Map.of("name", name, "skipped", true));
                    skipped++;
                    log.info("[worldgen] batch 角色检查点已存在，跳过：task={}, 角色={}", ctx.taskId(), name);
                    continue;
                }
            }
            // Per-character prompt: the template plus the character record and the depth instruction.
            String rolePrompt = "【This character】\n" + ch.toString()
                    + "\n\nWrite the deep profile of the character \"" + name + "\" (four dimensions: skeleton, "
                    + "beliefs, inner depth, voice). skeleton.name must match the name above exactly.";
            String life = com.holzyn.actor.shared.util.LifeCondition.promptBlock(
                    projectId == null ? 0L : projectId, name);
            if (!life.isBlank()) {
                rolePrompt = rolePrompt + "\n\n" + life;
            }
            String lastError = null;
            boolean ok = false;
            for (int attempt = 1; attempt <= totalAttempts; attempt++) {
                String prompt = attempt == 1
                        ? (templatePart + "\n\n" + rolePrompt)
                        : (templatePart + "\n\n" + rolePrompt
                        + "\n\n【Previous output failed validation; fix it and reply again】\n"
                        + (lastError == null ? "" : lastError));
                AiChatResult result;
                try {
                    result = callAi(userId, projectId, systemPrompt, prompt, temperature, maxTokens,
                            ctx.taskId(), attempt, start);
                } catch (RuntimeException e) {
                    // Same policy as the dimension nodes: a transport failure spends an attempt
                    // instead of failing the character, because a re-send usually succeeds.
                    lastError = "AI 调用失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
                    log.warn("[worldgen] batch 角色 AI 调用失败（第 {}/{} 次）：task={}, 角色={}, error={}",
                            attempt, totalAttempts, ctx.taskId(), name, lastError);
                    if (attempt == totalAttempts) {
                        return NodeExecutionResult.failure("角色「" + name + "」深度生成失败：AI 调用失败："
                                + (e.getMessage() == null ? "未知错误" : e.getMessage()));
                    }
                    continue;
                }
                try {
                    String validated = schemaValidator.validateCharacterDepth(result.content());
                    if (relFile != null && props.isCheckpointEnabled() && projectId != null) {
                        archiveService.writeJson(workspace, relFile, validated);
                    }
                    tokenIn += result.promptTokens() == null ? 0 : result.promptTokens();
                    tokenOut += result.completionTokens() == null ? 0 : result.completionTokens();
                    results.add(Map.of("name", name, "skipped", false, "depth",
                            new tools.jackson.databind.ObjectMapper().readTree(validated)));
                    generated++;
                    ok = true;
                    break;
                } catch (BizException e) {
                    lastError = e.getMessage();
                    log.warn("[worldgen] batch 角色校验失败（第 {}/{} 次）：task={}, 角色={}, error={}",
                            attempt, totalAttempts, ctx.taskId(), name, lastError);
                } catch (Exception e) {
                    lastError = e.getMessage();
                }
            }
            if (!ok) {
                return NodeExecutionResult.failure("角色「" + name + "」深度生成失败（已重试 "
                        + (totalAttempts - 1) + " 次）：" + (lastError == null ? "未知错误" : lastError));
            }
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("characters", results);
        long ms = System.currentTimeMillis() - start;
        log.info("[worldgen] batch 节点成功：task={}, node={}, 生成 {} 个（跳过 {} 个），{}ms, tokens={}/{}",
                ctx.taskId(), ctx.node().getId(), generated, skipped, ms, tokenIn, tokenOut);
        try {
            return NodeExecutionResult.success(new tools.jackson.databind.ObjectMapper().writeValueAsString(out),
                    tokenIn, tokenOut, ms);
        } catch (Exception e) {
            return NodeExecutionResult.failure("batch 汇总序列化失败：" + e.getMessage());
        }
    }

    /**
     * 取节点参数字符串（缺省回退默认值）。
     */
    private String strParam(Map<String, Object> params, String key, String def) {
        if (params == null) {
            return def;
        }
        Object v = params.get(key);
        return v == null ? def : String.valueOf(v);
    }

    /**
     * 角色名 → 安全文件名（路径分隔/非法字符替换为 _）。
     */
    static String safeFileName(String name) {
        if (name == null) {
            return "unnamed";
        }
        return name.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }
}
