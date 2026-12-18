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

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsage;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.assistant.config.AssistantProperties;
import com.holzyn.actor.domain.assistant.entity.ActorAssistantMessage;
import com.holzyn.actor.domain.assistant.vo.AssistantCardVO;
import com.holzyn.actor.domain.assistant.vo.AssistantSourceVO;
import com.holzyn.actor.shared.view.WorldGraphVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.assistant.service.AssistantSessionService;

/**
 * 助手对话编排（能力域 A/B/C/D/G 的主链路）——「function calling 工具循环 + SSE 流式 + 会话持久化」。
 * <p><b>流程</b>：用户消息落库 → 双模式判定 → 世界上下文轻量注入 → 工具决策循环
 * （jsonMode 调用产出 {@code {"tool_calls":[...]}}，逐工具执行并回喂结果，≤ maxToolRounds 轮）→
 * 最终回答<b>流式</b>调用（PLAIN_TEXT，SSE 逐 token 推送）→ 卡片/来源/快速追问组装 → 消息落库 → done。</p>
 * <p><b>架构不变量（强制）</b>：本服务含 AI 调用，<b>不得带 {@code @Transactional}</b>
 * （由 {@code AiCallOutsideTransactionTest} 反射断言守护）；落库全部委托
 * {@link AssistantSessionService}（其自身短事务）；AI 调用包在 {@link TraceContextPort#traceAiCall} 内
 * 使 scene=assistant_tool/assistant_chat 进入 trace 记账与场景路由。</p>
 * <p><b>失败即降级</b>：工具执行失败仅降级该工具；工具决策调用失败直接进入无工具回答；
 * 最终回答调用失败 → SSE error 事件（friendly 提示），不编造。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssistantChatService {

    /** Jackson 3 序列化器（工具决策 JSON 解析 / 结构化载荷序列化）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 工具决策场景码（trace/路由/模板版本留痕）。 */
    public static final String SCENE_TOOL = "assistant_tool";

    /** 最终回答场景码。 */
    public static final String SCENE_ANSWER = "assistant_chat";

    private final AssistantSessionService sessionService;
    private final AssistantToolExecutor toolExecutor;
    private final AssistantModeResolver modeResolver;
    private final AiGateway aiChatGateway;
    private final com.holzyn.actor.shared.port.world.WorldGraphPort worldGraph;
    private final IdentityPort identityPort;
    private final PromptCatalog promptCatalog;
    private final TraceContextPort traceContextPort;
    private final AssistantProperties properties;

    /**
 * 世界干预服务（能力域 F）——字段注入（不改变构造签名；confirm SSE 载荷查询待确认计划用）。
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AssistantInterventionService interventionService;

    /**
     * SSE 事件输出口（控制器适配 SseEmitter；测试用捕获型假实现）。
     */
    @FunctionalInterface
    public interface SseSink {
        /** @return false=连接已断开（调用方停止后续推送） */
        boolean send(String name, Object data);

        /** Explicit cancellation is distinct from a detached subscriber. */
        default boolean isCancelled() {
            return false;
        }
    }

    private static final class ReplyStopped extends RuntimeException {
        ReplyStopped() {
            super(null, null, false, false);
        }
    }

    /**
     * 一轮完整对话（SSE 流式）。
     *
     * @param projectId   项目 ID
     * @param sessionId   会话 ID
     * @param question    用户问题（非空）
     * @param modeOverride 逐轮模式覆盖（narrative/fact；可空=按会话默认 + 意图判定）
     * @param sink        SSE 输出口
     */
    public void chat(Long projectId, Long sessionId, String question, String modeOverride, SseSink sink) {
        if (!properties.isEnabled()) {
            sink.send("error", Map.of("message", "项目级 AI 助手未启用（holzyn.actor.assistant.enabled=false）"));
            return;
        }
        if (sink.isCancelled()) {
            return;
        }
        Long userId = identityPort.currentUserId();
        // ① 用户消息落库（标题首条生成）
        sessionService.appendUserMessage(projectId, sessionId, question);
        // ② 双模式判定（API 层覆盖 > 显式指令/意图 > 会话默认；modeOverride 独立传入不污染问题）
        String sessionDefault = sessionService.get(projectId, sessionId).defaultMode();
        AssistantModeResolver.ModeDecision decision = modeResolver.resolve(question, sessionDefault, modeOverride);
        String mode = decision.mode();
        String cleanQuestion = decision.cleanQuestion();
        // 打磨：元问题/闲聊判定——自我介绍、寒暄、项目功能询问等与当前世界状态无关的问题，
        // 不注入世界上下文、用问答式回答（避免「介绍一下自己」被套上游戏时间/场景描写）。
        boolean metaQuestion = isMetaQuestion(cleanQuestion);
        sink.send("meta", Map.of("mode", mode, "sessionId", sessionId));
        // ③ 工具循环
        List<AssistantToolExecutor.ToolResult> executed = new ArrayList<>();
        List<Map<String, Object>> toolRecord = new ArrayList<>();
        List<AiChatRequest.ChatMessage> toolResultMessages = new ArrayList<>();
        // 本轮内「工具名+参数」去重：模型可能在同一轮重复声明同一工具（实测 macro_overview ×3），
        // 重复执行浪费 AI 且无新信息——命中重复直接复用上次结果并跳过执行（工具循环仍是模型收敛，
        // 去重只省执行；提示词同时明示「已有数据直接答」减少冗余轮）。
        java.util.Map<String, AssistantToolExecutor.ToolResult> executedIndex = new java.util.LinkedHashMap<>();
        int maxRounds = Math.max(1, properties.getMaxToolRounds());
        boolean loopBroken = false;
        // 是否命中「待确认干预」（world_intervene 返回 confirm 卡片 → 终止生成，等待用户确认）
        boolean awaitingConfirm = false;
        Map<String, Object> confirmPayload = null;
        for (int round = 1; round <= maxRounds && !loopBroken; round++) {
            if (sink.isCancelled()) {
                return;
            }
            List<AssistantToolExecutor.ToolCall> calls;
            try {
                calls = decideTools(projectId, sessionId, userId, cleanQuestion, mode, metaQuestion, toolResultMessages);
            } catch (Exception e) {
                log.warn("[助手] 工具决策调用失败（round {}），进入无工具回答: {}", round, e.getMessage());
                break;
            }
            if (calls.isEmpty()) {
                loopBroken = true;
                break;
            }
            for (AssistantToolExecutor.ToolCall call : calls) {
                if (sink.isCancelled()) {
                    return;
                }
                // 世界干预需要会话上下文（确认粒度来源）——把 _sessionId 注入模型不可见的内部参数
                Map<String, Object> callArgs = call.arguments();
                if ("world_intervene".equals(call.name())) {
                    callArgs = new java.util.LinkedHashMap<>(callArgs == null ? Map.of() : callArgs);
                    callArgs.put("_sessionId", sessionId);
                }
                // 去重签名 = 工具名 + 递归排序键后的规范化参数（防同参因键序不同漏判）
                String signature = call.name() + "|" + canonicalArgs(callArgs);
                AssistantToolExecutor.ToolResult tr = executedIndex.get(signature);
                boolean duplicate = tr != null;
                if (tr == null) {
                    tr = toolExecutor.execute(projectId, call.name(), callArgs);
                    executedIndex.put(signature, tr);
                }
                if (duplicate) {
                    log.info("[助手] 工具重复调用已跳过（复用上次结果）: {}", signature);
                    continue;
                }
                executed.add(tr);
                toolRecord.add(Map.of("name", tr.name(), "summary", tr.summary()));
                if (!sink.send("tool", Map.of("name", tr.name(), "summary", tr.summary()))) {
                    log.info("[助手] SSE 连接已断开，终止生成: project={} session={}", projectId, sessionId);
                    return;
                }
                // 确认拦截——工具返回 confirm 卡片（待确认干预）→ 推 confirm 事件并终止本轮生成
                if (tr.card() != null && "confirm".equals(tr.card().type())) {
                    awaitingConfirm = true;
                    confirmPayload = confirmPayload(projectId, sessionId);
                    if (!sink.send("confirm", confirmPayload == null ? Map.of() : confirmPayload)) {
                        log.info("[助手] SSE 连接已断开，终止生成: project={} session={}", projectId, sessionId);
                        return;
                    }
                    loopBroken = true;
                    break;
                }
                toolResultMessages.add(new AiChatRequest.ChatMessage("user",
                        "[Tool result: " + tr.name() + "]\n" + tr.detail()));
            }
        }
        // ④ 待确认路径：终止生成，落一条「需确认」助手消息 + done（awaitingConfirm）
        if (awaitingConfirm) {
            if (sink.isCancelled()) {
                return;
            }
            AssistantToolExecutor.ToolResult pending = executed.stream()
                    .filter(t -> t.card() != null && "confirm".equals(t.card().type()))
                    .reduce((a, b) -> b)
                    .orElse(null);
            String content = pending == null ? "需要你确认一项世界干预。" : pending.detail();
            try {
                sessionService.appendAssistantMessage(projectId, sessionId, content, mode,
                        pending == null ? null : json(pending.card()),
                        pending == null ? null : json(pending.sources()),
                        json(toolRecord), null);
            } catch (Exception e) {
                log.warn("[助手] 确认消息落库失败: {}", e.getMessage());
            }
            Map<String, Object> done = new LinkedHashMap<>();
            done.put("content", content);
            done.put("mode", mode);
            done.put("awaitingConfirm", true);
            done.put("confirm", confirmPayload);
            if (pending != null) {
                done.put("card", pending.card());
                done.put("sources", pending.sources());
            }
            done.put("toolCalls", toolRecord);
            sink.send("done", done);
            return;
        }
        // ⑤ 最终回答流式
        StringBuilder answer = new StringBuilder();
        try {
            streamAnswer(projectId, sessionId, userId, cleanQuestion, mode, metaQuestion, toolResultMessages, delta -> {
                answer.append(delta);
                if (sink.isCancelled() || !sink.send("token", Map.of("delta", delta))) {
                    throw new ReplyStopped();
                }
            });
        } catch (ReplyStopped stopped) {
            log.info("[助手] Reply generation cancelled: project={} session={}", projectId, sessionId);
            return;
        } catch (Exception e) {
            String msg = e instanceof AiCallException ae && ae.getMessage() != null
                    ? ae.getMessage() : "回答生成失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
            log.warn("[助手] 最终回答流式失败: project={} session={} : {}", projectId, sessionId, e.getMessage());
            sink.send("error", Map.of("message", msg));
            return;
        }
        if (sink.isCancelled()) {
            return;
        }
        // ⑤ 组装：卡片（最后一个带卡片的工具）、来源（去重）、快速追问（启发式）
        AssistantCardVO card = executed.stream()
                .filter(t -> t.card() != null)
                .reduce((a, b) -> b)
                .map(AssistantToolExecutor.ToolResult::card)
                .orElse(null);
        List<AssistantSourceVO> sources = dedupeSources(executed);
        List<String> quickFollows = quickFollows(executed);
        // ⑥ 消息落库 + done
        try {
            ActorAssistantMessage saved = sessionService.appendAssistantMessage(projectId, sessionId,
                    answer.toString(), mode, json(card), json(sources), json(toolRecord), json(quickFollows));
            Map<String, Object> done = new LinkedHashMap<>();
            done.put("messageId", saved.getId());
            done.put("content", answer.toString());
            done.put("mode", mode);
            done.put("card", card);
            done.put("sources", sources);
            done.put("quickFollows", quickFollows);
            done.put("toolCalls", toolRecord);
            sink.send("done", done);
        } catch (Exception e) {
            log.warn("[助手] 消息落库失败（回答已生成）: {}", e.getMessage());
            sink.send("done", Map.of("content", answer.toString(), "mode", mode));
        }
    }

    // ==================== 内部：AI 调用（全部在 TraceContextPort 内，无事务） ====================

    /**
     * 工具决策调用（jsonMode）：返回模型声明的工具调用列表（无工具=空列表）。
     */
    private List<AssistantToolExecutor.ToolCall> decideTools(Long projectId, Long sessionId, Long userId,
                                                             String question, String mode, boolean metaQuestion,
                                                             List<AiChatRequest.ChatMessage> toolResults) {
        String system = systemPrompt(projectId, mode, true, metaQuestion);
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        messages.add(new AiChatRequest.ChatMessage("system", system));
        messages.addAll(history(sessionId));
        messages.addAll(toolResults);
        messages.add(new AiChatRequest.ChatMessage("user", question));
        AiChatRequest request = new AiChatRequest(null, messages, promptCatalog.temperatureOf(SCENE_TOOL),
                promptCatalog.maxOutputTokensOf(SCENE_TOOL), true);
        AiChatResult result = traceContextPort.traceAiCall(SCENE_TOOL, null, () ->
                aiChatGateway.chatCompletionJson(userId, projectId, null, request));
        return parseToolCalls(result.content());
    }

    /**
     * 最终回答流式调用（PLAIN_TEXT；逐 token 回调）。
     */
    private void streamAnswer(Long projectId, Long sessionId, Long userId, String question, String mode,
                              boolean metaQuestion,
                              List<AiChatRequest.ChatMessage> toolResults, java.util.function.Consumer<String> onToken) {
        String system = systemPrompt(projectId, mode, false, metaQuestion);
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        messages.add(new AiChatRequest.ChatMessage("system", system));
        messages.addAll(history(sessionId));
        messages.addAll(toolResults);
        messages.add(new AiChatRequest.ChatMessage("user", question));
        AiChatRequest request = new AiChatRequest(null, messages, promptCatalog.temperatureOf(SCENE_ANSWER),
                promptCatalog.maxOutputTokensOf(SCENE_ANSWER), false);
        traceContextPort.traceScope(SCENE_ANSWER, null, () ->
                aiChatGateway.chatCompletionStream(userId, projectId, null, request,
                        onToken::accept, (AiUsage u) -> {
                        }));
    }

    // ==================== 内部：提示词 / 历史 / 解析 ====================

    /** System prompt for both the tool decision and the answer call: shared base, mode, output rules. */
    private String systemPrompt(Long projectId, String mode, boolean toolDecision, boolean metaQuestion) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the project-level AI assistant of HolzynActor, the doorway between the world")
                .append(" and the user. You can explain the project itself (features, usage), tell the user")
                .append(" what is happening right now in their world (characters, places, events, the")
                .append(" macro level), and search world knowledge and project documents.\n");
        sb.append("【No OOC, ever】You are a meta-level tool: you never enter the world's narrative, and")
                .append(" no character is aware of you. Your conversation is never written into the world")
                .append(" chronicle. You only read world data; you never change any world state (changes go")
                .append(" through the intervention tool with the user's confirmation).\n");
        if (metaQuestion) {
            // Small talk and meta questions get no world context: answer them as questions.
            sb.append("【Q&A situation】This question has nothing to do with the current world state")
                    .append(" (self-introduction, greeting, asking what you can do or how the project is used).")
                    .append(" Answer it directly as a question: short, polite, conversational, focused on the")
                    .append(" question itself. Do not output game time, weather, scene or character")
                    .append(" description, do not adopt the world's narrative voice, and do not invent setting.\n");
        } else {
            sb.append("【World context】").append(worldContext(projectId)).append('\n');
        }
        sb.append("【Current answer mode】").append(modeMode(mode, metaQuestion)).append('\n');
        if (toolDecision) {
            sb.append("【Available tools】\n").append(toolsJson()).append('\n');
            sb.append("【Intent routing】Pick the tool by question type: a character's state, position or")
                    .append(" activity -> character_state; introducing a character or relation ->")
                    .append(" character_profile; world overview, time or events -> world_overview; places ->")
                    .append(" location_overview; macro level, prices or powers -> macro_overview; recent")
                    .append(" events -> recent_events; project features and entry points -> project_guide;")
                    .append(" world knowledge -> search_world_knowledge; project documents ->")
                    .append(" search_project_docs; explaining a decision or a trace -> trace_chain; call")
                    .append(" statistics and troubleshooting -> ai_call_stats; changing world state ->")
                    .append(" world_intervene.\n");
            sb.append("【Output rules】Decide whether data must be queried. If yes, output only JSON:")
                    .append(" {\"tool_calls\":[{\"name\":\"tool name\",\"arguments\":{args}}]}; if not (small")
                    .append(" talk, or enough information already), output only JSON: {\"no_tool\":true}.");
            if (metaQuestion) {
                sb.append("【Meta question】This question has nothing to do with the current world state")
                        .append(" (self-introduction, greeting, asking about abilities or project usage):")
                        .append(" output {\"no_tool\":true} directly and call no tool.");
            }
            sb.append("If the previous round of tool results already holds the data you need, output")
                    .append(" {\"no_tool\":true} and answer from it; never call a tool you already called.")
                    .append(" Call at most one or two tools per round; if one call settles it, do not chain calls.")
                    .append("【Sources must be traceable】If the user only asks where the previous answer came")
                    .append(" from (\"what is the source\", \"where does this data come from\", \"which source\"),")
                    .append(" output {\"no_tool\":true}: answer from the previous assistant message and the")
                    .append(" source annotations already shown, and call no new tool.")
                    .append("Example: {\"tool_calls\":[{\"name\":\"world_overview\",\"arguments\":{}}]}.")
                    .append("【Intervention】When the user explicitly asks to change the world state (switch")
                    .append(" the weather, inject an event, advance or pause time, trigger a character's")
                    .append(" action, put words in a character's mouth), you must call world_intervene to build")
                    .append(" an intervention plan; never just describe the current state instead of carrying")
                    .append(" out the request. Output no other text.\n");
        } else {
            sb.append("【Output rules】Output the answer body directly (narrative or factual according to")
                    .append(" the current mode) with no JSON wrapper, and do not append a \"Sources:\" list at")
                    .append(" the end (the system annotates sources separately).\n");
            sb.append("【Sources must be traceable】If the user asks where the information came from, and")
                    .append(" the question is about the previous answer, cite the data sources already shown in")
                    .append(" it (every assistant message ends with a source list) one by one: tool name plus")
                    .append(" data source plus update time, for example \"character state from actor_state,")
                    .append(" updated on day X at hour Y\". Answer from the conversation so far; no need to")
                    .append(" call a tool again.\n");
        }
        return sb.toString();
    }

    /** Mode constraint: fact mode cites every item, narrative mode gives a traceable example, Q&A is plain. */
    private String modeMode(String mode, boolean metaQuestion) {
        if (metaQuestion) {
            // Small talk and meta questions carry neither narrative nor factual constraints.
            return "Q&A mode: answer the question itself in plain, concise language; do not cite game time,"
                    + " weather or character state, and do not use the world's narrative voice.";
        }
        if ("fact".equals(mode)) {
            return "Strict fact mode: cite a data source for every item, output structured fields and"
                    + " numbers, and tag each datum with its source (for example \"hunger 32/100 [source:"
                    + " actor_state]\"). Numbers must come from tool results and may not be invented. Do not"
                    + " output exact coordinates. When data is missing or stale, say \"no such record yet\"."
                    + " Lay the answer out as items (label: value) and keep modifiers to a minimum.";
        }
        return "Narrative mode (default): organise the language the way the world narrates - facts as the"
                + " bones, prose as the flesh. Core data (numbers, places, events) must come from tool"
                + " results and may not be invented. Describe a character in words that match their"
                + " personality (the steady one is never written as impatient, the taciturn one never as"
                + " talkative). Express time only as game time (for example \"the morning of 15 May, year"
                + " 420 of the world calendar\"), never as real time such as \"just now\" or \"this"
                + " morning\". When data is missing or stale, say \"no such record yet\"."
                + " Example: asked what a character is doing, answer \"He is in the east paddy fields"
                + " checking the rice, a little hungry but unwilling to put the work down, his face calm.\"";
    }

    /**
 * 元问题/闲聊判定（打磨）。
     * <p>命中自我介绍、寒暄、助手能力/项目用法询问等<b>与当前世界状态无关</b>的问题 →
     * 不注入世界上下文、用问答式回答（避免「介绍一下自己」被套上游戏时间/场景描写）。
     * 判定为纯关键词启发（无 AI）：世界实体/状态/角色名出现在问题中即视为世界相关问题。</p>
     */
    private static boolean isMetaQuestion(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        // 世界相关信号：命中任一即视为世界相关问题（不降级为问答式）
        String[] worldSignals = {
                "世界", "村庄", "村", "镇", "地点", "场景", "天气", "季节", "时间", "事件", "最近",
                "发生了什么", "宏观", "粮价", "势力", "物资", "角色", "沈守拙", "林听竹", "npc:",
                "在做什么", "在哪", "位置", "状态", "情况", "决策", "统计", "数据", "天气",
        };
        for (String s : worldSignals) {
            if (question.contains(s)) {
                return false;
            }
        }
        // 元问题信号：命中任一即问答式
        String[] metaSignals = {
                "介绍一下你", "介绍下你", "介绍一下自己", "介绍下自己", "你是谁", "你是什么",
                "你能做什么", "你会什么", "你的功能", "你是干嘛的", "你有什么用", "你叫什么",
                "你好", "您好", "嗨", "哈喽", "hello", "hi", "谢谢", "感谢", "再见",
                "这个项目", "项目怎么用", "怎么用", "如何使用", "帮忙", "help",
        };
        for (String s : metaSignals) {
            if (question.contains(s)) {
                return true;
            }
        }
        return false;
    }

    /** Light world context: time, run state and the latest events, capped by worldContextChars. */
    private String worldContext(Long projectId) {
        try {
            WorldGraphVO.TimeNode t = worldGraph.time(projectId);
            StringBuilder sb = new StringBuilder();
            if (t != null) {
                sb.append("game time ").append(t.gameTimeText() == null ? "unknown" : t.gameTimeText())
                        .append("; run state: ").append(t.worldRunning() != null && t.worldRunning() == 1
                                ? "running" : "paused");
            }
            List<WorldGraphVO.EventNode> events = worldGraph.events(projectId, null, null, 3);
            if (!events.isEmpty()) {
                sb.append("; latest events: ");
                for (WorldGraphVO.EventNode e : events) {
                    sb.append('"').append(e.title() == null ? "?" : e.title()).append("\" ");
                }
            }
            String s = sb.toString();
            int budget = Math.max(100, properties.getWorldContextChars());
            return s.length() <= budget ? s : s.substring(0, budget) + "...";
        } catch (Exception e) {
            return "(world state is unavailable right now)";
        }
    }

    /**
     * 会话历史（最近 N 条 user/assistant 消息对）。
 * <p><b> 收尾抓修</b>：chat 开头已 {@code appendUserMessage} 把本轮问题落库，
     * 故这里取到的最后一条恒为本轮问题；而消息列表末尾又会单独追加一次当前问题，
     * 若不排除会导致当前问题<b>重复出现两次</b>——模型会把「上一条提问」误判为自身
     * （实测「请复述上一条提问」答成复述自己）。此处剔除末尾刚落库的 user 消息。</p>
     */
    private List<AiChatRequest.ChatMessage> history(Long sessionId) {
        List<AiChatRequest.ChatMessage> out = new ArrayList<>();
        List<ActorAssistantMessage> msgs = sessionService.recentMessages(sessionId, properties.getHistoryWindow());
        if (!msgs.isEmpty() && "user".equals(msgs.get(msgs.size() - 1).getRole())) {
            msgs = msgs.subList(0, msgs.size() - 1);
        }
        for (ActorAssistantMessage m : msgs) {
            if (m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            out.add(new AiChatRequest.ChatMessage(m.getRole(), m.getContent()));
        }
        return out;
    }

    /**
     * 待确认干预载荷（confirm SSE 事件；供前端渲染确认卡片并调用确认/取消接口）。
     */
    private Map<String, Object> confirmPayload(Long projectId, Long sessionId) {
        if (interventionService == null) {
            return Map.of();
        }
        var p = interventionService.latestPending(projectId, sessionId).orElse(null);
        if (p == null) {
            return Map.of();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("planId", p.getId());
        m.put("sessionId", sessionId);
        m.put("operation", p.getOperation());
        m.put("operationLabel", AssistantToolExecutor.opLabel(p.getOperation()));
        m.put("detail", p.getDetail());
        m.put("impact", p.getImpact());
        m.put("risk", p.getRisk());
        m.put("riskLabel", AssistantToolExecutor.riskLabel(p.getRisk()));
        m.put("status", "pending");
        // 修改后执行需要当前参数（前端编辑表单预填）
        m.put("params", AssistantInterventionService.parseParams(p.getParamsJson()));
        return m;
    }

    /** 工具清单 JSON（内联到 system prompt）。 */
    private String toolsJson() {
        List<String> parts = new ArrayList<>();
        for (AssistantToolExecutor.ToolSpec s : toolExecutor.specs()) {
            parts.add("{\"name\":" + json(s.name()) + ",\"description\":" + json(s.description())
                    + ",\"parameters\":" + s.params() + "}");
        }
        return "[" + String.join(",", parts) + "]";
    }

    /**
     * 解析工具决策 JSON：{@code {"tool_calls":[{"name":..,"arguments":{..}}]}}。
     * <p>容错：① arguments 可为对象或 JSON 字符串；解析失败按空参数处理；
     * ② 模型偶发在 JSON 前/后追加自然语言前缀或时间戳（如「世界历0420年5月15日清晨{...}」），
     * 直接解析失败时提取首个 {@code {} 到最后一个 {@code }} 的子串再试，整体非法按无工具处理。</p>
     *
     * @return 工具调用列表（空=无需工具）
     */
    private static List<AssistantToolExecutor.ToolCall> parseToolCalls(String content) {
        List<AssistantToolExecutor.ToolCall> out = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return out;
        }
        try {
            parseCalls(MAPPER.readTree(content), out);
        } catch (Exception directFail) {
            String span = extractJsonSpan(content);
            if (span == null) {
                log.warn("[助手] 工具决策 JSON 解析失败（按无工具处理）: {}", directFail.getMessage());
                return out;
            }
            try {
                parseCalls(MAPPER.readTree(span), out);
            } catch (Exception e) {
                log.warn("[助手] 工具决策 JSON 解析失败（按无工具处理）: {}", e.getMessage());
            }
        }
        return out;
    }

    /** 从 root 提取 tool_calls 数组并追加到 out（共用主路径与容错路径）。 */
    private static void parseCalls(JsonNode root, List<AssistantToolExecutor.ToolCall> out) {
        JsonNode calls = root.path("tool_calls");
        if (!calls.isArray()) {
            return;
        }
        for (JsonNode c : calls) {
            String name = c.path("name").asText("");
            if (name.isBlank()) {
                continue;
            }
            // 容错：模型偶发把工具参数键写成 params（规范为 arguments），二者皆可
            JsonNode argsNode = c.has("arguments") ? c.path("arguments") : c.path("params");
            out.add(new AssistantToolExecutor.ToolCall(name, argumentsOf(argsNode)));
        }
    }

    /** 提取首个 {@code {} 到最后一个 {@code }} 的子串；无对象包裹返回 null。 */
    private static String extractJsonSpan(String s) {
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return s.substring(start, end + 1);
    }

    /** arguments 节点 → Map（对象 / JSON 字符串双兼容；失败空 Map）。 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> argumentsOf(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Map.of();
        }
        if (node.isObject()) {
            return MAPPER.convertValue(node, Map.class);
        }
        if (node.isTextual()) {
            try {
                JsonNode n = MAPPER.readTree(node.asText());
                if (n.isObject()) {
                    return MAPPER.convertValue(n, Map.class);
                }
            } catch (Exception e) {
                // 忽略：非法 JSON 字符串按空参数
            }
        }
        return Map.of();
    }

    // ==================== 内部：组装 / 序列化 ====================

    /** 来源去重（source+detail 相同只留一条，保持顺序）。 */
    private static List<AssistantSourceVO> dedupeSources(List<AssistantToolExecutor.ToolResult> executed) {
        List<AssistantSourceVO> out = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (AssistantToolExecutor.ToolResult t : executed) {
            for (AssistantSourceVO s : t.sources()) {
                String key = (s.source() == null ? "" : s.source()) + "|" + (s.detail() == null ? "" : s.detail());
                if (seen.add(key)) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    /** 快速追问（启发式：按执行过的工具生成建议追问；无工具=通用引导）。 */
    private static List<String> quickFollows(List<AssistantToolExecutor.ToolResult> executed) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (AssistantToolExecutor.ToolResult t : executed) {
            switch (t.name()) {
                case "character_state", "character_profile" -> {
                    set.add("还想了解他的关系？");
                    set.add("他最近经历了什么？");
                }
                case "location_overview" -> {
                    set.add("这里最近还有什么大事？");
                    set.add("都有谁常在这里？");
                }
                case "macro_overview" -> {
                    set.add("这些指标最近的趋势怎么样？");
                    set.add("谁在世界里最有影响力？");
                }
                case "world_overview" -> {
                    set.add("最近发生了什么重要事件？");
                    set.add("给我讲讲某个角色现在的状态？");
                }
                case "recent_events" -> {
                    set.add("这背后有什么原因？");
                    set.add("还有谁参与了？");
                }
                case "search_world_knowledge", "search_project_docs" -> {
                    set.add("还有相关的内容吗？");
                    set.add("换个角度再查查看？");
                }
                case "trace_chain" -> {
                    set.add("这背后还有什么原因？");
                    set.add("还有别的决策链路吗？");
                }
                case "ai_call_stats" -> {
                    set.add("失败/降级的具体原因是什么？");
                    set.add("近 7 天的情况怎么样？");
                }
                case "world_intervene" -> {
                    set.add("先看看执行结果");
                    set.add("把刚才的操作再试一次？");
                }
                case "project_guide" -> {
                    set.add("那具体怎么操作？");
                    set.add("这个功能在哪个页面？");
                }
                default -> {
                }
            }
        }
        if (set.isEmpty()) {
            set.add("介绍一下这个世界？");
            set.add("现在世界处于什么状态？");
        }
        return List.copyOf(set).stream().limit(3).toList();
    }

    /** 对象 → JSON 字符串（null→null）。 */
    private static String json(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 参数 → 规范化签名（递归按键排序，消除键序差异——同参数无论键顺序如何签名一致）。
     *
     * @param args 参数字典
     *
     * @return 稳定签名（null/空 → "{}"）
     */
    @SuppressWarnings("unchecked")
    private static String canonicalArgs(Map<String, Object> args) {
        if (args == null || args.isEmpty()) {
            return "{}";
        }
        java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>();
        args.forEach((k, v) -> sorted.put(k, normalizeValue(v)));
        return json(sorted);
    }

    /** 递归规范化值：Map 排序键、List 逐项规范化。 */
    @SuppressWarnings("unchecked")
    private static Object normalizeValue(Object v) {
        if (v instanceof Map<?, ?> m) {
            java.util.TreeMap<String, Object> out = new java.util.TreeMap<>();
            m.forEach((k, x) -> out.put(String.valueOf(k), normalizeValue(x)));
            return out;
        }
        if (v instanceof List<?> l) {
            return l.stream().map(AssistantChatService::normalizeValue).toList();
        }
        return v;
    }

    /** 字符串 → JSON 字符串字面量（转义）。 */
    private static String json(String s) {
        if (s == null) {
            return "null";
        }
        try {
            return MAPPER.writeValueAsString(s);
        } catch (Exception e) {
            return "\"\"";
        }
    }
}
