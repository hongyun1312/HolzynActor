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

package com.holzyn.actor.domain.agent.thinking;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.ActionTexts;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.NarrativeTexts;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.domain.agent.runtime.DecisionSource;
import com.holzyn.actor.domain.agent.runtime.DecisionSources;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.agent.thinking.service.PlanningService;

/**
 * 思考组件（阶段 C，domain/agent/thinking）——决策收编 {@code ActionEngine.generateDecision}。
 * <p>定位：把 Perception+Memory 的输入转化为
 * <b>有方向、可连贯的行动/对话</b>—— 收编单步决策（复用 ActionEngine 决策 Schema/重试/程序化兜底，
 * 行为不变），输入侧由调用方提供情境；brainProfile 作为<b>权威配置源</b>门控认知深度
 * （{@code brain_level=programmatic} 直接程序化决策 0 AI 成本；full/light 走 AI 决策链 + 程序化兜底）。</p>
 * <p>收编内容（原 {@code ActionEngine.generateDecision/buildPersonaSummary/firstBehavior/
 * AI（action_gen 模板 + action_decision Schema 校验 + 重试≤2）+ 程序化兜底；
 * 感知环节 recordStep（step_type=perception）与重试 attempt 分次 trace 一并迁入（决策链路）。</p>
 * <p>目标/计划/反思 与决策接 RAG 留阶段 D；planning/reflection 组件开关当前仅声明不消费。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DecisionService {

    /** 行动决策 JSON Schema 允许的 type 枚举（与旧 ActionEngine 一致，原样迁入） */
    private static final List<String> ACTION_TYPES = List.of(
            "move", "interact", "speak", "trade", "fight", "flee", "help", "schedule", "rest", "custom");

    /** 行动生成最大输出 token */
    private static final int ACTION_MAX_TOKENS = 512;

    /** 生成失败最大重试次数 */
    private static final int MAX_RETRY = 2;

    /** 字段最大长度（角色状态持久化） */
    private static final int FIELD_MAX = 255;

    /** D12 决策情境快照默认上限（字） */
    private static final int SNAPSHOT_MAX_CHARS_DEFAULT = 4_000;

    /** D12 快照下限（再小就看不到追加段） */
    private static final int SNAPSHOT_MAX_CHARS_MIN = 1_000;

    /** D12 快照上限（再大就接近整条 prompt，失去「只存可变段」的意义） */
    private static final int SNAPSHOT_MAX_CHARS_MAX = 20_000;

    @org.springframework.beans.factory.annotation.Autowired

    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private final AiGateway aiChatGateway;
    private final PromptScenePort promptService;
    private final UsageMeter usageLogService;
    private final PerceptionService perceptionService;
    private final WorldClockReadPort worldClockService;
    private final BrainProfileService brainProfileService;

    /**
 * 世界事实查询（A33）：AI 决策前把当时 stateVersion 写入 trace，保证 {@code actor_ai_call_log} 能复现“这条决策看到的是哪个世界版本”。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldFactPort worldFactQuery;

    /**
     * 世界视图端口（P3）：决策 trace 里「这条决策看到的是哪一版世界」的版本来源。
     *
     * <p>正常路径下版本由感知组装时暂存（{@code PerceptionService} → {@code AgentCallContext}）；
     * 本端口只做兜底——某些决策路径（刺激即时触发、外部传入情境）不组装感知，此时用决策自己的
     * 游戏秒定义版本。它和同一行的 {@code stateVersion} 用的是同一个 gs，两者可对账。</p>
     *
     * <p>setter 注入保持构造器不变（本类构造点 30+，AGENTS §8.1.2）；{@code null}=未装配跳过。</p>
     */
    private com.holzyn.actor.shared.port.world.WorldViewPort worldViewPort;

    /**
     * 注入世界视图端口（P3 兜底路径）。
     *
     * @param worldViewPort 世界视图端口（可空）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWorldViewPort(com.holzyn.actor.shared.port.world.WorldViewPort worldViewPort) {
        this.worldViewPort = worldViewPort;
    }

    /**
     * 世界事实待处理信号（阶段门控/空间快判让路 + 决策输入版本留证）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldFactPort worldFactDecisionSignal;
    private final ObjectMapper objectMapper;

    /** 沙盘状态端口（S2 npc:thought T1 决策源：AI 决策产物写入想法气泡；字段注入保持构造器不变） */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.SandboxStatePort sandboxStateService;

    /**
     * ToM 推断深度注入开关（realtime-decision.coordination.tom-inject-enabled；
     * 主决策 action_gen 的 {{tom_section}} 填充；字段注入保持构造器不变）
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.realtime-decision.coordination.tom-inject-enabled:true}")
    private boolean tomInjectEnabled = true;

    /**
     * 决策情境快照开关（D12 取证面，默认开）：每次 AI 深思把真正喂给 {@code action_gen} 的情境
     * 落一行 trace（`step_type='prompt_snapshot'`），线上据此复核「段2D/2E/2F/近期行动/卡住目标」
     * 是否真的进了提示词。关掉只影响取证，不影响决策本身。
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.thinking.decision-prompt-snapshot:true}")
    private boolean decisionPromptSnapshotEnabled = true;

    /** 决策情境快照最大字数（默认 4000；越界夹到 1000~20000，防止单行撑爆日志表）。 */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.thinking.decision-prompt-snapshot-max-chars:4000}")
    private int decisionPromptSnapshotMaxChars = 4000;

    /** 前瞻推演服务（决策解析成功后记录 actor_foresight_record；null=未装配跳过） */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.agent.runtime.ForesightService foresightService;

    /** Prompt 工程指标（决策契约格式合规率埋点；字段注入保持构造器不变） */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.agent.prompt.PromptMetricsService promptMetrics;

    /** 此刻可发生空间（决策前空间保障 + 决策后空间内行动记录；：改走契约 GrowthSpacePort） */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.GrowthSpacePort growthSpacePort;

    /**
     * 成长合规（三条护栏 stage_compliance/space_compliance/developmental_knowledge_bound；
 * 决策解析后校验，blocked → 程序化 continue 兜底；：改走契约 GrowthCompliancePort）
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.GrowthCompliancePort compliancePort;

    /**
 * 判定层契约（空间候选判定的端口面——原来把 {@code DecisionGate} 直接交给 growth 的 编排工具，等于让两个模块共享同一个实现类）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.decision.DecisionGatePort decisionGatePort;

    /**
 * 空间候选判定端口（整条候选链——空间文档/候选池/前置条件/距离标注/判定—— 收敛到 {@code SpaceDecisionPort.pickSpace}）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.agent.SpaceDecisionPort spaceDecisionPort;

    /**
     * 状态行（precondition 程序化判定用需求值）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStateService;

    /**
     * 角色主表（precondition 在场者/全村名单程序化判定用）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.CharacterQueryPort characterRepository;

    /**
     * 统一环境服务（天气 precondition 程序化判定用）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldPerceptionPort worldPerceptionPort;

    /**
     * 生理需求→行动决策耦合服务（生理需求耦合轮：危险区程序化强制前置检查 + 低值区生理候选注入 + 轻行动抑制配比）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.character.PhysioPort physioNeedService;

    /**
     * BrainStrategy 可插拔决策策略路由器（P2-3：决策管线显式化为有序策略链——
     * 特殊链=危险强制→空间选择→AI 深思→程序化兜底，链式责任首中即胜、命中写 trace；
     * 字段注入保持构造器不变，null=未装配[单测]走既有内联管线，行为与 P2-3 前一致）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.agent.brain.strategy.BrainStrategyRouter brainStrategyRouter;

    /**
     * 主动记忆检索（ProactAgent「Ask Only When Needed」，P1 ②-1）：决策全局自问环节——
     * AI 按情境判定是否需要主动想起/查证，需要时定向检索三源（角色记忆+世界大事记+知识卡）
     * 组装【主动想起】段，经 {@link AiCallContext} holder 传递给决策路径（AI 深思
     * {{proactive_memory}} 占位符 / 决策模型 快判情境文本）；programmatic 档 0 AI 除外；
     * fail-open 零阻断；字段注入保持构造器不变，null=未装配[单测]跳过自问）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private com.holzyn.actor.domain.agent.memory.ProactiveRetrievalService proactiveRetrievalService;

    /**
     * 潜在世界预测注入（P1 ③-2）：角色「脑内预演世界走向」——程序化趋势摘要（历史快照环比） + AI 预测【未来一天世界走向】段（缓存至下一游戏日）；AI 深思经 action_gen
     * {{world_outlook}} 占位符（8 参重载）/ 决策模型 快判情境文本首部（仅程序化趋势摘要，零 AI） 注入；fail-open 零阻断。
     */
    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private com.holzyn.actor.shared.port.world.WorldPerceptionPort worldOutlookService;

    /**
 * 世界地图只读门面（§4.5 ③ 决策情境路程远近/距离加权：空间候选带目标地点时附 「近/中/远 + 路程口语」，决策可据此权衡远近）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.SpatialQueryPort worldMapQueryService;

    /**
 * 沙盘状态读口（类型改为 {@code MapQueryPort}（P11），字段名沿用 legacy； 决策情境路程远近用当前坐标）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.MapQueryPort sandboxStateRepository;

    /**
     * 统一 AI 上下文注入器（批3 决策与感知：action_gen 情境缺【Current state】段时，前置
     * 段2D 当前世界动态 + 段2E 当前状态——STIMULUS 个性刺激情境「只知刺激不知处境」的
     * 补齐；周期感知情境已含 段2E/2D，跳过防重复；字段注入保持构造器不变，null=未装配
     * [单测]跳过注入，行为与批3 前一致）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.agent.context.AiContextInjector aiContextInjector;

    /**
     * 规划服务（P0-3 目标状态机：卡住的目标必须进入决策——「【卡住的目标】」段）。
     * <p>为什么放在决策侧：卡住的目标已被生命周期扫描移出 active 名单，
     * 因而不再出现在【当前目标】里；如果没有人把它重新摆到桌面上，
     * 角色就会像什么都没发生一样继续过日子，把「受挫」变成「遗忘」。</p>
     * <p>⚠️ {@code @Lazy}：PlanningService 侧依赖链较长（目标/计划/预算/记忆），
     * 且决策服务是热点入口，懒注入避免启动期环。</p>
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PlanningService planningService;

    /**
     * 生成行动决策（thinking 组件入口）：按 brainProfile 门控认知深度。
     * <p><b>脑力门控</b>：{@code brain_level=programmatic}（纯程序化档）→ 直接程序化决策
     * （0 AI 成本）；full/light → 原 AI 决策链（Schema 校验 + 重试≤2 + 程序化兜底）。
     * 决策感知环节 recordStep 与重试 attempt 分次 trace（决策链路）随收编一并迁入。</p>
     *
     * @param ch 角色实体
     *
     * @param userId 归属用户 ID
     *
     * @param situation 当前情境（可空=服务按游戏时间+角色状态组装）
     *
     * @return 决策 Map（type/action/target/params/reason/urgency/duration）
     */
    public Map<String, Object> generateDecision(CharacterProfileView ch, Long userId, String situation) {
        return generateDecision(ch, userId, situation, false);
    }

    /**
     * 生成行动决策（thinking 组件入口，O6 发育演化 4 参重载）：按 brainProfile 门控认知深度。
     * <p><b>脑力门控</b>：{@code brain_level=programmatic}（纯程序化档）→ 直接程序化决策
     * （0 AI 成本）；full/light → 原 AI 决策链（Schema 校验 + 重试≤2 + 程序化兜底）。
     * 决策感知环节 recordStep 与重试 attempt 分次 trace（决策链路）随收编一并迁入。</p>
     * <p><b>hasStimulus（O6 发育演化）</b>：是否外部刺激触发的决策（STIMULUS 即时通道为 true；
     * 引擎每小时主决策即使带感知情境文本也传 false——感知不是刺激，阶段门控据此判定
     * 「空闲接管/刺激让路」）。</p>
     *
     * @param ch 角色实体
     *
     * @param userId 归属用户 ID
     *
     * @param situation 当前情境（可空=服务按游戏时间+角色状态组装）
     *
     * @param hasStimulus 是否有外部刺激（true=刺激决策，阶段门控让路）
     *
     * @return 决策 Map（type/action/target/params/reason/urgency/duration）
     */
    public Map<String, Object> generateDecision(CharacterProfileView ch, Long userId, String situation,
                                                boolean hasStimulus) {
        // 脑力档位（brainProfile 权威配置源）：链路径组链输入 + 内联管线门控
        String brainLevel = resolveBrainLevel(ch);
        log.info("[Thinking] 决策生成（brainLevel={}）: char={} name={}", brainLevel, ch.characterId(), ch.name());
        try {
            // 决策情境统一补齐（V1.2 闭环修复）：调用方传 null（引擎 tick）或传自定义情境
            // （玩家干预/结局摘要）时，必须把「感知 + 我所知道的世界事实」补齐——否则
            // 事实已入库、knowledge 已建立，决策输入却看不见，世界→角色这一跳断开。
            String effectiveSituation = ensureDecisionSituation(ch, situation);
            // 主动记忆检索自问环节（决策全局挂载，P1 ②-1）：AI 按情境判定是否需要主动想起/查证，
            // 需要时定向检索三源并组装【主动想起】段（经 AiCallContext holder 传递给 AI 深思
            // {{proactive_memory}} 占位符与 决策模型 快判情境文本）；programmatic 档 0 AI 除外；
            // 判定失败/冷却中/无命中 → 不注入（fail-open 零阻断，含异常隔离）
            runProactiveRetrieval(ch, userId, effectiveSituation, brainLevel);
            // BrainStrategy 可插拔决策策略链（P2-3）：router 装配时按角色类型+脑力档位组链
            // （SPECIAL 链=危险强制→阶段门控→空间选择→AI 深思→程序化兜底；programmatic 档=危险强制→兜底），
            // 链式责任首中即胜、命中写 trace（双过程显式化：快通道优先、System 2 深思兜底）；
            // 链空回退既有内联管线（理论不达——特殊链恒有程序化兜底）
            if (brainStrategyRouter != null && ch != null && ch.projectId() != null) {
                com.holzyn.actor.domain.agent.brain.strategy.DecisionOutcome outcome =
                        brainStrategyRouter.decide(new com.holzyn.actor.domain.agent.brain.strategy.DecisionContext(
                                ch.projectId(), ch, userId, com.holzyn.actor.domain.agent.brain.strategy.NpcKind.SPECIAL,
                                brainLevel, effectiveSituation, null, null, hasStimulus));
                if (outcome != null) {
                    // P0-03 决策源可追溯：链命中由策略名判定来源（programmatic_fallback/physio_danger
                    // → FALLBACK_PROGRAMMATIC；其余 AI 策略 → AI），打标进决策 Map（落库侧透传）
                    DecisionSource chainSource = DecisionSources.fromStrategy(outcome.hitStrategy());
                    if (outcome.postProcess()) {
                        return DecisionSources.tag(postProcessDecision(ch, outcome.decision()), chainSource);
                    }
                    return DecisionSources.tag(outcome.decision(), chainSource);
                }
            }
            // ===== 既有内联管线（router 未装配[单测]；行为与 P2-3 前一致） =====
            // 生理需求危险区前置检查（生理需求耦合轮）：任一生理四需低于危险阈值 →
            // 程序化强制生理行动（0 AI）——快饿死/尿急到极限的人不会因决策系统失效而继续发呆；
            // 本检查位于脑力门控之前，对 programmatic/full/light 全部档位生效；
            // 实时打断通道（PHYSIOLOGICAL_URGE）已让危险区角色「放下手头事」，此处兜底一切触发源
            if (ch != null && ch.projectId() != null) {
                Map<String, Object> physioDanger = PhysioDangerDecisions.of(
                        physioNeedService.dangerCandidates(ch.projectId(), ch.characterId()),
                        ch.currentActivity());
                if (physioDanger != null) {
                    AgentCallContext.recordStep(ch.projectId(), "agent_decision", "thinking",
                            "生理需求危险区强制（0 AI）：" + truncate(
                                    String.valueOf(physioDanger.getOrDefault("action", "")), 40), 0);
                    log.info("[Thinking] 生理需求危险区强制决策: char={} 行动={}",
                            ch.characterId(), physioDanger.get("action"));
                    // P0-03：生理危险区程序化强制=0 AI 产出，打标 FALLBACK_PROGRAMMATIC
                    return DecisionSources.tag(postProcessDecision(ch, physioDanger),
                            DecisionSource.FALLBACK_PROGRAMMATIC);
                }
            }
            // 脑力门控：programmatic 档直接程序化（AI 0 成本，对齐「分层脑力 + 程序化兜底」原则）
            if ("programmatic".equals(brainLevel)) {
                log.debug("[Thinking] programmatic 档决策（0 AI 成本）: char={}", ch.characterId());
                AgentCallContext.recordStep(ch.projectId(), "agent_decision", "thinking",
                        "思考组件：programmatic 档程序化决策（0 AI 成本，brainProfile 门控）", 0);
                return DecisionSources.tag(programmaticDecision(ch), DecisionSource.FALLBACK_PROGRAMMATIC);
            }
            // 空间候选选择：空间有效 + space_decision 场景开时，特殊 NPC 的 action 决策
            // 由 决策模型 在空间 possible_actions + 通用三项内亚秒选择（40s→亚秒 ≈40×）——Qwen 只负责
            // 低频生成空间（语义质量），决策模型 做「此刻挑一个」的高频快判（差异=真人随机波动）。
            // 判定失败/未启用/空间无效 → 回退 Qwen 生成式决策（零阻断）。
            // （决策前空间保障已内置于 trySpaceDecision：空间缺失/过期才 AI 生成，有效直接复用零成本）
            Map<String, Object> spaceDecision = trySpaceDecision(ch, effectiveSituation);
            if (spaceDecision != null) {
                // 与 AI 路径同后处理：护栏 + 前瞻 + 沙盘想法。
                // 来源以决策自带标记为准：判定层关闭时的社交聚集是 0 AI 的程序化产出，
                // 一律打 AI 会让「AI 决策数」虚高（决策来源可追溯口径）。
                DecisionSource spaceSource = DecisionSources.of(spaceDecision);
                return DecisionSources.tag(postProcessDecision(ch, spaceDecision),
                        spaceSource == null ? DecisionSource.AI : spaceSource);
            }
            // AI 深思（System 2）：action_gen 生成式决策（重试≤2 + 程序化回退指标埋点）；
            // 全部重试失败 → null → 程序化兜底 continue（与 P2-3 前行为一致）
            Map<String, Object> aiDecision = deliberateDecision(ch, userId, effectiveSituation);
            if (aiDecision != null) {
                // P0-03：AI 深思成功=真实 AI 产出，打标 AI
                return DecisionSources.tag(postProcessDecision(ch, aiDecision), DecisionSource.AI);
            }
            return DecisionSources.tag(programmaticDecision(ch), DecisionSource.FALLBACK_PROGRAMMATIC);
        } finally {
            // 主动检索段随本次决策结束清理（防虚拟线程复用泄漏）
            AgentCallContext.clearProactiveSegment();
            // MUSE 策略偏好段随本次决策结束清理（防虚拟线程复用泄漏）
            AgentCallContext.clearStrategyPreference();
        }
    }

    /**
     * 主动记忆检索自问环节（决策全局挂载）：委托 {@link ProactiveRetrievalService#maybeRetrieve}，
     * 命中结果【主动想起】段经 {@link AiCallContext#holdProactiveSegment} 持有，供
     * {@link #trySpaceDecision}（决策模型 快判情境文本）与 {@link #deliberateDecision}
     * （{{proactive_memory}} 占位符）读取。programmatic 档（0 AI 语义）不执行；
     * 一切失败静默跳过（fail-open 零阻断）。
     */
    private void runProactiveRetrieval(CharacterProfileView ch, Long userId, String situation, String brainLevel) {
        if (proactiveRetrievalService == null || ch == null || ch.projectId() == null
                || "programmatic".equals(brainLevel)) {
            return;
        }
        try {
            var result = proactiveRetrievalService.maybeRetrieve(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), userId, situation);
            if (result != null && result.segment() != null && !result.segment().isBlank()) {
                AgentCallContext.holdProactiveSegment(result.segment());
                log.info("[Thinking] 主动记忆检索命中并注入: char={} 命中 {} 条",
                        ch.characterId(), result.hits() == null ? 0 : result.hits().size());
            }
        } catch (Exception e) {
            // 自问能力异常隔离：绝不干扰决策主流程
            log.warn("[Thinking] 主动记忆检索失败（零阻断）: char={} : {}", ch.characterId(), e.getMessage());
        }
    }

    /**
     * AI 深思决策（公开，BrainStrategy DeliberateStrategy 委托；内联管线同用）：
     * action_gen 模板 + ReAct 新契约解析 + 重试≤2 + 用量/trace 记账。
     * <p>与 P2-3 前行为一致：全部重试失败 → 返回 null（调用方程序化兜底 continue），
     * 重试最后一次标记 trace degraded + 程序化回退指标埋点；感知环节 recordStep
     * 与每次重试 attempt 分次 trace（同一条决策链路）。</p>
     *
     * @param ch 角色实体
     *
     * @param userId 归属用户 ID
     *
     * @param situation 当前情境（可空）
     *
     * @return 内部规范决策 Map（未过 Schema 校验/全部重试失败 → null）
     */
    public Map<String, Object> deliberateDecision(CharacterProfileView ch, Long userId, String situation) {
        // 决策输入统一补齐（闭环修复）：null/自定义情境也要含感知与【我所知道的事】，
        // 否则事实层已写、knowledge 已有，AI 深思的 prompt 仍看不见——L4 断链根因。
        situation = ensureDecisionSituation(ch, situation);
        String personaSummary = buildPersonaSummary(ch);
        // 批3 决策与感知：action_gen 情境缺【Current state】段时前置 段2D 当前世界动态 +
        // 段2E 当前状态（STIMULUS 个性刺激情境「只知刺激不知处境」的补齐——AI 带着当下
        // 时节天气与自身生理/情绪做决定，真人感；周期感知情境已含 段2E/2D，跳过防重复）
        String decisionSituation = enrichDecisionSituation(ch, situation);
        // A33：把决策输入的 stateVersion + 决策情境快照落 trace（非 AI 步骤，零 AI 成本）；
        // user_prompt 存情境快照（含【我所知道的事】），让验收能直接检索事实文本。
        recordDecisionInputVersion(ch, decisionSituation, decisionSituation);
        // 主动记忆检索【主动想起】段（决策全局自问命中时）：经 action_gen 模板
        // {{proactive_memory}} 占位符显式注入（AI 深思被主动想起的记忆影响；
        // 未命中/无段 → 空占位，行为零变化）
        String proactiveMemory = AgentCallContext.readProactiveSegment();
        // MUSE 策略切换【策略偏好】段（策略链内 FamiliarityStrategy 命中时）：经 action_gen
        // 模板 {{strategy_preference}} 占位符显式注入（AI 深思被「保守/激进」偏好引导；
        // 未命中/均衡 → 空占位，行为零变化）
        String strategyPreference = AgentCallContext.readStrategyPreference();
        // 潜在世界预测注入（P1 ③-2）：【未来一天世界走向】段（WorldOutlookService 按游戏日缓存，
        // 同日不重复 AI；无世界时钟/AI 失败 → fail-open 回退趋势摘要，非 null 保证有段；
        // 未装配/无数据 → null 空占位，行为零变化）——AI 深思被「世界演化预期」引导
        // （「我不行动世界会怎样」——明天粮价/集市/势力/人心的可能走向）
        final String worldOutlook = resolveWorldOutlook(ch);
        // 数组引用：lambda 内可写（最后错误信息仅用于日志兜底展示）
        Exception[] lastError = {null};
        // 感知环节 + 每次重试 attempt 共享业务动作级 trace_id（同一条决策链路）
        long perceptionStart = System.currentTimeMillis();
        String perceptionNote = "行动决策感知组装（角色 special:" + ch.characterId()
                + (situation == null || situation.isBlank() ? "" : "，情境 " + Math.min(situation.length(), 40) + " 字")
                + "）";
        AgentCallContext.recordStep(ch.projectId(), "agent_decision", "perception",
                perceptionNote, System.currentTimeMillis() - perceptionStart);
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            final int att = attempt;
            try {
                Map<String, Object> decided = AgentCallContext.run("action", ch.characterId(), att, () -> {
                    try {
                // ：主决策 ToM 推断深度段（按角色卡 OCEAN 宜人性×神经质；开关关/无卡=空串）
                String tomSection = tomInjectEnabled ? tomSectionOf(ch) : "";
                // 主动记忆检索【主动想起】段：无段走旧 5 参签名（行为零变化）；有段走 6 参
                // 新重载注入 {{proactive_memory}} 占位符（AI 深思被主动想起的记忆影响）；
                // MUSE 策略切换【策略偏好】段：有段经 {{strategy_preference}} 占位符注入
                // （AI 深思被「保守/激进」偏好引导；无段保持旧签名调用，行为零变化）；
                // 潜在世界预测【未来一天世界走向】段：有段经 {{world_outlook}} 占位符注入
                // （AI 深思被「世界演化预期」引导；无段保持旧签名调用，行为零变化）
                String prompt;
                if (worldOutlook == null || worldOutlook.isBlank()) {
                    prompt = buildActionGenPromptNoOutlook(userId, ch, personaSummary, decisionSituation, tomSection,
                            proactiveMemory, strategyPreference);
                } else if (proactiveMemory == null || proactiveMemory.isBlank()) {
                    prompt = (strategyPreference == null || strategyPreference.isBlank())
                            ? promptService.actionGen(userId, ch.projectId(),
                                    personaSummary, decisionSituation, tomSection, "", "", worldOutlook)
                            : promptService.actionGen(userId, ch.projectId(),
                                    personaSummary, decisionSituation, tomSection, "", strategyPreference, worldOutlook);
                } else if (strategyPreference == null || strategyPreference.isBlank()) {
                    prompt = promptService.actionGen(userId, ch.projectId(),
                            personaSummary, decisionSituation, tomSection, proactiveMemory, "", worldOutlook);
                } else {
                    prompt = promptService.actionGen(userId, ch.projectId(),
                            personaSummary, decisionSituation, tomSection, proactiveMemory, strategyPreference, worldOutlook);
                }
                // D12 取证面：把真正进入模板 {{situation}} 的情境快照落一行 trace（1–2 KB），
                // 让「段有没有注入」可从库里复核——此前行动决策的提示词不落库也不落文件。
                snapshotDecisionPrompt(ch, decisionSituation, prompt == null ? 0 : prompt.length());
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system",
                                com.holzyn.actor.shared.util.PromptPhrases.JSON_ONLY),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.7, ACTION_MAX_TOKENS, true);
                long startMs = System.currentTimeMillis();
                AiChatResult result = aiChatGateway.chatCompletion(userId, ch.projectId(), null, req);
                usageLogService.record(new AiUsageRecord(userId, ch.projectId(), ch.characterId(),
                        result.providerId(), result.model(), "action", result.promptTokens(),
                        result.completionTokens(), result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - startMs)));
                String json = com.holzyn.actor.domain.agent.prompt.DecisionReActParse.extractDecisionJson(result.content());
                if (json == null) {
                    throw new BizException("AI 未返回有效 JSON");
                }
                JsonNode node = objectMapper.readTree(json);
                // Prompt 工程：ReAct 新契约解析
                // （action_type 枚举 continue/start_action/move_to/speak_to/wait + reasoning + action_detail
                // + priority + expected_duration_minutes → 内部规范 Map 含旧键映射，下游执行链零改动）
                Map<String, Object> decision = DecisionService.validateDecision(node, objectMapper);
                if (decision == null) {
                    throw new BizException("行动决策不符合 Schema 要求");
                }
                // ：格式合规率埋点（决策契约解析成功）
                if (promptMetrics != null) {
                    promptMetrics.recordJsonOk("action");
                }
                return decision;
            } catch (Exception e) {
                        // 最后一次失败后调用方将做程序化兜底 → 标记本条 trace 为 degraded
                        if (att == MAX_RETRY) {
                            AgentCallContext.markDegraded();
                        }
                        throw e;
                    }
                });
                // 世界事实因果挂接（闭环修复）：本次深思是在「有到期事实」的让路信号下发生的，
                // 把事实来源事件写进决策 JSON（_worldFact），行动事件据此挂因果父链；
                // 无待处理事实/事实无来源事件 → 决策原样返回（零影响）。
                tagWorldFactCause(ch, decided);
                return decided;
            } catch (Exception e) {
                lastError[0] = e;
                log.warn("[Thinking] 行动决策生成第 {} 次失败: {}", attempt, e.getMessage());
            }
        }
        log.warn("[Thinking] 行动决策 AI 生成失败（{}），使用程序化兜底",
                lastError[0] == null ? "未知" : lastError[0].getMessage());
        // ：程序化回退指标（格式合规率分母）
        if (promptMetrics != null) {
            promptMetrics.recordFallback("action", "决策 AI 生成失败，程序化兜底（continue 当前行为）");
        }
        return null;
    }

    /**
     * 读取潜在世界预测【未来一天世界走向】段（P1 ③-2；未装配/异常 → null 空占位，
     * fail-open 零阻断——异常已隔离，绝不影响决策主流程）。
     */
    private String resolveWorldOutlook(CharacterProfileView ch) {
        if (ch == null || ch.projectId() == null) {
            return null;
        }
        try {
            return worldOutlookService.outlookSegment(ch.projectId());
        } catch (Exception e) {
            log.warn("[Thinking] 世界走向预测段获取失败（空占位）: char={} : {}", ch.characterId(), e.getMessage());
            return null;
        }
    }

    /**
 * A33：把本次 AI 决策输入的 stateVersion 写入决策 trace。
     * <p>只写非 AI 步骤，不改变决策内容；未装配事实查询/异常时静默跳过。
     * 验收可查 {@code actor_ai_call_log.scene='agent_decision'} 且
     * {@code step_type='state_version'} 的 content。</p>
     *
     * @param ch 角色实体
     *
     * @param situation 已组装的决策情境
     *
     * @param promptSnapshot 决策情境快照（实际进入 action_gen 的事实段；可空）
     */
    private void recordDecisionInputVersion(CharacterProfileView ch, String situation, String promptSnapshot) {
        if (ch == null || ch.projectId() == null || ch.characterId() == null) {
            return;
        }
        try {
            Long gameSecond = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(ch.projectId());
            long gs = gameSecond == null ? 0L : gameSecond;
            // P3：视图版本与事实版本用同一个 gs 取——两行口径一致，能互相对账
            String worldViewTag = worldViewTagOf(ch.projectId(), gs);
            String version = worldFactQuery.stateVersion(ch.projectId(), gs);
            if (version == null || version.isBlank()) {
                return;
            }
            String content = (worldViewTag == null || worldViewTag.isBlank() ? "" : "[世界视图 " + worldViewTag + "] ")
                    + "[世界状态版本 " + version + "] 决策输入字数="
                    + (situation == null ? 0 : situation.length()) + " char=" + ch.characterId();
            // user_prompt 存决策情境快照（含【我所知道的事】），不是为复制完整模板；
            // 这样 actor_ai_call_log 单行即可核对「本轮事实是否进入决策输入」。
            // 快照行必须带 character_id（P0 复验缺陷：此前恒为 null，取证只能按 prompt 里的
            // 姓名反查，重名角色就串了）。
            AgentCallContext.recordStep(ch.projectId(), ch.characterId(), "agent_decision", "state_version",
                    content, 0, promptSnapshot);
        } catch (Exception e) {
            log.warn("[Thinking] 决策输入版本 trace 写入失败（跳过）: char={} : {}", ch.characterId(), e.getMessage());
        }
    }

    /**
     * D12：把本次决策真正喂给 {@code action_gen} 的情境快照落一行 trace，让「段是否注入」可从库复核。
     *
     * <p><b>为什么需要这一行</b>：行动决策的 AI 调用<b>不落</b>{@code ops.ai_call_log}——
     * {@code scene='action'} 只有 105 行空壳 step 行且 {@code user_prompt} 恒为 NULL；
     * 也<b>不落</b>{@code data/ai-call-logs}——{@code input.messages} 为空数组、{@code raw} 为 null。
     * 没有这一行，「【你刚做过的事】到底进没进提示词」只能靠单测，线上永远无法复核
     * （上一轮就据此得出过「未注入」的错误结论）。</p>
     *
     * <p><b>为什么只存情境不存整条 prompt</b>：整条 prompt 含人设与模板，单条 10–20 KB，
     * 按 25 角色 × 每小时决策算会给日志表带来 GB 级增长；而「段有没有注入」这个判据只需要情境
     * 本身（人设/模板是固定部分，段位是可变部分）。截断长度可配（默认 4,000 字）。</p>
     *
     * @param ch 角色
     *
     * @param situation 已补齐段位的决策情境（可空）
     *
     * @param promptLength 最终提示词字数（&lt;0 视作 0，仅作旁证）
     */
    void snapshotDecisionPrompt(CharacterProfileView ch, String situation, int promptLength) {
        if (!decisionPromptSnapshotEnabled || ch == null || ch.projectId() == null) {
            return;
        }
        try {
            int max = decisionPromptSnapshotMaxChars <= 0
                    ? SNAPSHOT_MAX_CHARS_DEFAULT : Math.min(Math.max(decisionPromptSnapshotMaxChars,
                    SNAPSHOT_MAX_CHARS_MIN), SNAPSHOT_MAX_CHARS_MAX);
            String snap = situation == null ? "" : situation;
            if (snap.length() > max) {
                snap = snap.substring(0, max) + "…（截断，原文 " + situation.length() + " 字）";
            }
            String content = "决策情境快照（D12）：段=" + segmentTags(situation)
                    + " situation=" + (situation == null ? 0 : situation.length())
                    + " prompt=" + Math.max(promptLength, 0) + " 上限=" + max;
            AgentCallContext.recordStep(ch.projectId(), ch.characterId(), "agent_decision", "prompt_snapshot",
                    content, 0, snap);
        } catch (Exception e) {
            log.debug("[Thinking] 决策情境快照写入失败（跳过）: char={} : {}", ch.characterId(), e.getMessage());
        }
    }

    /**
     * 情境里实际出现了哪些段（只看段头，不改内容）。
     *
     * <p>为什么用段头而不是布尔入参：段可能是上游（感知漏斗/记忆检索）拼进来的，也可能被
     * 去重逻辑跳过；只有真的出现在最终情境里才算「注入」。返回值直接进 SQL 可搜的 `段=2D,2E,2F,recent`。</p>
     *
     * @param situation 决策情境（可空）
     *
     * @return 逗号分隔的段位标签；一段都没有时返回「无」
     */
    static String segmentTags(String situation) {
        if (situation == null || situation.isBlank()) {
            return "无";
        }
        StringBuilder sb = new StringBuilder();
        appendSegTag(sb, situation, "【World setting】", "1A");
        appendSegTag(sb, situation, PromptSections.CHARACTER_PROFILE, "1C");
        appendSegTag(sb, situation, "【World now】", "2D");
        appendSegTag(sb, situation, "【Current state】", "2E");
        appendSegTag(sb, situation,
                com.holzyn.actor.domain.agent.context.AiContextInjector.SEG_2F_HEADER, "2F");
        appendSegTag(sb, situation, PromptSections.WHAT_I_KNOW, "known");
        appendSegTag(sb, situation, PromptSections.WHAT_YOU_DID, "recent");
        appendSegTag(sb, situation, PromptSections.STALLED_GOALS, "stalled");
        appendSegTag(sb, situation, PromptSections.INFERENCE_DEPTH, "tom");
        appendSegTag(sb, situation, PromptSections.WORLD_OUTLOOK, "outlook");
        return sb.length() == 0 ? "无" : sb.toString();
    }

    /** 段位标签追加（命中即加，逗号分隔）。 */
    private static void appendSegTag(StringBuilder sb, String text, String header, String tag) {
        if (text.contains(header)) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(tag);
        }
    }

    /**
     * 取决策 trace 用的世界视图版本标签（P3）：与同一行的 {@code stateVersion} 用同一个游戏秒。
     *
     * <p>为什么不去「感知暂存的那份」：世界引擎按角色循环，ThreadLocal 会把上一个角色的版本带到
     * 下一次决策（实测：trace 里出现比事实版本晚一 tick 的视图版本）。视图按
     * {@code (projectId, gs)} 缓存，这里直接按本决策的 gs 取，拿到的就是同一 tick 所有人共享的
     * 那一份；端口缺席/异常一律返回 {@code null}（trace 退化成 P2b 形态，不阻断决策）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 决策基准游戏秒（与 stateVersion 同源）
     *
     * @return 版本标签（形如 {@code v=86400 gs=86400}）；端口缺席/失败时为 {@code null}
     */
    private String worldViewTagOf(Long projectId, long gameSecond) {
        if (worldViewPort == null || projectId == null) {
            return null;
        }
        try {
            com.holzyn.actor.shared.view.WorldViewSnapshot view = worldViewPort.snapshot(projectId, gameSecond);
            return view == null ? null : "v=" + view.version() + " gs=" + view.gameSecond();
        } catch (Exception e) {
            log.debug("[Thinking] 世界视图版本获取失败（跳过）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /**
     * 情境里是否已含「事实段」（P1-6 判重口径）。
     *
     * <p>两种合法形态：有认知时是 {@code 【我所知道的事】} 段；零认知时 {@code worldFactsSegment}
     * 只给一行 {@code [世界状态版本 …]}（A33 要求零认知角色也能复现世界版本）。只按前者判重，
     * 后者就会被再追加一次。</p>
     *
     * @param situation 已装配的情境（可空）
     *
     * @return true=已含事实段（无需再补）
     */
    private static boolean containsFactsSegment(String situation) {
        if (situation == null || situation.isEmpty()) {
            return false;
        }
        return situation.contains(PromptSections.WHAT_I_KNOW) || situation.contains("[World state version")
                || situation.contains("[世界状态版本");
    }

    /**
     * 决策情境统一补齐（V1.2 角色—世界闭环修复）。
     *
     * <p><b>为什么需要</b>：事实层与 knowledge 只解决“世界知道什么”，决策输入才是
     * “角色看得见什么”。三条路径曾各自为政——手动触发器组装感知情境、引擎 tick 传
     * null、玩家干预/结局摘要传自定义短情境；只有第一条含【我所知道的事】。结果就是
     * 事实已入库、knowledge 已建立，L4 仍判 FAIL。</p>
     *
     * <p><b>本方法做两件事</b>：① 情境为空 → 走 {@link #buildSituation(CharacterProfileView)}
     * 的全量感知组装（含状态/世界动态/事实段）；② 情境非空但不含【我所知道的事】→
     * 用 {@link PerceptionService#worldFactsSegment} 的同一格式化入口补齐事实段
     * （不复制 WorldFactPort 的拼串）。失败/未装配 → 原样返回，零阻断。</p>
     *
     * @param ch 角色实体（可空）
     *
     * @param situation 调用方情境（可空）
     *
     * @return 含感知与事实段的决策情境
     */
    private String ensureDecisionSituation(CharacterProfileView ch, String situation) {
        if (ch == null || ch.projectId() == null) {
            return situation;
        }
        try {
            String effective = (situation == null || situation.isBlank()) ? buildSituation(ch) : situation;
            // 到期约定置顶（闭环修复的“影响”半边）：只把事实塞进 8 条【我所知道的事】里，
            // 模型会把它当背景；即将到期的约定必须出现在情境最前，才可能驱动本次行动。
            // 已在情境内（重复调用）则不重复插段。
            String urgent = urgentFactSegment(ch);
            if (urgent != null && !urgent.isBlank()
                    && (effective == null || !effective.contains(PromptSections.OPEN_COMMITMENTS))) {
                effective = effective == null || effective.isBlank() ? urgent : urgent + "\n\n" + effective;
            }
            // P1-6：判重不能只看【我所知道的事】——零认知角色的 worldFactsSegment 只会产出
            // 一行 [世界状态版本 …]（digest 为空），既有情境里其实已经有这一行却判不出重复，
            // 于是同一行版本标识进 prompt 两次（实跑 18/1215 命中）。
            if (perceptionService == null || (effective != null && containsFactsSegment(effective))) {
                return effective;
            }
            Long gs = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(ch.projectId());
            String facts = perceptionService.worldFactsSegment(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), gs);
            if (facts == null || facts.isBlank()) {
                return effective;
            }
            return effective == null || effective.isBlank() ? facts : effective + "\n\n" + facts;
        } catch (Exception e) {
            log.warn("[Thinking] 决策情境事实段补齐失败（原样情境继续）: char={} : {}",
                    ch.characterId(), e.getMessage());
            return situation;
        }
    }

    /**
     * 世界事实因果挂接：把本次决策所响应的到期事实写进决策 JSON 的 {@code _worldFact}。
     *
     * <p>为什么放在决策 Map 而不是直接在处理器里查库：行动事件的父链由
     * {@code AgentActionService} 在发布时读取决策 JSON，决策侧只负责“我当时在为哪条事实
     * 做决定”。这样手动触发与引擎 tick 两条路径共用同一段因果逻辑，且不新增写入口。</p>
     *
     * <p>只挂 {@code sourceEventId} 非空的事实（A17 要求事实变更必须有来源事件；
     * 历史脏数据没有来源时宁可不画因果边，也不伪造父事件）。异常/未装配 → 原样返回。</p>
     *
     * @param ch 角色实体
     *
     * @param decision 决策 Map（可空/不可变 Map 时跳过）
     */
    private void tagWorldFactCause(CharacterProfileView ch, Map<String, Object> decision) {
        if (decision == null || ch == null
                || ch.projectId() == null || ch.characterId() == null) {
            return;
        }
        try {
            com.holzyn.actor.shared.dto.world.WorldFactView fact =
                    worldFactDecisionSignal.nearestDueFact(ch.projectId(),
                            com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), null);
            if (fact == null || fact.getSourceEventId() == null) {
                return;
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("factId", fact.getId());
            meta.put("factKey", fact.getFactKey());
            meta.put("sourceEventId", fact.getSourceEventId());
            meta.put("dueGameSecond", fact.getValidToGameSecond());
            decision.put("_worldFact", meta);
            AgentCallContext.recordStep(ch.projectId(), "agent_decision", "brain_strategy",
                    "决策因果挂接：待处理事实 " + fact.getFactKey()
                            + " → 来源事件 " + fact.getSourceEventId(), 0);
        } catch (Exception e) {
            log.warn("[Thinking] 世界事实因果挂接失败（决策原样继续）: char={} : {}",
                    ch.characterId(), e.getMessage());
        }
    }

    /**
     * 到期约定置顶段（【待处理约定】）：把“即将到期的、角色知道的事实”放在情境最前。
     *
     * <p>为什么需要独立段：{@code digestForPrompt} 是固定格式的“我所知道的事”清单，
     * 排序按获知时间，契约常常埋在第 6~8 条；实测模型会把它当背景，继续做手头的事。
     * 本段只做<b>显著性</b>提升，不替模型决定行动（仍由 AI 在赴约/提醒/暂缓之间选择），
     * 且复用 {@link com.holzyn.actor.shared.port.world.WorldFactPort}
     * 的同一判定（最近到期的一条），不产生第二套“什么算待处理”的口径。</p>
     *
     * @param ch 角色实体
     *
     * @return 段文本；无待处理事实/未装配/异常返回空串
     */
    private String urgentFactSegment(CharacterProfileView ch) {
        if (ch == null || ch.projectId() == null) {
            return "";
        }
        try {
            com.holzyn.actor.shared.dto.world.WorldFactView fact =
                    worldFactDecisionSignal.nearestDueFact(ch.projectId(),
                            com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), null);
            if (fact == null) {
                return "";
            }
            long gs = 0L;
            if (worldClockService != null) {
                Long now = worldClockService.currentEngineGameSecond(ch.projectId());
                gs = now == null ? 0L : now;
            }
            String dueNote = "";
            Long due = fact.getValidToGameSecond();
            if (due != null && gs > 0) {
                long remainingSeconds = due - gs;
                dueNote = remainingSeconds <= 0 ? " (already due)"
                        : " (due in about " + Math.max(1, remainingSeconds / 60L) + " game minutes)";
            }
            String name = fact.getName() == null || fact.getName().isBlank()
                    ? fact.getFactKey() : fact.getName();
            StringBuilder sb = new StringBuilder(PromptSections.OPEN_COMMITMENTS);
            sb.append('\n').append("- ").append(name).append(": ")
                    .append(fact.getStateText() == null ? "" : fact.getStateText()).append(dueNote);
            if (fact.getLocationName() != null && !fact.getLocationName().isBlank()) {
                sb.append("; place: ").append(fact.getLocationName());
            }
            sb.append("\nThis concerns you directly and falls due soon. Give it priority in this"
                    + " decision (turn up, remind the other party, or make arrangements for it);"
                    + " only a more urgent survival need may postpone it.");
            return sb.toString();
        } catch (Exception e) {
            log.warn("[Thinking] 待处理约定段生成失败（跳过）: char={} : {}", ch.characterId(), e.getMessage());
            return "";
        }
    }

    /**
     * 批3 决策与感知：action_gen 情境前置 段2D/2E（世界动态 + 当前状态）。
     * <p>判据：情境已含【Current state】段（周期感知情境经 PerceptionService 注入 段2E/2D，
     * 不重复）→ 原样返回；情境缺【Current state】（STIMULUS 个性刺激情境「只知刺激不知处境」）
     * → 前置 {@code AiContextInjector.decisionStatePrefix}（段2D + 段2E 全量状态段），
     * 让 AI 带着当下时节天气与自身生理/情绪做决定（真人感）。</p>
     * <p>fail-open：注入器未装配/角色缺失/读取失败 → 原样返回（零阻断，行为与批3 前一致）。</p>
     *
     * @param ch 角色实体
     *
     * @param situation 原情境文本（可空）
     *
     * @return 可能被前置 段2D/2E 后的情境文本
     */
    private String enrichDecisionSituation(CharacterProfileView ch, String situation) {
        if (ch == null || ch.projectId() == null) {
            return situation;
        }
        // Skip re-injecting 2D/2E when 2E is already present (token budget), but section 2F
        // (where you are) must always be there: the state of the ground under the character, what
        // changed there just now and town-wide news belong in every action decision, otherwise the
        // action layer collapses into the hunger/thirst/mood loop (root cause from a two-day real
        // run: the narration talked, the decisions did not move). Sections 2F and the stalled-goal
        // block have their own entry points and must not be short-circuited by the injector being
        // absent.
        String enriched = situation;
        if (aiContextInjector != null && (situation == null || !situation.contains("【Current state】"))) {
            try {
                Long gameSecond = worldClockService == null ? null
                        : worldClockService.currentEngineGameSecond(ch.projectId());
                String prefix = aiContextInjector.decisionStatePrefix(ch.projectId(),
                        com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), gameSecond);
                if (prefix != null && !prefix.isBlank()) {
                    enriched = enriched == null || enriched.isBlank() ? prefix : prefix + "\n\n" + enriched;
                }
            } catch (Exception e) {
                log.warn("[Thinking] 段2D/2E 决策前缀注入失败（原样情境继续）: char={} : {}", ch.characterId(), e.getMessage());
            }
        }
        return appendStalledGoals(ch, appendLocalitySegment(ch,
                appendRecentActions(ch, enriched)));
    }

    /**
     * 段【你刚做过的事】追加（D1③）：把本角色最近几条行动 + 「别重复、别写空话」摆到情境末尾。
     *
     * <p>去重键为段头「【你刚做过的事】」；规划服务未装配/无行动记录/异常 → 原样返回（零阻断）。</p>
     *
     * @param ch 角色
     *
     * @param situation 已补 2D/2E/2F 的情境（可空）
     *
     * @return 追加后的情境
     */
    private String appendRecentActions(CharacterProfileView ch, String situation) {
        if (planningService == null || ch == null) {
            return situation;
        }
        if (situation != null && situation.contains(PromptSections.WHAT_YOU_DID)) {
            return situation;
        }
        try {
            String recent = planningService.recentActionsSegment(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), 0);
            if (recent == null || recent.isBlank()) {
                return situation;
            }
            return situation == null || situation.isBlank() ? recent : situation + "\n\n" + recent;
        } catch (Exception e) {
            log.warn("[Thinking] 近期行动段注入失败（原样情境继续）: char={} : {}",
                    ch.characterId(), e.getMessage());
            return situation;
        }
    }

    /**
     * 段【卡住的目标】追加（P0-3）：把「这件事卡住了」重新摆到决策桌面上。
     *
     * <p>去重键为段头「【卡住的目标】」；无卡住目标/未装配/异常 → 原样返回（零阻断）。</p>
     *
     * @param ch 角色实体
     *
     * @param situation 已补 2D/2E/2F 的情境（可空）
     *
     * @return 追加后的情境
     */
    private String appendStalledGoals(CharacterProfileView ch, String situation) {
        if (planningService == null) {
            return situation;
        }
        if (situation != null && situation.contains(PromptSections.STALLED_GOALS)) {
            return situation;
        }
        try {
            Long gameSecond = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(ch.projectId());
            String stalled = planningService.stalledGoalsSegment(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), gameSecond);
            if (stalled == null || stalled.isBlank()) {
                return situation;
            }
            return situation == null || situation.isBlank() ? stalled : situation + "\n\n" + stalled;
        } catch (Exception e) {
            log.warn("[Thinking] 卡住目标段注入失败（原样情境继续）: char={} : {}", ch.characterId(), e.getMessage());
            return situation;
        }
    }

    /**
     * Append section 2F (where you are) to the situation: here and now, what just changed, what is
     * moving nearby, town-wide news.
     *
     * <p>Why it also lives on the decision side: {@code decisionStatePrefix} only prefixed 2D/2E
     * when the situation lacked section 2E, and the engine-cycle perception situation already
     * carries 2E, so that main path skipped the prefix entirely - of 1,452 real decisions only a
     * few stimulus decisions saw any world state. Doing it here gives both paths one fallback: skip
     * when the situation already contains the 2F header, otherwise append it.</p>
     *
     * <p>Fail-open: injector absent, empty section or exception returns the situation unchanged.</p>
     */
    private String appendLocalitySegment(CharacterProfileView ch, String situation) {
        if (situation != null
                && situation.contains(com.holzyn.actor.domain.agent.context.AiContextInjector.SEG_2F_HEADER)) {
            return situation;
        }
        try {
            Long gameSecond = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(ch.projectId());
            String locality = aiContextInjector.localitySegment(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), gameSecond);
            if (locality == null || locality.isBlank()) {
                return situation;
            }
            return situation == null || situation.isBlank() ? locality : situation + "\n\n" + locality;
        } catch (Exception e) {
            log.warn("[Thinking] 段2F 所处之地注入失败（原样情境继续）: char={} : {}", ch.characterId(), e.getMessage());
            return situation;
        }
    }

    /**
     * 无世界走向段时的行动生成 Prompt（走既有 5/6/7 参签名——行为与 P1 ②-1/①-3 前完全一致；
     * 潜在世界预测注入（P1 ③-2）未装配/无数据时保持旧路径零变化）。
     *
     * @param userId 归属用户 ID
     *
     * @param ch 角色实体
     *
     * @param personaSummary 角色人设摘要
     *
     * @param situation 当前情境
     *
     * @param tomSection ToM 推断深度段
     *
     * @param proactiveMemory 主动记忆检索【主动想起】段（可空）
     *
     * @param strategyPreference MUSE 策略切换【策略偏好】段（可空）
     *
     * @return 行动生成 Prompt
     */
    private String buildActionGenPromptNoOutlook(Long userId, CharacterProfileView ch, String personaSummary,
                                                 String situation, String tomSection,
                                                 String proactiveMemory, String strategyPreference) {
        if (proactiveMemory == null || proactiveMemory.isBlank()) {
            return (strategyPreference == null || strategyPreference.isBlank())
                    ? promptService.actionGen(userId, ch.projectId(),
                            personaSummary, situation, tomSection, "", "", "")
                    : promptService.actionGen(userId, ch.projectId(),
                            personaSummary, situation, tomSection, "", strategyPreference, "");
        }
        return (strategyPreference == null || strategyPreference.isBlank())
                ? promptService.actionGen(userId, ch.projectId(),
                        personaSummary, situation, tomSection, proactiveMemory, "", "")
                : promptService.actionGen(userId, ch.projectId(),
                        personaSummary, situation, tomSection, proactiveMemory, strategyPreference, "");
    }

    /**
     * S2 沙盘 npc:thought（T1 决策源）：把 AI 决策产物转短句写入角色想法气泡。
     * <p>短句 = 「打算{action}[目标]」+ 可选理由；去重由 WorldSandboxStateService.publishThought
     * 负责（内容未变不广播）；失败静默不阻断决策主流程。</p>
     *
     * @param ch 角色实体
     *
     * @param decision 决策 Map（type/action/target/params/reason/urgency/duration）
     */
    private void publishDecisionThought(CharacterProfileView ch, Map<String, Object> decision) {
        if (ch == null || ch.projectId() == null || decision == null) {
            return;
        }
        try {
            // The bubble text is composed in one place so the JSON envelope and the echo-reason
            // rules cannot drift between callers. A third-person narration ("郑老伯坐檐下…") is
            // turned into the character's own voice first: 「我打算」 in front of a full sentence
            // about oneself reads as a bug.
            String rawAction = decision.get("action") == null ? null : String.valueOf(decision.get("action"));
            String spoken = NarrativeTexts.toFirstPerson(NarrativeTexts.scrub(ActionTexts.unwrap(rawAction)), ch.name());
            String text = NarrativeTexts.decisionThought(
                    spoken,
                    decision.get("target") == null ? null : String.valueOf(decision.get("target")),
                    decision.get("reason") == null ? null : String.valueOf(decision.get("reason")));
            if (text.isBlank()) {
                return;
            }
            sandboxStateService.publishThought(ch.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), text, "ai", null);
        } catch (Exception e) {
            log.debug("[Thinking] 沙盘想法写入失败（静默）: char={} : {}", ch.characterId(), e.getMessage());
        }
    }

    /**
 * 组装当前情境（角色状态 + 游戏时间 + 可见事件 + 关系， 感知上下文）。
     * <p>由 {@link PerceptionService} 组装——游戏时间（统一时间口径）+ 自身状态 + 可见事件（≤5）+ 关系摘要；
     * 感知组装失败/无内容时回退「游戏时刻 + 角色状态」（仍用游戏时间，保证决策输入时间口径一致）。</p>
     *
     * @param ch 角色实体
     *
     * @return 情境文本
     */
    public String buildSituation(CharacterProfileView ch) {
        try {
            // 关键：必须把当前引擎游戏秒传给感知层。传 null 会让【我所知道的事】
            // 以 gs=0 过滤（新写入事实 validFrom>0 被误判为未生效），并生成
            // gs0/vN 的伪版本——这正是「事实已入库但决策 prompt 看不见」的根因。
            Long decisionGameSecond = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(ch.projectId());
            String perception = perceptionService.buildPerceptionText(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), decisionGameSecond);
            if (perception != null && !perception.isBlank()) {
                return perception;
            }
        } catch (Exception e) {
            log.warn("[Thinking] 感知情境组装失败，回退基础情境: char={} : {}", ch.characterId(), e.getMessage());
        }
        // Fallback: the game moment (one clock convention) plus the character's state.
        Long gh = worldClockService.currentGameHour(ch.projectId());
        return "Current game moment: " + (gh == null ? "unknown"
                : worldClockService.gameTimeTextOf(ch.projectId(), gh))
                + "; character state: " + (ch.currentActivity() == null || ch.currentActivity().isBlank()
                ? "idle" : ch.currentActivity())
                + (ch.location() == null || ch.location().isBlank() ? "" : "; location: " + ch.location());
    }

    /**
     * 校验行动决策 Schema。
     * <p>新契约 = action_type（continue/start_action/move_to/speak_to/wait 固定枚举）+ reasoning +
     * action_detail + target + priority（1-5）+ expected_duration_minutes + 可选 wait_minutes/candidates；
     * 解析后返回<b>内部规范 Map</b>（含新键 actionType/actionDetail/reasoning/priority/
     * expectedDurationMinutes 与映射旧键 type/action/target/reason/urgency/duration/params/
     * waitMinutes/foresightCandidates——下游执行链零改动）。</p>
     *
     * @param node 决策 JSON 节点（<decision>标签内容或裸 JSON）
     *
     * @param mapper 未使用（保留签名兼容）
     *
     * @return 内部规范决策 Map；action_type 非法/action_detail 空白 → null
     */
    public static Map<String, Object> validateDecision(JsonNode node, ObjectMapper mapper) {
        return com.holzyn.actor.domain.agent.prompt.DecisionReActParse.parse(node);
    }

    /**
     * 程序化兜底核心（Prompt 工程 「continue 必须作为程序化兜底」——
     * AI 超时/输出不合规时自动回退到「继续当前行为」，不再凭空生成新行动）。
     *
     * @param name 角色名（用于描述在继续什么）
     *
     * @param importance 重要度（保留参数签名兼容；continue 语义下不改变行动）
     *
     * @param behavior 行为模式/当前活动描述（可空）
     *
     * @return 决策 Map（actionType=continue，内部规范含旧键映射）
     */
    public static Map<String, Object> programmaticFallback(String name, Integer importance, String behavior) {
        String activity = behavior != null && !behavior.isBlank() ? behavior : "what they were doing";
        return com.holzyn.actor.domain.agent.prompt.DecisionReActParse.continueDecision(activity);
    }

    /**
     * 程序化兜底决策（公开， 由 AgentRuntime 在「纯 programmatic 档 / AI 预算用尽」时调用；0 AI 成本）。
     * <p>行为与 {@link #generateDecision} 的 programmatic 分支一致—— 起 =「继续当前行为」
     * ，AI 不可用或预算不足时保证功能可用（不冻结，修）。</p>
     *
     * @param ch 角色实体
     *
     * @return 决策 Map
     */
    public Map<String, Object> generateProgrammaticDecision(CharacterProfileView ch) {
        // P0-03 决策源可追溯：默认打标 FALLBACK_PROGRAMMATIC（0 AI 产出必须打标；
        // AgentRuntime 预算用尽场景在返回后覆盖为 BUDGET_EXHAUSTED）
        return DecisionSources.tag(programmaticDecision(ch), DecisionSource.FALLBACK_PROGRAMMATIC);
    }

    // ==================== 私有辅助（原 ActionEngine 对应方法迁入） ====================

    /**
     * 此刻可发生空间：决策前空间保障（空间缺失/过期 → 按 LOD 生成；有效复用零成本）。
     * <p>感知情境中的空间段由 {@code PerceptionService.buildPerceptionText} 注入（调用方先组装），
     * 本方法保证「AI 决策发生时空间恒有效」——任何失败零阻断（决策照常进行）。</p>
     */
    private void ensureDecisionSpace(CharacterProfileView ch) {
        if (ch == null || ch.projectId() == null) {
            return;
        }
        try {
            Long gameSecond = worldClockService.currentEngineGameSecond(ch.projectId());
            growthSpacePort.ensureSpace(ch.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()),
                    gameSecond);
        } catch (Exception e) {
            log.warn("[Thinking] 此刻可发生空间保障失败（决策继续，零阻断）: char={} : {}",
                    ch.characterId(), e.getMessage());
        }
    }

    /**
     * 三条护栏：决策解析后校验（stage_compliance / space_compliance /
     * developmental_knowledge_bound），blocked → 程序化 continue 兜底；通过 → 空间内行动记录。
     * <p>护栏拦截计数由 {@code GrowthGuardService} 内部埋点（验收「拦截数→0」观测口径）；</p>
     *
     * @param ch 角色实体
     *
     * @param decision 已解析决策 Map（内部规范）
     *
     * @return 原决策（放行）或 continue 决策（拦截后兜底）
     */
    private Map<String, Object> applyGrowthGuards(CharacterProfileView ch, Map<String, Object> decision) {
        if (ch == null || decision == null) {
            return decision;
        }
        try {
            String actionType = decision.get("actionType") == null ? ""
                    : String.valueOf(decision.get("actionType"));
            String actionDetail = decision.get("actionDetail") == null ? null
                    : String.valueOf(decision.get("actionDetail"));
            Long gameSecond = worldClockService.currentEngineGameSecond(ch.projectId());
            com.holzyn.actor.shared.dto.growth.GuardVerdictView guardResult = compliancePort.validateDecision(
                    ch.projectId(), ch.characterId(), ch.stage(), ch.personaJson(),
                    actionType, actionDetail, gameSecond);
            if (guardResult != null && guardResult.blocked()) {
                log.info("[Thinking] 护栏拦截决策（改 continue 程序化兜底）: char={} 原因={}",
                        ch.characterId(), guardResult.reason());
                return com.holzyn.actor.domain.agent.prompt.DecisionReActParse.continueDecision(
                        ch.currentActivity());
            }
            // 放行：记录「空间内/空间外」命中（指标验收口径）
            if (actionDetail != null && !actionDetail.isBlank()) {
                try {
                    growthSpacePort.recordDecisionInSpace(ch.projectId(),
                            com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), actionDetail);
                } catch (Exception e) {
                    log.debug("[Thinking] 空间命中记录失败（静默）: char={} : {}", ch.characterId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            // 护栏自身失败 → 放行（零阻断：护栏是保护网，不是决策前置条件）
            log.warn("[Thinking] 护栏校验失败（放行决策）: char={} : {}", ch.characterId(), e.getMessage());
        }
        return decision;
    }

    /**
     * 决策后处理：
     * 三条护栏（stage_compliance / space_compliance / developmental_knowledge_bound——
     * blocked → 程序化 continue 兜底；通过 → 记录「空间内/空间外」命中指标）+
     * 前瞻推演记录 + S2 沙盘 npc:thought 想法气泡。
     *
     * @param ch 角色实体
     *
     * @param decision 已解析决策 Map（内部规范）
     *
     * @return 原决策（放行）或 continue 决策（护栏拦截后兜底）
     */
    private Map<String, Object> postProcessDecision(CharacterProfileView ch, Map<String, Object> decision) {
        // 三条护栏：决策解析后、执行前校验——
        // stage_compliance（INFANT 无自主行动）/ space_compliance（与硬门控禁止项冲突、
        // 硬约束开启时不在空间内）/ developmental_knowledge_bound（知识盲区）。
        // blocked → 程序化 continue 兜底（真实的人被规则/能力拦住时就是继续当前行为，
        // 不凭空切换行动）；通过 → 记录「空间内/空间外」命中指标。
        decision = applyGrowthGuards(ch, decision);
        // ：前瞻推演记录（本次决策为前瞻会话（STIMULUS 且触发命中）时，
        // 把 AI 输出的候选行动/最终行动落 actor_foresight_record；无会话零成本跳过）
        if (foresightService != null) {
            try {
                foresightService.recordIfOpen(ch.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), decision);
            } catch (Exception e) {
                log.warn("[Thinking] 前瞻记录失败（不影响决策主流程）: char={} : {}", ch.characterId(), e.getMessage());
            }
        }
        // S2 沙盘 npc:thought（T1 决策源）：AI 决策产物 → 想法气泡（去重；失败静默不阻断决策）
        publishDecisionThought(ch, decision);
        return decision;
    }

    /**
     * 空间候选选择（公开，BrainStrategy SpaceChoiceStrategy 委托）：空间有效 +
     * space_decision 场景开时，特殊 NPC 的 action 决策由 决策模型 在空间 possible_actions +
     * 通用三项内选择（sample 直接采纳，无升级阈值——沿 crowd 先例；差异=真人随机波动）。
     * precondition 程序化优先 + 语义条件 boolean 批量（1 state 多题一次前向）；
     * 选中候选纯程序化映射 ReAct 决策 Map（{@link SpaceChoiceMapper}）。
     * <p>决策前空间保障内置于本方法（空间缺失/过期才 AI 生成，有效直接复用零成本；
     * null gameSecond 视为有效，零阻断）。</p>
     *
     * @param ch 角色实体
     *
     * @param situation 当前情境（可空；非空时截断注入判定情境文本，事件/刺激语义进判定）
     *
     * @return 内部规范决策 Map（null=未启用/空间无效/判定失败 → 调用方回退 Qwen 现状）
     */
    public Map<String, Object> trySpaceDecision(CharacterProfileView ch, String situation) {
        // 判定闸与空间链都在端口后面——端口缺席即整条快判路径不可用（回退 AI 深思）
        if (ch == null || ch.projectId() == null) {
            return null;
        }
        try {
            // 到期事实让路：空间快判只从当前空间候选里挑，天然看不见「一小时后还银币」
            // 这类跨地点约定；存在待处理事实时直接回退 AI 深思（action_gen）。
            if (worldFactDecisionSignal.hasActionableFact(ch.projectId(),
                    com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), null)) {
                AgentCallContext.recordStep(ch.projectId(), "agent_decision", "brain_strategy",
                        "space_decision 让路：存在待处理世界事实（6 游戏小时内到期），交给 AI 深思", 0);
                return null;
            }
            // 决策输入统一补齐（闭环修复）：空间快判同样是一次决策——情境必须含
            // 感知与【我所知道的事】，否则第三人称事实（public/location）无法影响选择。
            situation = ensureDecisionSituation(ch, situation);
            // P0-1 世界状态进入快判：段2F 的单行版（此地刚有什么变化 / 镇上近来的动静）。
            // 只给一行——0.6B 判定层要的是具体钩子，整段世界描述会撑爆报文（超时事故）。
            if (aiContextInjector != null) {
                try {
                    Long gs = worldClockService == null ? null
                            : worldClockService.currentEngineGameSecond(ch.projectId());
                    String hint = aiContextInjector.localityHint(ch.projectId(),
                            com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()), gs);
                    if (hint != null && !hint.isBlank()) {
                        situation = situation == null || situation.isBlank()
                                ? hint : situation + "\n" + hint;
                    }
                } catch (Exception e) {
                    log.debug("[Thinking] 段2F 单行版注入失败（跳过）: char={} : {}", ch.characterId(), e.getMessage());
                }
            }
            // 主动记忆检索【主动想起】段（决策全局自问命中时）：拼入 决策模型 判定情境文本
            // 首部（buildSpaceStateText 对 situation 尾部截断 300 字——段在首部保活，快判
            // 路径也能被「主动想起的记忆」影响；未命中/无段 → 原样行为零影响）
            String proactive = AgentCallContext.readProactiveSegment();
            if (proactive != null && !proactive.isBlank()) {
                situation = situation == null || situation.isBlank()
                        ? proactive : proactive + "\n" + situation;
            }
            // MUSE 策略切换【策略偏好】段（策略链内 FamiliarityStrategy 命中时）：同样拼入
            // 决策模型 判定情境文本首部（快判路径也被「保守/激进」偏好引导；未命中/均衡 →
            // 原样行为零影响）
            String strategyPreference = AgentCallContext.readStrategyPreference();
            if (strategyPreference != null && !strategyPreference.isBlank()) {
                situation = situation == null || situation.isBlank()
                        ? strategyPreference : strategyPreference + "\n" + situation;
            }
            // 潜在世界预测注入（P1 ③-2）：决策模型 快判只拼程序化趋势摘要（零 AI 零缓存——
            // 历史快照环比，事实锚点；AI 预测段留给深思/前瞻通道，快判保持低延迟）。
            // 同样拼入判定情境文本首部（快判路径也能感知「世界在变」；无趋势 → 原样零影响）
            try {
                String worldTrend = worldOutlookService.outlookTrendSummary(ch.projectId());
                if (worldTrend != null && !worldTrend.isBlank()) {
                    situation = situation == null || situation.isBlank()
                            ? worldTrend : worldTrend + "\n" + situation;
                }
            } catch (Exception e) {
                log.warn("[Thinking] 世界走向趋势摘要获取失败（跳过快判注入）: char={} : {}",
                        ch.characterId(), e.getMessage());
            }
            Long projectId = ch.projectId();
            String npcRef = com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId());
            boolean gateOn = decisionGatePort.enabled(com.holzyn.actor.shared.port.decision.DecisionGatePort.SCENE_SPACE_DECISION);
            if (!gateOn) {
                // 判定层关闭：需要语义裁决的空间快判不可用，但「社交聚集」是 0 AI 的纯程序化选择
                // （候选自带目标地点，无需裁决）。这里只走这一步，端口内部只会返回聚集候选；
                // 没有聚集候选 → null，行为与修复前完全一致（回退 AI 深思/程序化兜底）。
                return pickGatheringWhenGateOff(ch, projectId);
            }
            // 决策前空间保障：空间缺失/过期才 AI 生成，有效直接复用（零成本）；感知情境里的
            // 空间段由 PerceptionService 注入（调用方已先 buildSituation/感知组装），此处为兜底
            // 保障：确保 AI 决策发生时空间恒有效。null gameSecond 视为有效，零阻断。
            ensureDecisionSpace(ch);
            // 候选池/前置条件/距离标注/判定整条链已收进 SpaceDecisionPort.pickSpace；
            // 决策链只负责「情境文本 + 生理低值候选」这两样只有它才知道的输入。
            Long gameSecond = worldClockService == null ? null
                    : worldClockService.currentEngineGameSecond(projectId);
            String npcRefOfChar = com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId());
            com.holzyn.actor.shared.dto.character.NpcInnerStateView st = npcStateService.innerStateOf(projectId, npcRefOfChar);
            // 生理低值候选（npc 侧查；命中 → 抑制通用轻行动）与判定情境文本在调用方组装
            java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> physio =
                    java.util.List.of();
            boolean suppressLight = false;
            java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> injectable =
                    physioNeedService.injectableCandidates(projectId, ch.characterId());
            if (injectable != null && !injectable.isEmpty()) {
                physio = injectable;
                suppressLight = physioNeedService.suppressLight(projectId, ch.characterId());
            }
            // 判定情境文本（含空间文档的主导内心念头）
            String innerThought = spaceDecisionPort.innerThoughtOf(projectId, npcRefOfChar);
            String spaceStateText = buildSpaceStateText(ch, st, innerThought, situation);
            // 空间快判同样属于一次决策输入：把 stateVersion + 情境快照留证
            // （user_prompt 内含【我所知道的事】，供 L6 第三人称事实核对）。
            recordDecisionInputVersion(ch, spaceStateText, spaceStateText);
            com.holzyn.actor.shared.dto.agent.SpacePickView picked = spaceDecisionPort.pickSpace(new com.holzyn.actor.shared.dto.agent.SpacePickQuery(
                            projectId, ch.characterId(), gameSecond, ch.currentActivity(), ch.location(),
                            spaceStateText, physio, suppressLight));
            com.holzyn.actor.shared.dto.agent.SpaceChoiceView chosen = picked == null ? null : picked.chosen();
            if (chosen == null) {
                return null;
            }
            // 纯程序化映射 ReAct 决策 Map（新键+旧键双写，下游执行链零改动）
            Map<String, Object> decision = com.holzyn.actor.shared.util.DecisionTexts.spaceDecision(
                    chosen.key(), chosen.action(), chosen.target(), chosen.generic(),
                    ch.currentActivity(), picked.considered());
            if (decision == null) {
                return null;
            }
            AgentCallContext.recordStep(projectId, "agent_decision", "thinking",
                    "空间候选选择（决策模型 space_decision）：候选 " + picked.candidateCount()
                            + " 项 → 选中「" + truncate(String.valueOf(chosen.action()), 40) + "」", 0);
            log.info("[Thinking] 空间候选选择（决策模型）: char={} 选中={} 候选={} 项",
                    ch.characterId(), chosen.action(), picked.candidateCount());
            return decision;
        } catch (Exception e) {
            log.warn("[Thinking] 空间候选选择失败（回退 Qwen/程序化）: char={} : {}",
                    ch.characterId(), e.getMessage());
            return null;
        }
    }

    /**
     * 判定层关闭时的社交聚集直选（0 AI）。
     *
     * <p><b>为什么保留这一条</b>：「独处的人去茶馆坐坐」不需要语义裁决——候选自带目标地点，
     * 判定层关不关都不影响这件事该不该做。修复前判定层一关，整条空间快判链直接返回 {@code null}，
     * 于是整轮运行里聚集机制一次都没触发（实测 4 个游戏日 0 次）。这里只做「挑一个聚集候选」，
     * 没有聚集候选仍然返回 {@code null}，AI 深思/程序化兜底路径完全不变。</p>
     *
     * @param ch 角色档案视图
     *
     * @param projectId 项目 ID
     *
     * @return 决策 Map（来源已打标为程序化兜底）；无聚集候选时 {@code null}
     */
    private Map<String, Object> pickGatheringWhenGateOff(CharacterProfileView ch, Long projectId) {
        if (ch == null || ch.characterId() == null || projectId == null) {
            return null;
        }
        try {
            Long gs = worldClockService == null ? null : worldClockService.currentEngineGameSecond(projectId);
            if (gs == null) {
                return null;
            }
            com.holzyn.actor.shared.dto.agent.SpacePickView pick = spaceDecisionPort.pickSpace(
                    new com.holzyn.actor.shared.dto.agent.SpacePickQuery(projectId, ch.characterId(), gs,
                            ch.currentActivity(), ch.location(), "", java.util.List.of(), false));
            com.holzyn.actor.shared.dto.agent.SpaceChoiceView gather = pick == null ? null : pick.chosen();
            if (gather == null) {
                return null;
            }
            Map<String, Object> decision = com.holzyn.actor.shared.util.DecisionTexts.spaceDecision(
                    gather.key(), gather.action(), gather.target(), gather.generic(),
                    ch.currentActivity(), pick.considered());
            if (decision == null) {
                return null;
            }
            log.info("[Thinking] 判定层关闭，社交聚集程序化决定: char={} 目标={}（0 AI）",
                    ch.characterId(), gather.target());
            // 0 AI 产出必须打标，否则「AI 决策数」里会混进假账（决策来源可追溯口径）
            return DecisionSources.tag(decision, DecisionSource.FALLBACK_PROGRAMMATIC);
        } catch (Exception e) {
            log.debug("[Thinking] 判定层关闭时社交聚集失败（跳过）: char={} : {}", ch.characterId(), e.getMessage());
            return null;
        }
    }

    /** 空间判定情境文本（判据自包含：时刻/当前行动/地点/状态/内心念头/事件刺激）。 */
    private String buildSpaceStateText(CharacterProfileView ch,
                                       com.holzyn.actor.shared.dto.character.NpcInnerStateView st,
                                       String innerThought,
                                       String situation) {
        StringBuilder sb = new StringBuilder();
        String who = ch.name() == null || ch.name().isBlank() ? "this character" : ch.name();
        sb.append(who);
        sb.append(" right now ").append(ch.currentActivity() == null || ch.currentActivity().isBlank()
                ? "is busy with something of their own"
                // Activity text often opens with the character's own name, and appending it to
                // "who is doing what" would repeat the same fact twice.
                : com.holzyn.actor.shared.util.ActionTexts.stripLeadingName(
                ch.currentActivity().trim(), who));
        if (ch.location() != null && !ch.location().isBlank()) {
            sb.append(", at ").append(ch.location().trim());
        }
        if (worldClockService != null) {
            try {
                Long h = worldClockService.currentGameHour(ch.projectId());
                if (h != null) {
                    sb.append(", around ").append(h % 24L).append(":00");
                }
            } catch (Exception e) {
                log.debug("[Thinking] 时刻读取失败（跳过）: {}", e.getMessage());
            }
        }
        if (st != null) {
            java.util.List<String> flags = new java.util.ArrayList<>();
            if (st.hunger() != null && st.hunger() < 40) {
                flags.add("hungry");
            }
            if (st.thirst() != null && st.thirst() < 40) {
                flags.add("thirsty");
            }
            if (st.energy() != null && st.energy() < 40) {
                flags.add("tired");
            }
            if (st.social() != null && st.social() < 40) {
                flags.add("a little restless");
            }
            if (!flags.isEmpty()) {
                sb.append(", ").append(String.join(", ", flags));
            }
        }
        if (innerThought != null && !innerThought.isBlank()) {
            // The inner thought is injected in full: there is no character cap on it.
            sb.append(". Inner thought: ").append(innerThought.trim());
        }
        if (situation != null && !situation.isBlank()) {
            // The situation is injected in full: there is no character cap on it.
            sb.append(". Situation: ").append(situation.trim());
        }
        sb.append(".");
        return sb.toString();
    }

    /**
     * 程序化兜底：基于角色当前行为继续（：continue=程序化兜底，AI 不可用/预算用尽
     * 时「继续当前行为」而非凭空生成新行动——真实的人不会因决策系统失效就切换行动）。
     */
    private Map<String, Object> programmaticDecision(CharacterProfileView ch) {
        return com.holzyn.actor.domain.agent.prompt.DecisionReActParse.continueDecision(
                ch == null ? null : ch.currentActivity());
    }

    /**
     * 组装角色人设摘要（行动生成 Prompt 输入）。
     */
    private String buildPersonaSummary(CharacterProfileView ch) {
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(ch.name());
        if (ch.title() != null && !ch.title().isBlank()) {
            sb.append(" (").append(ch.title()).append(")");
        }
        sb.append("; importance: ").append(ch.importance() == null ? 1 : ch.importance());
        if (ch.currentActivity() != null && !ch.currentActivity().isBlank()) {
            sb.append("; doing now: ").append(ch.currentActivity());
        }
        if (ch.location() != null && !ch.location().isBlank()) {
            sb.append("; location: ").append(ch.location());
        }
        try {
            List<String> bits = new ArrayList<>();
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "personality", "traits_summary"));
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "values", "life_goals"));
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "habits", "micro_movements"));
            if (!bits.isEmpty()) {
                sb.append("; persona: ").append(String.join(", ", bits));
            }
        } catch (Exception ignored) {
            // A persona that fails to parse simply contributes nothing.
        }
        return sb.toString();
    }

    /**
     * 主决策 ToM 推断深度段（按角色卡 OCEAN 宜人性×神经质；角色卡缺失/解析失败
     * 返回空串=不注入，零阻断）。
     */
    private String tomSectionOf(CharacterProfileView ch) {
        try {
            String persona = (personaService.latestPersonaJson(ch.characterId()).orElse(null));
            return com.holzyn.actor.domain.agent.runtime.TomInference.segmentOf(persona);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 从角色卡 persona_json 提取第一条行为模式（程序化兜底依据）。
     */
    private String firstBehavior(CharacterProfileView ch) {
        try {
            // ：v2 档案里的"行为模式"= dims.habits.micro_movements（旧平铺键 behaviorPatterns 已废弃——
            // 继续按旧键取会命中 MissingNode，本方法恒返回 null，决策情境会静默丢掉行为倾向位元）。
            java.util.List<String> behaviors = personaService.textsOf(ch.characterId(), "dims", "habits", "micro_movements");
            if (!behaviors.isEmpty()) {
                return behaviors.get(0);
            }
        } catch (Exception ignored) {
            // 忽略解析失败
        }
        return null;
    }

    /**
     * 解析脑力档位（brainProfile 权威配置源）：special:{id} 解析 → brain_level；失败/缺失返回 null。
     */
    private String resolveBrainLevel(CharacterProfileView ch) {
        if (ch == null || ch.characterId() == null) {
            return null;
        }
        try {
            com.holzyn.actor.shared.dto.character.AgentProfileView profile =
                    brainProfileService.resolveByRef(com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()));
            return profile == null ? null : profile.brainLevel();
        } catch (Exception e) {
            log.warn("[Thinking] 脑力配置解析失败（按缺省管线继续）: char={} : {}", ch.characterId(), e.getMessage());
            return null;
        }
    }

    /**
     * 数组字段到摘要片段。
     */
    private void appendBits(List<String> bits, JsonNode node, int max) {
        if (node.isArray()) {
            node.forEach(n -> {
                String v = n.asText("");
                if (!v.isBlank() && bits.size() < max) {
                    bits.add(v);
                }
            });
        }
    }

    /**
     * 字符串截断到指定长度（角色状态字段长度约束）。
     */
    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > max ? t.substring(0, max) : t;
    }
}
