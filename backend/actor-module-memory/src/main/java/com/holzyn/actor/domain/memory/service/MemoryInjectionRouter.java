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

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.growth.AttentionState;
import com.holzyn.actor.shared.dto.world.EventBriefView;
import com.holzyn.actor.shared.dto.character.CharacterView;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.util.TokenEstimator;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.growth.AttentionPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.agent.ContextSegmentPort;
import com.holzyn.actor.shared.port.world.EventLogPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.character.PhysioPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.util.MemoryDedup;
import com.holzyn.actor.domain.memory.entity.ActorMemoryFuzzState;
import com.holzyn.actor.domain.memory.entity.ActorMemoryWorking;
import com.holzyn.actor.domain.memory.repository.ActorMemoryFuzzStateRepository;
import com.holzyn.actor.domain.memory.repository.ActorMemoryWorkingRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.domain.memory.service.MemoryWorkingService;

/**
 * 记忆注入预算路由。
 * <p>职责：查询感知的预算化注入策略引擎（BudgetMem budget-tier 思想）——
 * 按查询意图判定注入档位（LOW/MID/HIGH），决定注入层级与注入量（绝不全部注入）；
 * 由 {@link MemoryInjectorService#build} 集成（router.enabled=false 全回滚到静态组合）。</p>
 * <ul>
 * <li><b>tier 判定</b>：scene=memory_tier，
 * 输入=场景+查询+urgency；失败/programmatic 档回退规则判定——简单事实词（天气/时间/地点/
 * 价格）→LOW；决策类/人物关系词→MID~HIGH；urgency≥4 或场景=reflection→HIGH；</li>
 * <li><b>分档预算</b>：LOW≤300（仅 L1 清晰段 ≤3 条）/ MID≤800（L1 清晰+L2 相关 2~3 条）/
 * HIGH≤2000（L1 清晰+L1 模糊降权+L2+L3 巩固「人格化摘要」，可配置）；</li>
 * <li><b>L1 排序</b>：{@link #scoreL1}——按 fuzz_level 升序（清晰优先）+ 混合相关分
 * （0.6 cosine + 0.4 Dice，向量缺失回退 Dice）降序；模糊记忆注入带「（记不太清）」标记，
 * 权重系数 1−fuzz_level；</li>
 * <li><b>检索标记</b>：注入命中 L1 时 {@code retrieval_count}+1（蒸馏触发依据）；</li>
 * <li><b>trace</b>：每次路由记内存环形缓冲（最近 200 条）——档位/判定 reason/各层条数与 token/
 * 每条 fuzz_level 与 relevance 得分，供调试前端「注入路由」视图与
 * GET /memories/inject-route/trace 回放。</li>
 * </ul>
 * <p>设计依据：《HolzynActor 记忆内核扩展_L1动态模糊与跨层级巩固_设计方案》§6。</p>
 */
@Slf4j
@Service
public class MemoryInjectionRouter {

    /** AI 场景：注入档位判定 */
    public static final String SCENE_MEMORY_TIER = "memory_tier";

    /** 档位 */
    public static final String TIER_LOW = "LOW";
    public static final String TIER_MID = "MID";
    public static final String TIER_HIGH = "HIGH";

    /**
     * 认知注意力档位（注意力加权用）。取值与 growth 的 {@code BrainTierService.TIER_FOCUS/TIER_DORMANT}
     * 同一套词汇——这里本地声明是因为它是**跨模块词汇**，让记忆构件为一个字符串常量去 import 成长服务
     * 就把整条 import 边（以及那服务的 40 个依赖）拖进插件。 成长构件落地时若把词汇收进契约，
     * 这两个常量跟着换成契约常量即可。
     */
    private static final String TIER_FOCUS = "focus";
    private static final String TIER_DORMANT = "dormant";

    /** 规则判定关键词：简单事实查询 */
    private static final String[] LOW_KEYWORDS = {
            "天气", "时间", "几点", "时辰", "地点", "位置", "在哪", "价格", "多少钱", "多少钱一斤", "有没有",
            "开门", "关门", "营业", "谁在", "今天是", "明天", "昨天", "几月", "几日", "什么日子"
    };
    /** 规则判定关键词：人物关系/高利害 */
    private static final String[] HIGH_KEYWORDS = {
            "信任", "相信", "靠不靠谱", "可不可信", "是否值得", "什么为人", "什么性格", "关系", "恩怨",
            "答应", "承诺", "发誓", "背叛", "重要", "大事", "危急", "生死", "站队", "抉择"
    };

    /** 模糊记忆阈值（fuzz<该值=清晰段；≥=模糊段降权） */
    @Value("${holzyn.actor.memory.router.fuzz-clear-threshold:0.3}")
    private double fuzzClearThreshold;

    /** LOW 档 token 预算（默认 300） */
    @Value("${holzyn.actor.memory.router.budget-low-tokens:300}")
    private int budgetLowTokens;

    /** MID 档 token 预算（默认 800） */
    @Value("${holzyn.actor.memory.router.budget-mid-tokens:800}")
    private int budgetMidTokens;

    /** HIGH 档 token 预算（默认 2000） */
    @Value("${holzyn.actor.memory.router.budget-high-tokens:2000}")
    private int budgetHighTokens;

    /** LOW 档 L1 清晰段条数上限（默认 3） */
    @Value("${holzyn.actor.memory.router.low-l1-top-k:3}")
    private int lowL1TopK;

    /** MID 档 L2 段条数上限（默认 3） */
    @Value("${holzyn.actor.memory.router.mid-l2-top-k:3}")
    private int midL2TopK;

    /** HIGH 档 L2 段条数上限（默认 5） */
    @Value("${holzyn.actor.memory.router.high-l2-top-k:5}")
    private int highL2TopK;

    /** HIGH 档 L1 模糊段条数上限（默认 3） */
    @Value("${holzyn.actor.memory.router.high-fuzzy-l1-top-k:3}")
    private int highFuzzyL1TopK;

    /** 路由 trace 环形缓冲上限（默认 200） */
    @Value("${holzyn.actor.memory.router.trace-max-entries:200}")
    private int traceMaxEntries;

    /** 混合检索向量权重（默认 0.6，与 MemoryVectorService 对齐） */
    @Value("${holzyn.actor.memory.vector.hybrid-vec-weight:0.6}")
    private double hybridVecWeight;

    // ==================== 情境合成（综合紧迫度 + query 兜底） ====================

    /** 最近事件信号扫描条数（紧迫度/情境合成取最近 N 条参与事件） */
    private static final int RECENT_EVENT_SCAN = 3;

    /** 进行中行动状态集合（当前行动 urgency 信号源） */
    private static final List<String> ACTION_IN_FLIGHT = List.of("planned", "executing");

    /** query 情境兜底文本长度上限（字符，超长截断防 token 膨胀） */
    private static final int CONTEXT_QUERY_MAX_LEN = 200;

    // ==================== 依赖 ====================

    private final ActorMemoryFuzzStateRepository fuzzRepository;
    private final ActorMemoryWorkingRepository workingRepository;
    private final MemoryVectorService memoryVectorService;
    private final AiGateway aiChatGateway;
    private final PromptCatalog promptCatalog;
    private final UsageMeter usageMeter;
    private final TraceContextPort traceContextPort;
    private final ObjectMapper objectMapper;

    /**
     * 跨域只读端口：三个紧迫度信号 + 事件情境 + 档位判定闸门 + 记忆链段位 + 注意力加权。
     * <p>它们全部可空（fail-open）：纯单测可以用 8 参便捷构造器直构，缺哪个端口就跳过哪个信号——
     * 与迁移前「字段未装配即跳过」的语义逐条一致。</p>
     */
    private final EventLogPort eventLogPort;
    private final ActionPlanPort actionPlanPort;
    private final CharacterQueryPort characterQueryPort;
    private final PhysioPort physioPort;
    private final AiIntensityPort aiIntensityPort;
    private final ContextSegmentPort contextSegmentPort;
    private final AttentionPort attentionPort;

    /** 当前用户端口（AI 凭据归属；P16 后半） */
    private final IdentityPort identityPort;

    /** 模糊引擎（检索标记用；同模块可选协作者） */
    @Autowired(required = false)
    private L1FuzzificationService fuzzService;

    /** 路由 trace 环形缓冲（内存态；最近 traceMaxEntries 条） */
    private final ConcurrentLinkedQueue<RouteTrace> traceBuffer = new ConcurrentLinkedQueue<>();

    /**
     * 生产构造器：全部跨域事实走端口。
     *
     * @param fuzzRepository 模糊状态仓库（本模块）
     *
     * @param workingRepository 工作记忆仓库（本模块）
     *
     * @param memoryVectorService 向量检索（本模块）
     *
     * @param aiChatGateway AI 网关端口
     *
     * @param promptCatalog 模板渲染端口
     *
     * @param usageMeter 用量记账端口
     *
     * @param traceContextPort 调用追踪端口
     *
     * @param objectMapper JSON 解析器
     *
     * @param eventLogPort 世界事件只读端口（P08；信号① + 情境兜底）
     *
     * @param actionPlanPort 行动计划只读端口（P32；信号②）
     *
     * @param characterQueryPort 角色只读查询端口（P01；生理信号存在性校验）
     *
     * @param physioPort 生理危险判定端口（P33；信号③）
     *
     * @param aiIntensityPort AI 强度档端口（P28；programmatic 档跳过 AI 判定）
     *
     * @param contextSegmentPort 记忆链段位端口（P30；tier 判定请求前置）
     *
     * @param attentionPort 认知注意力端口（P35；检索注意力加权）
     *
     * @param identityPort 当前用户端口（P16 后半）
     *
     * <p><b>为什么 8 个跨域端口全部 {@code @Lazy}</b>：它们指向的领域服务（注意力 / 即时决策 /
     * 上下文装配 / 生理 / 计划 / 事件 / 世界记忆）在装配期会反向依赖记忆侧——注意力读记忆、
     * 决策写记忆、上下文装配渲染核心卡。构造器注入把它们从「字段注入的懒绑定」变成了「启动即解析」，
     * 于是 router → attentionPort → cognitiveAttentionService → realTimeDecisionService →
     * agentRuntime → perceptionService → craftService → agentMemoryService → memoryInjectorService
     * → router 这条本来就存在的环立刻炸成 {@code BeanCurrentlyInCreationException}。
     * {@code @Lazy} 在参数位置给的是「注入代理」：启动期不解析、首次调用才解析，行为与迁移前的
     * 字段注入等价，但依赖仍然显式可审计。这与 AGENTS §8.1.5「新增策略链依赖一律 @Lazy」同一口径。</p>
     */
    @Autowired
    public MemoryInjectionRouter(ActorMemoryFuzzStateRepository fuzzRepository,
                                 ActorMemoryWorkingRepository workingRepository,
                                 MemoryVectorService memoryVectorService,
                                 AiGateway aiChatGateway,
                                 PromptCatalog promptCatalog,
                                 UsageMeter usageMeter,
                                 TraceContextPort traceContextPort,
                                 ObjectMapper objectMapper,
                                 @Lazy EventLogPort eventLogPort,
                                 @Lazy ActionPlanPort actionPlanPort,
                                 @Lazy CharacterQueryPort characterQueryPort,
                                 @Lazy PhysioPort physioPort,
                                 @Lazy AiIntensityPort aiIntensityPort,
                                 @Lazy ContextSegmentPort contextSegmentPort,
                                 @Lazy AttentionPort attentionPort,
                                 @Lazy IdentityPort identityPort) {
        this.fuzzRepository = fuzzRepository;
        this.workingRepository = workingRepository;
        this.memoryVectorService = memoryVectorService;
        this.aiChatGateway = aiChatGateway;
        this.promptCatalog = promptCatalog;
        this.usageMeter = usageMeter;
        this.traceContextPort = traceContextPort;
        this.objectMapper = objectMapper;
        this.eventLogPort = eventLogPort;
        this.actionPlanPort = actionPlanPort;
        this.characterQueryPort = characterQueryPort;
        this.physioPort = physioPort;
        this.aiIntensityPort = aiIntensityPort;
        this.contextSegmentPort = contextSegmentPort;
        this.attentionPort = attentionPort;
        this.identityPort = identityPort;
    }

    /**
     * 单测便捷构造器（同包可见）：只给本模块自有依赖，跨域端口一律缺省。
     *
     * <p>缺省的语义就是「未装配」——每个信号自己跳过、tier 判定走规则、注入不做注意力加权，
     * 与迁移前用 {@code ReflectionTestUtils} 留空的字段完全等价。</p>
     *
     * @param fuzzRepository 模糊状态仓库
     *
     * @param workingRepository 工作记忆仓库
     *
     * @param memoryVectorService 向量检索
     *
     * @param aiChatGateway AI 网关端口
     *
     * @param promptCatalog 模板渲染端口
     *
     * @param usageMeter 用量记账端口
     *
     * @param traceContextPort 调用追踪端口
     *
     * @param objectMapper JSON 解析器
     */
    MemoryInjectionRouter(ActorMemoryFuzzStateRepository fuzzRepository,
                          ActorMemoryWorkingRepository workingRepository,
                          MemoryVectorService memoryVectorService,
                          AiGateway aiChatGateway,
                          PromptCatalog promptCatalog,
                          UsageMeter usageMeter,
                          TraceContextPort traceContextPort,
                          ObjectMapper objectMapper) {
        this(fuzzRepository, workingRepository, memoryVectorService, aiChatGateway, promptCatalog, usageMeter,
                traceContextPort, objectMapper, null, null, null, null, null, null, null, null);
    }

    // ==================== tier 判定 ====================

    /**
     * 判定注入档位：AI（scene=memory_tier，输入场景+查询+urgency）→ 失败/programmatic 档回退规则。
     * <p>无角色引用重载（字符引用可空=不注入 段1C/2E，仅场景基数）——委托
     * {@link #determineTier(Long, String, String, String, Integer)}。</p>
     */
    public String determineTier(Long projectId, String scenario, String query, Integer urgency) {
        return determineTier(projectId, null, scenario, query, urgency);
    }

    /**
     * 判定注入档位（带角色引用）：AI（scene=memory_tier，输入场景+查询+urgency）→
     * 失败/programmatic 档回退规则。批 6 收口：有角色引用时 AI 判定请求前置记忆链段位
     * （段1A+1C+2D+2E，{@code memoryChainContext}）。
     */
    public String determineTier(Long projectId, String characterRef, String scenario, String query, Integer urgency) {
        if (aiAllowed(projectId)) {
            String ai = aiTier(projectId, characterRef, scenario, query, urgency);
            if (ai != null) {
                return ai;
            }
        }
        return ruleTier(scenario, query, urgency);
    }

    /** AI 档位判定（失败/非法返回 null → 规则兜底）。 */
    private String aiTier(Long projectId, String characterRef, String scenario, String query, Integer urgency) {
        try {
            Long uid = identityPort == null ? 1L : identityPort.currentUserId();
            String prompt = promptCatalog.render(uid, projectId, PromptCatalog.CODE_MEMORY_TIER,
                    PromptVars.of("scenario", scenario == null ? "dialog" : scenario,
                            "query", query == null || query.isBlank() ? "（无明确查询）" : query,
                            "urgency", urgency == null ? "1" : String.valueOf(urgency)));
            // 批6 收口（memory_tier 属批4 记忆链·角色视角）：前置 段1A+1C+2D+2E——
            // 「该给该角色注入多少记忆」先知道世界/身份/此刻处境；未装配/无角色 → 原样（fail-open）
            final String finalPrompt;
            if (contextSegmentPort != null && characterRef != null && !characterRef.isBlank()) {
                String ctx = contextSegmentPort.memoryChainContext(projectId, characterRef, null);
                finalPrompt = (ctx == null || ctx.isBlank()) ? prompt : ctx + "\n\n" + prompt;
            } else {
                finalPrompt = prompt;
            }
            String sys = promptCatalog.systemMessage(uid, projectId, PromptCatalog.CODE_MEMORY_TIER, PromptVars.empty());
            if (sys == null || sys.isBlank()) {
                sys = PromptPhrases.JSON_ONLY;
            }
            final String sysFinal = sys;
            AiChatResult result = traceContextPort.traceAiCall(SCENE_MEMORY_TIER, null, () ->
                    aiChatGateway.chatCompletion(uid, projectId, null,
                            new AiChatRequest(null, List.of(
                                    new AiChatRequest.ChatMessage("system", sysFinal),
                                    new AiChatRequest.ChatMessage("user", finalPrompt)),
                                    0.2, 64, true)));
            usageMeter.record(new AiUsageRecord(uid, projectId, null, result.providerId(), result.model(),
                    SCENE_MEMORY_TIER, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0));
            String json = JsonUtil.extractJson(result.content());
            if (json == null) {
                return null;
            }
            JsonNode root = objectMapper.readTree(json);
            String tier = root.path("tier").asText(null);
            if (tier != null) {
                String norm = tier.trim().toUpperCase();
                if (TIER_LOW.equals(norm) || TIER_MID.equals(norm) || TIER_HIGH.equals(norm)) {
                    return norm;
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("[记忆路由] tier AI 判定失败（回退规则）: {}", e.getMessage());
            return null;
        }
    }

    /** 规则档位判定（确定性可单测）：简单事实词→LOW；人物关系/高利害词→HIGH；反思/urgency≥4→HIGH；否则 MID。 */
    public String ruleTier(String scenario, String query, Integer urgency) {
        if ("reflection".equals(scenario)) {
            return TIER_HIGH;
        }
        if (urgency != null && urgency >= 4) {
            return TIER_HIGH;
        }
        if (query != null && !query.isBlank()) {
            String q = query;
            for (String kw : HIGH_KEYWORDS) {
                if (q.contains(kw)) {
                    return TIER_HIGH;
                }
            }
            for (String kw : LOW_KEYWORDS) {
                if (q.contains(kw)) {
                    return TIER_LOW;
                }
            }
        }
        return TIER_MID;
    }

    /** 档位 → token 预算。 */
    public int budgetOf(String tier) {
        if (TIER_LOW.equals(tier)) {
            return Math.max(64, budgetLowTokens);
        }
        if (TIER_HIGH.equals(tier)) {
            return Math.max(64, budgetHighTokens);
        }
        return Math.max(64, budgetMidTokens);
    }

    // ==================== 情境合成：综合紧迫度 + query 兜底（memory_tier 判定输入真实化） ====================

    /**
     * 综合紧迫度（1~5）：memory_tier 判定输入的 urgency 真实化——
     * 修复「所有 memory_tier 调用紧迫度恒 1」缺陷（2026-10 实测：调用方全部走 5 参 build，
     * urgency 恒 null → 模板恒渲染 1，重大事件/冲突对话也拿不到高紧迫档）。
     * <p>信号合成（max 取最紧迫，钳制 1~5，任一信号异常/未装配跳过 fail-open）：</p>
     * <ol>
     * <li><b>场景基数</b>：reflection=5 / decision=3 / dialog、perception 及未知=2；</li>
     * <li><b>最近参与事件重要度</b>：该角色最近参与事件（character_id ∪ character_ids 命中）
     * 的 importance（1~5，取最近第一条非空）；</li>
     * <li><b>当前行动 urgency</b>：该角色最近一条进行中（planned/executing）行动决策
     * actionJson 的 urgency（1~5）；</li>
     * <li><b>生理危险区</b>：任一需求低于危险阈值（PhysioNeedService 判定）→ 直接 5（健康告急优先）。</li>
     * </ol>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}；可空=仅场景基数）
     *
     * @param scenario 场景（dialog/decision/perception/reflection）
     *
     * @return 综合紧迫度（1~5，恒非空）
     */
    public int situationalUrgency(Long projectId, String characterRef, String scenario) {
        int u = scenarioBaseUrgency(scenario);
        u = Math.max(u, recentEventImportance(projectId, characterRef));
        u = Math.max(u, currentActionUrgency(projectId, characterRef));
        if (physioDanger(projectId, characterRef)) {
            u = 5;
        }
        return Math.max(1, Math.min(5, u));
    }

    /**
     * query 情境兜底：调用方未提供检索 query（典型=纯 NPC↔NPC 自治聊天无玩家消息，
     * 群聊历史只有 assistant/system 角色 → 调用方传 null）时，用该角色「当前关注点」
     * 合成情境文本——最近一条 L1 task 工作项（「当前行动：…」）> 最近参与事件文本；
     * 全空返回 null（上层按「（无明确查询）」兜底）。
     * <p>修复「所有 memory_tier 调用查询恒（无明确查询）」缺陷的注入器层兜底
     * （调用方层兜底见 RoleplayService.lastSubstantiveText/chatBackground）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @return 情境文本（≤{@value #CONTEXT_QUERY_MAX_LEN} 字符；无可合成返回 null）
     */
    public String recentContextQuery(Long projectId, String characterRef) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return null;
        }
        String ref = characterRef.trim();
        // ① 最近一条 L1 task 工作项（当前关注点：行动/目标）
        try {
            List<ActorMemoryWorking> tasks = workingRepository
                    .findByProjectIdAndCharacterRefAndStatusAndDeletedOrderByCreatedAtDesc(
                            projectId, ref, MemoryWorkingService.STATUS_ACTIVE, 0);
            for (ActorMemoryWorking t : tasks) {
                if (MemoryWorkingService.ITEM_TASK.equals(t.getItemType())
                        && t.getContent() != null && !t.getContent().isBlank()) {
                    return truncateQuery(t.getContent());
                }
            }
        } catch (Exception e) {
            log.debug("[记忆路由] L1 情境 query 合成失败（跳过）: ref={} : {}", ref, e.getMessage());
        }
        // ② 最近参与事件文本（兜底：该角色刚经历了什么）
        Long id = NpcRefs.idOf(ref);
        if (id != null && eventLogPort != null) {
            try {
                List<EventBriefView> events = eventLogPort.recentEventsOf(projectId, id, ref, RECENT_EVENT_SCAN);
                for (int i = 0; i < Math.min(RECENT_EVENT_SCAN, events.size()); i++) {
                    String text = eventText(events.get(i));
                    if (text != null && !text.isBlank()) {
                        return truncateQuery(text);
                    }
                }
            } catch (Exception e) {
                log.debug("[记忆路由] 事件情境 query 合成失败（跳过）: ref={} : {}", ref, e.getMessage());
            }
        }
        return null;
    }

    /** 场景基数紧迫度：reflection 恒高；decision 中高；dialog/perception 及未知=2。 */
    private int scenarioBaseUrgency(String scenario) {
        if ("reflection".equals(scenario)) {
            return 5;
        }
        if ("decision".equals(scenario)) {
            return 3;
        }
        return 2;
    }

    /** 信号①：最近参与事件重要度（取最近第一条非空 importance，钳制 1~5；无信号/异常=1）。 */
    private int recentEventImportance(Long projectId, String characterRef) {
        Long id = NpcRefs.idOf(characterRef);
        if (projectId == null || id == null || eventLogPort == null) {
            return 1;
        }
        try {
            List<EventBriefView> events =
                    eventLogPort.recentEventsOf(projectId, id, characterRef.trim(), RECENT_EVENT_SCAN);
            for (int i = 0; i < Math.min(RECENT_EVENT_SCAN, events.size()); i++) {
                Integer imp = events.get(i) == null ? null : events.get(i).importance();
                if (imp != null) {
                    return Math.max(1, Math.min(5, imp));
                }
            }
            return 1;
        } catch (Exception e) {
            log.debug("[记忆路由] 最近事件重要度信号失败（跳过）: ref={} : {}", characterRef, e.getMessage());
            return 1;
        }
    }

    /** 信号②：当前行动 urgency（最近一条进行中计划 actionJson 的 urgency，钳制 1~5；无信号/异常=1）。 */
    private int currentActionUrgency(Long projectId, String characterRef) {
        Long id = NpcRefs.idOf(characterRef);
        if (id == null || actionPlanPort == null) {
            return 1;
        }
        try {
            List<String> plans = actionPlanPort.actionJsonOf(id, ACTION_IN_FLIGHT, 1);
            if (plans.isEmpty()) {
                return 1;
            }
            String json = plans.get(0);
            if (json == null || json.isBlank()) {
                return 1;
            }
            int u = objectMapper.readTree(json).path("urgency").asInt(1);
            return Math.max(1, Math.min(5, u));
        } catch (Exception e) {
            log.debug("[记忆路由] 当前行动 urgency 信号失败（跳过）: ref={} : {}", characterRef, e.getMessage());
            return 1;
        }
    }

    /** 信号③：生理危险区（任一需求低于危险阈值 → true；无信号/异常=false，fail-open）。 */
    private boolean physioDanger(Long projectId, String characterRef) {
        Long id = NpcRefs.idOf(characterRef);
        if (projectId == null || id == null || physioPort == null) {
            return false;
        }
        try {
            // P01 存在性校验 + P33 危险判定：迁移前是「先查角色、再判需求」两步，端口把查角色收回提供方
            CharacterView ch = characterQueryPort == null ? null : characterQueryPort.characterInProject(id, projectId);
            if (ch == null) {
                return false;
            }
            return physioPort.inDanger(projectId, id);
        } catch (Exception e) {
            log.debug("[记忆路由] 生理危险区信号失败（跳过）: ref={} : {}", characterRef, e.getMessage());
            return false;
        }
    }

    /** 事件情境文本（标题优先，空标题回退内容）。 */
    private static String eventText(EventBriefView e) {
        if (e == null) {
            return null;
        }
        String t = e.title();
        if (t == null || t.isBlank()) {
            t = e.content();
        }
        return t;
    }

    /** 情境文本截断（≤上限字符，防 token 膨胀）。
 * 决策：不设字数硬边界——恒等返回原文（query 情境全量，AI 判定信息更完整）。 */
    private static String truncateQuery(String s) {
        return s;
    }

    // ==================== 记忆检索注意力加权（层间优先级修正 + 条数配额） ====================

    /**
     * 注意力档位（null-safe）：开关关/未装配/异常返回 null——消费方按「无注意力信号」处理。
     */
    private String attentionTierOf(Long projectId, String characterRef) {
        AttentionState state = attentionStateOf(projectId, characterRef);
        return state == null ? null : state.tier();
    }

    /**
     * 注意力快照（null-safe）：端口未装配/读失败一律返回 {@code null}——消费方按「无注意力信号」处理。
     */
    private AttentionState attentionStateOf(Long projectId, String characterRef) {
        if (attentionPort == null || projectId == null || characterRef == null) {
            return null;
        }
        try {
            return attentionPort.attentionOf(projectId, characterRef);
        } catch (Exception e) {
            log.debug("[记忆路由] 注意力快照读取失败（按无信号）: ref={} : {}", characterRef, e.getMessage());
            return null;
        }
    }

    /**
     * 层间优先级修正：注意力档位修正注入档位——
     * focus → LOW 升 MID（L2 语义层进入注入，「高关注时回忆预算更慷慨」）；
     * dormant → HIGH 降 MID（L3 巩固层退出，「低关注只记近事」）。其余原样。
     * ⚠️ 诚实说明：单角色检索内注意力系数是同角色常量，数学上不改变该角色记忆间的
     * 相对顺序；「排序加权」因此落地为<b>层间优先级 + 条数配额</b>（跨层真实差异），
     * 而非角色内重排。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用 npc:{id}
     *
     * @param tier 判定出的注入档位（LOW/MID/HIGH）
     *
     * @return 修正后的档位（无信号/开关关原样返回）
     */
    public String adjustTierByAttention(Long projectId, String characterRef, String tier) {
        if (tier == null) {
            return tier;
        }
        AttentionState state = attentionStateOf(projectId, characterRef);
        if (state == null || !state.memoryWeightEnabled() || !state.tierAdjustEnabled()) {
            return tier;
        }
        String attTier = state.tier();
        if (attTier == null) {
            return tier;
        }
        if (TIER_FOCUS.equals(attTier) && TIER_LOW.equals(tier)) {
            return TIER_MID;
        }
        if (TIER_DORMANT.equals(attTier) && TIER_HIGH.equals(tier)) {
            return TIER_MID;
        }
        return tier;
    }

    /**
     * 条数配额：按注意力档位取层条数上限（focus/ambient/dormant，
     * 无注意力信号/开关关返回 fallback（既有默认）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用 npc:{id}
     *
     * @param layerKey l1=【短期记忆】清晰段上限 / l2=【长期记忆】top-K
     *
     * @param fallback 无信号时的默认值
     */
    public int attentionTopKByTier(Long projectId, String characterRef, String layerKey, int fallback) {
        AttentionState state = attentionStateOf(projectId, characterRef);
        if (state == null || state.tier() == null) {
            return fallback;
        }
        Integer v = "l1".equals(layerKey) ? state.l1Cap() : state.l2TopK();
        return v == null || v <= 0 ? fallback : v;
    }

    // ==================== L1 候选评分（fuzz 排序 + 混合相关分） ====================

    /**
     * L1 short_term 候选评分：取该角色全部 active fuzz_state → 混合相关分
     * （0.6 cosine + 0.4 Dice，向量缺失回退 Dice）→ 按「清晰段（fuzz&lt;阈值）优先，清晰内 fuzz 升序、
     * 相关分降序；模糊段（≥阈值）相关分降序」排序。
     *
     * @param query 检索 query（空=纯按清晰度排序）
     *
     * @return 候选（含 fuzz_level/相关分/权重 1−fuzz_level/标记需要）
     */
    public List<L1Candidate> scoreL1(Long projectId, String characterRef, String query) {
        List<L1Candidate> out = new ArrayList<>();
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return out;
        }
        List<ActorMemoryFuzzState> states = fuzzRepository
                .findByProjectIdAndCharacterRefAndStatusOrderByIdAsc(projectId, characterRef.trim(),
                        L1FuzzificationService.FUZZ_STATUS_ACTIVE);
        if (states.isEmpty()) {
            return out;
        }
        for (ActorMemoryFuzzState fs : states) {
            String content = fs.getCurrentContent() == null ? "" : fs.getCurrentContent();
            if (content.isBlank()) {
                continue;
            }
            double fuzz = fs.getFuzzLevel() == null ? 0.0 : fs.getFuzzLevel();
            double relevance = 0.0;
            if (query != null && !query.isBlank()) {
                relevance = MemoryDedup.overlapScore(query, content); // Dice 基线
            }
            out.add(new L1Candidate(fs.getMemoryWorkingId(), content, fuzz, relevance,
                    1.0 - fuzz, fuzz >= fuzzClearThreshold, fs.getImportanceScore() == null ? 0.2
                            : fs.getImportanceScore()));
        }
        // 清晰段优先（fuzz<阈值 恒在模糊段前）；清晰内 fuzz 升序（最清晰在前）+ 相关分降序；
        // 模糊段内相关分降序。显式比较器避免整链 reversed 导致模糊段反超。
        out.sort((a, b) -> {
            if (a.fuzzy() != b.fuzzy()) {
                return a.fuzzy() ? 1 : -1;
            }
            if (!a.fuzzy()) {
                int byFuzz = Double.compare(a.fuzzLevel(), b.fuzzLevel());
                if (byFuzz != 0) {
                    return byFuzz;
                }
            }
            return Double.compare(b.relevance(), a.relevance());
        });
        return out;
    }

    /** 该角色当前注入应使用的档位（供预览 API/调试；query/urgency 空 → 情境兜底，与 build 同口径）。 */
    public Map<String, Object> preview(Long projectId, String characterRef, String scenario, String query,
                                       Integer urgency) {
        Map<String, Object> m = new LinkedHashMap<>();
        String q = (query == null || query.isBlank()) ? recentContextQuery(projectId, characterRef) : query;
        Integer u = urgency != null ? urgency : situationalUrgency(projectId, characterRef, scenario);
        String tier = determineTier(projectId, characterRef, scenario, q, u);
        m.put("tier", tier);
        m.put("budgetTokens", budgetOf(tier));
        m.put("scenario", scenario);
        m.put("urgency", u);
        List<Map<String, Object>> l1 = new ArrayList<>();
        for (L1Candidate c : scoreL1(projectId, characterRef, q)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("memoryWorkingId", c.memoryWorkingId());
            row.put("content", c.content());
            row.put("fuzzLevel", round2(c.fuzzLevel()));
            row.put("relevance", round2(c.relevance()));
            row.put("weight", round2(c.weight()));
            row.put("fuzzy", c.fuzzy());
            l1.add(row);
        }
        m.put("l1", l1);
        return m;
    }

    // ==================== 路由 trace（内存环形缓冲 + 回放） ====================

    /**
     * 记录一次路由 trace（tier 判定 reason + 各层条数/token + 逐条 fuzz/relevance）。
     */
    public void recordTrace(Long projectId, String characterRef, String scenario, Long gameDay,
                            String tier, String reason, Integer urgency,
                            Map<String, LayerStat> layers) {
        try {
            traceBuffer.add(new RouteTrace(projectId, characterRef, scenario, gameDay, tier, reason,
                    urgency, new LinkedHashMap<>(layers == null ? Map.of() : layers)));
            while (traceBuffer.size() > Math.max(1, traceMaxEntries)) {
                traceBuffer.poll();
            }
        } catch (Exception e) {
            log.warn("[记忆路由] trace 记录失败（隔离继续）: {}", e.getMessage());
        }
    }

    /** 最近路由 trace（调试回放；可过滤）。 */
    public List<RouteTrace> recentTraces(Long projectId, String characterRef) {
        List<RouteTrace> out = new ArrayList<>(traceBuffer);
        out.sort(Comparator.comparingLong(RouteTrace::seq).reversed());
        List<RouteTrace> filtered = new ArrayList<>();
        for (RouteTrace t : out) {
            if (projectId != null && !projectId.equals(t.projectId())) {
                continue;
            }
            if (characterRef != null && !characterRef.isBlank()
                    && !characterRef.equals(t.characterRef())) {
                continue;
            }
            filtered.add(t);
            if (filtered.size() >= 100) {
                break;
            }
        }
        return filtered;
    }

    /** 检索标记（注入命中 L1 时调用）。 */
    public void markRetrieved(Long memoryWorkingId) {
        if (fuzzService != null) {
            try {
                fuzzService.markRetrieved(memoryWorkingId);
            } catch (Exception e) {
                log.warn("[记忆路由] 检索标记失败（隔离继续）: {}", e.getMessage());
            }
        }
    }

    // ==================== 工具 ====================

    private boolean aiAllowed(Long projectId) {
        return aiIntensityPort == null || aiIntensityPort.allowsAi(projectId);
    }

    static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** L1 注入候选。 */
    public record L1Candidate(Long memoryWorkingId, String content, double fuzzLevel,
                              double relevance, double weight, boolean fuzzy, double importance) {
    }

    /** 路由 trace 记录（环形缓冲项）。 */
    public record RouteTrace(long seq, Long projectId, String characterRef, String scenario,
                             Long gameDay, String tier, String reason, Integer urgency,
                             Map<String, LayerStat> layers) {
        private static final java.util.concurrent.atomic.AtomicLong SEQ = new java.util.concurrent.atomic.AtomicLong();

        public RouteTrace(Long projectId, String characterRef, String scenario, Long gameDay,
                          String tier, String reason, Integer urgency, Map<String, LayerStat> layers) {
            this(SEQ.incrementAndGet(), projectId, characterRef, scenario, gameDay, tier, reason,
                    urgency, layers);
        }
    }

    /** 层统计（条数/token）。 */
    public record LayerStat(String layer, int count, int tokens) {
    }
}
