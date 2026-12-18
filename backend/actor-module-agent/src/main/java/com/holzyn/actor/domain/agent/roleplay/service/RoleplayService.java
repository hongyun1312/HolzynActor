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

package com.holzyn.actor.domain.agent.roleplay.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.prompt.GroupReplyParse;
import com.holzyn.actor.domain.agent.prompt.LayeredPromptBuilder;
import com.holzyn.actor.domain.agent.prompt.PromptContract;
import com.holzyn.actor.domain.agent.prompt.PromptLayers;
import com.holzyn.actor.domain.agent.prompt.PromptMetricsService;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnEnd;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.platform.PromptContextPort;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.util.MemoryDedup;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.dto.world.WorldDialogRound;
import com.holzyn.actor.shared.dto.world.WorldEvolutionTurnView;
import com.holzyn.actor.shared.dto.world.WorldSceneView;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.port.world.WorldDialogPort;
import com.holzyn.actor.shared.port.world.WorldEvolutionPort;
import com.holzyn.actor.shared.util.WorldTimeText;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.world.EvolutionStream;
import com.holzyn.actor.support.sse.SseLifecycle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;
import com.holzyn.actor.domain.agent.roleplay.AutonomousChatService;
import com.holzyn.actor.domain.agent.roleplay.CatchphrasePromptSanitizer;
import com.holzyn.actor.domain.agent.roleplay.ConversationGenerationRegistry;
import com.holzyn.actor.domain.agent.roleplay.GroupChatContext;
import com.holzyn.actor.domain.agent.roleplay.GroupSchedulingGuard;
import com.holzyn.actor.domain.agent.roleplay.RoleplayContextService;
import com.holzyn.actor.domain.agent.roleplay.SocialDenialService;

/**
 * 角色扮演组件（阶段 C，domain/agent/roleplay）——对话/群聊/演化 AI 编排收编 + crowd 渲染并入。
 * <p>定位：把认知结果翻译为<b>符合人设的语言/行为表达</b>——
 * 单聊/群聊/演化/事件回应；并让普通 NPC 也能进入对话。 收编：</p>
 * <ul>
 * <li><b>单聊编排</b>（原 {@code ChatService.buildMessages/generate/generateTitle}）：
 * system_prompt（角色卡/档案）+ 用户档案 + 场景 + 感知【当前所见】+ 记忆/RAG/人群环境 + 历史窗口 + 超窗摘要；</li>
 * <li><b>群聊编排</b>（原 {@code GroupChatService.runRound/generateOne/pickNext/decideSpeaker/
 * buildCharacterMessages/...}）：AI 按发言欲望选发言人 + 逐角色流式生成 + 成员索引调度；</li>
 * <li><b>演化编排</b>（原 {@code WorldEvolutionService.orchestrate/aiSelect}）：AI 导演逐拍编排
 * + AI 选角；</li>
 * <li><b>crowd 渲染</b>：复用 {@link RoleplayContextService#resolveCharacterPrompt}（成员类型化）。</li>
 * </ul>
 * <p>接线：旧服务（ChatService/GroupChatService/WorldEvolutionService）保留兼容壳 + roleplay 开关
 * 委托本组件；AgentRuntime 扮演步骤委托本组件。记忆侧一律经 {@link AgentMemoryService}（记忆组件）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleplayService {

    /** 历史注入的兜底窗口（仅当 {@link #historyBudgetChars} 被显式关成 0 时生效） */
    private static final int HISTORY_WINDOW = 20;

    /**
     * 历史注入的字符预算（默认 6 万字符，约 3 万 token 量级）。
     *
     * <p><b>为什么不再按「最近 20 条」截断</b>：固定条数会让长会话丢前面的所有内容——
     * 实测 118 条消息的群聊线程只注入最后 20 条，模型看不到自己 30 句前说过什么，
     * 于是每轮都从头再聊一遍同几件事（复读、话题原地打转）。对话的「活人感」来自
     * 「记得刚才说过什么」，所以默认**预算内全量注入**。</p>
     *
     * <p><b>超预算时怎么办</b>：保留最近一段，超窗部分由既有的「过往对话摘要」段承接
     * （调用方在 {@code from > 0} 时注入 {@code conversationSummaryOf}），
     * 不用压缩后的残句冒充原始对话。调小本值可退回旧口径做对照。</p>
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.roleplay.history-budget-chars:60000}")
    private int historyBudgetChars = 60000;

    @Value("${holzyn.actor.roleplay.group-context.history-max-turns:60}")
    private int groupHistoryMaxTurns = GroupChatContext.DEFAULT_MAX_TURNS;

    @Value("${holzyn.actor.roleplay.group-context.history-max-chars:8000}")
    private int groupHistoryMaxChars = GroupChatContext.DEFAULT_MAX_CHARS;

    @Value("${holzyn.actor.roleplay.group-context.goal-max-chars:800}")
    private int groupGoalMaxChars = GroupChatContext.DEFAULT_GOAL_MAX_CHARS;

    @Value("${holzyn.actor.roleplay.group-context.memory-max-chars:1500}")
    private int groupMemoryMaxChars = GroupChatContext.DEFAULT_MEMORY_MAX_CHARS;

    private GroupSchedulingGuard groupSchedulingGuard = new GroupSchedulingGuard();

    /** 玩家最近一次发言还没人接时的提示行长度上限（超长截断，避免整段长文挤掉历史） */
    private static final int PENDING_QUESTION_MAX_CHARS = 160;

    /**
     * 对话情绪写回的事件重要度。
     *
     * <p>迁移前这三处直接调状态服务、<b>不经过</b>事件重要度门控；契约化后端口要求传入重要度，
     * 取值 4 = 「对话是有分量的输入」。用 1~2 会让对话情绪在阈值（默认 3）下被静默丢掉——
     * 那不是迁移，那是把功能关掉。</p>
     */
    private static final int DIALOGUE_EMOTION_IMPORTANCE = 4;

    /** SSE 事件超时（毫秒）：300 秒无写入则断开（收编自 ChatService；群聊回复上限可调到 1~20） */
    private static final long SSE_TIMEOUT_MS = 300_000L;

    /** Thrown from the token consumer when a generation is told to stop; the message is never shown. */
    private static final String STOPPED_SENTINEL = "对话已停止";

    /** 虚拟线程执行器：流式生成在虚拟线程运行，避免占用请求线程（收编自 ChatService） */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** 会话级生成互斥标志（防止同一会话并发多次生成； 收编自 ChatService） */
    private final ConcurrentHashMap<Long, AtomicBoolean> generating = new ConcurrentHashMap<>();

    /** 群聊发言欲望量表上限（1~5：与 group_orchestrator 模板契约一致） */
    private static final int DESIRE_MAX = 5;

    /**
     * 群聊发言欲望阈值（1~5 量表；低于该值视为「此刻不想接话」→ 本轮收束）。
     * <p>说话意愿修复：改为可配并统一口径——模板此前写「1到10 的整数」而代码按 1~5
     * 卡阈值 3（同文件另一模板即 1-5），三处口径不一致导致模型给 2 分即被判定「无人想接话」。</p>
     */
    @Value("${holzyn.actor.roleplay.group-desire-threshold:3}")
    private int desireThreshold = 3;

    /** 群聊单角色回复最大输出 token */
    private static final int REPLY_MAX_TOKENS = 1024;

    /** 群聊发言人评估输出最大 token */
    private static final int DESIRE_MAX_TOKENS = 512;

    /** AI 调度评估最大重试次数 */
    private static final int MAX_RETRY = 2;

    // ==================== 长跑 修复：群聊失控循环防护 ====================

    /** 深夜时段起始游戏小时（含）：23 点起居民就寝（与引擎程序化作息 23 就寝 / 0-5 休息同口径） */
    public static final int DEEP_NIGHT_START_HOUR = 23;
    /** 深夜时段结束游戏小时（不含）：6 点天亮解禁 */
    public static final int DEEP_NIGHT_END_HOUR = 6;

    /** 无实质进展判定阈值：本轮回复与上一条回复的 Dice 二元组重叠 ≥ 该值视为重复（内容原地踏步） */
    private static final double NO_PROGRESS_SIMILARITY = 0.9;
    /** 无实质进展连续次数达到该值 → 本轮提前结束（防 AI 逐字重复生成死循环） */
    private static final int NO_PROGRESS_MAX = 2;

    /** 跨角色搬运判定的最短整句长度（归一化后字符数）：短于这个长度的寒暄天然会撞车 */
    private static final int MIN_SHARED_FRAGMENT = 12;
    /** 跨角色搬运判定的比对窗口（最近 N 条有效发言） */
    private static final int CROSS_SPEAKER_WINDOW = 30;
    /**
     * 跨角色「换个人把同一句再说一遍」的字面相似度下限（双字组 Dice）。
     *
     * <p>连续 12 字重合抓的是逐字搬运，抓不到「同一条消息换个人名、改两个称呼」的改写——
     * 实测孙秀兰说「腰是旧毛病，推磨推的…」，下一位沈伯年接着说「腰是旧毛病，磨豆腐磨的…」，
     * 最长重合只有 9 字，逐字判据整条漏过。这一档改用整句相似度：同一场闲聊里跨角色相邻
     * 109 对发言实测，唯一一条改写搬运是 0.60，其余最高 0.42——0.55 落在两档之间的空档里。</p>
     */
    private static final double CROSS_SPEAKER_ECHO_DICE = 0.55;
    /**
     * 跨角色相似度判定的最短句长（归一化后字符数）：短句（「是啊」「你先歇着」）天然会撞车，
     * 只对长句做整句相似度判定。
     */
    private static final int CROSS_SPEAKER_ECHO_MIN_LEN = 20;

    /**
     * 近义复读判定的最短句长（归一化后字符数）：短句多是「是啊」「嗯」这类应答，
     * 彼此相似是正常的，不参与判定。
     */
    private static final int SEMANTIC_REPEAT_MIN_LEN = 16;
    /** 近义复读判定：与该角色已说过的话的双字组 Dice 下限（换一种说法把同一句再说一遍的实测区间） */
    private static final double SEMANTIC_REPEAT_DICE = 0.62;
    /**
     * 近义复读判定：新句用字被旧句覆盖的比例下限。
     *
     * <p><b>为什么还看覆盖率</b>：只看 Dice 会把「同一件事补充了新信息」也判成复读
     * （新句引入了地名、物价、人名，正是对话该往前走的地方）；覆盖率要求新句几乎不含旧句
     * 之外的字词，等于「这句没说出任何新东西」——那才是复读。</p>
     */
    private static final double SEMANTIC_REPEAT_CONTAINMENT = 0.8;

    /**
     * 单条回复连续失败上限（无玩家轮）：发言人生成空回复/异常时<b>跳过该发言者继续下一拍</b>
     * （不再整轮截断，修复「一条失败回复 → 1~3 条短对话」缺陷），但连续失败达上限即收尾——
     * 防模型/网关持续故障时无限空转（每次失败都会清掉占位消息，不会堆积空消息）。
     */
    private static final int MAX_CONSECUTIVE_REPLY_FAILURES = 3;

    /** 入睡活动关键词（特殊 NPC current_activity 命中即视为休息，不再被调度发言） */
    private static final List<String> SLEEP_ACTIVITY_KEYWORDS = List.of(
            "入睡", "沉睡", "就寝", "歇息", "卧床", "酣睡", "安睡", "睡着", "睡觉", "睡下", "入眠", "打盹", "小憩");

    /** 演化 AI 编排最大输出 token */
    private static final int EVOLVE_MAX_TOKENS = 2048;

    /** 演化 AI 编排温度 */
    private static final double EVOLVE_TEMPERATURE = 0.8;

    /** 演化历史纳入窗口（拍数） */
    private static final int EVOLUTION_CONTEXT_WINDOW = 40;

    /** 演化逐拍调度输出最大 token（只需一个 JSON； 收编 WorldEvolutionService） */
    private static final int EVOLVE_SCHEDULE_MAX_TOKENS = 512;

    /** 演化单拍角色回复/行动最大输出 token（收编 WorldEvolutionService） */
    private static final int EVOLVE_BEAT_REPLY_MAX_TOKENS = 1024;

    /** 演化逐拍调度最大重试次数（模型偶发空输出/JSON 损坏/选中不在场角色时重试） */
    private static final int EVOLVE_SCHEDULE_MAX_RETRY = 2;

    /** 演化单拍回复最大重试次数（模型偶发只输出思考导致正文为空时重试） */
    private static final int EVOLVE_BEAT_MAX_RETRY = 2;

    /** 旧对话读写面（P125 契约；会话/消息/成员/群聊配置全从这里进出） */
    private final ConversationPort conversationPort;
    /** 对话上下文注入片段（P126 契约；记忆 + RAG 知识 + 人群环境） */
    private final PromptContextPort promptContextPort;
    private final CharacterQueryPort characterQueryPort;
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private final AiGateway aiChatGateway;
    private final PromptScenePort promptService;
    private final UsageMeter usageLogService;
    /** 智能体运行时（接线：对话完成后 after_dialog 行动自动评估经门面；单向依赖无循环——门面不依赖本组件） */
    private final AgentRuntime agentRuntime;
    private final MemoryQueryPort agentMemoryService;

    /** 记忆写面（抽取/巩固等写入不再直连记忆服务）。 */
    private final MemoryPort memoryPort;
    private final PerceptionService perceptionService;
    private final WorldClockReadPort worldClockService;
    private final RoleplayContextService roleplayContextService;
    private final IdentityPort currentUserProvider;
    private final PromptCatalog promptTemplateService;
    private final WorldSeedPort worldSeedPort;
    private final WorldEvolutionPort worldEvolutionPort;
    private final ObjectMapper objectMapper;

    /**
     * 作息运行态访问器（：普通型 NPC 的 state 列迁入 actor_state.activity_state，
     * 入睡判定不得再从主表实体读取；Spring 自动装配）
     */
    private final com.holzyn.actor.shared.port.character.NpcActivityPort npcActivityStateService;

    /** 感知注入开关（默认 true；false 行为与 前一致） */
    @Value("${holzyn.actor.perception.enabled:true}")
    private boolean perceptionEnabled;

    /** 动态关系服务（群聊对话挂钩：字段注入保持构造器不变，存量单测零改动） */
    @Autowired(required = false)
    private RelationDynamicsService relationDynamicsService;

    /** 动态关系开关（：群聊挂钩前置门控；false 不增减好感） */
    @Value("${holzyn.actor.learning.relations.enabled:true}")
    private boolean relationsEnabled;

    /** 群聊一轮互动的好感增量（启发式：NPC 两两参与群聊每轮 +1） */
    @Value("${holzyn.actor.learning.relations.dialog-delta:1}")
    private int dialogDelta;

    /**
     * 会话实时订阅 Hub（无玩家群聊围观通道：字段注入保持构造器不变，存量单测零改动）：
     * 无玩家轮逐条消息经 {@link EventSink#send} 广播到订阅该会话的前端。
     */
    @Autowired(required = false)
    private com.holzyn.actor.domain.agent.event.ConversationLiveSseHub conversationLiveSseHub;

    /**
     * 预算守卫（无玩家群聊轮：字段注入保持构造器不变）：无玩家轮每次 AI 调用受
     * WorldEngine tick 预算门控（有窗口时 tryConsume 扣减，用尽即规则性收尾；无窗口[独立
     * 异步/玩家路径]不门控），玩家触发群聊不消耗引擎预算。
     */
    @Autowired(required = false)
    private com.holzyn.actor.domain.agent.runtime.BudgetGuard budgetGuard;

    /** SSE 生命周期统一工具（：字段注入避免改构造器；生成流 emitter 统一超时/清理） */
    @Autowired(required = false)
    private com.holzyn.actor.support.sse.SseLifecycle sseLifecycle;

    /**
     * Stop line of the running generations, one ticket per turn.
     *
     * <p>Setter injection on purpose: an {@code @Autowired} field would add a new ArchUnit R03 violation
     * and the frozen store only shrinks, while a constructor parameter would break every existing
     * construction point of this class.</p>
     */
    private ConversationGenerationRegistry generationRegistry;

    /** Registry injector (see {@link #generationRegistry}). */
    @Autowired(required = false)
    public void setGenerationRegistry(ConversationGenerationRegistry generationRegistry) {
        this.generationRegistry = generationRegistry;
    }

    /**
     * The registry, created on demand when the container did not inject one.
     *
     * <p>The class carries no state a test would want to stub - it is a map of stop flags - so a private
     * instance keeps unit tests and early calls on the same code path instead of a second null-guarded
     * branch in every generation method.</p>
     */
    private ConversationGenerationRegistry registry() {
        ConversationGenerationRegistry current = generationRegistry;
        if (current == null) {
            synchronized (this) {
                if (generationRegistry == null) {
                    generationRegistry = new ConversationGenerationRegistry();
                }
                current = generationRegistry;
            }
        }
        return current;
    }

    /**
     * Whether a generation should unwind: the caller's own flag (auto-play) or a stop request.
     *
     * <p>One helper so the token loop and the catch block cannot disagree about why a turn ended; when
     * they disagree, a stop is reported as a failure and a failure as a stop.</p>
     *
     * @param alive caller-owned flag, null when the caller has none
     * @param cancelled a registry probe for the conversation
     * @return true when the generation must stop
     */
    private static boolean stopped(AtomicBoolean alive, boolean cancelled) {
        return cancelled || (alive != null && !alive.get());
    }

    /** NPC 状态端口 */
    @Autowired
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStateService;

    /** 沙盘状态端口 */
    @Autowired
    private com.holzyn.actor.shared.port.map.SandboxStatePort sandboxStateService;

    /** Prompt 工程指标（群聊契约格式合规率埋点；字段注入保持构造器不变） */
    @Autowired(required = false)
    private PromptMetricsService promptMetrics;

    /**
     * 成长合规（阶段护栏 + 面具合规 + 拦截指标；：三类服务收敛成契约
     * {@code GrowthCompliancePort}；字段注入保持构造器不变）
     */
    @Autowired
    private com.holzyn.actor.shared.port.growth.GrowthCompliancePort compliancePort;

    /**
     * 社交意愿门控（搭话瞬间 boolean 判定「此刻是否愿意回应」；字段注入保持构造器不变；
     * 实测一致率 92.3%，升级策略 top1Prob≥0.5 采纳 决策模型 否则升 Qwen）
     */
    @Autowired
    private com.holzyn.actor.shared.port.decision.DecisionGatePort socialWillingnessGate;

    /** 社交拒绝连锁（拒绝后记忆 L1 + 对搭话者好感微降 + 情绪异步 + 沙盘想法；字段注入保持构造器不变） */
    @Autowired(required = false)
    private SocialDenialService socialDenialService;

    /**
     * 统一 AI 上下文注入器（对话链 V2.0 装配：段 1A 世界观 system 前缀 + 段 2D 世界动态 +
     * 段 2F few-shot 真实历史抽取 + 段 3I Post-History 行为护栏；字段注入保持构造器不变）。
 * <p> 批 2 对话链：单聊/群聊模板把批 1 判定统一门的 V2.0 骨架迁移到对话——
     * ① 世界观简报（common_knowledge 精炼常识）拼入 system 前缀（段 1A，缓存友好）；
     * ② 当前世界动态精简行（段 2D）拼入 CURRENT_STATE；③ few-shot 真实对话示例（段 2F）
     * 拼入 MEMORY_CONTEXT；④ 行为护栏（段 3I）落在触发消息末尾（Post-History 高权重位）。</p>
     */
    @Autowired(required = false)
    private com.holzyn.actor.domain.agent.context.AiContextInjector aiContextInjector;

    /**
     * 认知注意力档位提供器（，LOD×群聊参与度双向联动的对话侧）： ① desire 加分（参与度≥2 档或 focus 档 → desire +1 封顶 5，高参与/高关注更愿接话）；②
     * 群聊参与度记录（发言=spoke、在场=attended 回灌注意力升档信号）。
     */
    @org.springframework.context.annotation.Lazy
    @Autowired
    private com.holzyn.actor.shared.port.growth.AttentionPort attentionPort;

    /**
 * 玩家同构（V1.2 §4.4.3）：单聊入口兜底创建 {@code controller='player'} 行。
     *
 * <p>为什么在这里兜底：旧世界没有经过 的初始化，玩家行不存在；第一次对谈是最自然的
     * 补建时机（设计文档 §8.2「RoleplayService.generateSingleReply 入口兜底」）。
     * 服务内部受 {@code world-loop.enabled} 门控，默认关闭时零行为变化。</p>
     */
    @Autowired
    private com.holzyn.actor.shared.port.character.CharacterCommandPort playerCharacterService;

    /** World output language, deciding the bracket shapes of a stored reply; null keeps Chinese. */
    private com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;

    /** Required setter: the port is always wired, and a constructor change would break every construction point. */
    @org.springframework.beans.factory.annotation.Autowired
    public void setWorldSettingPort(com.holzyn.actor.shared.port.world.WorldSettingPort port) {
        this.worldSettingPort = port;
    }

    /** World output language of a project, Chinese when the setting cannot be read. */
    private com.holzyn.actor.shared.view.ContentLanguage contentLanguageOf(Long projectId) {
        if (worldSettingPort == null || projectId == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            return worldSettingPort.contentLanguage(projectId);
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    /** 对话回写世界（V1.2：dialog 事件/位置/时间/批量抽取；开关关时 no-op） */
    @Autowired
    private WorldDialogPort worldDialogPort;

    // ==================== 长跑 修复配置（无玩家群聊失控循环防护） ====================

    /**
     * 无玩家群聊轮现实时长上限（毫秒，默认 7 分钟）：轮内逐条生成超限即提前结束本轮。
     * <p>长跑 修复：异步化后轮级上限已非主护栏（剧集级时长上限 + 无进展检测 +
     * 无人接话收尾才是主护栏），默认放宽至 7 分钟≈上限 10 条回复 × 本地模型 40s/条的自然时长，
     * 避免截断正常对话；极端故障（AI 超时 130s×10 条≈21 分钟）仍被钉死在上限内。</p>
     */
    @Value("${holzyn.actor.roleplay.group-round-max-wall-ms:420000}")
    private long roundMaxWallMs = 420_000L;

    /** 深夜时段起始游戏小时（默认 23；入睡抑制判定用，与引擎程序化作息同口径） */
    @Value("${holzyn.actor.roleplay.deep-night-start:23}")
    private int deepNightStartHour = DEEP_NIGHT_START_HOUR;

    /** 深夜时段结束游戏小时（默认 6；入睡抑制判定用） */
    @Value("${holzyn.actor.roleplay.deep-night-end:6}")
    private int deepNightEndHour = DEEP_NIGHT_END_HOUR;

    /**
     * 轮内「暂时无人接话」的容忍次数（默认 2）：调度模型一次判低欲望就收掉整轮，
     * 会让三人闲谈在两句之后就散场。改为连续 N 次判无人接话才真正结束本轮——
     * 真实闲聊里也常有「一时没人接话」的停顿，随后有人重新起头。
     */
    @Value("${holzyn.actor.roleplay.group-silence-tolerance:2}")
    private int groupSilenceTolerance = 2;

    // ==================== 群聊轮事件输出抽象（无玩家轮） ====================

    /**
     * 群聊轮事件输出抽象：玩家触发的群聊走 {@link SseEmitter} 流式；
     * 无玩家轮（NPC 自发对话）没有 SSE 客户端，改为向会话实时订阅 Hub 广播（玩家围观）。
     */
    public interface EventSink {

        /**
         * 发送一条事件。
         *
         * @param name 事件名（对齐 {@link com.holzyn.actor.support.sse.SseLifecycle#EVENT_*} 常量）
         *
         * @param data 载荷
         *
         * @return true=发送成功；false=连接已断开（调用方据此停止生成）
         */
        boolean send(String name, Map<String, Object> data);
    }

    /** 发射器适配：玩家触发的流式通道 */
    private static final class EmitterSink implements EventSink {
        private final SseEmitter emitter;

        EmitterSink(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public boolean send(String name, Map<String, Object> data) {
            if (emitter == null) {
                return false;
            }
            try {
                emitter.send(SseEmitter.event().name(name).data(data));
                return true;
            } catch (Exception e) {
                return false;
            }
        }
    }

    /** 会话实时广播适配：无玩家轮的围观推送（消息逐条广播给订阅该会话的前端） */
    private final class HubSink implements EventSink {
        private final Long conversationId;

        HubSink(Long conversationId) {
            this.conversationId = conversationId;
        }

        @Override
        public boolean send(String name, Map<String, Object> data) {
            if (conversationLiveSseHub != null) {
                conversationLiveSseHub.broadcast(conversationId, data);
            }
            // 广播无连接概念：返回 true（生成侧不受旁观者影响）
            return true;
        }
    }

    // ==================== 单聊编排（收编 ChatService.buildMessages/generate） ====================

    /**
     * 组装单聊对话消息（收编 {@code ChatService.buildMessages}，行为不变）：
     * system_prompt（角色卡渲染）+ NPC 档案 + 场景 + 感知【当前所见】+ 记忆/RAG/环境 + 历史窗口 + 超窗摘要。
     *
     * @param conv 会话实体
     *
     * @param pending assistant 占位（跳过）
     *
     * @param userId 归属用户 ID（RAG/embedding 凭据归属）
     *
     * @return 消息序列
     */
    /**
     * 组装单聊回复消息：
     * <p>按「变化频率从低到高」组装，稳定前缀（角色 system prompt + 本地账户档案）恒在最前且
     * 跨请求逐字节一致——命中服务端前缀缓存；变化段（当前状态/记忆上下文/任务/输出格式）
     * 拼入末尾单一 user 触发消息，不污染 system 前缀。</p>
     * <p>输出契约=流式正文。</p>
     */
    public List<AiChatRequest.ChatMessage> buildReplyMessages(ConversationView conv, long pendingTurnId,
                                                              Long characterId, Long userId) {
        return buildReplyMessages(conv, pendingTurnId, characterId, userId, false);
    }

    // Assembles one single-chat reply request. continuation=true is an auto-play beat: the task layer then
    // asks the character to carry the scene instead of answering a line the player never spoke.
    public List<AiChatRequest.ChatMessage> buildReplyMessages(ConversationView conv, long pendingTurnId,
                                                              Long characterId, Long userId, boolean continuation) {
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        // ① 稳定前缀（L1/L2 缓存层）：V2.0 段 1A 世界观简报 + 角色 system prompt（SYSTEM+ROLE_PROFILE）+ 本地账户档案
        // 批 2 对话链：世界观简报（common_knowledge 精炼常识）拼入 system 前缀——跨版本稳定、缓存友好
        // （normalizeForLlm 会把多条 system 合并为唯一前置 system 段，段 1A+1B+1C 全在前缀）
        // Verified in a real run: the gateway moves the caller's system text to the end
        // of the last user message, so the character card lost the prefix cache. The card block (world
        // brief + card + local account profile) now rides the first user message ahead of history,
        // giving each character one long "static prefix + card" chain.
        StringBuilder card = new StringBuilder();
        String brief = aiContextInjector == null ? "" : aiContextInjector.worldBrief(conv.projectId());
        if (brief != null && !brief.isBlank()) {
            card.append("[World setting]\n").append(brief);
        }
        card.append(card.length() > 0 ? "\n\n" : "").append(resolveSystemPrompt(conv));
        String npcProfile = currentUserProvider.playerProfileText();
        if (!npcProfile.isBlank()) {
            card.append("\n\n").append(npcProfile);
        }
        messages.add(new AiChatRequest.ChatMessage("user", card.toString()));
        // ② 历史（user/assistant 交错；世界事件→user 角色，避免事件 system 被合并进前置污染前缀）
        List<ConversationTurnView> history = conversationPort.turnsOf(conv.id());
        // 记忆检索 query=最近一条实质消息（玩家消息优先语义：最后一条非空实质消息通常即玩家/事件情境；
        // 流式占位/中断残留不算实质）——修复「对话注入空查询→memory_tier 空跑 + L2 相关性=0」缺陷
        String lastUserText = lastSubstantiveText(history);
        String memberRef = characterId == null ? null : memberRefOf(conv, characterId);
        List<String> recentTexts = historyTexts(history);
        // ③ 变化段素材（L3/L4）：场景/感知/记忆上下文/超窗摘要
        String scene = resolveSceneMessage(conv);
        String perception = "";
        if (perceptionEnabled && characterId != null) {
            long perceptionStart = System.currentTimeMillis();
            try {
                String perceptionRef = memberRef != null ? memberRef
                        : (com.holzyn.actor.shared.util.NpcRefs.of(characterId));
                // ：单聊对象=玩家（非角色对象）→ 传空列表，面具按「外来者+场合」判定
                perception = perceptionService.buildDialogPerceptionText(conv.projectId(), perceptionRef, null,
                        java.util.List.of());
                AgentCallContext.recordStep(conv.projectId(), "dialog", "perception",
                        "对话感知组装（" + perceptionRef + "，可见事件/关系摘要）",
                        System.currentTimeMillis() - perceptionStart);
            } catch (Exception e) {
                log.warn("[Roleplay] 感知段注入失败，跳过: conv={} : {}", conv.id(), e.getMessage());
            }
        }
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否普通型查 actor_profile.type 决定走 character_ref 版上下文）
        String context = memberRef != null && characterQueryPort.isCommonNpc(conv.projectId(), memberRef)
                ? promptContextPort.promptContextByRef(userId, conv.projectId(), memberRef, lastUserText, recentTexts)
                : promptContextPort.promptContextOf(userId, conv.projectId(),
                        characterId, lastUserText, recentTexts);
        // 历史窗口按字符预算取（预算内全量注入；超预算才截断并靠「过往对话摘要」承接头段）
        int from = historyStart(history);
        String past = "";
        // S2 窗口压缩联动：历史超窗时注入「会话摘要记忆」承接（普通型 NPC 不注入超窗摘要，与旧行为一致）
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否普通型查 actor_profile.type）
        if (from > 0 && characterId != null
                && (memberRef == null || !characterQueryPort.isCommonNpc(conv.projectId(), memberRef))) {
            past = agentMemoryService.conversationSummaryOf(conv.projectId(), characterId);
        }
        // ④ 变化段 → 单一 user 触发消息（分层组装，稳定前缀不受污染）
        String name = characterId == null ? null : characterName(characterId);
        LayeredPromptBuilder layered = LayeredPromptBuilder.builder();
        StringBuilder currentState = new StringBuilder();
        // Batch 2, dialogue chain: 2D world-now one-liner (world time, season, weather) goes first --
        // deterministic and free of AI calls.
        String dynamics = aiContextInjector == null ? "" : aiContextInjector.worldDynamicsLine(conv.projectId());
        if (dynamics != null && !dynamics.isBlank()) {
            currentState.append("[World now]").append(dynamics);
        }
        if (scene != null && !scene.isBlank()) {
            if (currentState.length() > 0) {
                currentState.append(PromptLayers.BLOCK_SEP);
            }
            currentState.append(scene);
        }
        if (perception != null && !perception.isBlank()) {
            if (currentState.length() > 0) {
                currentState.append(PromptLayers.BLOCK_SEP);
            }
            currentState.append(perception);
        }
        layered.section(PromptLayers.CURRENT_STATE, currentState.toString());
        StringBuilder memoryCtx = new StringBuilder();
        if (context != null && !context.isBlank()) {
            memoryCtx.append(context);
        }
        if (past != null && !past.isBlank()) {
            if (memoryCtx.length() > 0) {
                memoryCtx.append(PromptLayers.BLOCK_SEP);
            }
            memoryCtx.append("[Earlier conversation summary]").append(past);
        }
        // 批 2 对话链：段 2F few-shot 真实历史抽取（该角色近期真实对话范例 + 模板兜底）拼入记忆段
        String fewShot = aiContextInjector == null ? "" : aiContextInjector.dialogueFewShot(conv.projectId(), memberRef);
        if (fewShot != null && !fewShot.isBlank()) {
            if (memoryCtx.length() > 0) {
                memoryCtx.append(PromptLayers.BLOCK_SEP);
            }
            memoryCtx.append(fewShot);
        }
        layered.section(PromptLayers.MEMORY_CONTEXT, memoryCtx.toString());
        layered.section(PromptLayers.TASK, continuation
                ? PromptContract.continuationChatTask(name)
                : PromptContract.singleChatTask(name));
        // 批 2 对话链：段 3I 行为护栏（Post-History 高权重位，TASK 之后、输出契约之前）
        String guard = aiContextInjector == null ? "" : aiContextInjector.dialogueGuardRail(name);
        String alreadySaid = com.holzyn.actor.shared.util.SpeechHabit.alreadySaid(
                recentSelfLines(history, characterId));
        if (!alreadySaid.isBlank()) {
            guard = guard.isBlank() ? alreadySaid : guard + PromptLayers.BLOCK_SEP + alreadySaid;
        }
        if (!guard.isBlank()) {
            layered.section(PromptLayers.POST_HISTORY_GUARD, guard);
        }
        layered.section(PromptLayers.OUTPUT_FORMAT,
                PromptContract.singleChatOutputFormat(name, contentLanguageOf(conv.projectId())));
        String trigger = layered.build();
        // ⑤ 历史消息（事件→user 角色；跳过占位消息与空回复残留）
        for (int i = from; i < history.size(); i++) {
            ConversationTurnView m = history.get(i);
            if (m.id() != null && m.id() == pendingTurnId) {
                continue; // 跳过占位消息
            }
            // 空回复防护：历史中的空 assistant 消息（旧 500 残留）不进入请求
            if ("assistant".equals(m.role()) && (m.content() == null || m.content().isBlank())) {
                continue;
            }
            AiChatRequest.ChatMessage ai = toLayeredAiMessage(m);
            if (ai != null) {
                messages.add(ai);
            }
        }
        if (!trigger.isBlank()) {
            messages.add(new AiChatRequest.ChatMessage("user", trigger));
        }
        // llama.cpp 兼容归一化：合并相邻 system（仅稳定前缀）+ 结构校验
        return normalizeForLlm(CatchphrasePromptSanitizer.sanitizeMessages(messages));
    }

    /**
     * 提取历史窗口内消息文本（注入去重用）：取最近 HISTORY_WINDOW 条消息的内容列表，
     * 供记忆注入侧剔除「刚说过的事实」（避免上下文冗余/token 浪费）。
     *
     * @param history 会话历史消息（按序）
     *
     * @return 最近窗口内非空消息内容列表（可空/空=不去重）
     */
    private static List<String> historyTexts(List<ConversationTurnView> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        List<String> out = new ArrayList<>();
        for (int i = from; i < history.size(); i++) {
            ConversationTurnView m = history.get(i);
            if (m.content() != null && !m.content().isBlank()) {
                out.add(m.content().trim());
            }
        }
        return out;
    }

    /**
     * 最近一条「实质消息」文本（记忆检索 query 源）：倒序遍历取最后一条内容非空、
     * 非流式占位/中断残留的消息——玩家消息、世界事件、已完成角色发言均算实质；
     * 纯 NPC↔NPC 自治聊天（历史只有 assistant/system）也能取到最近发言，
     * 修复「role=user 过滤 → 自治聊天 query 恒空 → memory_tier 恒（无明确查询）」缺陷（2026-10 长跑实测）。
     *
     * @param history 会话历史消息（按序）
     *
     * @return 最近实质消息文本（无可取返回 null，调用方再兜底本场背景/注入器情境）
     */
    private static String lastSubstantiveText(List<ConversationTurnView> history) {
        if (history == null) {
            return null;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            ConversationTurnView m = history.get(i);
            if (m == null || m.content() == null || m.content().isBlank()) {
                continue;
            }
            // 流式占位/中断残留不算实质消息
            if ("assistant".equals(m.role()) && "streaming".equals(m.status())) {
                continue;
            }
            return m.content();
        }
        return null;
    }

    /**
     * 历史注入的起点下标：按字符预算从末尾往前收，预算内返回 0（=全量注入）。
     *
     * <p>放在这里而不是各自算 {@code size - 20}：单聊、群聊、上下文组装三处必须同口径，
     * 否则会出现「群聊记得、单聊忘了」这种同一角色两套记忆的分裂。</p>
     *
     * @param history 会话历史消息（按序）
     *
     * @return 起始下标（0 = 全部注入；&gt;0 = 超预算，由调用方补「过往对话摘要」承接）
     */
    private int historyStart(List<ConversationTurnView> history) {
        if (history == null || history.isEmpty()) {
            return 0;
        }
        if (historyBudgetChars <= 0) {
            return Math.max(0, history.size() - HISTORY_WINDOW);
        }
        int chars = 0;
        int i = history.size() - 1;
        for (; i >= 0; i--) {
            chars += contentChars(history.get(i));
            if (chars > historyBudgetChars) {
                // 本轮不再吞这一条：至少保留最后一条，避免预算被单条超长消息吃光后历史全空
                return Math.min(history.size() - 1, i + 1);
            }
        }
        return 0;
    }

    /** 单条历史的字符量（null/空记 0；事件前缀也计入，与实际注入体积对齐） */
    private static int contentChars(ConversationTurnView m) {
        if (m == null || m.content() == null) {
            return 0;
        }
        return m.content().length() + 24;
    }

    /**
     * 玩家最近一次发言是否还没人接（群聊里「问了一句没人理」的检测）。
     *
     * <p>只看最后一条 user 消息之后有没有 assistant 发言：有=已经有人接，返回 null；
     * 没有=玩家还在等回话，返回截断后的原句供 TASK 段置顶提醒。</p>
     *
     * @param history 会话历史消息（按序）
     *
     * @return 待回应的玩家发言（可空=无待回应）
     */
    private static String pendingPlayerQuestion(List<ConversationTurnView> history) {
        if (history == null || history.isEmpty()) {
            return null;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            ConversationTurnView m = history.get(i);
            if (m == null) {
                continue;
            }
            if ("assistant".equals(m.role()) && "done".equals(m.status())
                    && m.content() != null && !m.content().isBlank()) {
                return null;
            }
            if ("user".equals(m.role()) && m.content() != null && !m.content().isBlank()) {
                String text = m.content().trim().replaceAll("\\s+", " ");
                return text.length() <= PENDING_QUESTION_MAX_CHARS
                        ? text : text.substring(0, PENDING_QUESTION_MAX_CHARS) + "…";
            }
        }
        return null;
    }

    /**
     * 该角色在本次会话里最近说过的几句（倒序取，最多 {@code limit} 条，超长截断）。
     *
     * <p>用途：群聊 TASK 段把「你自己刚说过什么」显式摆出来。全量历史能治「忘了说过」，
     * 但治不了「记得还敢再说一遍」——实测同一角色会在 3 分钟内用不同措辞把同一件事讲 5 次，
     * 显式列出待回避的原句比只让模型自己翻历史有效。</p>
     *
     * @param history 会话历史（按序）
     *
     * @param characterId 当前发言角色
     *
     * @return 该角色最近发言（可空表）
     */
    private static List<String> recentSelfLines(List<ConversationTurnView> history, Long characterId) {
        if (history == null || history.isEmpty() || characterId == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && out.size() < 2; i--) {
            ConversationTurnView m = history.get(i);
            if (m == null || !"assistant".equals(m.role()) || !characterId.equals(m.characterId())
                    || m.content() == null || m.content().isBlank()) {
                continue;
            }
            String visible = GroupChatContext.stripThoughts(m.content());
            if (visible.isBlank()) {
                continue;
            }
            String text = visible.replaceAll("\\s+", " ");
            out.add(text.length() <= 60 ? text : text.substring(0, 60) + "…");
        }
        return out;
    }

    /**
     * Prefix put in front of a session-scoped scenario row when it enters the AI context.
     *
     * A scenario is the situation the player set up for an auto-play performance: it is context for what happens
     * next, not something the player said, so it must not read as a player turn.
     */
    public static final String SCENE_CONTEXT_PREFIX = "【Scene】";

    /**
     * 把单聊历史消息映射为 AI 对话消息（静态， 收编 {@code ChatService.toAiMessage}，行为不变）。
     */
    public static AiChatRequest.ChatMessage toAiMessage(ConversationTurnView m) {
        if ("scene".equals(m.type()) && m.content() != null && !m.content().isBlank()) {
            return new AiChatRequest.ChatMessage("system", SCENE_CONTEXT_PREFIX + m.content());
        }
        if ("event".equals(m.type()) && m.content() != null && !m.content().isBlank()) {
            return new AiChatRequest.ChatMessage("system", ConversationTurnView.EVENT_CONTEXT_PREFIX + m.content());
        }
        if ("user".equals(m.role())) {
            return new AiChatRequest.ChatMessage("user", m.content() == null ? "" : m.content());
        }
        if ("assistant".equals(m.role()) && "done".equals(m.status())) {
            return new AiChatRequest.ChatMessage("assistant", m.content() == null ? "" : m.content());
        }
        return null;
    }

    /**
     * 历史消息映射：世界事件 → <b>user</b>角色
     * （区别于旧 {@link #toAiMessage} 的 system 角色）——避免事件 system 消息被
     * {@link #normalizeForLlm} 合并进前置 system，污染稳定前缀（前缀缓存命中率）。
     *
     * @param m 历史消息
     *
     * @return AI 对话消息（event→user【世界事件】/ user→user / assistant(done)→assistant；其余 null）
     */
    public static AiChatRequest.ChatMessage toLayeredAiMessage(ConversationTurnView m) {
        if ("scene".equals(m.type()) && m.content() != null && !m.content().isBlank()) {
            // Scenario rows ride the user side for the same reason world events do: a mid-history system
            // message would be merged into the stable prefix and break its cache.
            return new AiChatRequest.ChatMessage("user", SCENE_CONTEXT_PREFIX + m.content());
        }
        if ("event".equals(m.type()) && m.content() != null && !m.content().isBlank()) {
            return new AiChatRequest.ChatMessage("user", ConversationTurnView.EVENT_CONTEXT_PREFIX + m.content());
        }
        if ("user".equals(m.role())) {
            return new AiChatRequest.ChatMessage("user", m.content() == null ? "" : m.content());
        }
        if ("assistant".equals(m.role()) && "done".equals(m.status())) {
            return new AiChatRequest.ChatMessage("assistant", m.content() == null ? "" : m.content());
        }
        return null;
    }

    /**
     * llama.cpp 兼容归一化（「system 消息位置/多条连续 system → 空响应/500」）：
     * 模型机 llama-server（Qwen3.6-35B chat template）强制「System message must be at the beginning」
     * （Jinja 异常 500，已实测），且对多条连续 system 返回空响应——即 system 只能出现一次、且必须在
     * 消息序列最前。对话类请求会注入多条 system（身份、NPC 档案、场景、感知、记忆/上下文、世界事件、
     * 摘要、末尾「当前轮到」指示…），故发送前统一归一化：
     * ① 末尾 system（「当前轮到」指示 / 注入的世界事件）摘出，作为触发消息转为 user 追加到末尾
     * （llama.cpp 模板只在 user 消息后产出；Q/R/D 实测「合并 1 system + user」正常生成）；
     * ② 其余全部 system 内容（含历史中途的世界事件）按序收集为唯一的前置 system 段（\n\n 拼接，
     * 内容零丢失）——消除「非开头 system」与「多条连续 system」两类致命结构；
     * ③ user/assistant 历史保持原顺序不变。
     * 仅调整角色/合并结构，内容全部保留，行为不变。
     */
    public static List<AiChatRequest.ChatMessage> normalizeForLlm(List<AiChatRequest.ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return messages;
        }
        // ① 摘出末尾 system（指示/事件）→ 后续转为 user 触发消息
        List<AiChatRequest.ChatMessage> src = messages;
        AiChatRequest.ChatMessage trailing = null;
        int last = messages.size() - 1;
        if ("system".equals(messages.get(last).role())) {
            trailing = messages.get(last);
            src = messages.subList(0, last);
        }
        // ② 其余 system 全部收集为唯一前置 system 段；user/assistant 保持原顺序
        List<AiChatRequest.ChatMessage> out = new ArrayList<>();
        StringBuilder systemBuf = null;
        for (AiChatRequest.ChatMessage m : src) {
            if ("system".equals(m.role())) {
                if (systemBuf == null) {
                    systemBuf = new StringBuilder();
                } else {
                    systemBuf.append("\n\n");
                }
                systemBuf.append(m.content() == null ? "" : m.content());
            } else {
                out.add(m);
            }
        }
        if (systemBuf != null) {
            out.add(0, new AiChatRequest.ChatMessage("system", systemBuf.toString()));
        }
        // ③ 末尾指示/事件 → user 追加（触发模型产出；连续 user 实测兼容）
        if (trailing != null) {
            out.add(new AiChatRequest.ChatMessage("user", trailing.content()));
        }
        return out;
    }

    /**
     * 单聊流式生成（收编 {@code ChatService.generate}，行为不变）：组装 Prompt → 流式 AI →
     * 逐 token 推送 → 完成后落库 + 用量 + after_dialog 行动评估 + 记忆抽取。
     *
     * @param emitter SSE 发射器
     *
     * @param conv 会话实体
     *
     * @param pending assistant 占位消息
     *
     * @param userId 归属用户 ID（已捕获）
     */
    public void generateSingleReply(SseEmitter emitter, ConversationView conv, long turnId, Long characterId,
                                    Long userId) {
        generateSingleReplySink(new EmitterSink(emitter), emitter, false, false, conv, turnId, characterId,
                userId, null);
    }

    // Headless single-chat beat for the auto-play loop.
    // No SSE request exists to stream into, so the beat goes to the conversation live hub and every frame
    // carries the message id the page attaches its bubble to. Same builder, gates and persistence as the
    // player path, only the sink differs, so a beat cannot drift from a normal reply.
    // Returns true when the beat produced content; false means the scene did not advance.
    public boolean generateSingleReplyHeadless(ConversationView conv, long turnId, Long characterId, Long userId,
                                               AtomicBoolean alive) {
        if (conv == null || conv.id() == null || characterId == null) {
            return false;
        }
        EventSink sink = new HubSink(conv.id());
        Map<String, Object> started = new LinkedHashMap<>();
        started.put("assistantMessageId", turnId);
        started.put("characterId", characterId);
        started.put("characterName", characterQueryPort.nameOf(characterId));
        sink.send(SseLifecycle.EVENT_MESSAGE_START, started);
        return generateSingleReplySink(sink, null, true, true, conv, turnId, characterId, userId, alive);
    }

    // Single-chat reply core shared by the player stream and the auto-play loop.
    // sink is the event output, emitter the same stream when the caller owns one (null on the headless path),
    // headless means nobody holds an SSE connection, continuation marks an auto-play beat, and alive is the
    // stop flag. Returns true when a real reply was stored.
    private boolean generateSingleReplySink(EventSink sink, SseEmitter emitter, boolean headless, boolean continuation,
                                            ConversationView conv, long turnId, Long characterId, Long userId,
                                            AtomicBoolean alive) {
        // V1.2：旧世界首次对谈时兜底创建玩家角色（幂等；开关关闭时 no-op）
        if (conv != null) {
            try {
                playerCharacterService.ensurePlayerCharacter(conv.projectId(), userId);
            } catch (Exception e) {
                log.debug("[对话] 玩家角色兜底创建失败（不影响本轮回复）: conv={} : {}", conv.id(), e.getMessage());
            }
        }
        StringBuilder full = new StringBuilder();
        // A dropped connection is not a stop. The page may be switched away mid-turn, and a turn that keeps
        // generating is worth more than half a sentence: generation runs to the end and the whole reply is
        // stored, the sink simply stops receiving frames. Only the stop endpoint unwinds a turn.
        boolean[] connectionLost = {false};
        // The stop line of this turn: bound to the row being written so a stop landing before the first
        // token still knows which message to mark as stopped.
        ConversationGenerationRegistry.Ticket ticket = registry().open(conv.id(), headless
                ? ConversationGenerationRegistry.Kind.BEAT
                : ConversationGenerationRegistry.Kind.SINGLE);
        ticket.bind(turnId, characterId);
        long startMs = System.currentTimeMillis();
        // 用量（AI 结束后才知道；流式路径由网关回调写入）
        int[] usage = new int[4];
        String charName = characterId == null ? null
                : characterQueryPort.nameOf(characterId);
        log.info("[对话] 任务开始：会话={} 角色ID={} 角色={}", conv.id(), characterId, charName);
        AgentCallContext.beginTrace();
        try {
            // 阶段护栏（stage_compliance）：无语言输出能力的阶段（INFANT）→ 硬阻断 AI 对话，
            // 直接输出程序化婴儿回应（零 AI 调用；验收「构造 INFANT 强制对话 → 护栏拦截」的落点）
            if (characterId != null) {
                try {
                    CharacterProfileView ch = characterQueryPort.profileOf(characterId);
                    String block = ch == null ? null
                            : compliancePort.dialogueBlockReason(conv.projectId(), ch.characterId(),
                                    ch.stage(), ch.personaJson());
                    if (block != null) {
                        compliancePort.recordStageComplianceIntercept();
                        String infantText = infantReply(charName, spokenTurns(conv.id(), characterId));
                        conversationPort.finishTurn(turnId,
                                new ConversationTurnEnd(infantText, null, 0, 0, 0, 0));
                        log.info("[对话][护栏] 阶段硬阻断：会话={} 角色={}（{}），AI 未调用，程序化回应",
                                conv.id(), characterId, block);
                        sink.send(SseLifecycle.EVENT_TOKEN,
                                Map.of("delta", infantText, "characterId", characterId));
                        sink.send(SseLifecycle.EVENT_DONE,
                                Map.of("assistantMessageId", turnId, "characterId", characterId,
                                        "content", infantText, "tokenIn", 0, "tokenOut", 0));
                        completeQuietly(emitter);
                        // A programmatic reply is not performance content: the headless path ends the scene here
                        // instead of letting an infant monologue loop forever
                        return false;
                    }
                } catch (Exception e) {
                    log.warn("[对话][护栏] 阶段判定失败（放行 AI 对话，零阻断）: conv={} : {}",
                            conv.id(), e.getMessage());
                }
            }
            // 社交意愿门控（搭话瞬间 boolean 判定「此刻是否愿意回应」）：不愿意 → 程序化简短拒绝
            // （零 AI 生成，亚秒返回）+ 拒绝连锁（记忆/好感/情绪/沙盘）；门控失败/未启用 → fail-open
            // 放行（现状有求必应，门控是新增层，失败不降级体验）。判定时机=单聊/被打招呼共用入口。
            // Auto play skips this gate: the gate answers "somebody just spoke to you, do you answer?", while a
            // performance is a stage the player set up themselves. Its refusal branch also ends the whole
            // performance, so a refusal on the first beat makes the feature look broken.
            if (!continuation && characterId != null) {
                try {
                    Long gs = worldClockService == null ? null
                            : worldClockService.currentEngineGameSecond(conv.projectId());
                    String stateText = buildSingleSocialStateText(conv, characterId, charName, gs);
                    var wr = socialWillingnessGate.evaluateSocialWillingness(conv.projectId(), characterId,
                            charName, stateText);
                    if (!wr.willing()) {
                        String denial = socialWillingnessGate.socialDenialText(charName, denialReasonOf(characterId));
                        conversationPort.finishTurn(turnId,
                                new ConversationTurnEnd(denial, null, 0, 0, 0, 0));
                        log.info("[对话][社交意愿] 拒绝回应：会话={} 角色={}（{}）理由={}",
                                conv.id(), characterId, charName, wr.disposition());
                        // SSE 推送（token + done 对齐正常回复通道，前端无需特判）
                        sink.send(SseLifecycle.EVENT_TOKEN,
                                Map.of("delta", denial, "characterId", characterId));
                        sink.send(SseLifecycle.EVENT_DONE,
                                Map.of("assistantMessageId", turnId, "characterId", characterId,
                                        "content", denial, "tokenIn", 0, "tokenOut", 0));
                        // 拒绝连锁（记忆/好感/情绪/沙盘；搭话者为玩家 → 好感跳过）
                        if (socialDenialService != null) {
                            try {
                                socialDenialService.onDenial(conv.projectId(),
                                        com.holzyn.actor.shared.util.NpcRefs.of(characterId),
                                        com.holzyn.actor.shared.util.NpcRefs.normalizeType(
                                                npcTypeOf(characterId)),
                                        null, null, denial, gs);
                            } catch (Exception ex) {
                                log.debug("[对话][社交意愿] 拒绝连锁失败（静默）: {}", ex.getMessage());
                            }
                        }
                        completeQuietly(emitter);
                        // A refusal is not performance content: the headless path ends the scene here
                        return false;
                    }
                } catch (Exception e) {
                    log.warn("[对话][社交意愿] 门控判定失败（fail-open 放行 AI 对话，零阻断）: conv={} : {}",
                            conv.id(), e.getMessage());
                }
            }
            List<AiChatRequest.ChatMessage> messages = buildReplyMessages(conv, turnId, characterId, userId,
                    continuation);
            // ：流式调用不返回 AiChatResult，供应商/模型从本次调用 trace 取——
            // 用量入账补齐 provider/model（此前 dialog 用量行这两列恒为 null，大模型管理后端无记录可查）
            java.util.concurrent.atomic.AtomicReference<Long> providerRef = new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.atomic.AtomicReference<String> modelRef = new java.util.concurrent.atomic.AtomicReference<>();
            AgentCallContext.run("dialog", characterId, () -> {
                aiChatGateway.chatCompletionStream(userId, conv.projectId(), null,
                        new AiChatRequest(null, messages, 0.7, 2048),
                        delta -> {
                            // The stop button lands here: after a stop the turn is cut at the next token instead
                            // of waiting for the model to finish the sentence
                            if (stopped(alive, ticket.cancelled())) {
                                throw new RuntimeException(STOPPED_SENTINEL);
                            }
                            full.append(delta);
                            if (connectionLost[0]) {
                                // Nobody is listening any more; the reply still has to be stored whole
                                return;
                            }
                            Map<String, Object> tokenData = new LinkedHashMap<>();
                            tokenData.put("delta", delta);
                            tokenData.put("characterId", characterId);
                            if (!sink.send(SseLifecycle.EVENT_TOKEN, tokenData)) {
                                connectionLost[0] = true;
                                log.info("[对话] 流连接已断开，本轮继续生成并完整落库：会话={} 角色={} 已生成 {} 字",
                                        conv.id(), characterId, full.length());
                            }
                        },
                        u -> {
                            usage[0] = u.promptTokens();
                            usage[1] = u.completionTokens();
                            usage[2] = u.cacheHitTokens();
                            usage[3] = u.cacheMissTokens();
                        });
                com.holzyn.actor.shared.dto.ai.AiCallStamp stamp = AgentCallContext.currentStamp();
                if (stamp != null) {
                    providerRef.set(stamp.providerId());
                    modelRef.set(stamp.model());
                }
                return null;
            });

            // 空回复防护：模型空响应时不把空 assistant 消息写入会话历史
            // （与群聊一致，防空消息累积死循环；前端收到 error 事件可提示重试）
            if (full.length() == 0) {
                log.warn("[对话] 会话={} 角色={} 生成空回复（模型空响应，tokens={}/{}），不写入会话历史",
                        conv.id(), characterId, usage[0], usage[1]);
                conversationPort.failTurn(turnId, null);
                sink.send(SseLifecycle.EVENT_ERROR, Map.of("message", "AI 返回空回复，请重试"));
                completeQuietly(emitter);
                return false;
            }
            // Canonical form on save: one kind of content per line, in the world's bracket shapes.
            String stored = com.holzyn.actor.shared.util.DialogueFormat.normalize(full.toString(),
                    contentLanguageOf(conv.projectId()));
            conversationPort.finishTurn(turnId,
                    new ConversationTurnEnd(stored, null, usage[0], usage[1], usage[2], usage[3]));
            // V1.2：单聊一轮回写世界（事件/位置/时间；开关关时 no-op）
            boolean worldLoop = worldDialogPort.enabled();
            if (worldLoop) {
                try {
                    String summary = (charName == null ? "角色" : charName) + "："
                            + com.holzyn.actor.shared.util.DialogueFormat.speechOnly(stored);
                    if (summary.length() > 300) {
                        summary = summary.substring(0, 300);
                    }
                    worldDialogPort.onPlayerRound(new WorldDialogRound(
                            "conversation", conv.projectId(), userId, conv.id(),
                            "conversation:" + conv.id(), conv.locationId(), conv.location(),
                            java.util.List.of(com.holzyn.actor.shared.util.NpcRefs.of(characterId)),
                            null, summary, turnId, null, null, null, false, false, null, true));
                } catch (Exception e) {
                    log.warn("[对话] 世界回写失败（fail-open，不影响回复）: conv={} : {}", conv.id(), e.getMessage());
                }
            }
            // mask_compliance 软修正：单聊回复违背当前面具情境禁止表达 →
            // 指标计数 + 记日志 + 破绽演化（真实的人违背表达规则本身就是失态/破绽，不替换 AI 文本——
            // 替换程序化文本比偶尔失态更假）；失败零阻断
            if (characterId != null && full.length() > 0) {
                try {
                    CharacterProfileView ch = characterQueryPort.profileOf(characterId);
                    Long gs = worldClockService == null ? null : worldClockService.currentEngineGameSecond(conv.projectId());
                    String violation = ch == null ? null
                            : compliancePort.dialogueViolationReason(conv.projectId(), ch.characterId(),
                                    ch.stage(), ch.personaJson(), java.util.List.of(), gs, full.toString());
                    if (violation != null) {
                        compliancePort.recordMaskComplianceIntercept();
                        log.info("[对话][面具] 单聊回复违背面具情境（软修正=失态破绽）：会话={} 角色={} 原因={}",
                                conv.id(), characterId, violation);
                        try {
                            compliancePort.evolveMaskOnViolation(conv.projectId(),
                                    com.holzyn.actor.shared.util.NpcRefs.of(characterId), gs, violation);
                        } catch (Exception e) {
                            log.warn("[对话][面具] 破绽演化失败（跳过）: {}", e.getMessage());
                        }
                    }
                } catch (Exception e) {
                    log.debug("[对话][面具] 面具软修正判定失败（跳过，零阻断）: {}", e.getMessage());
                }
            }
            // S2 沙盘 npc:talk：单聊回复也广播到会话实时 Hub（旁观语义），沙盘 Hub 经监听器转发对话气泡
            // The headless path already pushed every token to the same hub: a second broadcast would duplicate it
            if (!headless && conversationLiveSseHub != null && characterId != null
                    && full.length() > 0) {
                try {
                    Map<String, Object> talk = new LinkedHashMap<>();
                    talk.put("messageId", turnId);
                    talk.put("characterId", characterId);
                    talk.put("characterName", charName);
                    talk.put("role", "assistant");
                    talk.put("type", "text");
                    talk.put("content", stored);
                    talk.put("gameTimeText", conv.gameTimeText());
                    conversationLiveSseHub.broadcast(conv.id(), talk);
                } catch (Exception e) {
                    log.debug("[Roleplay] 单聊回复围观广播失败（不影响生成）: conv={} : {}", conv.id(), e.getMessage());
                }
            }
            sink.send(SseLifecycle.EVENT_DONE, Map.of("assistantMessageId", turnId, "characterId", characterId,
                    "characterName", charName == null ? "" : charName,
                    "content", stored, "tokenIn", usage[0], "tokenOut", usage[1]));
            log.info("[对话] 角色={}：{}", charName, full.toString());
            log.info("[对话] 任务结束：会话={} 角色={} 耗时={}ms tokens={}/{}", conv.id(), charName,
                    System.currentTimeMillis() - startMs, usage[0], usage[1]);
            usageLogService.record(new AiUsageRecord(userId, conv.projectId(), characterId,
                    providerRef.get(), modelRef.get(), "dialog",
                    usage[0], usage[1],
                    usage[2], usage[3],
                    (int) (System.currentTimeMillis() - startMs)));
            log.info("[Roleplay] 单聊生成完成：会话={} 角色={} tokens={}/{}", conv.id(), characterId,
                    usage[0], usage[1]);
            if (!headless) {
                // 对话完成后自动评估高重要度角色的行动（after_dialog， 统一经 AgentRuntime 门面）
                // A beat every 2 seconds: evaluating actions per beat would double-count with the decision line
                agentRuntime.evaluateAfterDialogAsync(conv.id(), userId);
                // 对话完成后异步抽取长期记忆（记忆组件）；V1.2 开关开时改由 dialog_digest 批量抽取
                // The headless path extracts once when the performance ends: per beat would be twelve AI calls
                if (!worldLoop) {
                    memoryPort.extractAfterRound(conv.id(), userId);
                }
            }
            // 状态；冷却/人群门控/失败回退在服务内）
            maybeEmotionEvalFromDialog(conv, characterId, userId);
            completeQuietly(emitter);
            return true;
        } catch (Exception e) {
            log.warn("[Roleplay] SSE 对话生成失败: conv={} : {}", conv.id(), e.getMessage());
            if (stopped(alive, ticket.cancelled())) {
                // A stop keeps the fragment and says so. Treating it as a failure used to offer a retry that
                // talked over the player's own decision, and an empty placeholder row is noise, not a line.
                if (full.length() > 0) {
                    conversationPort.stopTurn(turnId, full.toString());
                    Map<String, Object> done = new LinkedHashMap<>();
                    done.put("assistantMessageId", turnId);
                    done.put("characterId", characterId);
                    done.put("content", full.toString());
                    done.put("stopped", true);
                    sink.send(SseLifecycle.EVENT_DONE, done);
                } else {
                    conversationPort.deleteTurn(turnId);
                }
            } else {
                // Keep whatever was generated, marked failed: the surface shows it as a broken line with a
                // retry, never as a normal reply. Nobody can be told about it when the connection is already gone.
                conversationPort.failTurn(turnId, full.length() > 0 ? full.toString() : null);
                if (!connectionLost[0]) {
                    sink.send(SseLifecycle.EVENT_ERROR, Map.of("message", friendlyError(e)));
                }
            }
            completeQuietly(emitter);
            return false;
        } finally {
            ticket.close();
            AgentCallContext.endTrace();
        }
    }

    /**
     * Close a stream without letting a already-closed connection mask the real outcome.
     *
     * @param emitter stream to close; null on the headless path
     */
    private static void completeQuietly(SseEmitter emitter) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
            // The connection is already gone: this only closes the stream, a second error helps nobody
        }
    }

    /**
     * AI 生成对话专属标题（收编 {@code ChatService.generateTitle}，行为不变）。
     */
    public String generateTitle(Long projectId, Long characterId, String location, String gameTimeText) {
        Long userId = currentUserProvider.currentUserId();
        String charName = characterId == null ? null
                : characterQueryPort.nameOf(characterId);
        String locText = (location == null || location.isBlank())
                ? "talking over a phone or messaging app (remote call or text messages)" : location;
        List<AiChatRequest.ChatMessage> messages = List.of(
                new AiChatRequest.ChatMessage("system",
                        "You name conversations for this world. Given the character, where the conversation"
                                + " happened and the world time, write one short, vivid title in the world's"
                                + " output language (at most 20 characters). Output the title alone: no"
                                + " quotes, no decorative punctuation, no explanation."),
                new AiChatRequest.ChatMessage("user",
                        "Character: " + (charName == null ? "(unknown character)" : charName)
                                + "\nWhere: " + locText
                                + "\nWorld time: " + (gameTimeText == null || gameTimeText.isBlank()
                                        ? "unspecified" : gameTimeText)
                                + "\nWrite the conversation title."));
        long startMs = System.currentTimeMillis();
        try {
            AiChatResult result = AgentCallContext.run("title_gen", characterId, () ->
                    aiChatGateway.chatCompletion(userId, projectId, null,
                            new AiChatRequest(null, messages, 0.8, 64)));
            usageLogService.record(new AiUsageRecord(userId, projectId, characterId,
                    result.providerId(), result.model(),
                    "title_gen", result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(),
                    (int) (System.currentTimeMillis() - startMs)));
            String title = result.content() == null ? "" : result.content();
            title = title.replaceAll("^[\"'“”‘’「『【《]+|[\"'“”‘’」』】》]+$", "")
                    .replaceAll("[\\r\\n]+", " ").trim();
            if (title.isBlank()) {
                throw new BizException(400, "AI 生成标题为空，请重试或手动填写");
            }
            if (title.length() > 100) {
                title = title.substring(0, 100).trim();
            }
            return title;
        } catch (BizException be) {
            throw be;
        } catch (Exception e) {
            log.warn("[Roleplay] 标题生成失败：project={} : {}", projectId, e.getMessage());
            throw new BizException(400, "AI 标题生成失败：" + friendlyError(e));
        }
    }

    // ==================== 对话入口（收编 ChatService.sendMessage/stream，角色扮演组件唯一入口） ====================

    /**
     * 发送消息（收编 {@code ChatService.sendMessage}，行为不变）：单聊写 user + assistant 占位；
     * 群聊仅写 user 消息（发言人由编排阶段动态确定）。
     *
     * @param conversationId 会话主键
     *
     * @param content 用户消息内容
     *
     * @param forceCharacterId 群聊指定发言人（可空）
     *
     * @return Map：userMessageId / assistantMessageId（单聊）/ mode / group / forceCharacterId
     */
    @Transactional
    public Map<String, Object> sendMessage(Long conversationId, String content, Long forceCharacterId) {
        Long currentUserId = currentUserProvider.currentUserId();
        ConversationView conv = requireOwned(conversationId, currentUserId);
        // 会话结束兜底（懒检查）：距上条消息超过阈值视为上次会话已结束，本轮开始前异步补提完整记忆
        // （须在更新 lastMessageAt 之前调用）
        memoryPort.maybeExtractAfterIdle(conv.id(), currentUserId);
        // 清理历史遗留的 streaming 残留（页面刷新/进程重启中断）：标为 stopped，避免卡住后续轮次
        interruptStaleTurns(conversationId);

        ConversationTurnView user = conversationPort.appendTurn(
                new ConversationTurnDraft(conversationId, null, "user", "text", content));
        long userMessageId = user == null || user.id() == null ? 0L : user.id();

        // 玩家插话：向 NPC 内群发消息即视为「参与」，标记参与时刻（UI 展示；参与后世界推进仍继续自动轮）
        // lastMessageAt 已由 appendTurn 刷新（表不变量，见 P125 适配器注释），此处只补「参与时刻」
        if ("npc_group".equals(conv.conversationType()) && conv.playerParticipatedAt() == null) {
            conversationPort.markPlayerParticipated(conversationId);
        }

        if ("group".equals(conv.mode())) {
            // 群聊：不预建 assistant 占位，发言人由流式编排动态确定（forceCharacterId 可空，需可变 Map）
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("userMessageId", userMessageId);
            result.put("mode", "group");
            result.put("group", true);
            result.put("forceCharacterId", forceCharacterId);
            return result;
        }
        // 单聊：预建 assistant 占位（streaming），由 stream 触发生成；归属会话首个成员角色
        List<ConversationMemberView> members = conversationPort.activeMembersOf(conversationId);
        Long assistantCharacterId = members.isEmpty() ? null : members.get(0).characterId();
        long assistantMessageId = conversationPort.beginTurn(new ConversationTurnDraft(
                conversationId, assistantCharacterId, "assistant", "text", ""));
        return Map.of("userMessageId", userMessageId, "assistantMessageId", assistantMessageId,
                "mode", "single", "group", false);
    }

    /**
     * 打开 SSE 流式通道（收编 {@code ChatService.stream}，行为不变）：群聊委托 {@link #runGroupRound}；
     * 单聊取最新 streaming 的 assistant 消息触发 {@link #generateSingleReply}；
     * 世界事件注入后（无占位）自动为会话首个成员建回应占位。
     *
     * @param conversationId 会话主键
     *
     * @param forceCharacterId 群聊指定发言人（可空，来自 stream 查询参数）
     *
     * @return SseEmitter（无进行中任务时直接 complete）
     */
    public SseEmitter stream(Long conversationId, Long forceCharacterId) {
        // 关键：SecurityContext 不随虚拟线程传播，必须在请求线程捕获当前用户 ID
        Long userId = currentUserProvider.currentUserId();
        ConversationView conv = requireOwned(conversationId, userId);
        // ：统一工具创建生成流发射器（超时 + 心跳）；停止不走连接，见下方说明
        SseEmitter emitter;
        // 并发互斥：同一会话已有生成任务时拒绝重复流
        AtomicBoolean flag = generating.computeIfAbsent(conversationId, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            emitter = sseLifecycle == null ? new SseEmitter(SSE_TIMEOUT_MS)
                    : sseLifecycle.create(SSE_TIMEOUT_MS, 0L, null);
            emitter.completeWithError(new BizException(409, "该会话已有消息正在生成，请稍候"));
            return emitter;
        }
        // The connection is deliberately not wired to a stop flag. Leaving the page mid-turn used to abort the
        // round and stamp every half line as failed; the reply the player already paid for is worth more than
        // that. Only the stop endpoint unwinds a generation, so the emitter carries no cleanup hook.
        emitter = sseLifecycle == null ? new SseEmitter(SSE_TIMEOUT_MS) : sseLifecycle.create(SSE_TIMEOUT_MS, 0L, null);

        // A group round streams several characters, so it runs off the request thread just like a single reply.
        // The player path never asks whether the world is running: the player is talking to these people now.
        if ("group".equals(conv.mode())) {
            executor.execute(() -> {
                try {
                    runGroupRound(emitter, conv, userId, forceCharacterId, null);
                } finally {
                    flag.set(false);
                }
            });
            return emitter;
        }

        // 单聊：取最新一条 streaming 的 assistant 消息作为生成目标
        ConversationTurnView pending = null;
        for (ConversationTurnView m : conversationPort.turnsOf(conversationId)) {
            if (m != null && "assistant".equals(m.role()) && "streaming".equals(m.status())) {
                pending = m;
                break;
            }
        }
        long targetTurnId;
        Long targetCharacterId;
        if (pending != null) {
            targetTurnId = pending.id() == null ? 0L : pending.id();
            targetCharacterId = pending.characterId();
        } else {
            // 世界事件注入等无占位场景：自动为会话首个成员建回应占位
            List<ConversationMemberView> members = conversationPort.activeMembersOf(conversationId);
            if (members.isEmpty()) {
                emitter.complete();
                return emitter;
            }
            targetCharacterId = members.get(0).characterId();
            targetTurnId = conversationPort.beginTurn(new ConversationTurnDraft(
                    conversationId, targetCharacterId, "assistant", "text", ""));
        }
        final long turnId = targetTurnId;
        final Long characterId = targetCharacterId;
        executor.execute(() -> {
            try {
                generateSingleReply(emitter, conv, turnId, characterId, userId);
            } finally {
                flag.set(false);
            }
        });
        return emitter;
    }

    /**
     * Runs one player-triggered conversation turn for a backend task and writes events to the supplied sink.
     *
     * The task owns the turn; closing a stream subscriber never cancels it. Cancellation stops the current
     * speaker at the next cooperative check while keeping the existing stopped-fragment semantics.
     */
    public boolean runPlayerTurn(EventSink sink, Long conversationId, Long forceCharacterId, Long userId,
                                 AtomicBoolean alive) {
        ConversationView conv = requireOwned(conversationId, userId);
        AtomicBoolean flag = generating.computeIfAbsent(conversationId, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            throw new BizException(409, "该会话已有消息正在生成，请稍候");
        }
        try {
            if ("group".equals(conv.mode())) {
                runGroupRoundSink(sink, conv, userId, forceCharacterId, alive, null, true, null);
                return true;
            }
            ConversationTurnView pending = null;
            for (ConversationTurnView m : conversationPort.turnsOf(conversationId)) {
                if (m != null && "assistant".equals(m.role()) && "streaming".equals(m.status())) {
                    pending = m;
                    break;
                }
            }
            long targetTurnId;
            Long targetCharacterId;
            if (pending != null) {
                targetTurnId = pending.id() == null ? 0L : pending.id();
                targetCharacterId = pending.characterId();
            } else {
                List<ConversationMemberView> members = conversationPort.activeMembersOf(conversationId);
                if (members.isEmpty()) {
                    return true;
                }
                targetCharacterId = members.get(0).characterId();
                targetTurnId = conversationPort.beginTurn(new ConversationTurnDraft(
                        conversationId, targetCharacterId, "assistant", "text", ""));
            }
            return generateSingleReplySink(sink, null, false, false, conv, targetTurnId, targetCharacterId,
                    userId, alive);
        } finally {
            flag.set(false);
        }
    }

    /**
     * Stops whatever is generating in one conversation and reports what it stopped.
     *
     * <p>Idempotent by design: with nothing running it still sweeps placeholder rows left behind by a
     * crash or a restart, so a stuck "正在输入" bubble has a way out that does not need a page reload.</p>
     *
     * @param conversationId conversation to stop
     * @param userId owning user
     * @return stopped / assistantMessageId / characterId / kind, plus recovered when it only swept rows
     */
    public Map<String, Object> stopGeneration(Long conversationId, Long userId) {
        requireOwned(conversationId, userId);
        Map<String, Object> out = new LinkedHashMap<>();
        ConversationGenerationRegistry.Snapshot running = registry().requestStop(conversationId);
        out.put("stopped", running != null);
        if (running != null) {
            out.put("assistantMessageId", running.turnId());
            out.put("characterId", running.characterId());
            out.put("kind", running.kind() == null ? null : running.kind().name().toLowerCase());
        } else {
            // Nothing is unwinding, so a streaming row here has no owner: settle it instead of leaving the
            // page waiting for a turn nobody is producing any more.
            out.put("recovered", interruptStaleTurns(conversationId));
        }
        return out;
    }

    /**
     * Marks every unowned placeholder of a conversation as stopped.
     *
     * <p>A streaming row that nobody owns means the generating process is gone (crash, restart, killed
     * container). It cannot be resumed, and the only honest end state is "stopped": the fragment stays
     * readable and the surface stops waiting. A blank placeholder is deleted instead - an empty bubble
     * labelled as stopped is noise, not a line.</p>
     *
     * @param conversationId conversation to sweep
     * @return how many rows were settled
     */
    private int interruptStaleTurns(Long conversationId) {
        int settled = 0;
        for (ConversationTurnView row : conversationPort.turnsOf(conversationId)) {
            if (row == null || row.id() == null || !"assistant".equals(row.role())
                    || !"streaming".equals(row.status())) {
                continue;
            }
            if (row.content() == null || row.content().isBlank()) {
                conversationPort.deleteTurn(row.id());
            } else {
                conversationPort.stopTurn(row.id(), row.content());
            }
            settled++;
        }
        return settled;
    }

    // ==================== 群聊编排（收编 GroupChatService.runRound 系） ====================

    /**
     * 会话归属校验（P125）——不存在与越权一律 404，与
     * {@code ConversationService#requireOwned} 同口径同文案。
     *
     * <p><b>为什么收进本类而不是继续调对话域服务</b>：那会让 agent 直接依赖对话域的服务类型；
     * 归属校验是「读会话 + 比对 userId」两步，用契约的两个动词就能表达。</p>
     *
     * @param conversationId 会话主键
     *
     * @param userId 归属用户 ID（调用方保证为请求线程解析的真实用户）
     *
     * @return 会话投影
     */
    private ConversationView requireOwned(Long conversationId, Long userId) {
        if (conversationId == null || userId == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        ConversationView conv = conversationPort.conversationOfOwned(conversationId, userId);
        if (conv == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        return conv;
    }

    /**
     * 每轮连续回复上限（读取用户配置）。
     */
    public int maxReplies(Long userId) {
        return conversationPort.maxRepliesOf(userId);
    }

    /**
     * 执行一轮群聊编排（收编 {@code GroupChatService.runRound}，行为不变）：
     * 评估发言人 → 逐角色流式生成 → SSE 推送（玩家触发路径，流式走 SseEmitter）。
     */
    public void runGroupRound(SseEmitter emitter, ConversationView conv, Long userId, Long forceCharacterId,
                              AtomicBoolean alive) {
        runGroupRoundSink(new EmitterSink(emitter), conv, userId, forceCharacterId, alive, emitter, true, null);
    }

    /**
     * 无玩家群聊轮（headless）：无 SSE 客户端，消息逐条广播到会话实时订阅 Hub
     * （玩家打开 NPC 内群页实时围观）；记忆抽取 + 关系好感照常（对齐群聊），但不触发
     * after_dialog 行动评估（自发对话由世界引擎驱动，行动评估已由引擎决策线覆盖，避免双算）。
     *
     * @param conv 会话实体（NPC 内群）
     *
     * @param userId 归属用户 ID
     *
     * @param alive 存活标志（外部可中止；null=不受限）
     *
     * @return 本轮回复数
     */
    public int runAutonomousGroupRound(ConversationView conv, Long userId, AtomicBoolean alive) {
        return runAutonomousGroupRound(conv, userId, alive, null);
    }

    /**
     * 无玩家群聊轮（headless， 说话意愿修复：带「本场背景」重载）：
     * 背景 = 触发本次交谈的缘由（世界事件文本 / 日常自发闲聊说明）——注入发言人选评估与
     * 逐角色回复上下文，让「开场轮」有据可依（此前开场轮上下文为空 → 模型必答 desire=1
     * 「无人想接话」→ 剧集 1 节拍即收尾）。
     *
     * @param conv 会话实体（NPC 内群）
     *
     * @param userId 归属用户 ID
     *
     * @param alive 存活标志（外部可中止；null=不受限）
     *
     * @param chatBackground 本场背景（可空=不注入，行为同旧版）
     *
     * @return 本轮回复数
     */
    public int runAutonomousGroupRound(ConversationView conv, Long userId, AtomicBoolean alive,
                                       String chatBackground) {
        if (conv == null || conv.id() == null) {
            return 0;
        }
        // 会话级互斥：手动「推进一轮」与自动闲聊可能同时盯上同一个会话——实测两条路径各开一轮，
        // 同一时刻有三四个角色在并行生成，于是玩家问「今晚住哪」，三个人用几乎同一句话各答一遍。
        // 门闩与 SSE 那条路径共用同一张表：谁先拿到谁跑，另一条直接让位。
        AtomicBoolean flag = generating.computeIfAbsent(conv.id(), k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            log.info("[群聊] 会话正在生成中，跳过本次无玩家轮：会话={}", conv.id());
            return 0;
        }
        try {
            return runGroupRoundSink(new HubSink(conv.id()), conv, userId, null, alive, null, false, chatBackground);
        } finally {
            flag.set(false);
        }
    }

    /**
     * 群聊轮内部编排（玩家/无玩家共用）：发言人调度 → 逐成员生成 → 沉淀（关系/记忆）→ 收尾事件。
     *
     * @param sink 事件输出（EmitterSink=玩家流式 / HubSink=无玩家围观广播）
     *
     * @param conv 会话实体
     *
     * @param userId 归属用户 ID
     *
     * @param forceCharacterId 指定发言人（玩家路径可空；无玩家轮恒 null）
     *
     * @param alive 存活标志（可空=不受限）
     *
     * @param emitter SseEmitter（仅玩家路径用于 complete；无玩家轮传 null）
     *
     * @param evaluateAfterDialog 是否触发 after_dialog 行动评估（玩家群聊 true；无玩家轮 false 防双算）
     *
     * @param chatBackground 本场背景（说话意愿修复；可空=不注入）
     *
     * @return 本轮回复数
     */
    private int runGroupRoundSink(EventSink sink, ConversationView conv, Long userId, Long forceCharacterId,
                                  AtomicBoolean alive, SseEmitter emitter, boolean evaluateAfterDialog,
                                  String chatBackground) {
        // One ticket for the whole round: a stop ends it at the current speaker instead of letting the round
        // pick the next one
        ConversationGenerationRegistry.Ticket ticket = registry().open(conv.id(),
                ConversationGenerationRegistry.Kind.GROUP);
        try {
            long roundStart = System.currentTimeMillis();
            List<ConversationMemberView> members = conversationPort.activeMembersOf(conv.id());
            // V1.3 修 D18：无玩家轮里玩家角色（controller=player）不是 NPC，绝不代它发言。
            // 存量会话可能已经把玩家角色写成成员（实测「旅行者」在自主群聊里说了 25 条），
            // 这里在生成前按档案过滤一次——成员表还留着历史行，但不会再被选为发言人。
            if (!evaluateAfterDialog && !members.isEmpty()) {
                List<ConversationMemberView> npcOnly = new ArrayList<>();
                for (ConversationMemberView m : members) {
                    if (m == null) {
                        continue;
                    }
                    if (m.characterId() != null) {
                        com.holzyn.actor.shared.dto.character.CharacterProfileView p =
                                characterQueryPort.profileOf(m.characterId());
                        if (p != null && p.player()) {
                            log.info("[群聊-无玩家] 跳过玩家角色（不得由 AI 代打）：会话={} 角色={}",
                                    conv.id(), p.name());
                            continue;
                        }
                    }
                    npcOnly.add(m);
                }
                members = npcOnly;
            }
            if (members.isEmpty()) {
                throw new BizException(400, "群聊没有成员，请先添加角色");
            }
            int maxReplies = conversationPort.maxRepliesOf(userId);
            // 单人场次防护：无玩家群聊至少要两个在场者才算「一场戏」。成员只剩一个时，
            // 生成的每句话都只能算独白——既没有互动对象，也会把独白写进群聊历史污染后续上下文。
            // 玩家路径不受此限：玩家 + 一个角色仍是有效的双人对话。
            if (!evaluateAfterDialog && members.size() < 2) {
                log.info("[群聊-无玩家] 在场者不足两人（{}），本场不生成：会话={}", members.size(), conv.id());
                return 0;
            }
            log.info("[群聊] 本轮开始：会话={} 成员={} 上限={} 条 无玩家={}", conv.id(), members.size(),
                    maxReplies, !evaluateAfterDialog);
            // 无玩家轮预算门控：每次 AI 调用（发言人评估 + 每条回复）受 BudgetGuard 门控，
            // 用尽即停（由 AutonomousChatService 按规则性离场/收尾兜底）
            boolean gateBudget = !evaluateAfterDialog;
            // 说话意愿修复（C 层）：本场是否尚无实质发言（=开场轮）。
            // 开场轮不得被「发言欲望阈值」与「社交意愿门控」拦死——否则整场胎死腹中（0 条消息），
            // 正是长跑/冒烟「6 场中 4 场 0~1 条消息」的直接机制；开场轮改由模型选出的最相关成员起头。
            boolean kickoff = gateBudget && hasNoSubstantiveMessages(conv.id());
            // 长跑 修复：无玩家轮先过滤入睡/深夜成员——入睡者不得被强制拉入发言
            // （v1 实测：两角色入睡后仍被轮询兜底强拉发言、逐字复读循环 30+ 分钟）；全员入睡 → 本轮直接跳过。
            // 时刻取「引擎实际推进位置」（currentEngineGameHour）而非流动时钟——流动时钟在引擎停摆期间
            // 会随速率漂移，入睡抑制必须以世界真实时刻为基准。
            List<ConversationMemberView> candidates = members;
            if (gateBudget) {
                Long gh = conv.projectId() == null ? null : worldClockService.currentEngineGameHour(conv.projectId());
                candidates = filterAwakeMembers(conv.projectId(), members, gh);
                if (candidates.isEmpty()) {
                    log.info("[群聊-无玩家] 全员入睡/深夜休息，本轮跳过：会话={}", conv.id());
                    return 0;
                }
                log.debug("[群聊-无玩家] 清醒成员 {} / 全体 {}：会话={}", candidates.size(), members.size(), conv.id());
            }
            // 社交意愿门控（群聊）：每轮对候选成员批量 boolean 判定「此刻是否愿意接话」
            // （一次前向 ≤32 states），不愿者沉默出局（不发言=自然社交动态）；全员不愿 → 自然收束
            // （对齐「无人想接话」语义）。门控失败/未启用 → 全员放行（fail-open 现状）。
            // 说话意愿修复（C 层）：开场轮例外——本场还没人开口时，全员「不愿接话」
            // 不得让整场胎死腹中（否则事件回应轮 0 条消息直接归档，世界又变安静）；保留候选，
            // 由发言人选评估挑出最相关成员起头，后续节拍再按真实意愿自然收束。
            if (!candidates.isEmpty()) {
                try {
                    Long gs = worldClockService == null ? null
                            : worldClockService.currentEngineGameSecond(conv.projectId());
                    List<ConversationMemberView> willing = applyGroupSocialWillingness(conv, candidates, gs);
                    if (willing.isEmpty()) {
                        if (kickoff) {
                            log.info("[群聊][社交意愿] 开场轮全员不愿接话 → 仍由最相关成员起头"
                                    + "（保证开场首个发言者）：会话={} 候选={}", conv.id(), candidates.size());
                        } else {
                            log.info("[群聊][社交意愿] 无人愿意接话，本轮自然收束：会话={}", conv.id());
                            if (emitter != null) {
                                sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_DONE,
                                        Map.of("group", true, "count", 0));
                                emitter.complete();
                            }
                            return 0;
                        }
                    } else {
                        candidates = willing;
                    }
                } catch (Exception e) {
                    log.warn("[群聊][社交意愿] 批量门控失败（全员放行，零阻断）: conv={} : {}", conv.id(),
                            e.getMessage());
                }
            }
            Set<String> used = new HashSet<>();
            Set<String> memberNames = members.stream()
                    .map(this::memberName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            int replies = 0;
            boolean first = true;
            // 轮内「暂时无人接话」计数：调度判无人接话不再立即收轮（见 groupSilenceTolerance）
            int silentPicks = 0;
            // 无实质进展计数
            int noProgress = 0;
            String lastContent = null;
            // 长跑 修复（2026-10）：① 上一成功发言成员 ref（防自言自语——同一人不得连续发言，
            // 由 pickNext 在候选人 ≥2 时回避）；② 本轮发言失败的成员 ref（防再次选中同一失败者空转）
            String lastSpeakerRef = lastDoneAssistantRef(conv);
            Set<String> failedRefs = new HashSet<>();
            // 单条回复连续失败计数（防模型/网关持续故障时空转）
            int consecutiveReplyFailures = 0;
            while (replies < maxReplies && !stopped(alive, ticket.cancelled())) {
                // 现实时长上限（无玩家轮）：单轮耗时超限即收尾——防长剧集独占调度线程/阻塞世界引擎
                if (gateBudget && System.currentTimeMillis() - roundStart > roundMaxWallMs) {
                    log.info("[群聊-无玩家] 单轮现实时长超限（上限 {}ms），本轮提前结束：会话={} 已回复={}",
                            roundMaxWallMs, conv.id(), replies);
                    break;
                }
                if (gateBudget && !tryConsumeAiBudget(conv.projectId())) {
                    log.info("[群聊-无玩家] AI 预算用尽，本轮提前结束：会话={}", conv.id());
                    break;
                }
                ConversationMemberView next = pickNext(conv, userId, candidates, used, first ? forceCharacterId : null,
                        evaluateAfterDialog, kickoff && first, chatBackground, gateBudget, lastSpeakerRef, failedRefs);
                if (next == null && gateBudget && silentPicks < groupSilenceTolerance
                        && !stopped(alive, ticket.cancelled())) {
                    // 无玩家轮：一次「无人接话」只算一次停顿。连续 tolerate 次才收轮，
                    // 让三人闲谈有重新起头的机会，而不是两句就散场。
                    silentPicks++;
                    log.info("[群聊-无玩家] 暂时无人接话（{}/{}），留给下一拍重新起头：会话={}",
                            silentPicks, groupSilenceTolerance, conv.id());
                    continue;
                }
                if (next == null || stopped(alive, ticket.cancelled())) {
                    if (next == null && gateBudget) {
                        log.info("[群聊-无玩家] 无人想接话/评估失败，本轮结束：会话={}", conv.id());
                    }
                    break;
                }
                silentPicks = 0;
                first = false;
                used.add(memberRefOf(next));
                AtomicReference<String> lastRef = new AtomicReference<>();
                if (!generateGroupMemberSink(sink, conv, next, userId, alive, memberNames, lastRef, chatBackground)) {
                    // 长跑 修复（2026-10）：单条回复失败（空回复/解析失败/异常）不再整轮截断——
                    // 无玩家轮跳过该发言者继续下一拍（失败占位消息已在生成器内清理），
                    // 连续失败达上限才收尾；玩家轮保持原行为（失败即结束本轮，体验优先）。
                    if (!gateBudget) {
                        break;
                    }
                    failedRefs.add(memberRefOf(next));
                    consecutiveReplyFailures++;
                    log.info("[群聊-无玩家] 角色={} 回复失败（已清理占位），跳过继续：会话={} 连续失败={}",
                            memberName(next), conv.id(), consecutiveReplyFailures);
                    if (consecutiveReplyFailures >= MAX_CONSECUTIVE_REPLY_FAILURES) {
                        log.info("[群聊-无玩家] 连续 {} 条回复失败，本轮提前结束：会话={}", MAX_CONSECUTIVE_REPLY_FAILURES, conv.id());
                        break;
                    }
                    continue;
                }
                consecutiveReplyFailures = 0;
                replies++;
                // 上一成功发言成员（供下一拍防连选）
                String spokeRef = memberRefOf(next);
                if (spokeRef != null) {
                    lastSpeakerRef = spokeRef;
                }
                // 无实质进展检测（仅无玩家轮）：与上一条回复近乎逐字相同 → 计数，连续达上限即收尾
                if (gateBudget) {
                    String cur = lastRef.get();
                    if (cur != null && lastContent != null
                            && MemoryDedup.overlapScore(cur, lastContent) >= NO_PROGRESS_SIMILARITY) {
                        noProgress++;
                        log.info("[群聊-无玩家] 内容与上一条高度重复（Dice≥{}），无进展计数={}：会话={}",
                                NO_PROGRESS_SIMILARITY, noProgress, conv.id());
                        if (noProgress >= NO_PROGRESS_MAX) {
                            log.info("[群聊-无玩家] 连续 {} 条无实质进展，本轮提前结束：会话={}", noProgress, conv.id());
                            break;
                        }
                    } else {
                        noProgress = 0;
                    }
                    lastContent = cur;
                }
            }
            // 本轮有真实发言 → 会话 lastMessageAt 由消息写入刷新（P125 表不变量），此处不再重复保存会话
            // （对话→关系好感）：群聊轮内 NPC 两两互动，一轮后每对双向 +dialogDelta
            //
            applyGroupChatRelationDeltas(conv, members);
            // V1.2：玩家群聊一轮回写世界（自主群聊由 AutonomousChatService 按节拍另发）
            boolean worldLoop = worldDialogPort.enabled();
            if (worldLoop && evaluateAfterDialog) {
                try {
                    java.util.List<String> refs = new java.util.ArrayList<>();
                    for (ConversationMemberView m : members) {
                        String ref = memberRefOf(m);
                        if (ref != null && !ref.isBlank()) {
                            refs.add(ref);
                        }
                    }
                    java.util.List<ConversationTurnView> tail = conversationPort.turnsOf(conv.id());
                    ConversationTurnView lastMsg = tail.isEmpty() ? null : tail.get(tail.size() - 1);
                    String text = lastMsg == null || lastMsg.content() == null ? "" : lastMsg.content();
                    if (text.length() > 160) {
                        text = text.substring(0, 160);
                    }
                    worldDialogPort.onPlayerRound(new WorldDialogRound(
                            "conversation", conv.projectId(), userId, conv.id(),
                            "conversation:" + conv.id(), conv.locationId(), conv.location(),
                            refs, null, "群聊（" + members.size() + " 人在场）：" + text,
                            lastMsg == null ? null : lastMsg.id(), null, null, null, false, false, null, true));
                } catch (Exception e) {
                    log.warn("[群聊] 世界回写失败（fail-open，不影响回复）: conv={} : {}", conv.id(), e.getMessage());
                }
            }
            // 玩家路径：对话后自动评估在场角色行动（after_dialog 触发源）
            if (evaluateAfterDialog) {
                agentRuntime.evaluateAfterDialogAsync(conv.id(), userId);
            }
            // 记忆抽取（无玩家轮对齐群聊：每轮后照常抽取各参与者记忆）；V1.2 开关开时改由 digest 批量抽取
            if (!worldLoop) {
                memoryPort.extractAfterRound(conv.id(), userId);
            }
            // 状态
            maybeEmotionEvalFromGroupRound(conv, members, userId);
            log.info("[群聊] 本轮结束：会话={} 共 {} 条回复，耗时={}ms 无玩家={}", conv.id(), replies,
                    System.currentTimeMillis() - roundStart, !evaluateAfterDialog);
            // A stopped round still reports its terminal frame: another tab watching the same conversation
            // settles on it instead of waiting forever for a turn that already ended.
            boolean cancelled = stopped(alive, ticket.cancelled());
            Map<String, Object> ended = new LinkedHashMap<>();
            ended.put("group", true);
            ended.put("count", replies);
            if (cancelled) {
                ended.put("stopped", true);
            }
            sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_DONE, ended);
            if (emitter != null) {
                emitter.complete();
            }
            return replies;
        } catch (Exception e) {
            log.warn("[Roleplay] 群聊编排失败: conv={} : {}", conv.id(), e.getMessage());
            sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_ERROR,
                    Map.of("message", friendlyError(e)));
            if (emitter != null) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // 已完成/断开，忽略
                }
            }
            return 0;
        } finally {
            ticket.close();
        }
    }

    /**
     * 生成单个成员的回复（收编 {@code GroupChatService.generateOne}，行为不变）：建占位消息 →
     * 流式 AI → 回填落库 + 用量 + SSE 事件（玩家路径，流式走 SseEmitter）。
     */
    public boolean generateGroupMember(SseEmitter emitter, ConversationView conv, ConversationMemberView member,
                                       Long userId, AtomicBoolean alive, Set<String> memberNames) {
        return generateGroupMemberSink(new EmitterSink(emitter), conv, member, userId, alive, memberNames, null, null);
    }

    /**
     * 生成单个成员的回复（玩家/无玩家共用内部实现）：建占位消息 → 流式 AI → 回填落库 +
     * 用量 + 事件（经 {@link EventSink} 输出——玩家流式 / 无玩家广播围观）。
     *
     * @param lastContentRef 输出参：生成成功时回填本次回复正文（供无玩家轮无实质进展检测；可空）
     */
    private boolean generateGroupMemberSink(EventSink sink, ConversationView conv, ConversationMemberView member,
                                            Long userId, AtomicBoolean alive, Set<String> memberNames,
                                            AtomicReference<String> lastContentRef, String chatBackground) {
        Long characterId = member.characterId();
        long turnId = conversationPort.beginTurn(new ConversationTurnDraft(
                conv.id(), characterId, "assistant", "text", ""));
        // The row belongs to the round's ticket, so a stop knows which bubble is speaking right now
        registry().bindTurn(conv.id(), turnId, characterId);

        String charName = memberName(member);
        if (stopped(alive, registry().cancelled(conv.id()))) {
            // Nothing was written yet: an empty bubble labelled as stopped is noise, not a line
            log.info("[群聊] 本轮已停止，跳过角色={}（ID={}）的生成：会话={}", charName, characterId, conv.id());
            conversationPort.deleteTurn(turnId);
            return false;
        }
        log.info("[群聊] 角色={}（ID={}）开始回复：会话={}", charName, characterId, conv.id());
        if (!sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_MESSAGE_START, Map.of(
                "assistantMessageId", turnId, "characterId", characterId, "characterName", charName))) {
            // 开场帧发不出去说明这一路已经没有观众：占位行必须当场收掉。
            // 为什么不是改成 failed：这一轮根本没生成任何字，留一行空壳在历史里，
            // 读到的人只会看到「有人开了口却什么也没说」——那正是要消灭的噪声。
            try {
                conversationPort.deleteTurn(turnId);
            } catch (Exception e) {
                log.debug("[群聊] 开场帧失败后清理占位失败（忽略，残留空行）: 会话={} : {}", conv.id(), e.getMessage());
            }
            throw new RuntimeException("SSE 连接已断开");
        }

        long startMs = System.currentTimeMillis();
        StringBuilder full = new StringBuilder();
        int[] usage = new int[4];
        AgentCallContext.beginTrace();
        try {
            // 阶段护栏（stage_compliance）：无语言输出能力的阶段（INFANT）→ 硬阻断群聊 AI 回复，
            // 程序化婴儿回应（零 AI；与单聊同口径）
            if (characterId != null) {
                try {
                    CharacterProfileView ch = characterQueryPort.profileOf(characterId);
                    String block = ch == null ? null
                            : compliancePort.dialogueBlockReason(conv.projectId(), ch.characterId(),
                                    ch.stage(), ch.personaJson());
                    if (block != null) {
                        compliancePort.recordStageComplianceIntercept();
                        String infantText = infantReply(charName, spokenTurns(conv.id(), characterId));
                        conversationPort.finishTurn(turnId,
                                new ConversationTurnEnd(infantText, null, 0, 0, 0, 0));
                        log.info("[群聊][护栏] 阶段硬阻断：会话={} 角色={}（{}），AI 未调用，程序化回应",
                                conv.id(), characterId, block);
                        Map<String, Object> donePayload = new LinkedHashMap<>();
                        donePayload.put("assistantMessageId", turnId);
                        donePayload.put("characterId", characterId);
                        donePayload.put("content", infantText);
                        donePayload.put("tokenIn", 0);
                        donePayload.put("tokenOut", 0);
                        sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_DONE, donePayload);
                        return true;
                    }
                } catch (Exception e) {
                    log.warn("[群聊][护栏] 阶段判定失败（放行 AI 回复，零阻断）: conv={} : {}",
                            conv.id(), e.getMessage());
                }
            }
            List<AiChatRequest.ChatMessage> msgs = buildCharacterMessages(conv, member, turnId, userId, chatBackground);
            // Prompt 工程：群聊逐角色回复改<b>非流式 JSON 调用</b>
            // （打字机让位；SSE 事件契约不变：message_start → done 携带解析后的 dialogue）；
            //
            AiChatResult result = AgentCallContext.run("dialog", characterId, () -> {
                AiChatResult r = aiChatGateway.chatCompletion(userId, conv.projectId(), null,
                        new AiChatRequest(null, msgs, 0.7, REPLY_MAX_TOKENS, true));
                usage[0] = r.promptTokens() == null ? 0 : r.promptTokens();
                usage[1] = r.completionTokens() == null ? 0 : r.completionTokens();
                usage[2] = r.cacheHitTokens() == null ? 0 : r.cacheHitTokens();
                usage[3] = r.cacheMissTokens() == null ? 0 : r.cacheMissTokens();
                return r;
            });
            String raw = result == null ? "" : result.content();
            full.append(raw == null ? "" : raw);

            // 契约解析（dialogue/action/emotion_update/internal_thought）；JSON 提取失败/无 dialogue → 空回复防护
            GroupReplyParse.GroupReply reply = GroupReplyParse.parse(full.toString());
            String cleaned = reply == null ? null : reply.dialogue();
            if (reply != null && !reply.compliant()) {
                // 契约不合规（缺 dialogue）：记指标（格式合规率分母）
                if (promptMetrics != null) {
                    promptMetrics.recordJsonFail("dialog", "群聊回复缺 dialogue 字段（契约不合规）");
                }
            } else if (reply != null) {
                if (promptMetrics != null) {
                    promptMetrics.recordJsonOk("dialog");
                }
            }
            // 空回复防护：模型空响应/仅角色名前缀时，不把空 assistant 消息写入
            // 会话历史（此前空消息累积 → 请求劣化 → 持续失败死循环，DB 曾堆积 31 条空消息）。
            // 2026-10 长跑修复：空回复时<b>直接删除占位行</b>（此前存 status=failed、content=null 的空行，
            // 前端渲染成「只有角色名没有内容」，且整轮被截断）。
            if (cleaned == null || cleaned.isBlank()) {
                log.warn("[群聊] 角色={} 生成空回复（模型空响应，tokens={}/{}），已清理占位：会话={}",
                        charName, usage[0], usage[1], conv.id());
                try {
                    conversationPort.deleteTurn(turnId);
                } catch (Exception e) {
                    log.debug("[群聊] 空回复占位删除失败（忽略，残留空行）: {}", e.getMessage());
                }
                return false;
            }
            // 连选防护（D-11）：群里还有别人时，同一位角色不该连着说两条。调度层已经在
            // 候选人 ≥2 时回避「上一发言者」，但模型把同一句话拆成两条、或两条通道各写一遍时，
            // 玩家看到的就是一个人自问自答（实测赵秀娘连发两条「给陈婆捎两升米」）。
            // 命中即按「本轮没接话」处理，发言权立刻轮给下一位。
            if (hasOtherMembers(conv) && isConsecutiveSameSpeaker(conv.id(), characterId)) {
                log.info("[群聊] 角色={} 紧接自己上一句发言，跳过：会话={} 内容={}",
                        charName, conv.id(), truncate(cleaned, 30));
                try {
                    conversationPort.deleteTurn(turnId);
                } catch (Exception e) {
                    log.debug("[群聊] 连选占位删除失败（忽略）: {}", e.getMessage());
                }
                return false;
            }
            // 复读防护：同一角色在同一场会话里把同一句话再说一遍（实跑里有人连着 5 次一字不差地
            // 重复开场白，对面接不上，整场像卡带）。命中同角色已说过的话 → 视为本轮没接话：
            // 删掉占位行按「无回复」返回，让发言权轮到别人——比把重复句写进历史更能救场。
            if (isRepeatedLine(conv.id(), characterId, cleaned)) {
                log.info("[群聊] 角色={} 本轮复读已说过的话，跳过：会话={} 内容={}",
                        charName, conv.id(), truncate(cleaned, 30));
                try {
                    conversationPort.deleteTurn(turnId);
                } catch (Exception e) {
                    log.debug("[群聊] 复读占位删除失败（忽略）: {}", e.getMessage());
                }
                return false;
            }
            // 跨角色整句搬运防护：模型在「无新信息」时会直接把上一位的整句（或其中一大段）
            // 换个名字再说一遍，读起来像回声而不是对话。整句互相包含且长度过阈值即视为搬运。
            if (isRepeatedAcrossSpeakers(conv.id(), characterId, cleaned)) {
                log.info("[群聊] 角色={} 本轮整句搬运了他人的台词，跳过：会话={} 内容={}",
                        charName, conv.id(), truncate(cleaned, 30));
                try {
                    conversationPort.deleteTurn(turnId);
                } catch (Exception e) {
                    log.debug("[群聊] 跨角色复读占位删除失败（忽略）: {}", e.getMessage());
                }
                return false;
            }
            String internalThought = reply.internalThought();
            if (internalThought != null && !internalThought.isBlank()) {
                List<String> earlier = earlierThoughtsFor(conv.id(), characterId);
                if (com.holzyn.actor.shared.util.SpeechHabit.repeatsEarlier(internalThought, earlier)) {
                    log.info("[群聊] 角色={} 心声与己方历史心声重复，移除心声段：会话={}",
                            charName, conv.id());
                    reply = new GroupReplyParse.GroupReply(reply.dialogue(), reply.action(),
                            reply.emotion(), reply.emotionIntensity(), null, reply.compliant());
                }
            }
            // ：原始 JSON 契约存 raw_stream（调试回看 action/emotion/internal_thought）
            // Canonical form on save: the JSON fields become the same line-marked text every other surface stores.
            String stored = com.holzyn.actor.shared.util.DialogueFormat.compose(
                    reply.action(), cleaned, reply.internalThought(),
                    contentLanguageOf(conv.projectId()));
            conversationPort.finishTurn(turnId, new ConversationTurnEnd(stored, truncate(full.toString(), 3000),
                    usage[0], usage[1], usage[2], usage[3]));
            // 群聊参与度记录（，双向联动的对话侧信号源）：发言成功 → 发言者 spoke、
            // 在场其他成员 attended（内存态零副作用；失败静默跳过）
            recordGroupParticipation(conv, member, characterId);
            // mask_compliance 软修正（群聊与单聊同口径）：回复违背当前面具情境禁止表达 →
            // 指标计数 + 破绽演化（不替换 AI 文本；群聊对象=在场其他成员）
            if (characterId != null && cleaned.length() > 0) {
                try {
                    CharacterProfileView ch = characterQueryPort.profileOf(characterId);
                    Long gs = worldClockService == null ? null : worldClockService.currentEngineGameSecond(conv.projectId());
                    java.util.List<String> pRefs = new java.util.ArrayList<>();
                    for (ConversationMemberView m : conversationPort.activeMembersOf(conv.id())) {
                        if (m == null || m.id() == null || m.id().equals(member.id())) {
                            continue;
                        }
                        String ref = memberRefOf(m);
                        if (ref != null && !ref.isBlank()) {
                            pRefs.add(ref);
                        }
                    }
                    String violation = ch == null ? null
                            : compliancePort.dialogueViolationReason(conv.projectId(), ch.characterId(),
                                    ch.stage(), ch.personaJson(), pRefs, gs, cleaned);
                    if (violation != null) {
                        compliancePort.recordMaskComplianceIntercept();
                        log.info("[群聊][面具] 回复违背面具情境（软修正=失态破绽）：会话={} 角色={} 原因={}",
                                conv.id(), characterId, violation);
                        try {
                            compliancePort.evolveMaskOnViolation(conv.projectId(),
                                    com.holzyn.actor.shared.util.NpcRefs.of(characterId), gs, violation);
                        } catch (Exception e) {
                            log.warn("[群聊][面具] 破绽演化失败（跳过）: {}", e.getMessage());
                        }
                    }
                } catch (Exception e) {
                    log.debug("[群聊][面具] 面具软修正判定失败（跳过，零阻断）: {}", e.getMessage());
                }
            }
            if (lastContentRef != null) {
                lastContentRef.set(cleaned);
            }
            // ：附带信息——情绪写回（轻量，冷却在服务内）、内心想法→沙盘想法气泡（失败静默）
            publishGroupReplySideEffects(conv, member, reply);
            // 无玩家围观：广播最终消息载荷（含 gameTimeText），前端可直接渲染；
            // ：附带 action/emotion/internalThought 字段（前端可选消费，向后兼容）
            java.util.Map<String, Object> donePayload = new java.util.LinkedHashMap<>();
            donePayload.put("assistantMessageId", turnId);
            donePayload.put("characterId", characterId);
            donePayload.put("content", cleaned);
            donePayload.put("tokenIn", usage[0]);
            donePayload.put("tokenOut", usage[1]);
            donePayload.put("cacheHitTokens", usage[2]);
            donePayload.put("cacheMissTokens", usage[3]);
            if (reply != null) {
                donePayload.put("action", reply.action() == null ? "" : reply.action());
                donePayload.put("emotion", reply.emotion() == null ? "" : reply.emotion());
                donePayload.put("emotionIntensity", reply.emotionIntensity() == null ? 0 : reply.emotionIntensity());
                donePayload.put("internalThought", reply.internalThought() == null ? "" : reply.internalThought());
            }
            sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_DONE, donePayload);
            log.info("[群聊] 角色={}：{}", charName, cleaned);
            log.info("[群聊] 角色={} 回复完成：耗时={}ms tokens={}/{}", charName,
                    System.currentTimeMillis() - startMs, usage[0], usage[1]);
            // ：用量入账补齐 provider/model（此前 dialog 用量行这两列恒为 null）
            usageLogService.record(new AiUsageRecord(userId, conv.projectId(), characterId,
                    result == null ? null : result.providerId(), result == null ? null : result.model(),
                    "dialog", usage[0], usage[1], usage[2], usage[3],
                    (int) (System.currentTimeMillis() - startMs)));
            return true;
        } catch (Exception e) {
            String errMsg = e.getMessage() == null ? "" : e.getMessage();
            if (stopped(alive, registry().cancelled(conv.id()))) {
                // A stop is not a failure: drop the placeholder, the round ends at this speaker. Nothing
                // readable can be kept here - the non-streaming call either returns a whole JSON reply or
                // throws before anything usable was parsed.
                conversationPort.deleteTurn(turnId);
                return false;
            }
            if (errMsg.contains("SSE 连接已断开") || e instanceof IllegalStateException) {
                conversationPort.failTurn(turnId, full.length() > 0 ? full.toString() : "（已中断）");
                return false;
            }
            log.warn("[Roleplay] 群聊角色生成失败: conv={} char={} : {}", conv.id(), characterId, e.getMessage());
            if (full.length() > 0 && !full.toString().isBlank()) {
                // 有部分输出：保留 failed 行（正文可回看）
                conversationPort.failTurn(turnId, full.toString());
            } else {
                // 无任何输出：清理占位行（2026-10 长跑修复：不留「只有角色名」的空消息，
                // 也不让失败占位拖垮整轮——调用方跳过该发言者继续）
                try {
                    conversationPort.deleteTurn(turnId);
                } catch (Exception ex) {
                    log.debug("[群聊] 失败占位删除失败（忽略，残留空行）: {}", ex.getMessage());
                }
            }
            sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_ERROR,
                    Map.of("message", friendlyError(e)));
            return false;
        } finally {
            AgentCallContext.endTrace();
        }
    }

    private List<String> earlierThoughtsFor(Long conversationId, Long characterId) {
        if (conversationId == null || characterId == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        try {
            out.addAll(GroupChatContext.ownThoughtsInConversation(
                    conversationPort.turnsOf(conversationId), characterId));
        } catch (Exception e) {
            return List.of();
        }
        return out;
    }

    /**
     * Prompt 工程：群聊 JSON 契约附带信息的落地——
     * ① emotion_update → 写回情绪（NpcStateService.evaluateEmotion 冷却门控内，失败静默）；
     * ② internal_thought → 沙盘想法气泡（失败静默）；③ action 仅随 SSE done 附带（rawStream 已留痕）。
     *
     * @param conv 会话实体
     *
     * @param member 发言成员
     *
     * @param reply 群聊契约解析结果（可空）
     */
    private void publishGroupReplySideEffects(ConversationView conv, ConversationMemberView member,
                                              GroupReplyParse.GroupReply reply) {
        if (reply == null || conv == null || member == null) {
            return;
        }
        // ① 情绪写回（轻量契约情绪，冷却/失败回退在服务内）
        if (reply.emotion() != null ) {
            try {
                String ref = memberRefOf(member);
                // ：类型值字面量统一走 NpcRefs.normalizeType（member_type 既有值以 common 为准）
                String type = com.holzyn.actor.shared.util.NpcRefs.normalizeType(member.memberType());
                npcStateService.evaluateEmotion(conv.projectId(), ref, type,
                        "群聊发言", "对话情绪：" + reply.emotion()
                                + (reply.emotionIntensity() == null ? "" : "（强度 " + reply.emotionIntensity() + "）"),
                        null, DIALOGUE_EMOTION_IMPORTANCE);
            } catch (Exception e) {
                log.debug("[Roleplay] 群聊契约情绪写回失败（静默）: conv={} : {}", conv.id(), e.getMessage());
            }
        }
        // ② 内心想法 → 沙盘想法气泡（仅特殊型 NPC 有沙盘状态；失败静默）
        // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值以 common 为准）
        if (reply.internalThought() != null && !reply.internalThought().isBlank()
                && member.characterId() != null
                && !com.holzyn.actor.shared.util.NpcRefs.isCommonType(member.memberType())) {
            try {
                sandboxStateService.publishThought(conv.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(member.characterId()),
                        reply.internalThought(), "ai", null);
            } catch (Exception e) {
                log.debug("[Roleplay] 群聊内心想法气泡失败（静默）: conv={} : {}", conv.id(), e.getMessage());
            }
        }
    }

    /**
     * 选择下一位发言人（收编 {@code GroupChatService.pickNext/decideSpeaker}，行为不变）：
     * 指定覆盖优先 → AI 发言欲望评估 → 失败时轮询兜底。
     * <p>长跑 修复（核心）：</p>
     * <ul>
     * <li>AI 明确「无人想接话」（desire &lt; 阈值）→ <b>返回 null 结束本轮</b>——
     * 此前此处仅打印「本轮结束」却继续落入轮询兜底强拉第一位成员发言（v1 实测死循环根因①）；</li>
     * <li>AI 评估失败（空输出/解析失败，本地模型超长重复上下文下不稳定）→ 无玩家轮
     * {@code fallbackOnFailure=false} 返回 null 结束本轮（防死循环根因②）；玩家轮
     * {@code fallbackOnFailure=true} 保留轮询兜底（玩家发言后总要有人回应，体验优先）。</li>
     * </ul>
     * <p><b>2026-10 长跑修复（防自言自语/重复）</b>：候选人 ≥2 且 AI 选中的成员命中
     * 「上一成功发言成员」或「本轮回复失败的成员」→ 带回避提示重评估一次（{@code decideSpeaker}
     * 追加调度注意段）；重试仍选中失败成员 → 结束本轮（避免空转），选中上一发言者则接受
     * （fail-open，不因回避机制饿死对话）。</p>
     *
     * @param fallbackOnFailure 评估失败时是否轮询兜底（true=玩家触发群聊；false=无玩家自主轮）
     *
     * @param kickoff 是否开场轮（说话意愿修复 C 层：本场尚无实质发言 →
     * desire 只用于排序、不作为「开不开场」的闸门，保证开场有人起头）
     *
     * @param chatBackground 本场背景（A 层：触发本次交谈的缘由，注入编排 Prompt）
     *
     * @param avoidConsecutive 是否启用「防连选/防重选失败者」回避（true=无玩家轮 gateBudget；
     * false=玩家轮——保持原行为，玩家发言后由 AI 自由选最相关者回应）
     *
     * @param lastSpeakerRef 上一成功发言成员 ref（可空=本场尚无发言；防同一人连续发言）
     *
     * @param failedRefs 本轮发言失败的成员 ref 集合（可空；防再次选中失败者空转）
     */
    private ConversationMemberView pickNext(ConversationView conv, Long userId, List<ConversationMemberView> members,
                                             Set<String> used, Long forceCharacterId, boolean fallbackOnFailure,
                                             boolean kickoff, String chatBackground, boolean avoidConsecutive,
                                             String lastSpeakerRef, Set<String> failedRefs) {
        if (members.isEmpty()) {
            return null;
        }
        if (forceCharacterId != null) {
            log.info("[群聊-调度] 指定发言人覆盖：角色ID={}", forceCharacterId);
            // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值以 common 为准）
            return members.stream()
                    .filter(m -> !com.holzyn.actor.shared.util.NpcRefs.isCommonType(m.memberType()))
                    .filter(m -> m.characterId().equals(forceCharacterId))
                    .findFirst().orElse(null);
        }
        List<ConversationMemberView> eligible = new ArrayList<>();
        List<String> excludedNames = new ArrayList<>();
        for (ConversationMemberView member : members) {
            if (containsMemberRef(failedRefs, member)) {
                excludedNames.add(memberName(member));
            } else {
                eligible.add(member);
            }
        }
        if (eligible.isEmpty()) {
            log.info("[群聊-调度] 全部成员均被排除，本轮结束：会话={}", conv.id());
            return null;
        }
        String exclusionNote = excludedNames.isEmpty() ? ""
                : "\n-- Scheduling note: these members could not complete their last turn and are"
                + " excluded from the candidates: " + String.join(", ", excludedNames)
                + "; do not pick them; --";
        try {
            String firstNote = exclusionNote.isBlank() ? null : exclusionNote;
            Map<String, Object> decision = evaluateSpeaker(conv, userId, eligible, chatBackground,
                    firstNote, failedRefs);
            ConversationMemberView chosen = acceptDecision(decision, kickoff);
            if (chosen == null) {
                if (decision != null) {
                    // AI 明确无人想接话 → 结束本轮（不再强拉人发言）
                    log.info("[群聊-调度] 无人想接话：最高 desire={} < 阈值{}，本轮结束", decision.get("desire"), desireThreshold);
                    return null;
                }
                // AI 评估失败（输出为空/解析失败）：无玩家轮结束本轮；玩家轮轮询兜底
                if (!fallbackOnFailure) {
                    log.info("[群聊-调度] AI 评估失败（输出为空/解析失败），本轮结束：会话={}", conv.id());
                    return null;
                }
                log.info("[群聊-调度] AI 评估失败（输出为空/解析失败），转轮询兜底选下一位：成员={}",
                        memberName(eligible.get(0)));
                return eligible.get(0);
            }
            // 2026-10 长跑修复：防自言自语 + 防重选失败者——仅无玩家轮（avoidConsecutive）启用；
            // 候选人 ≥2 且命中「上一成功发言成员」或「本轮回复失败的成员」→ 带回避提示重评估一次
            boolean hitLastSpeaker = lastSpeakerRef != null && sameMemberRef(lastSpeakerRef, chosen);
            boolean hitFailed = containsMemberRef(failedRefs, chosen);
            if (avoidConsecutive && eligible.size() >= 2 && (hitLastSpeaker || hitFailed)) {
                String avoidNote = avoidNoteFor(hitLastSpeaker, hitFailed) + exclusionNote;
                Map<String, Object> retry = evaluateSpeaker(conv, userId, eligible, chatBackground,
                        avoidNote, failedRefs);
                ConversationMemberView retryChosen = acceptDecision(retry, kickoff);
                if (retryChosen == null) {
                    // V1.3 修：重试仍无人接话（或仍指向同一人）时，原先 fail-open 会保留原选中，
                    // 结果同一个人连说五六句（实测「二娘，您这话…」连续 5 条）。宁可让这一轮收住，
                    // 也不让一个人对着空气自说自话——下一拍自然会有别人接。
                    log.info("[群聊-调度] 重试无人接话（回避连续同人），本轮结束：会话={} 上一位={}",
                            conv.id(), memberName(chosen));
                    return null;
                }
                if (containsMemberRef(failedRefs, retryChosen)) {
                    // 重试仍选中本轮失败成员（大概率继续失败）→ 结束本轮，避免空转
                    log.info("[群聊-调度] 重试仍选中失败成员={}，本轮结束：会话={}",
                            memberName(retryChosen), conv.id());
                    return null;
                }
                chosen = retryChosen;
                decision = retry;
            }
            if (kickoff && ((int) decision.get("desire") < desireThreshold)) {
                // C 层：开场轮低欲望不再让整场胎死腹中——desire 仅作排序依据，由最相关者起头
                log.info("[群聊-调度] 开场轮首个发言者：选中成员={} desire={}（阈值{}，仅排序不作闸门）理由={}",
                        memberName(chosen), decision.get("desire"), desireThreshold, decision.get("reason"));
            } else {
                log.info("[群聊-调度] 发言欲望评估：选中成员={} desire={}（阈值{}）理由={}",
                        memberName(chosen), decision.get("desire"), desireThreshold, decision.get("reason"));
            }
            return chosen;
        } catch (Exception e) {
            if (!fallbackOnFailure) {
            log.info("[群聊-调度] AI 评估不可用，本轮结束：会话={}", conv.id());
                log.warn("[Roleplay] 群聊发言人评估失败，本轮结束: conv={} : {}", conv.id(), e.getMessage());
                return null;
            }
            log.info("[群聊-调度] AI 评估不可用，转轮询兜底：候选第一位成员={}", memberName(eligible.get(0)));
            log.warn("[Roleplay] 群聊发言人评估失败，转轮询兜底: conv={} : {}", conv.id(), e.getMessage());
            return eligible.get(0);
        }
    }

    private Map<String, Object> evaluateSpeaker(ConversationView conv, Long userId,
                                                List<ConversationMemberView> candidates, String chatBackground,
                                                String avoidNote, Set<String> excludedRefs) {
        List<String> memberRefs = new ArrayList<>();
        for (ConversationMemberView candidate : candidates) {
            memberRefs.add(memberRefOf(candidate));
        }
        List<ConversationTurnView> allTurns = conversationPort.turnsOf(conv.id());
        String key = GroupSchedulingGuard.key(conv.projectId(), conv.id(), memberRefs,
                GroupChatContext.historyWatermark(allTurns), excludedRefs, avoidNote);
        return groupSchedulingGuard.execute(key, () -> decideSpeaker(conv, userId, candidates,
                chatBackground, avoidNote)).orElse(null);
    }

    /**
     * decision 是否产生「可发言」成员：desire≥阈值 或 开场轮（desire 仅排序不作闸门）。
     * 无人想接话（decision 非空但 desire 低）/ 评估失败（decision 为 null）→ 返回 null。
     */
    private ConversationMemberView acceptDecision(Map<String, Object> decision, boolean kickoff) {
        if (decision != null && ((int) decision.get("desire") >= desireThreshold || kickoff)) {
            return (ConversationMemberView) decision.get("member");
        }
        return null;
    }

    /** 成员 ref 是否等于给定 ref（防连选判定）。 */
    private boolean sameMemberRef(String ref, ConversationMemberView m) {
        if (ref == null || m == null) {
            return false;
        }
        String mr = memberRefOf(m);
        return mr != null && ref.equals(mr);
    }

    /** Member ref present in the given set; used to avoid re-picking a member who just failed. */
    private boolean containsMemberRef(Set<String> refs, ConversationMemberView m) {
        if (refs == null || refs.isEmpty() || m == null) {
            return false;
        }
        String mr = memberRefOf(m);
        return mr != null && refs.contains(mr);
    }

    /** Avoidance note for the speaker-selection prompt: no back-to-back speaker, no re-picking a failure. */
    private String avoidNoteFor(boolean hitLastSpeaker, boolean hitFailed) {
        StringBuilder sb = new StringBuilder("\n-- Scheduling note: ");
        if (hitLastSpeaker) {
            sb.append("the previous speaker has just spoken; if other candidates exist, do not pick the"
                    + " same member again (avoid talking to yourself); ");
        }
        if (hitFailed) {
            sb.append("this member's last turn could not be completed; do not pick them, choose another; ");
        }
        return sb.toString();
    }

    // ==================== 长跑 修复：入睡/深夜成员调度抑制 ====================

    /**
     * 深夜时段判定：游戏小时（累计，引擎口径）在 [deepNightStartHour, 24) ∪ [0, deepNightEndHour)
     * 视为深夜全员休息——居民入睡，不再被调度进入对话。
     *
     * @param gameHour 累计游戏小时（内部取模当日小时）
     */
    public boolean isDeepNightHour(long gameHour) {
        int h = Math.floorMod(gameHour, 24);
        return h >= deepNightStartHour || h < deepNightEndHour;
    }

    /**
     * 清醒成员过滤（契约投影版；：对话编排不再持有成员实体）。
     *
     * <p>判定顺序：① 深夜时段 → 全员视为休息（与引擎程序化作息 23 就寝 / 0-5 休息同口径）；
     * ② 普通 NPC 按作息运行态判定；③ 特殊 NPC 按 current_activity 命中入睡关键词判定。
     * 档案查不到/状态为空 → 视为清醒（不误伤旧行为）。</p>
     *
     * @param projectId 项目 ID（可空=不查作息）
     *
     * @param members 全体成员
     *
     * @param gameHour 当前游戏小时（可空=不做深夜判定）
     *
     * @return 清醒成员列表（空=全员入睡/深夜）
     */
    public List<ConversationMemberView> filterAwakeMembers(Long projectId,
                                                           List<ConversationMemberView> members,
                                                           Long gameHour) {
        if (members == null || members.isEmpty()) {
            return members == null ? List.of() : members;
        }
        if (gameHour != null && isDeepNightHour(gameHour)) {
            return List.of();
        }
        List<ConversationMemberView> awake = new ArrayList<>();
        for (ConversationMemberView m : members) {
            if (m == null || m.characterId() == null) {
                continue;
            }
            if (isResting(m.characterId(), m.memberType(), projectId)) {
                continue;
            }
            awake.add(m);
        }
        return awake;
    }

    /**
     * 清醒判定：供社交层在「建会话之前」预检。
     * <p>长跑实证：事件回应轮原实现先建 NPC 内群会话、后在 {@code doRunEpisode} 判清醒，深夜每触发
     * 一次就残留一个 0 消息会话（验收项⑤「空转会话占比 = 0」实测被打破：3 场会话全 0 消息）。
     * 本方法把同一套清醒口径（① 深夜时段 → 全员休息；② 普通型按 actor_state 作息运行态；
     * ③ 特殊型按 current_activity 入睡关键词；查不到视为清醒）暴露给预检，使「不够 2 名清醒」
     * 时根本不建会话。</p>
     *
     * @param ch 角色实体（特殊/普通同口径）
     *
     * @param gameHour 当前游戏小时（可空=不做深夜判定）
     *
     * @return true=清醒可参与内群
     */
    public boolean isAwakeCharacter(CharacterProfileView ch, Long gameHour) {
        if (ch == null) {
            return false;
        }
        if (gameHour != null && isDeepNightHour(gameHour)) {
            return false;
        }
        try {
            if (com.holzyn.actor.shared.util.NpcRefs.isCommonType(ch.type())) {
                String st = npcActivityStateService.activityStateOf(ch.projectId(),
                        com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()));
                if (st == null || st.isBlank()) {
                    return true;
                }
                return !("rest".equalsIgnoreCase(st) || "sleep".equalsIgnoreCase(st)
                        || st.contains("睡") || st.contains("休息"));
            }
            String act = ch.currentActivity();
            if (act == null || act.isBlank()) {
                return true;
            }
            for (String kw : SLEEP_ACTIVITY_KEYWORDS) {
                if (act.contains(kw)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            // 状态读取失败不误伤（与 filterAwakeMembers/isMemberResting 同口径：视为清醒）
            log.debug("[群聊] 角色清醒状态读取失败（视为清醒）: ref={} : {}",
                    ch.characterId(), e.getMessage());
            return true;
        }
    }

    /**
     * 单成员休息判定：普通型 NPC 按作息运行态（actor_state.activity_state）；特殊型 NPC 按
     * current_activity 入睡关键词（查不到视为清醒）。
     */
    private boolean isMemberResting(ConversationMemberView m, Long projectId) {
        if (m == null || m.characterId() == null) {
            return false;
        }
        return isResting(m.characterId(), m.memberType(), projectId);
    }

    /**
     * 单成员休息判定的唯一实现（实体版与契约投影版共用， 抽出）。
     *
     * @param characterId 成员对象 ID
     *
     * @param memberType 成员类型
     *
     * @param projectId 项目 ID（可空）
     *
     * @return true=正在休息（不参与本轮发言）
     */
    private boolean isResting(Long characterId, String memberType, Long projectId) {
        if (characterId == null) {
            return false;
        }
        try {
            // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值以 common 为准）
            if (com.holzyn.actor.shared.util.NpcRefs.isCommonType(memberType)) {
                // ：作息运行态（原普通型 NPC 主表 state 列）已迁入 actor_state.activity_state，
                // 统一经 NpcActivityStateService 读取（无行返回 idle=清醒）
                String st = npcActivityStateService.activityStateOf(projectId,
                        com.holzyn.actor.shared.util.NpcRefs.of(characterId));
                if (st == null || st.isBlank()) {
                    return false;
                }
                return "rest".equalsIgnoreCase(st) || "sleep".equalsIgnoreCase(st)
                        || st.contains("睡") || st.contains("休息");
            }
            CharacterProfileView ch = characterQueryPort.profileOf(characterId);
            if (ch == null) {
                return false;
            }
            String act = ch.currentActivity();
            if (act == null || act.isBlank()) {
                return false;
            }
            for (String kw : SLEEP_ACTIVITY_KEYWORDS) {
                if (act.contains(kw)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            // 状态读取失败不阻断发言（保持旧行为）
            log.debug("[群聊] 成员休息状态读取失败（视为清醒）: member={} : {}", characterId, e.getMessage());
            return false;
        }
    }

    /**
     * 群聊参与度记录（，LOD×群聊参与度双向联动的对话侧信号源）：
     * 本次成功发言 → 发言者记录 spoke（权重 1）、在场其他成员记录 attended（权重 0.5），
     * 由 {@code CognitiveAttentionService} 按滑动窗口（近 6 游戏小时）加权计数，
     * 参与度档位回灌注意力升档（tick 注意力 +1）并参与本群聊 desire 加分（闭环）。
     * 纯内存零副作用（不落库、不调 AI、不含事务）；未装配/失败静默跳过。
     *
     * @param conv 当前会话
     *
     * @param speaker 本次发言成员（null 安全）
     *
     * @param characterId 发言角色 ID（日志用）
     */
    private void recordGroupParticipation(ConversationView conv, ConversationMemberView speaker,
                                          Long characterId) {
        if (conv == null || conv.projectId() == null) {
            return;
        }
        try {
            Long gameSecond = worldClockService == null
                    ? null : worldClockService.currentEngineGameSecond(conv.projectId());
            if (gameSecond == null) {
                return;
            }
            String speakerRef = speaker == null ? null : memberRefOf(speaker);
            if (speakerRef != null && !speakerRef.isBlank()) {
                attentionPort.recordParticipation(conv.projectId(), speakerRef,
                        com.holzyn.actor.shared.port.growth.AttentionPort.PARTICIPATION_SPOKE, gameSecond);
            }
            for (ConversationMemberView m : conversationPort.activeMembersOf(conv.id())) {
                if (m == null || m.id() == null
                        || (speaker != null && m.id().equals(speaker.id()))) {
                    continue;
                }
                String ref = memberRefOf(m);
                if (ref != null && !ref.isBlank()) {
                    attentionPort.recordParticipation(conv.projectId(), ref,
                            com.holzyn.actor.shared.port.growth.AttentionPort.PARTICIPATION_ATTENDED, gameSecond);
                }
            }
        } catch (Exception e) {
            log.debug("[群聊] 参与度记录失败（跳过）: conv={} char={} : {}", conv.id(), characterId, e.getMessage());
        }
    }

    /**
     * AI 评估各成员发言欲望（收编 {@code GroupChatService.decideSpeaker}，行为不变）。
 * 候选以「成员序号 1..N」标识（避免 special/crowd 对象 ID 撞车）。
     * <p><b>2026-10 长跑修复（防自言自语/重复）</b>：{@code avoidNote} 非空时追加到成员序号列表之后
     * ——「上一位发言者刚说过话请勿连续选择同一人 / 该成员发言失败请改选其他成员」的调度注意段。</p>
     *
     * @param avoidNote 回避提示段（可空=不注入；防连续同人发言/防重选失败成员）
     */
    private Map<String, Object> decideSpeaker(ConversationView conv, Long userId,
                                              List<ConversationMemberView> candidates, String chatBackground,
                                              String avoidNote) {
        String membersSummary = buildMembersSummary(conv, candidates);
        String context = buildContext(conv);
        // Speaking-willingness fix (layer A): inject the scene background -- the world event that started
        // this conversation. It previously reached only the entry/exit orchestration, so the speaker
        // evaluation saw an empty context on the opening round, answered desire=1 for everyone and the
        // episode wrapped after one beat.
        String prompt = promptService.groupOrchestrator(userId, conv.projectId(), membersSummary, context,
                chatBackground);
        if (!candidates.isEmpty()) {
            StringBuilder memberDesc = new StringBuilder();
            for (int i = 0; i < candidates.size(); i++) {
                ConversationMemberView m = candidates.get(i);
                if (memberDesc.length() > 0) {
                    memberDesc.append(", ");
                }
                memberDesc.append("member ").append(i + 1).append(": ").append(memberName(m));
            }
            prompt = prompt + "\n-- Member index (memberIndex must be one of 1.." + candidates.size()
                    + "; a member who already spoke may be picked again when the story calls for it): --\n"
                    + memberDesc + "\n";
        }
        if (avoidNote != null && !avoidNote.isBlank()) {
            prompt = prompt + avoidNote;
        }
        // Usage accounting (long-run audit fix): the evaluation call is recorded once on either exit,
        // and the success path attributes it to the finally selected member -- this removed the
        // character_id=null blind spot that covered 51% of calls in the v1 long run.
        int[] usageAcc = new int[4];
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_NO_PROSE),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.7, DESIRE_MAX_TOKENS, true);
                AiChatResult result = AgentCallContext.run("dialog", null, () ->
                        aiChatGateway.chatCompletion(userId, conv.projectId(), null, req));
                // 空值安全累计（HolzynTraceAdvisor 失败分支可能返回 null 用量， 抓修）
                usageAcc[0] += result.promptTokens() == null ? 0 : result.promptTokens();
                usageAcc[1] += result.completionTokens() == null ? 0 : result.completionTokens();
                usageAcc[2] += result.cacheHitTokens() == null ? 0 : result.cacheHitTokens();
                usageAcc[3] += result.cacheMissTokens() == null ? 0 : result.cacheMissTokens();

                String json = JsonUtil.extractJson(result.content());
                if (json == null) {
                    log.warn("[群聊-调度] 第 {} 次 AI 输出无法提取 JSON：原始输出（前 200 字）={}",
                            attempt, truncate(result.content(), 200));
                    continue;
                }
                JsonNode node = objectMapper.readTree(json);
                int memberIndex = node.path("memberIndex").asInt(-1);
                if (memberIndex < 1) {
                    // 容错：旧版模板/模型可能输出 characterId 字段（实为 1..N 序号，
                    // 摘要未给真实角色 ID，模型常按成员序号推断）——同义回退，避免误判 -1 全走轮询
                    memberIndex = node.path("characterId").asInt(-1);
                }
                // 说话意愿修复（B 层）：desire 收敛 1~5（与模板契约/阈值同口径）——
                // 旧版无上限，模型按旧模板「1到10」给分时会与按 1~5 标定的阈值错位
                int desire = Math.max(1, Math.min(DESIRE_MAX, node.path("desire").asInt(1)));
                boolean valid = memberIndex >= 1 && memberIndex <= candidates.size();
                if (!valid) {
                    log.warn("[群聊-调度] 第 {} 次 AI 选中成员序号={} 不在候选内（1~{}），判定无效",
                            attempt, memberIndex, candidates.size());
                    continue;
                }
                ConversationMemberView chosen = candidates.get(memberIndex - 1);
                // LOD×群聊参与度联动：参与度 ≥2 档或认知 LOD focus 档 →
                // desire +1 封顶 5——高参与/高关注角色更愿接话（真人正在聊的人更投入）。
                // 只做程序化加分，不改变 desire 解析（1~5）与阈值语义（上轮说话意愿 B/C 层不受影响）
                int baseDesire = desire;
                if (conv.projectId() != null && desire < DESIRE_MAX) {
                    try {
                        String ref = memberRefOf(chosen);
                        boolean focus = com.holzyn.actor.shared.port.growth.AttentionPort.TIER_FOCUS
                                .equals(attentionPort.tierOf(conv.projectId(), ref));
                        boolean highParticipation =
                                attentionPort.participationLevel(conv.projectId(), ref) >= 2;
                        if (focus || highParticipation) {
                            desire = Math.min(DESIRE_MAX, desire + 1);
                            log.info("[群聊-调度] 参与度联动加成：成员={} desire {}→{}（focus={} 参与度档≥2={}）",
                                    memberName(chosen), baseDesire, desire, focus, highParticipation);
                        }
                    } catch (Exception e) {
                        log.debug("[群聊-调度] 参与度联动加成失败（跳过）: {}", e.getMessage());
                    }
                }
                // 用量归属到最终选中的成员（特殊=角色 id；普通=crowd 的 npc id；两者均非空）
                usageLogService.record(new AiUsageRecord(userId, conv.projectId(), chosen.characterId(),
                        result.providerId(), result.model(), "dialog",
                        usageAcc[0], usageAcc[1], usageAcc[2], usageAcc[3], 0));
                Map<String, Object> decision = new LinkedHashMap<>();
                decision.put("member", chosen);
                decision.put("desire", desire);
                decision.put("reason", node.path("reason").asText(""));
                return decision;
            } catch (Exception e) {
                log.warn("[群聊-调度] 第 {} 次评估失败: {}", attempt, e.getMessage());
            }
        }
        // 全部重试失败：按项目归 null 记一次（保留审计，避免调用丢失）
        usageLogService.record(new AiUsageRecord(userId, conv.projectId(), null, null, null, "dialog",
                usageAcc[0], usageAcc[1], usageAcc[2], usageAcc[3], 0));
        return null;
    }

    /**
     * 组装单个成员的对话消息：
     * <p>稳定前缀（角色 system prompt + 本地账户档案）在最前；变化段（当前状态/记忆上下文/任务/输出格式）
     * 拼入末尾 user 触发消息；输出契约=DIALOG_JSON（{@link GroupReplyParse}），群聊改非流式调用解析落库。</p>
     */
    private List<AiChatRequest.ChatMessage> buildCharacterMessages(ConversationView conv, ConversationMemberView member,
                                                                   long skipTurnId, Long userId,
                                                                   String chatBackground) {
        Long characterId = member.characterId();
        String memberRef = memberRefOf(member);
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        // (1) Stable prefix (L1/L2 cache layers): 1A world brief + character system prompt + local
        // account profile. Batch 2, dialogue chain: the world brief rides the system prefix, which is
        // cache friendly because normalizeForLlm merges it into one leading system block.
        // Verified in a real run: the gateway moves caller system text to the end of the
        // last user message, meant to keep scene notes out of the shared prefix. A character card is not
        // a scene note, though -- it is per-character semi-static content, so being pushed to the end
        // left 2,250 characters of card at the tail and only system+contract+roster cacheable, pinning
        // dialog hit rate at 44%. Fix: mount the card block (world brief + card + local account profile)
        // as the first user message ahead of history, giving one long per-character prefix.
        StringBuilder card = new StringBuilder();
        String brief = aiContextInjector == null ? "" : aiContextInjector.worldBrief(conv.projectId());
        if (brief != null && !brief.isBlank()) {
            card.append("[World setting]\n").append(brief);
        }
        card.append(card.length() > 0 ? "\n\n" : "").append(resolveCharacterSystemPrompt(conv, member));
        String npcProfile = currentUserProvider.playerProfileText();
        if (!npcProfile.isBlank()) {
            card.append("\n\n").append(npcProfile);
        }
        messages.add(new AiChatRequest.ChatMessage("user", card.toString()));
        List<ConversationTurnView> allHistory = conversationPort.turnsOf(conv.id());
        List<ConversationTurnView> sceneTurns = GroupChatContext.currentEpisode(allHistory);
        List<ConversationTurnView> history = GroupChatContext.window(sceneTurns,
                groupHistoryMaxTurns, groupHistoryMaxChars);
        boolean historyTruncated = history.size() < sceneTurns.size();
        // 记忆检索 query=最近一条实质消息；纯 NPC↔NPC 自治聊天历史只有 assistant/system 角色
        // （无 user 消息）→ 兜底本场背景（事件回应轮=「世界事件后的自发回应——<事件>」/概率轮=
        // 「同地点 NPC 日常闲聊」，恒非空）——修复「自治聊天 memory_tier 恒空查询」缺陷（2026-10 长跑实测）
        String lastUserText = lastSubstantiveText(history);
        if (lastUserText == null || lastUserText.isBlank()) {
            lastUserText = chatBackground;
        }
        // ② 变化段素材（L3/L4）：记忆上下文（普通型 NPC 走 character_ref 版）+ 感知 + 超窗摘要
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否普通型查 actor_profile.type）
        String context = characterQueryPort.isCommonNpc(conv.projectId(), memberRef)
                ? promptContextPort.promptContextByRef(userId, conv.projectId(), memberRef, lastUserText, null)
                : promptContextPort.promptContextOf(userId, conv.projectId(), characterId, lastUserText, null);
        context = GroupChatContext.budgetContext(context, groupGoalMaxChars, groupMemoryMaxChars);
        String perception = "";
        // （感知）：群聊每位发言人注入自己的【当前所见】感知段
        // ：群聊感知段不重复注入【核心记忆】（L3 已由 buildContextByRef 记忆段恒在注入，避免双份）；
        // 状态段按对话开关 inject-dialog 注入【Current state】全量段（§8.1）
        if (perceptionEnabled) {
            long perceptionStart = System.currentTimeMillis();
            try {
                // ：群聊面具对象 = 在场其他成员（本人除外）；玩家在场时含非角色成员——
                // 由 MaskContextSource 按关系/身份/场合解析情境码
                java.util.List<String> partnerRefs = new java.util.ArrayList<>();
                for (ConversationMemberView m : conversationPort.activeMembersOf(conv.id())) {
                    if (m == null || m.id() == null || m.id().equals(member.id())) {
                        continue;
                    }
                    String ref = memberRefOf(m);
                    if (ref != null && !ref.isBlank()) {
                        partnerRefs.add(ref);
                    }
                }
                perception = perceptionService.buildDialogPerceptionText(conv.projectId(), memberRef, null,
                        partnerRefs);
                AgentCallContext.recordStep(conv.projectId(), "dialog", "perception",
                        "群聊感知组装（" + memberRef + "）",
                        System.currentTimeMillis() - perceptionStart);
            } catch (Exception e) {
                log.warn("[Roleplay] 群聊感知段注入失败，跳过: conv={} 成员={} : {}", conv.id(), memberRef, e.getMessage());
            }
        }
        int from = 0;
        String past = "";
        // npc:{id} carries no type any more; decide by intent B (is this an ordinary resident).
        if (historyTruncated && !characterQueryPort.isCommonNpc(conv.projectId(), memberRef)) {
            past = agentMemoryService.conversationSummaryOf(conv.projectId(), characterId);
        }
        // (3) Two-sided context: the counterpart view (current speaker vs others present / last speaker).
        String partnerContext = buildPartnerContext(conv, member, history);
        // (4) Changing blocks -> one user trigger message, assembled layer by layer.
        String name = memberName(member);
        LayeredPromptBuilder layered = LayeredPromptBuilder.builder();
        // Batch 2, dialogue chain: 2D world-now one-liner first -- deterministic and free of AI calls.
        String dynamics = aiContextInjector == null ? "" : aiContextInjector.worldDynamicsLine(conv.projectId());
        String currentState = (dynamics == null || dynamics.isBlank()) ? perception
                : "[World now]" + dynamics
                        + (perception == null || perception.isBlank() ? "" : PromptLayers.BLOCK_SEP + perception);
        layered.section(PromptLayers.CURRENT_STATE, currentState);
        StringBuilder memoryCtx = new StringBuilder();
        if (context != null && !context.isBlank()) {
            memoryCtx.append(context);
        }
        if (past != null && !past.isBlank()) {
            if (memoryCtx.length() > 0) {
                memoryCtx.append(PromptLayers.BLOCK_SEP);
            }
            memoryCtx.append("[Earlier conversation summary]").append(past);
        }
        // 批 2 对话链：段 2F few-shot 真实历史抽取（该角色近期真实对话范例 + 模板兜底）拼入记忆段
        String fewShot = aiContextInjector == null ? "" : aiContextInjector.dialogueFewShot(conv.projectId(), memberRef);
        if (fewShot != null && !fewShot.isBlank()) {
            if (memoryCtx.length() > 0) {
                memoryCtx.append(PromptLayers.BLOCK_SEP);
            }
            memoryCtx.append(fewShot);
        }
        layered.section(PromptLayers.MEMORY_CONTEXT,
                GroupChatContext.capText(memoryCtx.toString(), groupMemoryMaxChars));
        // 双角色上下文段（对家身份/状态/态度——提高角色间交互的自然与针对性）
        // 玩家插话若还没人接，一并塞进 TASK（高权重位）：实测「玩家问一句没人理」是群里最伤人的体验
        layered.section(PromptLayers.TASK, buildGroupReplyTask(name, partnerContext, chatBackground,
                hasNoSubstantive(history), rosterLine(conv, member), pendingPlayerQuestion(history),
                recentSelfLines(history, characterId)));
        // 批 2 对话链：段 3I 行为护栏（Post-History 高权重位，TASK 之后、输出契约之前）
        if (aiContextInjector != null) {
            layered.section(PromptLayers.POST_HISTORY_GUARD, aiContextInjector.dialogueGuardRail(name));
        }
        layered.section(PromptLayers.OUTPUT_FORMAT, PromptContract.groupReplyOutputFormat());
        String trigger = layered.build();
        // ⑤ 历史消息（事件→user 角色；空回复残留过滤）
        for (int i = from; i < history.size(); i++) {
            ConversationTurnView m = history.get(i);
            if (skipTurnId > 0 && m.id() != null && m.id() == skipTurnId) {
                continue;
            }
            if ("user".equals(m.role())) {
                messages.add(new AiChatRequest.ChatMessage("user", m.content() == null ? "" : m.content()));
            } else if ("event".equals(m.type()) && m.content() != null && !m.content().isBlank()) {
                // 分层：事件→user 角色（避免 system 合并污染稳定前缀）
                messages.add(new AiChatRequest.ChatMessage("user",
                        ConversationTurnView.EVENT_CONTEXT_PREFIX + m.content()));
            } else if ("assistant".equals(m.role()) && "done".equals(m.status())) {
                // 空回复防护：历史中的空 assistant 消息（旧 500 残留，如「钱串子：」前缀空）不进入请求
                if (m.content() == null || m.content().isBlank()) {
                    continue;
                }
                String nm = memberNameOf(m.characterId(), conv);
                String contentBody = GroupChatContext.stripThoughts(m.content());
                if (contentBody.isBlank()) {
                    continue;
                }
                boolean ownTurn = characterId != null && characterId.equals(m.characterId());
                if (ownTurn) {
                    messages.add(new AiChatRequest.ChatMessage("assistant", contentBody));
                } else {
                    String content = (nm == null ? "" : nm + "：") + contentBody;
                    messages.add(new AiChatRequest.ChatMessage("user", content));
                }
            }
        }
        if (!trigger.isBlank()) {
            messages.add(new AiChatRequest.ChatMessage("user", trigger));
        }
        // llama.cpp 兼容归一化：合并相邻 system + 结构校验
        return normalizeForLlm(CatchphrasePromptSanitizer.sanitizeMessages(messages));
    }

    /**
     * 群聊 TASK 段：当前轮到谁发言 + 对家上下文（双角色分层——当前发言者
     * 以「对家」视角感知在场其他人身份/状态/态度，输出更具针对性）。
     *
     * @param speaker 当前发言者名
     *
     * @param partnerContext 对家上下文段（可空）
     *
     * @return TASK 段文本
     */
    private String buildGroupReplyTask(String speaker, String partnerContext) {
        return buildGroupReplyTask(speaker, partnerContext, null, false);
    }

    /**
     * 群聊 TASK 段：当前轮到谁发言 + 对家上下文 +
     * <b>本场背景</b>（触发本次交谈的缘由）。
     * <p>开场轮（本场尚无实质发言）时额外给出「由你起头」的明确指令——此前开场发言者的 TASK 段
     * 只写「针对上一位发言者回应」，而场上没有任何人说过话（且上下文为空），模型无据可依。</p>
     *
     * @param speaker 当前发言者名
     *
     * @param partnerContext 对家上下文段（可空）
     *
     * @param chatBackground 本场背景（可空=不注入）
     *
     * @param kickoffSpeaker 是否开场发言者（本场尚无实质发言）
     *
     * @return TASK 段文本
     */
    private String buildGroupReplyTask(String speaker, String partnerContext, String chatBackground,
                                       boolean kickoffSpeaker) {
        return buildGroupReplyTask(speaker, partnerContext, chatBackground, kickoffSpeaker, null);
    }

    /**
     * 群聊 TASK 段（含在场名单 + 防复读提示）。
     *
     * <p><b>为什么把在场名单放在段尾</b>：群聊的「称谓错误」多数来自模型只看得到对家一人的
     * 上下文，于是把第三人称、已离场的人、甚至不存在的角色写进台词。名单是每轮都会变的
     * 内容，放在变化段（历史之后的触发消息）末尾，不动稳定前缀，缓存命中不受影响。</p>
     *
     * <p><b>为什么追加「不要重复上文」</b>：复读是群聊最伤活人感的失败模式（第三方盲评里
     * 一半以上的片段是上一句的拷贝）。这条指令只作用于本轮生成，不改变既有段的顺序与语义。</p>
     *
     * @param speaker 当前发言者名
     *
     * @param partnerContext 对家上下文段（可空）
     *
     * @param chatBackground 本场背景（可空=不注入）
     *
     * @param kickoffSpeaker 是否开场发言者（本场尚无实质发言）
     *
     * @param roster 在场名单行（可空=不注入）
     *
     * @return TASK 段文本
     */
    private String buildGroupReplyTask(String speaker, String partnerContext, String chatBackground,
                                       boolean kickoffSpeaker, String roster) {
        return buildGroupReplyTask(speaker, partnerContext, chatBackground, kickoffSpeaker, roster, null, null);
    }

    /**
     * 群聊 TASK 段（含在场名单 + 防复读提示 + 玩家待回应话头）。
     *
     * <p><b>为什么把在场名单放在段尾</b>：群聊的「称谓错误」多数来自模型只看得到对家一人的
     * 上下文，于是把第三人称、已离场的人、甚至不存在的角色写进台词。名单是每轮都会变的
     * 内容，放在变化段（历史之后的触发消息）末尾，不动稳定前缀，缓存命中不受影响。</p>
     *
     * <p><b>为什么追加「不要重复上文」</b>：复读是群聊最伤活人感的失败模式（第三方盲评里
     * 一半以上的片段是上一句的拷贝）。这条指令只作用于本轮生成，不改变既有段的顺序与语义。</p>
     *
     * <p><b>为什么单独抬出「玩家刚开口」</b>：NPC 之间可以自己聊得很热闹，但玩家插话后如果
     * 没人接，观感会从「一群活人」瞬间掉成「一群自顾自的机器人」。该行只在玩家发言后还没有
     * assistant 回应时出现，已回应则消失。</p>
     *
     * @param speaker 当前发言者名
     *
     * @param partnerContext 对家上下文段（可空）
     *
     * @param chatBackground 本场背景（可空=不注入）
     *
     * @param kickoffSpeaker 是否开场发言者（本场尚无实质发言）
     *
     * @param roster 在场名单行（可空=不注入）
     *
     * @param pendingQuestion 玩家待回应的发言（可空=当前没有悬着的话头）
     *
     * @param selfLines 该角色自己在本次会话里刚说过的句子（可空=还没说过）
     *
     * @return TASK 段文本
     */
    private String buildGroupReplyTask(String speaker, String partnerContext, String chatBackground,
                                       boolean kickoffSpeaker, String roster, String pendingQuestion,
                                       java.util.List<String> selfLines) {
        String who = speaker == null || speaker.isBlank() ? "you" : speaker;
        StringBuilder sb = new StringBuilder();
        sb.append(PromptContract.groupReplyTask(who));
        if (chatBackground != null && !chatBackground.isBlank()) {
            sb.append(PromptLayers.BLOCK_SEP).append("[Scene background] ").append(chatBackground);
            if (kickoffSpeaker) {
                sb.append(PromptLayers.BLOCK_SEP)
                        .append("Nobody has spoken yet; open the scene yourself, naturally, around the")
                        .append(" background or topic above (a remark, a sigh, a greeting, a question or a")
                        .append(" fresh thread are all fine). Do not wait for someone else to start.");
            }
        }
        if (pendingQuestion != null && !pendingQuestion.isBlank()) {
            sb.append(PromptLayers.BLOCK_SEP).append("[Player just said] \"").append(pendingQuestion)
                    .append("\"")
                    .append(PromptLayers.BLOCK_SEP)
                    .append("Nobody has picked this up yet. Take the player's words first (answer,")
                    .append(" counter-question, or follow their thread), then move on; do not ignore it")
                    .append(" and start an unrelated topic.");
        }
        if (partnerContext != null && !partnerContext.isBlank()) {
            sb.append(PromptLayers.BLOCK_SEP).append(partnerContext);
        }
        if (roster != null && !roster.isBlank()) {
            sb.append(PromptLayers.BLOCK_SEP).append(roster);
            sb.append(PromptLayers.BLOCK_SEP)
                    .append("Do not repeat any sentence or half sentence already in the conversation")
                    .append(" history: rephrase it, take another angle, or leave the turn to someone else.");
        }
        if (selfLines != null && !selfLines.isEmpty()) {
            sb.append(PromptLayers.BLOCK_SEP).append("[What you just said]");
            for (String line : selfLines) {
                sb.append(PromptLayers.BLOCK_SEP).append("- ").append(line);
            }
            sb.append(PromptLayers.BLOCK_SEP)
                    .append("You have already said these. Do not restate the same thing this round in")
                    .append(" other words: add a new fact (a person, a place, an hour, a price), answer")
                    .append(" what the other side just said, or let the thread drop.");
        }
        String alreadySaid = com.holzyn.actor.shared.util.SpeechHabit.alreadySaid(selfLines);
        if (!alreadySaid.isBlank()) {
            sb.append(PromptLayers.BLOCK_SEP).append(alreadySaid);
        }
        sb.append(PromptLayers.BLOCK_SEP)
                .append("In the history, a [Name:] prefix marks another character's line; respond to")
                .append(" their latest line specifically. Reply for this turn only, strictly in the")
                .append(" first person as ").append(who).append(": say only your own words, never speak")
                .append(" for another character, never answer on their behalf, never retell or label")
                .append(" another character's lines.")
                // V1.3 fix D13: the old rule only banned speaking for others, not restating them.
                // A real run found 32 pairs of verbatim copies of 12+ characters (longest 43, one
                // flipping the meaning by carrying "you give me" along).
                .append(PromptLayers.BLOCK_SEP)
                .append("[No restating] Do not repeat, paraphrase or re-voice in your own tone a line")
                .append(" someone just said; either give your own judgement (agree, disagree, doubt, add")
                .append(" one fact), or tell something only you know (a name, a place, an hour, a price,")
                .append(" an old grudge), or just acknowledge it.")
                .append(PromptLayers.BLOCK_SEP)
                .append("[Say your own thing] Do not answer every line with \"yes\", \"true\" or \"that's")
                .append(" fair\" -- in real conversation somebody argues, somebody cuts in, somebody only")
                .append(" talks about their own business. On your turn, say the one thing you care most")
                .append(" about.")
                .append(PromptLayers.BLOCK_SEP)
                .append("[Action] Do not attach a (...) action beat to every line; at most half your")
                .append(" turns may carry one. Actions may only come from objects and roles you actually")
                .append(" have (the butcher's knife, the boatman's rope, the schoolmaster's ruler); never")
                .append(" write another character's action and never borrow their signature gesture.")
                // A fixed length range flattened every speaker to the same sentence length, which made
                // the profile's sentence-length shard useless; length now defers to the profile, with a
                // fallback range only when the profile has no voice fingerprint.
                .append(PromptLayers.BLOCK_SEP)
                .append("[Length] Sentence length follows your own speech habits: when the profile has a")
                .append(" voice fingerprint, follow its sentence-length rule -- a terse speaker says three")
                .append(" to five characters and stops, a long-winded one may run a whole string in one")
                .append(" breath. Without one, one or two sentences (fifteen to forty characters) is fine.")
                .append(" Either way, do not fill a whole paragraph every time.")
                .append(PromptLayers.BLOCK_SEP)
                .append("[Voice] Address forms and tone follow your age, trade and the local accent (if the")
                .append(" profile's voice fingerprint says so, follow it); use a verbal tic at most once or")
                .append(" twice in a scene, never on every line; people in one scene must not sound alike,")
                .append(" and do not copy anyone else's tone from the history.");
        return sb.toString();
    }

    /**
     * 在场名单行：本场当前在场者的名字（含玩家名，若在场），供发言者正确称呼。
     *
     * <p>只读一次成员表；装配/读取失败返回空串（不阻断生成）。名字取自会话成员的显示名，
     * 缺名时回退角色档案名——名单错一个名字比没有名单更容易让模型把称呼写乱。</p>
     *
     * @param conv 会话实体
     *
     * @param self 当前发言成员
     *
     * @return 名单行（如「【在场】玄铁、钱串子、王五（共 3 人）。你只说玄铁的话……」）；失败返回空串
     */
    private String rosterLine(ConversationView conv, ConversationMemberView self) {
        try {
            java.util.List<ConversationMemberView> members = conversationPort.activeMembersOf(conv.id());
            java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
            for (ConversationMemberView m : members) {
                if (m == null) {
                    continue;
                }
                String name = memberName(m);
                if (name != null && !name.isBlank()) {
                    names.add(name.trim());
                }
            }
            if (names.isEmpty()) {
                return "";
            }
            String selfName = self == null ? null : memberName(self);
            StringBuilder sb = new StringBuilder("[Present]");
            sb.append(String.join(", ", names)).append(" (").append(names.size()).append(" people).");
            if (selfName != null && !selfName.isBlank()) {
                sb.append(" Speak only as ").append(selfName).append("; address only the names listed")
                        .append(" above and never mention anyone not on the list.");
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[群聊] 在场名单装配失败（不注入名单）: conv={} : {}", conv.id(), e.getMessage());
            return "";
        }
    }

    /**
     * 对家上下文段：最近一条非本人发言者（或玩家）的身份/状态摘要，
     * 让当前发言者以「对家」视角感知说话对象——提高角色间交互的自然度与针对性（双角色分层）。
     *
     * @param conv 会话实体
     *
     * @param member 当前发言成员
     *
     * @param history 会话历史（取最近非本人发言者）
     *
     * @return 对家上下文段（无可识别对家/组装失败返回空串）
     */
    private String buildPartnerContext(ConversationView conv, ConversationMemberView member,
                                       List<ConversationTurnView> history) {
        try {
            if (history == null || history.isEmpty()) {
                return "";
            }
            Long selfId = member.characterId();
            Long partnerId = null;
            int partnerIdx = -1;
            for (int i = history.size() - 1; i >= Math.max(0, history.size() - 8); i--) {
                ConversationTurnView m = history.get(i);
                if (m == null || m.characterId() == null || m.characterId().equals(selfId)) {
                    continue;
                }
                if ("assistant".equals(m.role()) && "done".equals(m.status())) {
                    partnerId = m.characterId();
                    partnerIdx = i;
                    break;
                }
            }
            if (partnerId == null) {
                return "";
            }
            String partnerName = characterName(partnerId);
            String partnerRef = memberRefOf(conv, partnerId);
            String state = npcStateService.stateSegment(conv.projectId(), partnerRef, null);
            StringBuilder sb = new StringBuilder("[Counterpart] ")
                    .append(partnerName == null ? "the other person" : partnerName);
            if (state != null && !state.isBlank()) {
                sb.append(" (").append(state.trim()).append(")");
            }
            sb.append(" is who you are talking to.");
            // V1.3 fix D13: hand over a one-line gist (18 characters or less), never the original line.
            // Given the original, the cheapest thing for the model to do is copy it -- a real run showed
            // a 43-character line re-issued by a different character.
            String gist = partnerIdx >= 0
                    ? gistOf(GroupChatContext.stripThoughts(history.get(partnerIdx).content())) : "";
            if (!gist.isBlank()) {
                sb.append(" What they just said amounts to \"").append(gist).append("\" - continue from")
                        .append(" that meaning, do not repeat their wording.");
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[Roleplay] 对家上下文组装失败（跳过）: conv={} : {}", conv.id(), e.getMessage());
            return "";
        }
    }

    /**
 * 生成全体成员角色摘要（收编 {@code GroupChatService.buildMembersSummary}，行为不变； 含普通 NPC）。
     */
    private String buildMembersSummary(ConversationView conv, List<ConversationMemberView> members) {
        StringBuilder sb = new StringBuilder();
        for (ConversationMemberView m : members) {
            // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值以 common 为准）
            if (com.holzyn.actor.shared.util.NpcRefs.isCommonType(m.memberType())) {
                CharacterProfileView npc = m.characterId() == null ? null
                        : characterQueryPort.profileOf(m.characterId());
                if (npc == null) {
                    continue;
                }
                sb.append("member index: ").append(memberName(m))
                        .append(" (ordinary resident");
                if (npc.occupation() != null && !npc.occupation().isBlank()) {
                    sb.append(", occupation ").append(npc.occupation());
                }
                if (npc.affiliation() != null && !npc.affiliation().isBlank()) {
                    sb.append(", affiliated with ").append(npc.affiliation());
                }
                if (npc.location() != null && !npc.location().isBlank()) {
                    sb.append(", lives in ").append(npc.location());
                }
                sb.append(")\n");
                continue;
            }
            CharacterProfileView ch = m.characterId() == null ? null
                    : characterQueryPort.profileOf(m.characterId());
            if (ch == null) {
                continue;
            }
            sb.append("member index: ").append(ch.name())
                    .append(ch.title() == null || ch.title().isBlank() ? "" : " (" + ch.title() + ")")
                    .append("; importance ").append(ch.importance() == null ? 1 : ch.importance());
            try {
                List<String> bits = new ArrayList<>();
                bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 4, "dims", "personality", "traits_summary"));
                bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 4, "dims", "values", "life_goals"));
                bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 4, "dims", "habits", "micro_movements"));
                if (!bits.isEmpty()) {
                    sb.append("; persona: ").append(String.join(", ", bits));
                }
            } catch (Exception ignored) {
                // Ignore the persona summary when the character card cannot be parsed.
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * Recent conversation context for the group orchestrator prompt.
     */
    private String buildContext(ConversationView conv) {
        List<ConversationTurnView> history = GroupChatContext.currentSceneWindow(
                conversationPort.turnsOf(conv.id()), groupHistoryMaxTurns, groupHistoryMaxChars);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < history.size(); i++) {
            ConversationTurnView m = history.get(i);
            if ("user".equals(m.role())) {
                sb.append("Player: ").append(m.content() == null ? "" : m.content()).append("\n");
            } else if ("event".equals(m.type()) && m.content() != null) {
                sb.append(ConversationTurnView.EVENT_CONTEXT_PREFIX).append(m.content()).append("\n");
            } else if ("assistant".equals(m.role()) && "done".equals(m.status()) && m.content() != null) {
                String visible = GroupChatContext.stripThoughts(m.content());
                if (!visible.isBlank()) {
                    sb.append(characterName(m.characterId())).append(": ").append(visible).append("\n");
                }
            }
        }
        return sb.toString();
    }

    /**
     * 本场是否尚无「角色发言」（开场轮判定， 说话意愿修复 C/A 层）：
     * 无玩家消息、无已完成的角色发言（role=assistant 且 status=done 且有内容）即为开场。
     * <p>注意：① 流式占位消息（status=streaming、内容为空）与系统叙述（退场/收尾 system 文本）
     * 不算发言；② <b>世界事件消息（type=event）是「情境」而不是「有人说过话」</b>——只被注入了
     * 事件、还没人开口的会话仍属开场轮（否则「事件注入 → 无人接话 → 0 条消息归档」的老问题会
     * 在事件路由命中 NPC 内群时复现）。</p>
     * <p>查询失败 → 返回 false（视为非开场，保持旧语义，零阻断）。</p>
     *
     * @param conversationId 会话主键
     *
     * @return true=本场尚无角色发言（开场轮）
     */
    private boolean hasNoSubstantiveMessages(Long conversationId) {
        try {
            List<ConversationTurnView> scene = GroupChatContext.currentSceneWindow(
                    conversationPort.turnsOf(conversationId), groupHistoryMaxTurns, groupHistoryMaxChars);
            return hasNoSubstantive(scene);
        } catch (Exception e) {
            log.debug("[Roleplay] 开场轮判定失败（按非开场处理）: conv={} : {}", conversationId, e.getMessage());
            return false;
        }
    }

    /**
     * 列表口径的开场轮判定（见 {@link #hasNoSubstantiveMessages(Long)}）。
     *
     * @param history 会话消息（可空）
     *
     * @return true=尚无实质发言
     */
    private static boolean hasNoSubstantive(List<ConversationTurnView> history) {
        if (history == null || history.isEmpty()) {
            return true;
        }
        for (ConversationTurnView m : history) {
            if (m == null) {
                continue;
            }
            boolean hasText = m.content() != null && !m.content().isBlank();
            if (!hasText) {
                continue;
            }
            if ("user".equals(m.role())) {
                return false;
            }
            if ("assistant".equals(m.role()) && "done".equals(m.status())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 最近一条「已完成角色发言」的成员 ref（防自言自语调度用）：倒序取最后一条
     * role=assistant、status=done、有 characterId 的消息 → {@code npc:{id}}。
     * 供 {@link #pickNext} 回避「上一成功发言者连续再发言」（候选人 ≥2 时）。
     *
     * @param conv 会话实体
     *
     * @return 上一成功发言成员 ref（无可取返回 null）
     */
    private String lastDoneAssistantRef(ConversationView conv) {
        try {
            if (conv == null || conv.id() == null) {
                return null;
            }
            List<ConversationTurnView> history = conversationPort.turnsOf(conv.id());
            history = GroupChatContext.currentSceneWindow(history, groupHistoryMaxTurns, groupHistoryMaxChars);
            for (int i = history.size() - 1; i >= 0; i--) {
                ConversationTurnView m = history.get(i);
                if (m != null && m.characterId() != null
                        && "assistant".equals(m.role()) && "done".equals(m.status())) {
                    return com.holzyn.actor.shared.util.NpcRefs.of(m.characterId());
                }
            }
            return null;
        } catch (Exception e) {
            log.debug("[Roleplay] 上一发言者判定失败（按无上一发言者处理）: conv={} : {}",
                    conv == null ? null : conv.id(), e.getMessage());
            return null;
        }
    }

    // ==================== 演化编排（收编 WorldEvolutionService.orchestrate/aiSelect） ====================

    /**
     * AI 编排一轮世界演化（收编 {@code WorldEvolutionService.orchestrate}，行为不变）。
     * <p>入参用基本参数解耦（不依赖 world 域实体）：调用方（WorldEvolutionService 壳）传入
     * 演化会话的 id/sceneId/background 与在场角色 ID 列表。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param evolutionId 演化会话 ID（历史拍查询）
     *
     * @param sceneId 场景 ID（可空=全局演化）
     *
     * @param background 演化背景设定（可空）
     *
     * @param activeIds 在场角色 ID 列表
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」紧凑摘要（场景化演化重构；可空=不注入，
     * 导演编排读世界帧作事实源——不凭空编造世界状态）
     *
     * @return 编排计划（messages/sceneEvent/joins/leaves/shouldFinish/finishReason/summary）
     */
    public Map<String, Object> orchestrateEvolution(Long userId, Long projectId, Long evolutionId,
                                                    Long sceneId, String background, List<Long> activeIds,
                                                    String worldFrameSummary) {
        String worldSetting = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .map(s -> s.getFreeText()).orElse("");
        String sceneBackground = buildSceneBackground(sceneId, background);
        String charactersText = activeIds.stream()
                .map(cid -> "ID " + cid + " " + charName(cid) + "\n" + personaSummary(cid))
                .collect(Collectors.joining("\n\n"));
        String history = worldEvolutionPort.evolutionTurns(evolutionId).stream()
                .limit(EVOLUTION_CONTEXT_WINDOW)
                .map(t -> (t.characterId() == null ? "[" + typeLabel(t.type()) + "]" : charName(t.characterId()))
                        + ": " + t.content())
                .collect(Collectors.joining("\n"));
        if (history.isBlank()) history = "(nothing has happened yet)";

        String prompt = promptTemplateService.render(userId, projectId,
                PromptCatalog.CODE_EVOLUTION, PromptVars.fromMap(Map.of(
                        "world_setting", worldSetting.isBlank() ? "(not provided)" : worldSetting,
                        "scene_background", sceneBackground,
                        "characters", charactersText,
                        "history", history,
                        "evolution_background", background == null ? "" : background,
                        "world_frame", worldFrameSummary == null || worldFrameSummary.isBlank()
                                ? "(no active world frame)" : worldFrameSummary)));

        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                new AiChatRequest.ChatMessage("user", prompt)), EVOLVE_TEMPERATURE, EVOLVE_MAX_TOKENS, true);
        long startMs = System.currentTimeMillis();
        AiChatResult result = AgentCallContext.run("world_event", null, () ->
                aiChatGateway.chatCompletion(userId, projectId, null, req));
        usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                result.model(), "action", result.promptTokens(), result.completionTokens(),
                result.cacheHitTokens(), result.cacheMissTokens(),
                (int) (System.currentTimeMillis() - startMs)));

        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("messages", List.of());
        plan.put("sceneEvent", "");
        plan.put("joins", List.of());
        plan.put("leaves", List.of());
        plan.put("shouldFinish", false);
        plan.put("finishReason", "");
        plan.put("summary", "");
        Map<String, Object> parsed = parsePlan(result.content(), activeIds);
        if (parsed == null) {
            if (!activeIds.isEmpty()) {
                plan.put("messages", List.of(Map.of(
                        "characterId", activeIds.get(0),
                        "type", "text",
                        "content", "……（沉默片刻）")));
            }
            return plan;
        }
        plan.putAll(parsed);
        return plan;
    }

    /**
     * AI 选角。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param requestedSceneId 用户指定场景（可空）
     *
     * @param requestedBackground 用户指定背景（可空）
     *
     * @param requestedCharacterIds 用户指定角色（可空）
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」紧凑摘要
     */
    public Map<String, Object> selectEvolutionCast(Long userId, Long projectId, Long requestedSceneId,
                                                   String requestedBackground, List<Long> requestedCharacterIds,
                                                   String worldFrameSummary) {
        String worldSetting = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .map(s -> s.getFreeText()).orElse("");
        List<WorldSceneView> scenes = worldEvolutionPort.scenesOfProject(projectId);
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId);
        List<CharacterProfileView> candidates = chars.stream()
                .filter(c -> (personaService.latestPersonaJson(c.characterId()).isPresent()))
                .collect(Collectors.toList());
        if (candidates.isEmpty()) {
            candidates = chars;
        }
        String sceneText = scenes.isEmpty() ? "(no preset scenes; a global evolution is allowed)"
                : scenes.stream().map(s -> "ID " + s.id() + " " + s.name()
                        + (s.description() == null ? "" : ": " + s.description()))
                        .collect(Collectors.joining("\n"));
        String charText = candidates.stream()
                .map(c -> "ID " + c.characterId() + " " + c.name() + (c.title() == null ? "" : " (" + c.title() + ")"))
                .collect(Collectors.joining("\n"));

        String prompt = """
                You cast scenes for a fictional world. Choose the scene, the background and the participants
                of one world evolution; output one JSON object and nothing else.

                -- Output shape --
                { "sceneId": scene id or null (null = global / world-wide evolution),
                  "background": "what this evolution is about (one paragraph: the situation, the mood, why these people are here)",
                  "characterIds": [character ids, 2-4 of them, each must have a story reason to appear],
                  "title": "evolution title (one line)", "reason": "why this cast (within 50 characters)" }

                -- Requirements --
                1. If the user already fixed a scene or character, keep it; never swap it out.
                2. Cast against the world setting and each character's persona: prefer major characters who are
                   already connected and can actually interact.
                3. background needs a concrete situation (time, place, mood) that gives the interaction a natural motive.
                4. Scene and character ids must come from the lists below (sceneId may be null = global).
                5. Today's world state is the truth of this world (you see it from above as the director). The cast
                   and background must agree with it; never invent a conflicting world state. When today's macro
                   events need an echo, build the situation around them.

                -- World setting --
                %s

                -- Today's world state (current world frame) --
                %s

                -- Available scenes --
                %s

                -- Candidate characters --
                %s
                """.formatted(worldSetting.isBlank() ? "(not provided)" : worldSetting,
                worldFrameSummary == null || worldFrameSummary.isBlank() ? "(no active world frame)" : worldFrameSummary,
                sceneText, charText);

        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                new AiChatRequest.ChatMessage("user", prompt)), EVOLVE_TEMPERATURE, EVOLVE_MAX_TOKENS, true);
        try {
            AiChatResult result = AgentCallContext.run("world_event", null, () ->
                    aiChatGateway.chatCompletion(userId, projectId, null, req));
            usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                    result.model(), "action", result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0));
            String json = JsonUtil.extractJson(result.content());
            if (json != null) {
                JsonNode node = objectMapper.readTree(json);
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("sceneId", node.path("sceneId").isNull() ? null : node.path("sceneId").asLong());
                out.put("background", node.path("background").asText(""));
                out.put("title", node.path("title").asText(""));
                out.put("reason", node.path("reason").asText(""));
                List<Long> picked = new ArrayList<>();
                for (JsonNode idNode : node.path("characterIds")) {
                    long cid = idNode.asLong(-1);
                    if (cid > 0 && candidates.stream().anyMatch(c -> c.characterId().equals(cid)) && !picked.contains(cid)) {
                        picked.add(cid);
                    }
                }
                if (picked.isEmpty() && !candidates.isEmpty()) {
                    picked = candidates.stream()
                            .sorted(java.util.Comparator.comparingInt((CharacterProfileView c) ->
                                    c.protagonist() ? 0 : 1)
                                    .thenComparingInt(c -> c.importance() == null ? 1 : -c.importance()))
                            .limit(3).map(CharacterProfileView::characterId).toList();
                }
                out.put("characterIds", picked);
                log.info("[演化] AI 选角：项目={} 场景={} 角色={} 理由={}", projectId,
                        out.get("sceneId") == null ? "全局" : out.get("sceneId"), picked,
                        out.get("reason"));
                return out;
            }
        } catch (Exception e) {
            log.warn("[Roleplay] 演化 AI 选角失败，使用兜底: {}", e.getMessage());
        }
        // 兜底：用户指定优先；场景取第一个；角色取前 3
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sceneId", requestedSceneId != null ? requestedSceneId
                : (scenes.isEmpty() ? null : scenes.get(0).id()));
        out.put("background", requestedBackground);
        out.put("title", "");
        List<Long> picked = requestedCharacterIds;
        if (picked == null || picked.isEmpty()) {
            picked = candidates.stream().limit(3).map(CharacterProfileView::characterId).toList();
        }
        out.put("characterIds", picked);
        return out;
    }

    /**
     * 解析 AI 编排输出（静态纯逻辑， 收编 {@code WorldEvolutionService.parsePlan}，可单测）。
     * <p>对齐 {@link #parseSchedule} 为 public static：世界域机制服务测试跨包引用该纯逻辑。</p>
     */
    public static Map<String, Object> parsePlan(String json, List<Long> activeIds) {
        if (json == null) {
            return null;
        }
        try {
            String extracted = JsonUtil.extractJson(json);
            if (extracted == null) {
                return null;
            }
            JsonNode node = new ObjectMapper().readTree(extracted);
            Map<String, Object> plan = new LinkedHashMap<>();
            List<Map<String, Object>> messages = new ArrayList<>();
            for (JsonNode m : node.path("messages")) {
                Long cid = m.path("characterId").asLong(-1);
                if (cid <= 0 || activeIds == null || !activeIds.contains(cid)) {
                    continue;
                }
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("characterId", cid);
                msg.put("type", "text".equals(m.path("type").asText("text")) ? "text" : "action");
                msg.put("content", m.path("content").asText(""));
                if (msg.get("content") != null && !String.valueOf(msg.get("content")).isBlank()) {
                    messages.add(msg);
                }
            }
            if (messages.isEmpty() && activeIds != null && !activeIds.isEmpty()) {
                messages.add(Map.of("characterId", activeIds.get(0), "type", "text", "content", "……"));
            }
            plan.put("messages", messages);
            plan.put("sceneEvent", node.path("sceneEvent").asText(""));
            plan.put("joins", nodeArrayOf(node, "joins"));
            plan.put("leaves", nodeArrayOf(node, "leaves"));
            plan.put("shouldFinish", node.path("shouldFinish").asBoolean(false));
            plan.put("finishReason", node.path("finishReason").asText(""));
            plan.put("summary", node.path("summary").asText(""));
            return plan;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析 joins/leaves 数组（静态，{characterId, reason}）。
     */
    private static List<Map<String, Object>> nodeArrayOf(JsonNode node, String field) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode item : node.path(field)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("characterId", item.path("characterId").asLong(-1));
            m.put("reason", item.path("reason").asText(""));
            out.add(m);
        }
        return out;
    }

    // ==================== 演化流式编排（收编 WorldEvolutionService.scheduleBeat/generateBeat，基础参数解耦 world 域实体） ====================

    /**
     * 演化逐拍调度（收编 {@code WorldEvolutionService.scheduleBeat}，行为不变）：AI 根据世界观/场景/
     * 在场角色/最近剧情，选出本拍角色与类型（对话 text / 行为 action），并可选输出场景变化与加入/退场。
     * <p>健壮性：AI 调用或解析失败时重试 {@link #EVOLVE_SCHEDULE_MAX_RETRY} 次，重试耗尽按在场顺序轮询兜底。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param evolutionId 演化会话 ID（历史拍查询）
     *
     * @param sceneId 场景 ID（可空=全局演化）
     *
     * @param background 演化背景设定（可空）
     *
     * @param activeCharacterIds 在场角色 ID 列表
     *
     * @param turnCount 已推进拍数（轮询兜底偏移，防独角戏）
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」紧凑摘要
     *
     * @return 调度决策 Map；AI 不可用/解析失败时返回轮询兜底决策
     */
    public Map<String, Object> scheduleEvolutionBeat(Long userId, Long projectId, Long evolutionId,
                                                     Long sceneId, String background,
                                                     List<Long> activeCharacterIds, Integer turnCount,
                                                     String worldFrameSummary) {
        String worldSetting = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .map(s -> s.getFreeText()).orElse("");
        String sceneBackground = buildSceneBackground(sceneId, background);
        String charactersText = activeCharacterIds.stream()
                .map(cid -> "ID " + cid + " " + charName(cid) + "\n" + personaSummary(cid))
                .collect(Collectors.joining("\n\n"));
        String history = worldEvolutionPort.evolutionTurns(evolutionId).stream()
                .limit(EVOLUTION_CONTEXT_WINDOW)
                .map(t -> (t.characterId() == null ? "[" + typeLabel(t.type()) + "]" : charName(t.characterId()))
                        + ": " + t.content())
                .collect(Collectors.joining("\n"));
        if (history.isBlank()) {
            history = "(the story has only just begun)";
        }

        String prompt = promptTemplateService.render(userId, projectId,
                PromptCatalog.CODE_EVOLUTION_SCHEDULE, PromptVars.fromMap(Map.of(
                        "world_setting", worldSetting.isBlank() ? "(not provided)" : worldSetting,
                        "scene_background", sceneBackground,
                        "characters", charactersText,
                        "history", history,
                        "world_frame", worldFrameSummary == null || worldFrameSummary.isBlank()
                                ? "(no active world frame)" : worldFrameSummary)));
        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                new AiChatRequest.ChatMessage("user", prompt)), EVOLVE_TEMPERATURE, EVOLVE_SCHEDULE_MAX_TOKENS, true);

        Map<String, Object> decision = null;
        for (int attempt = 1; attempt <= EVOLVE_SCHEDULE_MAX_RETRY; attempt++) {
            try {
                long startMs = System.currentTimeMillis();
                AiChatResult result = AgentCallContext.run("world_event", null, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req));
                usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                        result.model(), "action", result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - startMs)));
                decision = parseSchedule(result.content(), activeCharacterIds);
                if (decision != null) {
                    break;
                }
                log.warn("[演化-流] 第 {} 次调度输出无法解析（在场角色ID={}）：原始输出（前 300 字）={}",
                        attempt, activeCharacterIds, truncate(result.content(), 300));
            } catch (Exception e) {
                log.warn("[演化-流] 第 {} 次调度 AI 调用失败: {}", attempt, e.getMessage());
            }
        }
        if (decision == null) {
            log.warn("[演化-流] 调度重试耗尽，按在场顺序轮询兜底：在场角色ID={}", activeCharacterIds);
            return fallbackEvolutionSchedule(turnCount, activeCharacterIds);
        }
        log.info("[演化-流] 调度：演化={} 选中角色ID={} desire={} 类型={} 理由={} 场景变化={} 加入={} 退场={}",
                evolutionId, decision.get("characterId"), decision.get("desire"),
                decision.get("beatType"), decision.get("reason"), decision.get("sceneEvent"),
                decision.get("joins"), decision.get("leaves"));
        return decision;
    }

    /**
     * 解析逐拍调度输出（静态纯逻辑， 收编 {@code WorldEvolutionService.parseSchedule}，可单测）。
     * <p>规则：characterId 必须在场；desire 收敛 1~5；beatType 收敛 text/action；sceneEvent/joins/leaves 透传。
     * 无效 JSON 或选中不在场角色返回 null。</p>
     *
     * @param json AI 输出文本
     *
     * @param activeIds 在场角色 ID 列表
     *
     * @return 调度决策 Map；无有效 JSON 返回 null
     */
    public static Map<String, Object> parseSchedule(String json, List<Long> activeIds) {
        if (json == null) {
            return null;
        }
        try {
            String extracted = JsonUtil.extractJson(json);
            if (extracted == null) {
                return null;
            }
            JsonNode node = new ObjectMapper().readTree(extracted);
            long cid = node.path("characterId").asLong(-1);
            if (cid <= 0 || activeIds == null || !activeIds.contains(cid)) {
                return null;
            }
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("characterId", cid);
            d.put("desire", Math.max(1, Math.min(5, node.path("desire").asInt(3))));
            d.put("reason", node.path("reason").asText(""));
            d.put("beatType", "action".equals(node.path("beatType").asText("text")) ? "action" : "text");
            d.put("sceneEvent", node.path("sceneEvent").asText(""));
            d.put("joins", nodeArrayOf(node, "joins"));
            d.put("leaves", nodeArrayOf(node, "leaves"));
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 演化调度兜底（收编 {@code WorldEvolutionService.fallbackSchedule}）：AI 不可用时按在场顺序
     * <strong>轮询</strong>选角色（用 turnCount 做轮转偏移），保证演化持续推进不中断。
     *
     * @param turnCount 已推进拍数（轮转偏移）
     *
     * @param activeCharacterIds 在场角色 ID 列表
     *
     * @return 兜底调度决策
     */
    private Map<String, Object> fallbackEvolutionSchedule(Integer turnCount, List<Long> activeCharacterIds) {
        Map<String, Object> d = new LinkedHashMap<>();
        if (activeCharacterIds.isEmpty()) {
            d.put("characterId", null);
            d.put("desire", 3);
            d.put("reason", "no characters present");
            d.put("beatType", "text");
            d.put("sceneEvent", "");
            d.put("joins", List.of());
            d.put("leaves", List.of());
            return d;
        }
        int idx = (turnCount == null ? 0 : turnCount) % activeCharacterIds.size();
        d.put("characterId", activeCharacterIds.get(idx));
        d.put("desire", 3);
        d.put("reason", "scheduling unavailable; rotating through those present in order");
        d.put("beatType", "text");
        d.put("sceneEvent", "");
        d.put("joins", List.of());
        d.put("leaves", List.of());
        return d;
    }

    /**
     * 演化单拍发言/行动生成（收编 {@code WorldEvolutionService.generateBeat}，行为不变）：
     * 流式 AI 生成 → 流式推送 → 落库本拍轮次消息 + 用量。
     *
     * <p><b>为什么出口是 {@link EvolutionStream} 而不是 {@code SseEmitter}</b>：
     * 连接是调用方的资源，AI 编排层只负责产生内容（同 {@code EventSink} 的分工）。
     * 这样 world 侧不再 import 本类，本类也不再 import Spring MVC 的 SSE 类型。</p>
     *
     * @param stream 流式出口（非空；{@link EvolutionStream#alive()} 为 false 时立刻停）
     *
     * @param evolutionId 演化会话 ID
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID（可空）
     *
     * @param background 演化背景（可空）
     *
     * @param characterId 发言/行动角色 ID
     *
     * @param userId 归属用户 ID
     *
     * @param beatType text 对话 / action 行为
     *
     * @param scheduleReason 调度理由（注入指令，可空）
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」紧凑摘要
     *
     * @return true 成功；false 失败（连接断开/生成失败）
     */
    public boolean generateEvolutionBeat(EvolutionStream stream, Long evolutionId, Long projectId, Long sceneId,
                                         String background, Long characterId, Long userId, String beatType,
                                         String scheduleReason, String worldFrameSummary) {
        String speaker = charName(characterId);
        log.info("[演化-流] 角色={}（ID={}）开始{}：演化={}", speaker, characterId,
                "action".equals(beatType) ? "行动" : "发言", evolutionId);
        pushEvolutionEvent(stream, "message-start",
                Map.of("characterId", characterId, "characterName", speaker, "type", beatType));
        long startMs = System.currentTimeMillis();
        String content = "";
        int[] usage = new int[4]; // 0=prompt 1=completion 2=cacheHit 3=cacheMiss
        try {
            List<AiChatRequest.ChatMessage> msgs = buildEvolutionBeatMessages(evolutionId, projectId, sceneId,
                    background, characterId, userId, beatType, scheduleReason, worldFrameSummary);
            for (int attempt = 1; attempt <= EVOLVE_BEAT_MAX_RETRY && stream.alive(); attempt++) {
                StringBuilder full = new StringBuilder();
                usage[0] = usage[1] = usage[2] = usage[3] = 0;
                try {
                    AgentCallContext.run("world_event", characterId, () -> {
                        aiChatGateway.chatCompletionStream(userId, projectId, null,
                                new AiChatRequest(null, msgs, 0.8, EVOLVE_BEAT_REPLY_MAX_TOKENS),
                                delta -> {
                                    if (!stream.alive()) {
                                        throw new RuntimeException("SSE 连接已断开");
                                    }
                                    full.append(delta);
                                    stream.pushToken(delta, characterId);
                                },
                                usageInfo -> {
                                    usage[0] = usageInfo.promptTokens();
                                    usage[1] = usageInfo.completionTokens();
                                    usage[2] = usageInfo.cacheHitTokens();
                                    usage[3] = usageInfo.cacheMissTokens();
                                });
                        return null;
                    });
                } catch (Exception e) {
                    String errMsg = e.getMessage() == null ? "" : e.getMessage();
                    if (errMsg.contains("SSE 连接已断开") || e instanceof IllegalStateException) {
                        return false; // 连接断开，安静结束（不重试）
                    }
                    throw e;
                }
                content = full.toString().trim();
                if (!content.isBlank()) {
                    break;
                }
                log.warn("[演化-流] 第 {} 次角色={} 输出为空（completionTokens={}），重试生成", attempt, speaker, usage[1]);
            }
            if (content.isBlank()) {
                content = "（" + speaker + "沉默了片刻，似乎在酝酿着什么。）";
                log.warn("[演化-流] 角色={} 多次输出为空，使用程序化兜底台词", speaker);
            }
            addEvolutionTurn(evolutionId, characterId, "assistant", beatType, content);
            pushEvolutionEvent(stream, "done", Map.of("characterId", characterId, "type", beatType, "content", content,
                    "tokenIn", usage[0], "tokenOut", usage[1]));
            usageLogService.record(new AiUsageRecord(userId, projectId, characterId, null, null, "action",
                    usage[0], usage[1], usage[2], usage[3], (int) (System.currentTimeMillis() - startMs)));
            log.info("[演化-流] 角色={}：{}", speaker, content);
            log.info("[演化-流] 角色={} {}完成：耗时={}ms tokens={}/{}", speaker,
                    "action".equals(beatType) ? "行动" : "发言",
                    System.currentTimeMillis() - startMs, usage[0], usage[1]);
            return true;
        } catch (Exception e) {
            String errMsg = e.getMessage() == null ? "" : e.getMessage();
            if (errMsg.contains("SSE 连接已断开") || e instanceof IllegalStateException) {
                return false;
            }
            log.warn("[演化-流] 角色生成失败：演化={} char={} : {}", evolutionId, characterId, e.getMessage());
            stream.pushError(friendlyError(e));
            return false;
        }
    }

    /**
     * 组装单个角色的演化本拍消息（收编 {@code WorldEvolutionService.buildBeatMessages}，行为不变）：
     * 角色卡 system_prompt + 世界观/场景背景 + 长期记忆 + 最近剧情 + 本拍指令（区分对话/行为）。
     *
     * @param evolutionId 演化会话 ID（历史拍查询）
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID（可空）
     *
     * @param background 演化背景（可空）
     *
     * @param characterId 发言/行动角色 ID
     *
     * @param userId 归属用户 ID（记忆注入凭据归属）
     *
     * @param beatType text 对话 / action 行为
     *
     * @param scheduleReason 调度理由（可空）
     *
     * @param worldFrameSummary 当前世界帧「今日世界状态」紧凑摘要
     *
     * @return 消息序列
     */
    private List<AiChatRequest.ChatMessage> buildEvolutionBeatMessages(Long evolutionId, Long projectId,
                                                                       Long sceneId, String background,
                                                                       Long characterId, Long userId,
                                                                       String beatType, String scheduleReason,
                                                                       String worldFrameSummary) {
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        messages.add(new AiChatRequest.ChatMessage("system", resolveEvolutionCharacterSystemPrompt(characterId)));

        String worldSetting = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .map(s -> s.getFreeText()).orElse("");
        String sceneBackground = buildSceneBackground(sceneId, background);
        String gameTime = currentGameTimeText(projectId);
        StringBuilder ctx = new StringBuilder();
        ctx.append("This is a scene-based world evolution, not an ordinary conversation, and it happens in a")
                .append(" specific scene or place. Everything you do happens on that stage and can be observed")
                .append(" by the other characters. Speak in the first person; describe actions in the third")
                .append(" person, possibly inline with dialogue, e.g. (she sets down the coffee cup).");
        if (!worldSetting.isBlank()) {
            ctx.append("\n\n[World setting]\n").append(worldSetting);
        }
        if (gameTime != null && !gameTime.isBlank()) {
            ctx.append("\n\n[Current game time] ").append(gameTime);
        }
        ctx.append("\n\n[Scene background]\n")
                .append(sceneBackground.isBlank() ? "(global evolution, no fixed scene)" : sceneBackground);
        // Scene-based evolution rework: inject today's world state (the director's source of truth;
        // blank means skip).
        if (worldFrameSummary != null && !worldFrameSummary.isBlank()) {
            ctx.append("\n\n[Today's world state]\n").append(worldFrameSummary);
        }
        messages.add(new AiChatRequest.ChatMessage("system", ctx.toString()));

        List<WorldEvolutionTurnView> history = worldEvolutionPort.evolutionTurns(evolutionId);
        int from = Math.max(0, history.size() - EVOLUTION_CONTEXT_WINDOW);
        // 记忆检索 query=最近剧情（tier 判定与 L2 语义检索的情境；无剧情回退场景背景，上限 300 字符——
        // 修复「演化注入空查询→tier 恒 LOW + L2 相关性=0」缺陷， 长跑实测）
        String memoryQuery = history.isEmpty() ? null : history.get(history.size() - 1).content();
        if (memoryQuery == null || memoryQuery.isBlank()) {
            memoryQuery = background;
        }
        if (memoryQuery != null && memoryQuery.length() > 300) {
            memoryQuery = memoryQuery.substring(0, 300);
        }
        String memory = agentMemoryService.promptContextOf(userId, projectId, characterId, memoryQuery, null);
        if (!memory.isBlank()) {
            messages.add(new AiChatRequest.ChatMessage("system", memory));
        }

        for (int i = from; i < history.size(); i++) {
            WorldEvolutionTurnView t = history.get(i);
            String name = t.characterId() == null ? "[" + typeLabel(t.type()) + "]" : charName(t.characterId());
            messages.add(new AiChatRequest.ChatMessage("system", name + ": " + t.content()));
        }

        String speaker = charName(characterId);
        String instruction = "It is now " + speaker + "'s turn. This beat is "
                + ("action".equals(beatType) ? "an action" : "dialogue") + ". "
                + ("action".equals(beatType)
                ? "Advance the story mainly through action or behaviour (stand up, walk to something, pick"
                        + " something up or put it down, look at someone, make a face), with a short line of"
                        + " dialogue if needed, described in the third person."
                : "Speak mainly in the first person, pick up the latest turn naturally and answer what the"
                        + " characters present just said or did, with an inline action beat in parentheses if"
                        + " it helps.")
                + " Using the scene background, the world setting and the recent story, react the way"
                + " someone actually in that scene would: interact, show feeling, stay self-consistent, and"
                + " do not repeat yourself mechanically. Never speak for another character, never retell"
                + " their lines, and never open with a [] or \"X said:\" label.";
        if (scheduleReason != null && !scheduleReason.isBlank()) {
            instruction = instruction + "\n(scheduling reason: " + scheduleReason + ")";
        }
        messages.add(new AiChatRequest.ChatMessage("system", instruction));
        // llama.cpp compatibility: merge adjacent system messages (history included) and turn the
        // trailing instruction into a user message, otherwise a run of consecutive system messages
        // yields an empty reply.
        return normalizeForLlm(messages);
    }

    /**
     * Character system prompt for an evolution beat: newest persona shards, or the generic identity
     * sentence when no profile exists.
     */
    private String resolveEvolutionCharacterSystemPrompt(Long characterId) {
        // The character-card system_prompt column is gone; render the profile shards for the single-chat
        // scene instead, with a generic identity sentence when no profile exists.
        String personaShards = personaService.renderShardsForScene(characterId, "dialog_system");
        return personaShards == null || personaShards.isBlank()
                ? "You are a character in this world. Stay in character and consistent with the world setting."
                : personaShards;
    }

    /**
     * 当前项目游戏时刻文本（供演化本拍上下文注入；时钟读取失败返回空串）。
     * <p>时间口径统一：取<b>引擎推进位置</b>（世界权威时间），不再按真实锚点 × 速率
     * 流动换算——后者与引擎位置是并行时间源，恢复基线后相差约 120 游戏日，Prompt 时间感会与
     * 玩家可见时钟/昼夜光照互相矛盾。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 游戏时刻文本（如「清晨 · 第 3 日」）
     */
    private String currentGameTimeText(Long projectId) {
        try {
            Long hour = worldClockService.currentGameHour(projectId);
            return hour == null ? "" : WorldTimeText.formatGameTime(hour);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 演化轮次消息（本拍落库； 收编自 WorldEvolutionService.addTurn）。
     *
     * @param evolutionId 演化会话 ID
     *
     * @param characterId 角色 ID（可空=系统消息）
     *
     * @param role 消息角色（assistant/system）
     *
     * @param type 消息类型（text/action/system）
     *
     * @param content 内容
     */
    private void addEvolutionTurn(Long evolutionId, Long characterId, String role, String type, String content) {
        worldEvolutionPort.appendEvolutionTurn(evolutionId, characterId, role, type, content);
    }

    /**
     * 推送 SSE 命名事件（连接断开时抛 RuntimeException 终止循环；演化流式使用）。
     */
    private void pushEvent(SseEmitter emitter, String name, Map<String, Object> data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (IOException | IllegalStateException e) {
            throw new RuntimeException("SSE 连接已断开", e);
        }
    }

    /**
     * 推送命名事件（经 {@link EvolutionStream}——连接由调用方持有，本层只序列化载荷）。
     *
     * <p>与 {@link #pushEvent(SseEmitter, String, Map)} 线上字节一致：Spring 把 Map 序列化成
     * JSON 文本后写出，这里只是把序列化从框架挪到本层（失败即视为连接不可写）。</p>
     *
     * @param stream 流式出口
     *
     * @param name 事件名
     *
     * @param data 载荷（序列化为 JSON）
     */
    private void pushEvolutionEvent(EvolutionStream stream, String name, Map<String, Object> data) {
        try {
            stream.pushEvent(name, objectMapper.writeValueAsString(data));
        } catch (RuntimeException e) {
            throw new RuntimeException("SSE 连接已断开", e);
        }
    }

    // ==================== crowd 渲染与成员（复用 RoleplayContextService） ====================

    /**
     * 解析成员的角色 system_prompt（成员类型化渲染； 复用 RoleplayContextService）。
     */
    public String resolveCharacterPrompt(Long projectId, String memberType, Long memberId) {
        return roleplayContextService.resolveCharacterPrompt(projectId, memberType, memberId);
    }

    /**
     * 确认普通型 NPC 已入会话（， 桥接）：校验会话内存在 member_type=common（历史 crowd）的该成员。
     *
     * @param conversationId 会话 ID
     *
     * @param crowdRef 统一角色引用（{@code npc:{id}}）
     *
     * @return true=成员在会话内且为普通型 NPC
     */
    public boolean ensureCrowdMember(Long conversationId, String crowdRef) {
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否普通型查 actor_profile.type；无 projectId 走 null=不做项目校验）
        if (conversationId == null || crowdRef == null || !com.holzyn.actor.shared.util.NpcRefs.TYPE_COMMON.equals(characterQueryPort.typeOfLenient(crowdRef))) {
            return false;
        }
        // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
        Long npcId = com.holzyn.actor.shared.util.NpcRefs.idOf(crowdRef);
        if (npcId == null) {
            return false; // 非法引用（保持原有 null → false 的处理）
        }
        try {
            // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值与 common 口径兼容）
            return conversationPort.activeMembersOf(conversationId).stream()
                    .anyMatch(m -> com.holzyn.actor.shared.util.NpcRefs.isCommonType(m.memberType())
                            && npcId.equals(m.characterId()));
        } catch (Exception e) {
            return false;
        }
    }

    // ==================== 私有辅助（单聊/群聊， 收编） ====================

    /**
 * System prompt for a one-to-one conversation: typed render of the first member.
     */
    private String resolveSystemPrompt(ConversationView conv) {
        List<ConversationMemberView> members = conversationPort.activeMembersOf(conv.id());
        if (members.isEmpty()) {
            return "You are a character in this world. Stay in character and consistent with the world"
                    + " setting.";
        }
        ConversationMemberView first = members.get(0);
        // Type literals go through NpcRefs.normalizeType (stored member_type is common).
        String type = com.holzyn.actor.shared.util.NpcRefs.normalizeType(first.memberType());
        return roleplayContextService.resolveCharacterPrompt(conv.projectId(), type, first.characterId());
    }

    /**
 * 解析会话成员对应的统一角色引用（统一单前缀 {@code npc:{id}}）。
     */
    private String memberRefOf(ConversationView conv, Long characterId) {
        return conversationPort.activeMembersOf(conv.id()).stream()
                .filter(m -> characterId != null && characterId.equals(m.characterId()))
                .findFirst()
                // ：npc:{id} 单前缀拼装统一走 NpcRefs.of（引用不再编码 special/crowd 类型）
                .map(m -> com.holzyn.actor.shared.util.NpcRefs.of(m.characterId()))
                .orElse(com.holzyn.actor.shared.util.NpcRefs.of(characterId));
    }

    // ==================== 状态模块 对话情绪评估挂钩 ====================

    /**
     * 单聊轮结束 → AI 情绪评估：评估说话角色情绪并写回（类型查 actor_profile.type）；
     * 冷却/人群门控/失败回退全部在 {@link NpcStateService#evaluateEmotion} 内，本方法仅 try 隔离。
     */
    private void maybeEmotionEvalFromDialog(ConversationView conv, Long characterId, Long userId) {
        if (conv == null || characterId == null) {
            return;
        }
        try {
            String context = emotionEvalContext(conversationPort.turnsOf(conv.id()));
            String ref = com.holzyn.actor.shared.util.NpcRefs.of(characterId);
            // ：npc:{id} 不再编码类型，此处按意图 B 处理（npc_type 存库值改查 actor_profile.type）
            String type = characterQueryPort.typeOf(conv.projectId(), ref);
            npcStateService.evaluateEmotion(conv.projectId(), ref, type,
                    "recent conversation", context, null, DIALOGUE_EMOTION_IMPORTANCE);
        } catch (Exception e) {
            log.debug("[Roleplay] 对话情绪评估挂钩失败（静默）: conv={} : {}", conv.id(), e.getMessage());
        }
    }

    /**
     * 群聊轮结束 → 各成员 AI 情绪评估：逐个成员评估（类型按 actor_profile.type，
     * 冷却在服务内——每人每游戏小时最多 1 次，未冷却成员零成本跳过）。
     */
    private void maybeEmotionEvalFromGroupRound(ConversationView conv, List<ConversationMemberView> members, Long userId) {
        if (conv == null || members == null || members.isEmpty()) {
            return;
        }
        try {
            String context = emotionEvalContext(conversationPort.turnsOf(conv.id()));
            for (ConversationMemberView member : members) {
                if (member.characterId() == null) {
                    continue;
                }
                String ref = memberRefOf(member);
                // ：类型值字面量改走 NpcRefs.normalizeType（member_type 既有值统一 common 口径，
                // 旧 "crowd".equals 分支在新世界会把 common 误判为 special）
                String type = com.holzyn.actor.shared.util.NpcRefs.normalizeType(member.memberType());
                npcStateService.evaluateEmotion(conv.projectId(), ref, type, "近期对话", context, null,
                    DIALOGUE_EMOTION_IMPORTANCE);
            }
        } catch (Exception e) {
            log.debug("[Roleplay] 群聊情绪评估挂钩失败（静默）: conv={} : {}", conv.id(), e.getMessage());
        }
    }

    /**
     * 情绪评估情境文本：最近 4 条消息「角色/对方：内容」紧凑拼接（每条 ≤200 字，供评估输入有界）。
     */
    private String emotionEvalContext(List<ConversationTurnView> history) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        int from = Math.max(0, history.size() - 4);
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < history.size(); i++) {
            ConversationTurnView m = history.get(i);
            String content = m.content() == null ? "" : m.content().trim();
            if (content.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            String roleLabel = "user".equals(m.role()) ? "Other" : "Character";
            sb.append(roleLabel).append(": ").append(capText(content, 200));
        }
        return sb.toString();
    }

    /**
     * 文本截断（上限字符；中文按字符计）。
     */
    private static String capText(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /**
 * 成员统一角色引用（统一单前缀 {@code npc:{id}}）。
     */
    private String memberRefOf(ConversationMemberView member) {
        // ：npc:{id} 单前缀拼装统一走 NpcRefs.of（引用不再编码 special/crowd 类型，旧 type 局部变量已删）
        return com.holzyn.actor.shared.util.NpcRefs.of(member.characterId());
    }

    // ==================== 社交意愿门控辅助（搭话瞬间/群聊每轮判定） ====================

    /**
     * 群聊批量门控执行：候选成员逐个 boolean 判定「此刻是否愿意接话」→ 不愿者沉默出局 +
     * 拒绝连锁（群聊拒绝无特定搭话对象 → 不做好感调整，仅记忆/情绪/沙盘）。
     *
     * @param conv 会话实体
     *
     * @param candidates 候选成员（已清醒过滤）
     *
     * @param gs 当前世界时刻（游戏秒）
     *
     * @return 愿意接话的成员（门控失败返回原列表=全员放行）
     */
    private List<ConversationMemberView> applyGroupSocialWillingness(ConversationView conv,
                                                                      List<ConversationMemberView> candidates,
                                                                      Long gs) {
        Map<String, com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery> items = new LinkedHashMap<>();
        for (ConversationMemberView m : candidates) {
            if (m.characterId() == null) {
                continue;
            }
            String ref = com.holzyn.actor.shared.util.NpcRefs.of(m.characterId());
            items.put(ref, new com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery(ref, m.characterId(),
                    memberName(m), buildGroupSocialStateText(conv, m, gs)));
        }
        if (items.isEmpty()) {
            return candidates;
        }
        List<com.holzyn.actor.shared.dto.decision.SocialWillingnessView> verdicts =
                socialWillingnessGate.evaluateSocialWillingnessBatch(conv.projectId(),
                        new ArrayList<>(items.values()));
        Map<String, Boolean> willing = new LinkedHashMap<>();
        for (com.holzyn.actor.shared.dto.decision.SocialWillingnessView v : verdicts) {
            if (v != null && v.key() != null) {
                willing.put(v.key(), v.willing());
            }
        }
        List<ConversationMemberView> out = new ArrayList<>();
        for (ConversationMemberView m : candidates) {
            if (m.characterId() == null) {
                out.add(m);
                continue;
            }
            String ref = com.holzyn.actor.shared.util.NpcRefs.of(m.characterId());
            Boolean w = willing.get(ref);
            if (w == null || w) {
                out.add(m);
                continue;
            }
            // 拒绝=沉默不接话（自然社交动态）；连锁（无特定搭话对象 → 好感跳过）
            log.info("[群聊][社交意愿] 成员沉默不接话：会话={} 角色={}", conv.id(), m.characterId());
            if (socialDenialService != null) {
                try {
                    socialDenialService.onDenial(conv.projectId(), ref,
                            com.holzyn.actor.shared.util.NpcRefs.normalizeType(m.memberType()),
                            null, null, null, gs);
                } catch (Exception e) {
                    log.debug("[群聊][社交意愿] 拒绝连锁失败（静默）: {}", e.getMessage());
                }
            }
        }
        return out;
    }

    /**
     * 单聊/被打招呼的情境文本（社交意愿门控输入）：角色此刻在做什么 + 地点 + 有人搭话。
     * 判据自包含，构造失败回退占位文本零阻断。
     */
    private String buildSingleSocialStateText(ConversationView conv, Long characterId,
                                              String charName, Long gs) {
        try {
            StringBuilder sb = new StringBuilder();
            if (characterId != null) {
                CharacterProfileView ch = characterQueryPort.profileOf(characterId);
                if (ch != null) {
                    sb.append(ch.name() == null || ch.name().isBlank() ? "this character" : ch.name());
                    String activity = ch.currentActivity();
                    sb.append(" is right now ").append(activity == null || activity.isBlank()
                            ? "busy with their own affairs" : activity.trim());
                    if (ch.location() != null && !ch.location().isBlank()) {
                        sb.append(", at ").append(ch.location().trim());
                    }
                    sb.append('.');
                }
            }
            sb.append(" Someone comes over to strike up a conversation.");
            return sb.toString();
        } catch (Exception e) {
            log.debug("[社交意愿] 单聊情境文本构造失败（占位，零阻断）: {}", e.getMessage());
            return charName == null
                    ? "(this character's situation is unknown)"
                    : charName + " is busy with their own affairs. Someone comes over to strike up a"
                            + " conversation.";
        }
    }

    /**
     * 群聊情境文本（批量门控输入）：角色此刻在做什么 + 地点 + 有人说话。
     */
    private String buildGroupSocialStateText(ConversationView conv, ConversationMemberView m, Long gs) {
        try {
            StringBuilder sb = new StringBuilder();
            String name = memberName(m);
            sb.append(name == null || name.isBlank() ? "this character" : name);
            if (m.characterId() != null) {
                CharacterProfileView ch = characterQueryPort.profileOf(m.characterId());
                if (ch != null) {
                    String activity = ch.currentActivity();
                    sb.append(" is right now ").append(activity == null || activity.isBlank()
                            ? "busy with their own affairs" : activity.trim());
                    if (ch.location() != null && !ch.location().isBlank()) {
                        sb.append(", at ").append(ch.location().trim());
                    }
                }
            }
            sb.append(". Several people are talking nearby; ask whether this character wants to join in.");
            return sb.toString();
        } catch (Exception e) {
            log.debug("[社交意愿] 群聊情境文本构造失败（占位，零阻断）: {}", e.getMessage());
            return "This character is busy with their own affairs. Several people are talking nearby;"
                    + " ask whether this character wants to join in.";
        }
    }

    /**
     * In-world refusal clause that follows the character name inside the parenthesised beat.
     *
     * <p>The engine used to hand {@code "busy and cannot answer"} to the renderer, so a refused
     * player read an English internal token in the message body (and the same token went into the
     * denial chain's memory). The clause now names what the character is busy with, and the shape
     * is keyed on the character so one character stays recognisable while different characters do
     * not all refuse with the same sentence.</p>
     *
     * @param characterId the refusing character (null falls back to a generic clause)
     * @return Chinese clause without the surrounding parentheses
     */
    private String denialReasonOf(Long characterId) {
        String activity = "";
        try {
            CharacterProfileView ch = characterId == null ? null : characterQueryPort.profileOf(characterId);
            activity = ch == null || ch.currentActivity() == null ? "" : ch.currentActivity().trim();
        } catch (Exception e) {
            log.debug("[对话][社交意愿] 当前活动读取失败（改用通用措辞）: {}", e.getMessage());
        }
        activity = refusalActivity(activity);
        boolean second = characterId != null && Math.floorMod(characterId.intValue(), 2) == 0;
        if (activity.isEmpty()) {
            return second ? "没抬头，只嗯了一声" : "正忙着自个儿的事，没应声";
        }
        return second
                ? "没顾上抬头，手头是「" + activity + "」"
                : "正忙着，手头是「" + activity + "」，没应声";
    }

    /** Cuts a refusal clause's activity to one short phrase, dropping trailing punctuation. */
    private static String refusalActivity(String activity) {
        if (activity == null) {
            return "";
        }
        String text = activity.trim().replaceAll("[。！？；，、\\s]+$", "");
        return text.length() > 24 ? text.substring(0, 24) : text;
    }

    /** 角色类型（npc:{id} 不再编码类型，情绪评估/连锁需要行内 type；未知返回 null）。 */
    private String npcTypeOf(Long characterId) {
        if (characterId == null) {
            return null;
        }
        return characterQueryPort.profileOf(characterId) == null ? null : characterQueryPort.profileOf(characterId).type();
    }

    /**
     * 群聊一轮后的关系好感挂钩：参与 NPC 两两双向增减好感。
     * <p>启发式：NPC 共同参与一轮群聊互动让彼此更亲近，
     * 每对 +{@code dialog-delta}（默认 1）；单聊/双人中玩家为对话主体方（非角色）不建模；
     * 失败仅告警不阻断对话主流程（关系演化为旁路增强）。</p>
     *
     * @param conv 会话实体
     *
     * @param members 群聊成员（NPC：special/crowd）
     */
    private void applyGroupChatRelationDeltas(ConversationView conv, List<ConversationMemberView> members) {
        if (!relationsEnabled || relationDynamicsService == null || conv.projectId() == null
                || members == null || members.size() < 2) {
            return;
        }
        try {
            List<String> refs = members.stream()
                    .map(this::memberRefOf)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            for (int i = 0; i < refs.size(); i++) {
                for (int j = i + 1; j < refs.size(); j++) {
                    relationDynamicsService.applyDialogPairDelta(
                            conv.projectId(), refs.get(i), refs.get(j), dialogDelta, "群聊互动");
                }
            }
        } catch (Exception e) {
            log.warn("[Roleplay] 群聊关系好感挂钩失败: conv={} : {}", conv.id(), e.getMessage());
        }
    }

    /**
     * 组装【当前对话场景】system 消息（所在地 + 世界时间随时钟刷新，）。
     */
    private String resolveSceneMessage(ConversationView conv) {
        String location = conv.location();
        String time = worldClockService.gameTimeTextOf(conv.projectId(),
                worldClockService.currentGameHour(conv.projectId()));
        boolean hasLocation = location != null && !location.isBlank();
        boolean hasTime = time != null && !time.isBlank();
        if (!hasLocation && !hasTime) {
            return null;
        }
        String locText = hasLocation ? location
                : "talking over a phone or messaging app (remote call or text, not face to face)";
        String timeText = hasTime ? time : "unspecified";
        return "[Current scene] This conversation takes place at: " + locText
                + "; at this world time: " + timeText
                + ". Play strictly inside that scene and time: in a face-to-face scene, describe the"
                + " surroundings, light, sounds and who is present naturally; over remote channels"
                + " (phone, text, voice call), convey the texture and distance of the medium. Never"
                + " describe a picture that is not part of the scene.";
    }

    /**
 * 解析群聊成员的对话系统 Prompt（成员类型化）。
     */
    private String resolveCharacterSystemPrompt(ConversationView conv, ConversationMemberView member) {
        // ：类型值字面量统一走 NpcRefs.normalizeType（member_type 既有值以 common 为准）
        String type = com.holzyn.actor.shared.util.NpcRefs.normalizeType(member.memberType());
        long gameDay = 0L;
        try {
            Long gs = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(conv.projectId());
            if (gs != null) {
                gameDay = Math.floorDiv(gs, 86400L);
            }
        } catch (Exception e) {
            gameDay = 0L;
        }
        List<ConversationTurnView> scene = GroupChatContext.currentEpisode(
                conversationPort.turnsOf(conv.id()));
        return roleplayContextService.resolveCharacterPrompt(conv.projectId(), type,
                member.characterId(), gameDay, scene);
    }

    /**
 * 成员显示名：member_name 快照优先，否则双查（先特殊角色表再普通 NPC 表）。
     */
    private String memberName(ConversationMemberView member) {
        if (member.memberName() != null && !member.memberName().isBlank()) {
            return member.memberName();
        }
        return characterName(member.characterId());
    }

    /**
 * 消息归属角色名：按会话成员类型解析名字（双查兜底）。
     */
    private String memberNameOf(Long memberId, ConversationView conv) {
        if (memberId == null) {
            return null;
        }
        // ：类型值字面量比较统一走 NpcRefs.isCommonType（member_type 既有值以 common 为准）
        boolean common = conversationPort.activeMembersOf(conv.id()).stream()
                .filter(m -> memberId.equals(m.characterId()))
                .findFirst()
                .map(m -> com.holzyn.actor.shared.util.NpcRefs.isCommonType(m.memberType()))
                .orElse(false);
        if (common) {
            return characterQueryPort.nameOf(memberId);
        }
        return characterQueryPort.nameOf(memberId);
    }

    /**
     * 角色名（双查：先特殊角色表再普通 NPC 表）。
     */
    private String characterName(Long memberId) {
        if (memberId == null) {
            return null;
        }
        CharacterProfileView ch = characterQueryPort.profileOf(memberId);
        if (ch != null) {
            return ch.name();
        }
        return characterQueryPort.nameOf(memberId);
    }

    /**
     * SSE token 事件推送（带角色 ID）。
     */
    private void sendToken(SseEmitter emitter, String delta, Long characterId) {
        try {
            emitter.send(SseEmitter.event().name("token").data(Map.of("delta", delta, "characterId", characterId)));
        } catch (IOException | IllegalStateException e) {
            throw new RuntimeException("SSE 连接已断开", e);
        }
    }

    /**
     * token 事件推送（经 {@link EventSink}——玩家流式 / 无玩家围观广播）。
     */
    private void sendTokenSink(EventSink sink, String delta, Long characterId) {
        if (!sink.send(com.holzyn.actor.support.sse.SseLifecycle.EVENT_TOKEN,
                Map.of("delta", delta, "characterId", characterId))) {
            throw new RuntimeException("SSE 连接已断开");
        }
    }

    /**
     * 无玩家轮 AI 预算门控——有预算窗口（引擎 tick 或自开窗口）时 tryConsume 扣减，
     * 用尽返回 false；无窗口（玩家触发/独立异步无预算语义）不门控返回 true。
     *
     * @param projectId 项目 ID
     *
     * @return true=可调用 AI（或无需门控）；false=预算用尽
     */
    private boolean tryConsumeAiBudget(Long projectId) {
        if (budgetGuard == null || projectId == null) {
            return true;
        }
        // 长跑 修复：异步剧集预算窗口优先（BudgetGuard 独立命名空间，与引擎 tick
        // 预算完全隔离——异步剧集并发推进时不消耗/不覆盖引擎预算，引擎 AI 决策不被饿死）
        if (budgetGuard.hasEpisodeWindow(projectId)) {
            return budgetGuard.tryConsumeEpisode(projectId);
        }
        if (budgetGuard.budgetTotal(projectId) < 0) {
            // 无窗口：不门控（玩家触发群聊 / 独立上下文自行管理预算）
            return true;
        }
        return budgetGuard.tryConsume(projectId);
    }

    /**
     * SSE error 事件推送并结束流。
     */
    private void sendError(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().name("error").data(Map.of("message", message)));
        } catch (Exception ignored) {
            // 前端已断开时忽略推送失败
        }
        emitter.complete();
    }

    /**
     * 剥离模型误输出的「角色名：」前缀（角色名掺杂防护，最多剥 3 层）。
     */
    private String stripSpeakerPrefix(String text, Set<String> names) {
        if (text == null || names == null || names.isEmpty()) {
            return text;
        }
        String s = text;
        for (int i = 0; i < 3; i++) {
            String before = s;
            for (String name : names) {
                if (s.startsWith(name)) {
                    String after = s.substring(name.length());
                    if (after.startsWith("：") || after.startsWith(":")) {
                        s = after.substring(1).trim();
                        break;
                    }
                }
            }
            if (before.equals(s)) {
                break;
            }
        }
        return s;
    }

    // ==================== 私有辅助（演化， 收编 WorldEvolutionService） ====================

    /** Persona summary drawn from the character card; the profile detail is the fallback. */
    private String personaSummary(Long characterId) {
        CharacterProfileView ch = characterQueryPort.profileOf(characterId);
        if (ch == null) return "";
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("Title: ").append(personaService.textOf(characterId, "untitled", "dims", "identity", "identity_title"))
                    .append("; social class: ").append(personaService.textOf(characterId, "unknown", "dims", "identity", "social_class"));
            sb.append("\nTraits: ").append(String.join(", ", personaService.textsOf(characterId, "dims", "personality", "traits_summary")));
            sb.append("\nGoals: ").append(String.join(", ", personaService.textsOf(characterId, "dims", "values", "life_goals")));
            sb.append("\nSpeech style: ").append(personaService.textOf(characterId, "natural", "dims", "voice", "register"));
            return sb.toString();
        } catch (Exception e) {
            // Ignore and fall back to the profile detail.
        }
        return "Profile: " + (ch.detail() == null ? "" : ch.detail());
    }

    /**
     * Compose the scene background: the evolution scene plus the evolution's own background.
     */
    private String buildSceneBackground(Long sceneId, String background) {
        StringBuilder sb = new StringBuilder();
        if (sceneId != null) {
            WorldSceneView s = worldEvolutionPort.scene(sceneId);
            if (s != null) {
                sb.append("Place: ").append(s.name());
                if (s.description() != null) sb.append(" (").append(s.description()).append(")");
                if (s.background() != null) sb.append("\nScene background: ").append(s.background());
            }
        } else {
            sb.append("A global (world-wide) evolution with no fixed place.");
        }
        if (background != null && !background.isBlank()) {
            sb.append("\nScene premise: ").append(background);
        }
        return sb.toString();
    }

    /**
     * Character name, with a placeholder when the id is missing.
     */
    private String charName(Long characterId) {
        if (characterId == null) return "system";
        return (characterQueryPort.nameOf(characterId) == null
                ? "character " + characterId : characterQueryPort.nameOf(characterId));
    }

    /**
     * 阶段护栏：INFANT（婴儿）阶段无语言输出能力，对话/群聊被 stage_compliance 硬阻断时，
     * 由本方法返回程序化婴儿回应文本（零 AI 调用，与决策层 continue 兜底同口径）。
     * 回应池按「发声 / 需求 / 情绪」三类轮换，保证同一角色连续多次回应不重复。
     *
     * <p><b>为什么不再按 {@code nanoTime} 随机</b>：随机取池在 10 条里必然撞车（实测群聊里
     * 同一婴儿把同一句说了两次，正是 D5「同角色复读」的残留来源之一）。改按「该角色在本会话
     * 已发过几条」取序号，等价于确定性轮换：连着发言必不重复，回看历史也解释得清。</p>
     *
     * @param charName 角色名（可空）
     *
     * @param spokenCount 该角色在本会话已发过的条数（&lt;0 表示未知，回退时间取模）
     *
     * @return 程序化回应文本
     */
    private String infantReply(String charName, int spokenCount) {
        List<String> pool = List.of(
                "咿咿呀呀……",
                "（挥舞小手）啊啊——",
                "呜呜……要抱抱……",
                "（咯咯笑起来）呀呀！",
                "（伸出小手够向对方）啊、啊……",
                "哇——（哭了起来，小脸皱成一团）",
                "（抓着玩具摇晃，咿呀自语）哒哒……",
                "（好奇地盯着对方，咧嘴露出刚冒的乳牙）咿——",
                "（困倦地揉眼睛，发出含糊的哼唧）嗯嗯……",
                "（被逗得手舞足蹈）啊啊啊！"
        );
        int ordinal = spokenCount >= 0 ? spokenCount
                : (int) Math.floorMod(System.nanoTime() / 1_000_000L, (long) pool.size());
        String text = pool.get(Math.floorMod(ordinal, pool.size()));
        return "【" + (charName == null ? "婴儿" : charName) + "】" + text;
    }

    /** 某角色在本会话已发出的条数（非空内容；供程序化回应轮换与复读判定用）。 */
    private int spokenTurns(Long conversationId, Long characterId) {
        if (conversationId == null || characterId == null) {
            return 0;
        }
        int n = 0;
        for (ConversationTurnView t : conversationPort.turnsOf(conversationId)) {
            if (t != null && characterId.equals(t.characterId()) && "assistant".equals(t.role())
                    && t.content() != null && !t.content().isBlank()) {
                n++;
            }
        }
        return n;
    }

    /**
     * Type label used in prompt history lines.
     */
    private String typeLabel(String type) {
        return switch (type == null ? "" : type) {
            case "action" -> "action";
            case "system" -> "system";
            case "event" -> "event";
            default -> "dialogue";
        };
    }

    /**
     * 会话里是否还有别的在场成员（只有一个人时，「连说两句」是唯一选项，不该拦）。
     *
     * @param conv 会话
     *
     * @return true=成员数 ≥2
     */
    private boolean hasOtherMembers(ConversationView conv) {
        try {
            return conv != null && conv.id() != null
                    && conversationPort.activeMembersOf(conv.id()).size() > 1;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 会话里上一条有内容的发言是否出自同一角色（连选判据）。
     *
     * <p>读的是<b>已落库的历史</b>而不是本轮内存状态：模型/通道把同一角色写了两条时，
     * 第一条已经落库，只有回读历史才看得见。</p>
     *
     * @param conversationId 会话 ID
     *
     * @param characterId    本轮发言角色
     *
     * @return true=上一位发言者就是自己
     */
    private boolean isConsecutiveSameSpeaker(Long conversationId, Long characterId) {
        if (conversationId == null || characterId == null) {
            return false;
        }
        try {
            java.util.List<ConversationTurnView> history = conversationPort.turnsOf(conversationId);
            for (int i = history.size() - 1; i >= 0; i--) {
                ConversationTurnView turn = history.get(i);
                if (turn == null || turn.content() == null || turn.content().isBlank()) {
                    continue;
                }
                return characterId.equals(turn.characterId());
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

    /**
     * 群聊复读判定：该角色在同一会话里是否已经说过同一句话（或近乎同一句）。
     *
     * <p><b>为什么在写库前拦</b>：群聊逐角色调用是「谁愿意接话谁上」，模型在缺少新信息时
     * 会把自己上一轮的开场白原样再输出一遍——实跑里一个人连着 5 次一字不差，对面根本接不上，
     * 整场戏变成卡带。判据取「同角色最近 60 条」的归一化文本：完全相同或双字组 Dice ≥ 0.9
     * 即视为复读；<b>换一种说法把同一件事再说一遍</b>（Dice ≥ {@code SEMANTIC_REPEAT_DICE}
     * 且没有引入旧句之外的字词）同样算复读——逐字清零之后残留的就是这一种。命中后按「本轮没接话」
     * 处理，发言权自然轮给下一个成员。</p>
     *
     * <p><b>为什么窗口从 24 提到 60 且不计空行</b>：24 条在同角色交替发言里只覆盖八到十句，
     * 一次七人局里同一角色的两次发言很容易相隔 30 条以上（实测残留 1 例 ×2 次正是这样漏掉的）；
     * 而空内容（占位行/失败行）过去会占掉窗口名额，等于把有效历史压短。</p>
     *
     * @param conversationId 会话 ID
     *
     * @param characterId 发言角色 ID
     *
     * @param content 本轮生成内容
     *
     * @return true=复读（应跳过本轮发言）
     */
    private boolean isRepeatedLine(Long conversationId, Long characterId, String content) {
        if (conversationId == null || characterId == null || content == null || content.isBlank()) {
            return false;
        }
        String norm = normalizeLine(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(content));
        if (norm.length() < 4) {
            return false;
        }
        java.util.List<ConversationTurnView> history = conversationPort.turnsOf(conversationId);
        int checked = 0;
        for (int i = history.size() - 1; i >= 0 && checked < 60; i--) {
            ConversationTurnView turn = history.get(i);
            if (turn == null || !characterId.equals(turn.characterId()) || turn.content() == null
                    || turn.content().isBlank()) {
                continue;
            }
            String prev = normalizeLine(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(turn.content()));
            if (prev.length() < 4) {
                continue;
            }
            checked++;
            if (prev.equals(norm) || bigramDice(prev, norm) >= 0.9) {
                return true;
            }
            // 近义复读：字面没有逐字相同，但「换了一种说法把同一件事再说一遍」——
            // 新句几乎不含旧句之外的字词，等于这一轮没给对面任何新信息。
            if (norm.length() >= SEMANTIC_REPEAT_MIN_LEN
                    && bigramDice(prev, norm) >= SEMANTIC_REPEAT_DICE
                    && coverageOf(norm, prev) >= SEMANTIC_REPEAT_CONTAINMENT) {
                return true;
            }
        }
        return false;
    }

    /**
     * 覆盖率：{@code probe} 用到的字符有多少比例也出现在 {@code base} 里（按字符集去重）。
     *
     * <p>判「这句有没有说出新东西」用：中文没有词形变化，一套字几乎能复述同一件事，
     * 所以「新句的字基本都在旧句出现过」是比字面相似度更稳的复读信号。</p>
     *
     * @param probe 待判定的新句（归一化后）
     *
     * @param base 已说过的话（归一化后）
     *
     * @return 覆盖率（0~1；任一为空返回 0）
     */
    public static double coverageOf(String probe, String base) {
        java.util.Set<Character> probeChars = contentChars(probe);
        if (probeChars.isEmpty()) {
            return 0d;
        }
        java.util.Set<Character> baseChars = contentChars(base);
        if (baseChars.isEmpty()) {
            return 0d;
        }
        int hit = 0;
        for (char c : probeChars) {
            if (baseChars.contains(c)) {
                hit++;
            }
        }
        return (double) hit / probeChars.size();
    }

    /**
     * 取一句话里的「实字」（汉字 + 字母数字），丢掉标点与空白。
     *
     * <p>标点不算信息：两句话都以「，」分隔时，若把标点算进覆盖率，同一件事的复述会被抬高、
     * 任意两句又被压低，判据就失去意义。</p>
     *
     * @param text 文本（可空）
     *
     * @return 去重后的字符集（空集表示没有实字）
     */
    private static java.util.Set<Character> contentChars(String text) {
        java.util.Set<Character> out = new java.util.LinkedHashSet<>();
        if (text == null) {
            return out;
        }
        for (char c : text.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * 跨角色整句搬运判定：本轮内容与最近其他角色的发言重复 → 视为搬运。
     *
     * <p>与 {@link #isRepeatedLine} 的分工：那个防「同一个人把同一句再说一遍」，这个防
     * 「换个人把同一句再说一遍」。两档判据：</p>
     * <ol>
     *   <li><b>逐字搬运</b>：连续重合 ≥ {@code MIN_SHARED_FRAGMENT} 字（{@code TextEcho}）；</li>
     *   <li><b>改写搬运</b>：整句双字组 Dice ≥ {@code CROSS_SPEAKER_ECHO_DICE}——同一条消息
     *       换个人名、改两个称呼，连续重合掉到十来个字，但整句仍是同一句话。</li>
     * </ol>
     *
     * @param conversationId 会话 ID
     *
     * @param characterId 当前发言角色 ID（其本人的历史不参与比对）
     *
     * @param content 本轮生成内容
     *
     * @return true=与他人台词重复（应跳过本轮发言）
     */
    private boolean isRepeatedAcrossSpeakers(Long conversationId, Long characterId, String content) {
        if (conversationId == null || content == null || content.isBlank()) {
            return false;
        }
        String norm = normalizeLine(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(content));
        if (norm.length() < MIN_SHARED_FRAGMENT) {
            return false;
        }
        java.util.List<ConversationTurnView> history = conversationPort.turnsOf(conversationId);
        int checked = 0;
        java.util.List<String> others = new java.util.ArrayList<>();
        double bestEcho = 0d;
        for (int i = history.size() - 1; i >= 0 && checked < CROSS_SPEAKER_WINDOW; i--) {
            ConversationTurnView turn = history.get(i);
            if (turn == null || !"assistant".equals(turn.role()) || !"done".equals(turn.status())
                    || turn.content() == null || turn.content().isBlank()) {
                continue;
            }
            if (characterId != null && characterId.equals(turn.characterId())) {
                continue;
            }
            String prev = normalizeLine(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(turn.content()));
            if (prev.length() < MIN_SHARED_FRAGMENT) {
                continue;
            }
            checked++;
            others.add(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(turn.content()));
            // 整句相似度：抓「换个人把同一句改几个字再说一遍」（逐字重合判据漏掉的那一档）
            if (norm.length() >= CROSS_SPEAKER_ECHO_MIN_LEN && prev.length() >= CROSS_SPEAKER_ECHO_MIN_LEN) {
                bestEcho = Math.max(bestEcho, bigramDice(prev, norm));
            }
        }
        // V1.3 修 D13：判据从「整句互相包含」改为「连续重合 ≥12 字」——实测搬运常顺手改称呼
        // （「你给我捎句话」→「给大牛捎句话」），整句包含判据会漏，而 12 字连续相同已不可能是巧合。
        if (com.holzyn.actor.shared.util.TextEcho
                .echoesAny(com.holzyn.actor.shared.util.DialogueFormat.speechOnly(content), others, MIN_SHARED_FRAGMENT)) {
            return true;
        }
        // 改写搬运：连续重合不足 12 字，但整句相似度已经高到不像两个人在说话
        if (bestEcho >= CROSS_SPEAKER_ECHO_DICE) {
            log.info("[群聊] 本轮与他人台词整句高度相似（Dice={}），按搬运处理：会话={}",
                    String.format(java.util.Locale.ROOT, "%.2f", bestEcho), conversationId);
            return true;
        }
        return false;
    }

    /**
     * 单句大意（≤18 字）：去掉段首动作括号，取第一个分句。
     *
     * <p>V1.3 修 D13：给模型的「对家刚说了什么」只给这个，不给原话。</p>
     *
     * @param text 原台词（可空）
     *
     * @return 大意（空串=无内容）
     */
    private static String gistOf(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String t = text.trim()
                .replaceAll("^（[^）]{0,30}）", "")
                .replaceAll("^[(][^)]{0,30}[)]", "")
                .trim();
        int cut = -1;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if ("，。；！？,.!?;".indexOf(c) >= 0) {
                cut = i;
                break;
            }
        }
        if (cut > 0) {
            t = t.substring(0, cut);
        }
        if (t.length() > 18) {
            t = t.substring(0, 18) + "…";
        }
        return t;
    }

    /** 复读比对用的归一化：去掉空白与标点，只留文字与数字（避免标点差异绕过判重）。 */
    private static String normalizeLine(String text) {        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    /** 双字组 Dice 系数（0~1；1=完全相同）。 */
    private static double bigramDice(String a, String b) {
        if (a.equals(b)) {
            return 1.0;
        }
        if (a.length() < 2 || b.length() < 2) {
            return 0.0;
        }
        java.util.Map<String, Integer> grams = new java.util.HashMap<>();
        for (int i = 0; i < a.length() - 1; i++) {
            grams.merge(a.substring(i, i + 2), 1, Integer::sum);
        }
        int hit = 0;
        for (int i = 0; i < b.length() - 1; i++) {
            String g = b.substring(i, i + 2);
            Integer left = grams.get(g);
            if (left != null && left > 0) {
                hit++;
                grams.put(g, left - 1);
            }
        }
        return (2.0 * hit) / ((a.length() - 1) + (b.length() - 1));
    }

    /**
     * 字符串截断（null 安全，用于日志输出）。
     */
    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    /**
     * 生成失败的用户友好提示。
     */
    private String friendlyError(Exception e) {
        if (e instanceof BizException be) {
            return be.getMessage();
        }
        if (e instanceof com.holzyn.actor.shared.error.AiCallException ae) {
            return ae.getMessage();
        }
        return "对话生成失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
    }
}
