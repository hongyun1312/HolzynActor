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

package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.error.PageResult;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.crowd.dto.OrdinaryNpcDTO;
import com.holzyn.actor.domain.crowd.entity.ActorCrowdRuntime;
import com.holzyn.actor.domain.crowd.entity.ActorNpcFieldDict;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.state.service.CrowdDecisionParse;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.crowd.repository.ActorCrowdRuntimeRepository;
import com.holzyn.actor.domain.crowd.repository.ActorNpcFieldDictRepository;
import com.holzyn.actor.domain.crowd.vo.FieldDictPreviewVO;
import com.holzyn.actor.domain.crowd.vo.FieldDictVO;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcDraftVO;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcVO;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.world.WorldMacroLedgerPort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 普通型 NPC 服务。
 * <p>职责：承载普通型 NPC 的全部业务逻辑——
 * ① 单表 CRUD + 多字段筛选/排序/分页/统计；
 * ② 标准字段数据（字段字典）：AI 依据世界观一次性拟定种族(含次级种族)/归属/职业的标准值
 * （每条含出处、严格符合世界观），并选出主/次分类字段（一主一次，供人群分组/调度）；
 * 所在地复用世界观地点表（生成时可合理补充）；预览确认后整体保存，可重新生成/手动增删；
 * ③ AI 批量生成：依据世界观 + 字段字典 + 地点清单生成居民（≤500；带档案生成时每批
 * {@code holzyn.actor.crowd.npc-persona-batch-size} 人、默认 5，SSE 逐条推送），
 * 字段必须从字典/地点中选取，避免 OOC；不含关系（关系在 NPC 生成后单独生成，写入关系表）；
 * <b>每批同时产出每位居民的 11 维档案</b>（{@code ordinary_npc_gen} 模板 v2 契约），
 * 档案在确认落库时随行写入（见下方「居民 11 维档案的落库链路」）；
 * ④ 调度：定时任务走程序化状态机（零成本），手动「AI 调度」走两级 AI
 * （项目级：按主/次分类字段分组 + 归属 下发指令 → 归属级：合并归属指令 + 相关主分类分组指令
 * 逐人输出状态/行动，失败降级程序化）；
 * ⑤ 环境摘要：聚合项目级调度快照供对话/行动注入。</p>
 * <p><b>「角色档案统一重构」适配口径（本文件强制遵守）</b>：</p>
 * <ul>
 * <li><b>单一主表</b>：普通型 NPC = {@code actor_profile} 中 {@code type='common'} 的行
 * （历史 {@code actor_profile_ordinary} 表与 {@code ActorOrdinaryNpc} 实体已物理废弃）；
 * 本服务所有"普通型"查询/计数/删除一律带 {@link NpcRefs#TYPE_COMMON} 类型过滤；</li>
 * <li><b>运行态唯一家</b>：作息状态机的 {@code state} / {@code lastAction} / {@code dailyPlanJson}
 * 三个字段已从档案迁出，权威在 {@code actor_state.activity_state} / {@code .last_action} /
 * {@code .daily_plan_json}——本服务一律经 {@link NpcActivityStateService} 读写，
 * <b>绝不</b>再从 {@link ActorCharacter} 上取这三个字段；</li>
 * <li><b>批量优先</b>：调度/计划循环先用 {@link NpcActivityStateService#activityStateByRef}、
 * 各取一次全量，循环内只读内存 Map，循环结束用
 * 一次性写回（避免 500 居民 × 逐小时 tick 的 N+1 查库）；</li>
 * <li><b>统一身份</b>：跨模块引用一律 {@link NpcRefs#of(Long)} → {@code npc:{id}}，
 * 不手写 {@code "crowd:"}/{@code "special:"} 前缀。</li>
 * </ul>
 * <p><b>居民 11 维档案的落库链路</b></p>
 * <ol>
 * <li><b>谁调 AI</b>：{@link #generateStream}——批量生成路径不变，仍是一次调用生成一批居民
 * （有效批大小见 {@link #effectiveBatchSize()}）；</li>
 * <li><b>谁解析</b>：{@link #parseGeneratedResidents}（模板元素 = 9 个结构列键 + 契约三键
 * {@code schema_version/dims/_sources} 同处元素顶层，故元素 JSON 可直接交
 * {@code PersonaJson.readQuietly} 解析为 11 维档案）；</li>
 * <li><b>谁暂存</b>：{@link #pendingPersonaJson}（键 = 项目 + 姓名）。为什么必须暂存：生成阶段只有草稿，
 * {@code actor_profile} 行（profileId）要等用户确认后 {@link #batchSave} 才创建，而
 * <li><b>谁落库</b>：{@link #batchSave}（每落一行：取回暂存 → {@code PersonaJson.readQuietly}
 * → {@code PersonaService.savePersona(profileId, profile, "generated")}），③⑤⑥ 由档案服务分派到
 * 各自权威模块、其余留在 {@code persona_json}；<b>本服务绝不自己拼 persona_json</b>。</li>
 * </ol>
 * <p><b>零阻断</b>：解析失败 / 维度全空 / 暂存缺失 → {@code log.warn}（原文截断 {@link #RAW_LOG_LIMIT}
 * 字符）后跳过该人——不抛异常、不阻断批量、不写脏档案，居民结构列照常入库。</p>
 * <p><b>成本口径</b>：档案与结构列同批产出，<b>不增加 AI 调用次数</b>；代价是单批人数从 30 收窄到
 * {@link #GEN_PERSONA_BATCH_DEFAULT}（默认 5；单人 11 维 JSON 约 1.5-2.2k token，30 人必撞 16384 输出上限），
 * 例如「生成 15 人 = 3 次调用」（纯结构列口径为 1 次）。兜底开关 {@link #npcPersonaFallbackBootstrap}
 * （默认关）打开后，暂存缺失的居民逐人回退两段式建档 = <b>2 次 AI 调用/人</b>。</p>
 * <p>纯逻辑（字段字典清洗/草稿解析/状态机/行动描述/分组概览）抽为静态方法便于单元测试。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrdinaryNpcService {

    /** AI 生成单批居民数（控制单次输出 token，保证质量） */
    public static final int BATCH_SIZE = 30;
    /** AI 生成数量上限 */
    public static final int MAX_NPC = 500;
    /** AI 调用重试次数 */
    private static final int MAX_RETRY = 2;
    /** 生成居民单次 AI 输出 token 上限（每批 30 人 × 详情 200 字） */
    private static final int NPC_MAX_TOKENS = 16384;
    /** 字段字典拟定单次 AI 输出 token 上限 */
    private static final int DICT_MAX_TOKENS = 8192;
    /** 调度单次 AI 输出 token 上限 */
    private static final int SCHEDULE_MAX_TOKENS = 8192;
    /** 分组指令截断（解析回填存储保护） */
    private static final int DIRECTIVE_MAX = 500;
    /** 字段字典每字段一级上限 / race 二级每类上限 */
    private static final int DICT_L1_MAX = 30;
    private static final int DICT_L2_MAX = 20;

    // 字段名常量（字段字典 + 主/次分类字段共用）
    public static final String FIELD_RACE = "race";
    public static final String FIELD_AFFILIATION = "affiliation";
    public static final String FIELD_OCCUPATION = "occupation";
    private static final Set<String> CLASSIFY_FIELDS = Set.of(FIELD_RACE, FIELD_AFFILIATION, FIELD_OCCUPATION);

    /** 字段长度上限（与实体/DTO 对齐，服务层兜底截断） */
    private static final int NAME_MAX = 50;
    private static final int GENDER_MAX = 20;
    private static final int RACE_MAX = 50;
    private static final int SUB_RACE_MAX = 50;
    private static final int AFFILIATION_MAX = 100;
    private static final int LOCATION_MAX = 100;
    private static final int OCCUPATION_MAX = 50;
    private static final int FIELD_MAX = 20;
    private static final int SOURCE_MAX = 1000;
    private static final int DETAIL_MAX = 4000;
    private static final int ACTION_MAX = 255;

    // ==================== 收口：居民 11 维档案（契约 §7 缺口） ====================

    /** 带档案的居民生成单批人数默认值（与 {@code holzyn.actor.crowd.npc-persona-batch-size} 默认值一致） */
    private static final int GEN_PERSONA_BATCH_DEFAULT = 5;

    /**
     * 生成 → 确认之间暂存的 11 维档案上限（条；超出按插入顺序淘汰最旧的一批）。
     * <p>为什么需要上限：暂存只是"预览确认"这个交互窗口的过渡态（正常几分钟内就被 {@link #batchSave}
     * 取走），但用户放弃确认时它不会自动清空，故必须有硬上限兜底（500 居民 × 单人 1.5-2.2k token
     * 的档案 ≈ 1-3MB 量级，2000 条足够覆盖多项目并发）。</p>
     */
    private static final int PENDING_PERSONA_MAX = 2000;

    /** 解析失败时原始 AI 输出的日志截断长度（超出丢弃，避免日志爆行） */
    private static final int RAW_LOG_LIMIT = 500;

    /**
     * Excerpt length for a batch reply that could not be parsed.
     *
     * <p>Longer than {@link #RAW_LOG_LIMIT} because this excerpt has to answer one question: where did
     * the reply stop being JSON? A 500-character head cannot reach the break in a 9,000-token batch.</p>
     */
    private static final int PARSE_LOG_LIMIT = 900;

    /** 居民 11 维档案的落库来源标记（{@link PersonaService#savePersona} 的 source 入参） */
    private static final String SOURCE_GENERATED = "generated";

    // ====================：批量决策 Prompt 分片输入（本轮升级） ====================

    /**
     * 归属级批量调度的档案分片场景码（{@code PersonaService.renderShardsForScene} 的场景码）：
     * 组合为 S1 身份锚定 + S2 人格与价值观 + S4 身体与生理 + S6 习惯与日常 + S8 社会面具
     * （见 {@code PersonaSchema.SCENE_SHARDS}；约 1049 字符 ≈ 650 token/人）。
     */
    static final String SCENE_NPC_CROWD_DECISION = "npc_crowd_decision";

    /**
     * 对外契约「成员类型 / 事件类型」值（<b>全文件唯一一处</b>，不散落字面量）。
     * <p><b>收敛完成：值 = {@code common}</b>。 曾保留历史 {@code crowd}
     * （当时事件总线白名单与沙盘前端按 {@code crowd} 判定，改值会静默错档）。 同步收敛三处：</p>
     * <ul>
     * <li>事件总线：{@code ActorEventFields.KINDS / SOURCES} 白名单已同时登记 {@code common} 与
     * {@code crowd}（新写入一律 {@code common}，历史 {@code crowd} 行读取兼容，两值都按"居民活动"渲染）；</li>
     * <li>世界沙盘前端：{@code sandbox3d/npcMarkers.js}、{@code labelLayer.js} 判定已改为
     * {@code npcType !== 'crowd' && npcType !== 'common'}（两种值都按普通居民渲染）；</li>
     * <li>群聊成员：前端成员筛选与「居民」标签已兼容两种值。</li>
     * </ul>
     * <p>本文件内其余位置一律引用本常量，改值只在此一处。</p>
     */
    static final String CONTRACT_TYPE_COMMON = NpcRefs.TYPE_COMMON;

    private final ActorCharacterRepository npcRepository;
    private final ActorNpcFieldDictRepository fieldDictRepository;
    private final ActorCrowdRuntimeRepository runtimeRepository;
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private final WorldSeedPort worldSettingRepository;
    private final LocationQueryPort worldLocationRepository;
    private final com.holzyn.actor.shared.port.IdentityPort identityPort;
    private final AiGateway aiChatGateway;
    private final com.holzyn.actor.shared.port.UsageMeter usageMeter;
    private final com.holzyn.actor.shared.port.PromptCatalog promptCatalog;
    private final SimClock worldClockService;
    private final com.holzyn.actor.shared.port.world.WorldEventPublishPort worldEventPublishPort;
    private final com.holzyn.actor.shared.port.world.WorldEventQueryPort worldEventQueryPort;
    private final ObjectMapper objectMapper;
    /** BrainProfile：普通 NPC 生成入库自动建脑力配置行（ensureProfile 失败仅告警，不阻断业务） */
    private final com.holzyn.actor.shared.port.agent.AgentBrainPort agentBrainPort;
    /** 运行态访问器：作息状态机 state/lastAction/dailyPlanJson 唯一读写入口（actor_state） */
    private final NpcActivityStateService npcActivityStateService;
    /** 人格档案端口：批量决策 Prompt 读 11 维分片 / 建档 / 空档案判定（无档案返回空串 → 回退扁平字段兜底） */
    private final com.holzyn.actor.shared.port.growth.PersonaPort personaPort;

    /**
     * Relation web of this world, read for the open slots a resident batch fills.
     *
     * It is a port rather than the worldgen service because the web is authored by world
     * generation and this module only consumes the demand; the fill step must keep working when the
     * web is missing, which is why every call here degrades to "no slots" instead of failing.
     */
    private final RelationWebPort relationWebPort;

    /** Settles the filled slots once the resident rows exist; failures cost edges, never the batch. */
    private final RelationFillSettlement relationFillSettlement;

    /**
 * 确定性随机源（施工图 §4.6 / P150）。
     *
     * <p><b>它取代的是「一个 Stream 贯穿整个循环」</b>：改造前 {@code scheduleProgrammaticByGameHour}
     * 在循环外建一个 {@code new Random()}，循环内每个居民都从同一条流里取——于是「谁先被调度」决定了
     * 「抽到什么」，而居民顺序来自数据库返回顺序。现在每个居民每个用途各自派生，顺序不再影响结果。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /** 确定性随机的模块标识。 */
    private static final String RANDOM_MODULE = "npc";

    /**
     * 代理运行时端口（run_mode 与 AI 预算闸）。
     *
     * <p>原先是 {@code ActorWorldEngineRepository} + {@code BudgetGuard} 两个字段注入；
     * 两者都属于「运行时状态」，收成一个契约入口后不再各引一次 agent 内部类。</p>
     *
     * <p><b>字段名沿用 legacy 的 {@code engineRepository}</b>：R03 冻结库按
     * {@code 类名.字段名} 记违规、只减不增，改名即算新增违规（AGENTS §8.1.2 补充）。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.agent.AgentRuntimePort engineRepository;

    /**
     * 调用追踪上下文（{@code AiCallContext} 的契约面；null=不追踪，调用照常）。
     *
     * <p><b>为什么是 setter 注入</b>：本类原先没有「追踪上下文」依赖（legacy 直接调
     * {@code AiCallContext} 静态方法），字段注入会新增一条 R03 违规、把
     * {@code ArchitectureTest} 打红；setter 不在 R03 判定面内、语义等同。字段名沿用
 * legacy 的 {@code traceContextPort} 只为可读性。 契约收口时统一清零。</p>
     */
    private com.holzyn.actor.shared.port.TraceContextPort traceContextPort;

    /** 追踪上下文的 setter 注入口（见 {@link #traceContextPort} 的说明；null=不追踪） */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTraceContextPort(com.holzyn.actor.shared.port.TraceContextPort traceContextPort) {
        this.traceContextPort = traceContextPort;
    }

    /** 世界沙盘 S1：人群逐时调度后同步沙盘状态（字段注入保持构造器不变；居民状态/动作 → actor_sandbox_state） */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.SandboxStatePort worldSandboxStateService;

    /** 状态；字段注入保持构造器不变） */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.npc.state.service.NpcStateService npcStateService;

    /**
     * 宏观社会演化系统：人群行动微观入账挂钩（驱动/程序化双路径 → 宏观指标 折算流水）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private WorldMacroLedgerPort macroLedgerService;

    /** Shared mapper for static parsing helpers; avoiding a new instance per call. */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Reader for model replies that are almost JSON.
     *
     * <p>Batches are generated with {@code jsonMode=false} because the reply is a top-level array, and
     * long Chinese text values then arrive with literal newlines inside the string — which strict JSON
     * rejects. One such character used to drop the whole batch to zero residents even though every
     * object was complete, so the recovery path reads with these four allowances; the unquoted-name one
     * covers a property whose opening quote the model dropped.</p>
     */
    private static final ObjectMapper LENIENT = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .enable(JsonReadFeature.ALLOW_BACKSLASH_ESCAPING_ANY_CHARACTER)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
            .build();

    /**
     * A property name that lost its opening quote, as in {@code ,self_efficacy":{...}}.
     *
     * The tolerant reader accepts the name unprotected but keeps the trailing quote, so the key would
     * never bind to the record field it names and that whole dimension would be dropped. Quoting it
     * restores the key instead of silently losing the value.
     */
    private static final Pattern MISSING_KEY_QUOTE =
            Pattern.compile("([,{]\\s*)([A-Za-z_][A-Za-z0-9_]*)\"(\\s*:)");

    /**
     * An array bracket written where a property name belongs, as in {@code ,["dialect":}.
     *
     * No valid document opens an array and then writes a key and a colon, so the bracket is an
     * insertion; dropping it keeps the property and its value. Left alone, the brace tracking behind
     * it shifts by one frame and a complete resident is discarded.
     */
    private static final Pattern STRAY_ARRAY_OPEN =
            Pattern.compile("\\[\\s*(\"[^\"\\n]{1,64}\"\\s*:)");

    /**
     * Braces appended to a line that lost its tail.
     *
     * A record that finished writing every dimension and then omitted its closing braces is repaired;
     * a line with more than this many frames still open is not a record with a lost tail, and closing
     * it would pass a partial archive off as a whole one.
     */
    private static final int MAX_REPAIRED_CLOSERS = 2;

    /**
     * crowd 批量 AI（npc_crowd_decision 归属级）运行时停用判定——all-npc-hourly=true 时
     * 普通 NPC 已由世界引擎逐人决策（感知/思考/行动/空间全量消费），本批次调度不再做 AI 驱动，
     * 保留程序化状态机作 dormant 兜底（零 AI；手动调试端点仍可显式调 {@link #scheduleWithAi}）。
     */
    private boolean crowdBatchAiDisabled() {
        return crowdBatchAiByGrowth();
    }

    /**
     * 成长域开关投影（原 {@code growthProperties != null && isEnabled() && dispatch.allNpcHourly}）。
     *
     * <p><b>字段名沿用 legacy 的 {@code growthProperties}</b>（R03 冻结库按字段名记违规，见上）。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthProperties;

    /**
     * 成长域「全员逐时」开关（配置以端口形式读取，npc 不再 import {@code GrowthProperties}）。
     *
     * @return true=普通 NPC 已由世界引擎逐人决策
     */
    private boolean crowdBatchAiByGrowth() {
        return growthProperties.allNpcHourly();
    }

    /** 事件感知阈值：事件重要度 ≥ 该值视为可打断普通 NPC 当日计划的「重大事件」（默认 3） */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.crowd.event-disrupt-importance-threshold:3}")
    private int crowdEventImportanceThreshold;

    /**
     * 带档案的居民生成单批人数（默认 {@link #GEN_PERSONA_BATCH_DEFAULT}=5；上限为 {@link #BATCH_SIZE}）。
     * <p>为什么比纯结构列的 30/批小得多：每位居民要同时产出 11 维档案（单人 JSON 约 1.5-2.2k token），
     * 30 人会直接撞上 {@link #NPC_MAX_TOKENS}=16384 的输出上限并被截断，而截断=整批 JSON 报废；
     * 5 人约 8-11k token，留出模型超额与重试的余量。调大前请先确认所选模型的实际输出上限。</p>
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.crowd.npc-persona-batch-size:5}")
    private int npcPersonaBatchSize;

    /**
     * 暂存档案缺失时是否逐人回退两段式 AI 建档（默认 <b>关</b>）。
     * <p><b>成本</b>：两段式 = 2 次 AI 调用/人（15 位居民 = 30 次调用），且发生在 {@link #batchSave}
     * 的事务内（AI 调用数十秒级，会长时间占住数据库连接与确认请求），因此默认关闭，
     * 由运维按预算显式打开（{@code holzyn.actor.crowd.npc-persona-fallback-bootstrap=true}）。
     * 打开后只对"暂存缺失"的居民生效——正常链路零额外调用。</p>
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.crowd.npc-persona-fallback-bootstrap:false}")
    private boolean npcPersonaFallbackBootstrap;

    /**
     * 生成 → 确认之间的 11 维档案暂存（键 = projectId + '\u0000' + 姓名 → 档案 JSON 原文）。
     * <p><b>为什么需要它</b>：{@link #generateStream} 只产出"草稿"（不落库），{@code actor_profile} 行
     * 要等用户在预览里确认后 {@link #batchSave} 才创建——而
     * 故把同批产出的档案原文暂存在服务端（Spring 单例、进程内），落库时按"项目 + 姓名"取回，
     * <b>零额外 AI 调用</b>地补上 11 维档案。</p>
     * <p>上限 {@link #PENDING_PERSONA_MAX} 条、插入顺序淘汰；取走即消费（重复落库不写第二遍）。
     * 服务重启或用户在预览里改名会取不到——届时跳过档案、结构列照常入库（零阻断，可稍后补建）。</p>
     */
    private final Map<String, String> pendingPersonaJson = new LinkedHashMap<>();

    /**
     * 语言指纹维键（{@code PersonaSchema.Dims.VOICE} 的字面值）。
     * <p>npc 模块只依赖 {@code actor-shared} 契约、不引 growth 的档案模型，所以这里按维键字符串传；
     * 键名变更是档案契约级变更，会先在上游 {@code PersonaSchema} 落定，本常量随之同步。</p>
     */
    private static final List<String> VOICE_DIM = List.of("voice");

    /**
     * 语言指纹兜底线程（每任务一条虚拟线程）。
     * <p><b>为什么必须出事务</b>：人工新增居民走 {@link #create()}，它带 {@code @Transactional}；
     * 而补建语言指纹要调 AI（数十秒级）——架构不变量禁止在事务里调用 AI。做法是提交后再补，
     * 与档案服务「人物知识卡提交后同步」同一套路：新增照常秒回，指纹随后就位。</p>
     */
    private final java.util.concurrent.ExecutorService voiceBackfillExecutor =
            java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();

    /** 停机时收掉补建线程，避免虚拟线程泄漏 */
    @jakarta.annotation.PreDestroy
    void shutdownVoiceBackfillExecutor() {
        voiceBackfillExecutor.shutdown();
    }

    // ==================== 查询条件（多字段筛选 + 排序） ====================

    /**
     * 普通型 NPC 查询条件（列表/筛选/排序； 改为全部字段可筛可排序）。
     *
     * @param gender 性别（精确）
     *
     * @param race 种族（一级，精确）
     *
     * @param subRace 次级种族（二级，精确）
     *
     * @param affiliation 归属（精确）
     *
     * @param occupation 职业（精确）
     *
     * @param location 当前所在地（精确）
     *
     * @param keyword 关键词（匹配名称/种族/次级种族/归属/职业/地点/详情）
     *
     * @param ageMin 年龄下限（含）
     *
     * @param ageMax 年龄上限（含）
     *
     * @param sortBy 排序字段白名单：id/name/age/race/subRace/affiliation/occupation/location（空=id）
     *
     * @param sortDir asc/desc（默认 asc）
     */
    public record NpcQuery(String gender, String race, String subRace, String affiliation,
                           String occupation, String location, String keyword,
                           Integer ageMin, Integer ageMax, String sortBy, String sortDir) {
    }

    //

    /**
     * 分页查询（多字段筛选 + 排序）。
     * <p>单项目 ≤500 量级，内存筛选 + 排序 + 分页（稳定简单）。</p>
     * <p>只取主表 {@code type='common'} 的行；{@code state}/{@code lastAction}
     * 由 {@link NpcActivityStateService#activityByRef} <b>一次批量取全</b>后回填 VO
     * （不从实体读、不逐行查库）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param q 查询条件（字段筛选/关键词/年龄区间/排序）
     *
     * @param page 页码（从 1 开始）
     *
     * @param size 每页条数
     *
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<OrdinaryNpcVO> page(Long projectId, NpcQuery q, int page, int size) {
        requireProject(projectId);
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(1, size));
        List<ActorCharacter> all = commonNpcs(projectId).stream()
                .filter(n -> match(n, q))
                .sorted(sorter(q))
                .toList();
        // 运行态一次取全（actor_state → npcRef 索引），分页切片后按 ref 回填
        Map<String, NpcActivityStateService.ActivityUpdate> acts = npcActivityStateService.activityByRef(projectId);
        int total = all.size();
        int from = Math.min(total, Math.max(0, (p - 1) * s));
        int to = Math.min(total, from + s);
        List<OrdinaryNpcVO> list = all.subList(from, to).stream().map(n -> toVO(n, acts)).toList();
        return PageResult.of(list, total, p, s);
    }

    /**
     * 项目普通型 NPC（统一主表 {@code type='common'} 且未软删，按主键升序）。
     * <p>纪律：<b>任何"普通型 NPC"的查询都必须带类型过滤</b>——
     * 单表之后不带 type 的查询会把特殊型角色一起捞出来（人群调度/统计/生成去重全部受污染）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 普通型 NPC 列表（type=common、deleted=0）
     */
    private List<ActorCharacter> commonNpcs(Long projectId) {
        return npcRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(projectId, NpcRefs.TYPE_COMMON, 0);
    }

    /** 主表实体 + 运行态 → VO（运行态缺失按 idle 兜底） */
    private static OrdinaryNpcVO toVO(ActorCharacter n,
                                      Map<String, NpcActivityStateService.ActivityUpdate> acts) {
        NpcActivityStateService.ActivityUpdate u = acts == null ? null : acts.get(NpcRefs.of(n.getId()));
        return OrdinaryNpcVO.of(n, u == null ? null : u.state(), u == null ? null : u.lastAction());
    }

    /** 筛选匹配：各字段精确 + 年龄区间 + 关键词（纯静态可测） */
    static boolean match(ActorCharacter n, NpcQuery q) {
        if (q == null) return true;
        if (!blankOrEq(q.gender(), n.getGender())) return false;
        if (!blankOrEq(q.race(), n.getRace())) return false;
        if (!blankOrEq(q.subRace(), n.getSubRace())) return false;
        if (!blankOrEq(q.affiliation(), n.getAffiliation())) return false;
        if (!blankOrEq(q.occupation(), n.getOccupation())) return false;
        if (!blankOrEq(q.location(), n.getLocation())) return false;
        if (q.ageMin() != null && (n.getAge() == null || n.getAge() < q.ageMin())) return false;
        if (q.ageMax() != null && (n.getAge() == null || n.getAge() > q.ageMax())) return false;
        if (q.keyword() != null && !q.keyword().isBlank()) {
            String k = q.keyword().trim();
            boolean hit = contains(n.getName(), k) || contains(n.getGender(), k) || contains(n.getRace(), k)
                    || contains(n.getSubRace(), k) || contains(n.getAffiliation(), k)
                    || contains(n.getOccupation(), k) || contains(n.getLocation(), k) || contains(n.getDetail(), k);
            if (!hit) return false;
        }
        return true;
    }

    /** 空值匹配辅助：过滤值空白=不筛；否则与实体字段 trim 相等（实体为空按空串处理） */
    private static boolean blankOrEq(String filter, String value) {
        if (filter == null || filter.isBlank()) return true;
        String v = value == null ? "" : value.trim();
        return filter.trim().equals(v);
    }

    /** 排序比较器（白名单字段，null 值恒排最后——asc/desc 均如此；纯静态可测） */
    static Comparator<ActorCharacter> sorter(NpcQuery q) {
        String sortBy = q == null || q.sortBy() == null ? "" : q.sortBy().trim();
        Function<ActorCharacter, Object> value = switch (sortBy) {
            case "name" -> ActorCharacter::getName;
            case "age" -> ActorCharacter::getAge;
            case "race" -> ActorCharacter::getRace;
            case "subRace" -> ActorCharacter::getSubRace;
            case "affiliation" -> ActorCharacter::getAffiliation;
            case "occupation" -> ActorCharacter::getOccupation;
            case "location" -> ActorCharacter::getLocation;
            default -> n -> n.getId();
        };
        String dir = q == null || q.sortDir() == null ? "asc" : q.sortDir().trim();
        boolean desc = "desc".equalsIgnoreCase(dir);
        return (a, b) -> {
            Object va = value.apply(a);
            Object vb = value.apply(b);
            // null 值恒排最后（注意：直接 reversed() 会把 nullsLast 反转成 null 排最前，故手动处理）
            if (va == null && vb == null) return 0;
            if (va == null) return 1;
            if (vb == null) return -1;
            int c = compareValues(va, vb);
            return desc ? -c : c;
        };
    }

    /** 值比较（Comparable 直接比，否则字符串兜底） */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareValues(Object a, Object b) {
        if (a instanceof Comparable ca && b instanceof Comparable cb) {
            return ca.compareTo(cb);
        }
        return String.valueOf(a).compareTo(String.valueOf(b));
    }

    /**
     * 手动新增单个普通型 NPC。
     * <p>落库行为统一主表 {@code actor_profile} 且 <b>{@code type=common}</b>
     * （实体默认值是 special，必须显式指定，否则新居民不会出现在任何普通型查询里）；
     * 作息运行态暂无行，VO 按 {@code idle} 回填（首次调度时由状态模块惰性建行）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param dto 档案入参（名称必填）
     *
     * @return 新增后的 VO
     */
    @Transactional
    public OrdinaryNpcVO create(Long projectId, OrdinaryNpcDTO dto) {
        requireProject(projectId);
        validate(dto);
        ActorCharacter e = new ActorCharacter();
        e.setProjectId(projectId);
        // 统一主表路由列：普通型 NPC 必须显式打 type=common
        e.setType(NpcRefs.TYPE_COMMON);
        apply(e, dto);
        ActorCharacter saved = npcRepository.save(e);
        // BrainProfile：单条生成/手动新增普通 NPC 自动建脑力配置行（普通→light/auto(standard)/per_interval；
        // 幂等 ensureProfile，失败仅告警不阻断业务）
        ensureProfileQuietly(saved.getId());
        // 世界沙盘 S2：新增居民 → npc:join 广播 + 惰性建状态行（失败隔离不阻断新增）
        publishJoinQuietly(projectId, saved);
        // 人工新增没有生成期档案：至少把语言指纹建起来（提交后异步、1 次 AI 调用、失败不阻断）
        ensureVoiceAfterCommit(saved.getProjectId(), saved.getId(), saved.getName(), "手动新增");
        return toVO(saved, Map.of());
    }

    /**
     * 普通型 NPC（归属校验 + 类型校验）。
     * <p>运行态 {@code state}/{@code lastAction} 不在主表，
     * 回填 VO 时从 {@link NpcActivityStateService} 单条取（编辑回显用，非批量场景）。</p>
     *
     * @param id 主键
     *
     * @param dto 档案入参
     *
     * @return 更新后的 VO
     */
    @Transactional
    public OrdinaryNpcVO update(Long id, OrdinaryNpcDTO dto) {
        ActorCharacter e = requireOwned(id);
        validate(dto);
        apply(e, dto);
        ActorCharacter saved = npcRepository.save(e);
        String ref = NpcRefs.of(saved.getId());
        NpcActivityStateService.ActivityUpdate u = npcActivityStateService.activityOf(saved.getProjectId(), ref);
        return OrdinaryNpcVO.of(saved, u.state(), u.lastAction());
    }

    /**
     * 删除单个普通型 NPC（类型校验：只有 type=common 的行可经此入口删除）。
     *
     * @param id 主键
     */
    @Transactional
    public void delete(Long id) {
        ActorCharacter e = requireOwned(id);
        // 世界沙盘 S2：删除居民 → npc:leave 广播 + 移除状态行（失败隔离不阻断删除）
        publishLeaveQuietly(e.getProjectId(), e);
        npcRepository.delete(e);
    }

    /**
     * 批量删除（多选删除；逐条做 type=common 校验，特殊型角色一律跳过）。
     *
     * @param projectId 项目 ID
     *
     * @param ids 待删除主键列表
     *
     * @return 实际删除数
     */
    @Transactional
    public int batchDelete(Long projectId, List<Long> ids) {
        requireProject(projectId);
        if (ids == null || ids.isEmpty()) return 0;
        int n = 0;
        for (Long id : ids) {
            if (id == null) continue;
            // 统一主表：按 id + 项目定位后必须再校验 type=common，避免误删特殊型角色
            ActorCharacter e = npcRepository.findByIdAndProjectId(id, projectId)
                    .filter(ActorCharacter::isCommon)
                    .orElse(null);
            if (e == null) continue;
            // 世界沙盘 S2：批量删除同样广播 npc:leave + 移除状态行（失败隔离不阻断删除）
            publishLeaveQuietly(projectId, e);
            npcRepository.deleteById(id);
            n++;
        }
        log.info("[普通NPC] 项目 {} 批量删除 {} 条", projectId, n);
        return n;
    }

    /**
     * 批量入库（AI 生成预览确认后保存选中的草稿）。
     * 按名称与已存在 NPC（主表全类型）去重（重名跳过），逐条落库为 {@code type=common}。
     * <p><b>收口</b>：每落一行就取回生成期暂存的 11 维档案（键=项目+姓名），交
     * ③⑤⑥ 由档案服务分派到各自权威模块，本服务<b>绝不</b>自拼 persona_json；
     * 暂存缺失 / 解析失败 / 维度全空一律 {@code log.warn} 后跳过该人
     * （不抛异常、不阻断整批、不写脏档案）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param items 确认后的居民档案列表
     *
     * @return 实际入库数
     */
    public int batchSave(Long projectId, List<OrdinaryNpcDTO> items) {
        requireProject(projectId);
        if (items == null || items.isEmpty()) return 0;
        Set<String> used = new LinkedHashSet<>();
        // 统一主表后普通型与特殊型同表：重名判定一次取全（不再分两次查询）
        npcRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0)
                .forEach(n -> used.add(n.getName()));
        int saved = 0;
        List<RelationFillSettlement.Saved> filled = new ArrayList<>();
        for (OrdinaryNpcDTO dto : items) {
            if (dto == null || dto.name() == null || dto.name().isBlank()) continue;
            String nm = dto.name().trim();
            if (!used.add(nm)) continue;
            ActorCharacter e = new ActorCharacter();
            e.setProjectId(projectId);
            // 统一主表路由列：批量入库的居民同样必须显式打 type=common
            e.setType(NpcRefs.TYPE_COMMON);
            apply(e, dto);
            ActorCharacter persisted = npcRepository.save(e);
            // 收口（契约 §7 缺口）：把生成期暂存的 11 维档案交档案服务落库
            // （③→actor_state、⑤→actor_goal、⑥→actor_knowledge_doc，其余留 persona_json；零额外 AI 调用）
            persistPersonaQuietly(projectId, persisted);
            // BrainProfile：AI 生成批量入库的普通 NPC 自动建脑力配置行（幂等 ensureProfile，
            // 失败仅告警不阻断入库——单条建行失败不影响该批其他居民）
            ensureProfileQuietly(persisted.getId());
            // 世界沙盘 S2：批量入库同样广播 npc:join + 惰性建状态行（失败隔离不阻断入库）
            publishJoinQuietly(projectId, persisted);
            saved++;
            filled.add(new RelationFillSettlement.Saved(nm, persisted.getId()));
        }
        log.info("[普通NPC] 项目 {} 批量入库 {} 条（提交 {} 条）", projectId, saved, items.size());
        settleRelationFills(projectId, filled);
        return saved;
    }

    /** Closes the slots this batch filled; a failure here costs edges, never the inserted residents. */
    private void settleRelationFills(Long projectId, List<RelationFillSettlement.Saved> filled) {
        if (filled.isEmpty()) {
            return;
        }
        try {
            relationFillSettlement.settle(projectId, filled);
        } catch (RuntimeException e) {
            log.warn("[居民补位] 结算异常（居民已入库，不阻断）：project={}，原因={}", projectId, e.getMessage());
        }
    }

    /**
     * 为新建普通 NPC 幂等建脑力配置行。
     * <p>不建行不阻断业务：ensureProfile 失败仅告警（对齐方案「新建接入失败仅告警」）。</p>
     *
     * @param npcId 普通 NPC ID
     */
    private void ensureProfileQuietly(Long npcId) {
        try {
            agentBrainPort.ensureProfile("ordinary", npcId);
        } catch (Exception e) {
            // 脑力配置行建行失败不影响普通 NPC 入库（仅告警，启动补行可兜底）
            log.warn("[脑力配置] 新建普通 NPC 自动建行失败（不影响入库，启动补行兜底）: npc={} : {}",
                    npcId, e.getMessage());
        }
    }

    /**
     * 世界沙盘 S2：新增居民 → npc:join 广播 + 惰性建状态行（失败隔离，不阻断新增/入库）。
     * <p>身份用 {@link NpcRefs#of(Long)}（{@code npc:{id}}）；成员类型用
     * {@link #CONTRACT_TYPE_COMMON}（沙盘 SSE 与前端 3D 契约值，见该常量注释）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npc 已落库的居民
     */
    private void publishJoinQuietly(Long projectId, ActorCharacter npc) {
        try {
            worldSandboxStateService.publishJoin(projectId, NpcRefs.of(npc.getId()), CONTRACT_TYPE_COMMON, npc.getName());
        } catch (Exception e) {
            log.warn("[沙盘状态] 居民 join 广播失败（隔离继续）: npc={} : {}", npc.getId(), e.getMessage());
        }
    }

    /**
     * 世界沙盘 S2：删除居民 → npc:leave 广播 + 移除状态行（失败隔离，不阻断删除）。
     *
     * @param projectId 项目 ID
     *
     * @param npc 待删除的居民
     */
    private void publishLeaveQuietly(Long projectId, ActorCharacter npc) {
        try {
            worldSandboxStateService.publishLeave(projectId, NpcRefs.of(npc.getId()), CONTRACT_TYPE_COMMON, npc.getName());
        } catch (Exception e) {
            log.warn("[沙盘状态] 居民 leave 广播失败（隔离继续）: npc={} : {}", npc.getId(), e.getMessage());
        }
    }

    /**
     * Head count of the residents plus the distribution over the primary field, the secondary field, the
     * affiliation and the age bands, for the page header.
     *
     * Only rows of {@code type='common'} are counted. The primary and secondary fields are the ones the
     * scheduling runtime picked for this project, so an unconfigured field comes back empty.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> stats(Long projectId) {
        requireProject(projectId);
        List<ActorCharacter> all = commonNpcs(projectId);
        ActorCrowdRuntime rt = runtimeRepository.findByProjectId(projectId).orElse(null);
        String primary = rt == null ? null : rt.getPrimaryField();
        String secondary = rt == null ? null : rt.getSecondaryField();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total", all.size());
        r.put("primaryField", primary);
        r.put("secondaryField", secondary);
        r.put("byPrimary", fieldDistribution(all, primary));
        r.put("bySecondary", fieldDistribution(all, secondary));
        r.put("byAffiliation", fieldDistribution(all, FIELD_AFFILIATION));
        r.put("byAge", ageDistribution(all));
        return r;
    }

    /**
     * Age distribution of the residents, keyed by band label.
     *
     * It sits next to the field distributions because the generation plan is only worth anything if it can
     * be checked afterwards: a page that shows occupations but not ages cannot tell whether the town came
     * out young or ageing. Residents without an age are skipped.
     */
    private static Map<String, Long> ageDistribution(List<ActorCharacter> npcs) {
        Map<String, Long> by = new LinkedHashMap<>();
        for (AgeDemography.Cohort cohort : AgeDemography.Cohort.values()) {
            AgeDemography.Span span = AgeDemography.Mode.RESIDENT.span(cohort);
            long n = 0;
            for (ActorCharacter npc : npcs) {
                Integer age = npc.getAge();
                if (age != null && span.contains(age)) {
                    n++;
                }
            }
            if (n > 0) {
                by.put(span.label(), n);
            }
        }
        return by;
    }

    /** Value to head count over one field; an unconfigured field returns empty, residents without a value are skipped. */
    private static Map<String, Long> fieldDistribution(List<ActorCharacter> npcs, String field) {
        Map<String, Long> by = new LinkedHashMap<>();
        if (field == null || !CLASSIFY_FIELDS.contains(field)) return by;
        for (ActorCharacter n : npcs) {
            String v = fieldValue(n, field);
            // 空值单独成档会在页面上渲染成没有文字的空 chip：分布只统计填了该字段的人
            if (v == null || v.isBlank()) continue;
            by.merge(v, 1L, Long::sum);
        }
        return by;
    }

    // ==================== 标准字段数据（字段字典） ====================

    /**
     * 查询项目字段字典（按字段分组：race/affiliation/occupation，含出处）。
     *
     * @param projectId 项目 ID
     *
     * @return { race: [...], affiliation: [...], occupation: [...] }（无则空列表）
     */
    @Transactional(readOnly = true)
    public Map<String, List<FieldDictVO>> fieldDict(Long projectId) {
        requireProject(projectId);
        Map<String, List<FieldDictVO>> out = new LinkedHashMap<>();
        for (ActorNpcFieldDict d : fieldDictRepository.findByProjectIdOrderByFieldAscSortOrderAscIdAsc(projectId)) {
            out.computeIfAbsent(d.getField(), k -> new ArrayList<>())
                    .add(new FieldDictVO(d.getField(), d.getLevel1(), d.getLevel2(), d.getSource()));
        }
        return out;
    }

    /**
     * AI 依据世界观一次性拟定全部字段字典（race 含次级种族/affiliation/occupation，每条含出处）
     * 并选出主/次分类字段（不落库，供预览确认）。
     *
     * @param projectId 项目 ID
     *
     * @return 拟定预览（fields + classification）
     */
    /**
     * Completion demand appended to the user prompt when the previous answer came back empty.
     *
     * <p>Repeating the same prompt usually yields another empty array, so the retry has to say
     * outright that the last round was empty, that this round may not be, and how low the bar is.
     * Only then does the model leave the cautious "the setting does not say it, so I will not invent
     * it" stance.</p>
     */
    private static final String EMPTY_DICT_RETRY_HINT = "\n\n【Completion requirements】\n"
            + "The previous round returned nothing. This round none of the three field groups may be"
            + " empty: give at least one level-1 race under race, at least four affiliations and at"
            + " least five occupations. Where the setting does not spell them out, infer them from the"
            + " era, the region and the existing roster, and note the basis in source.";

    public FieldDictPreviewVO generateFieldDict(Long projectId) {
        requireProject(projectId);
        Long userId = identityPort.currentUserId();
        String world = renderWorld(projectId);
        if (world.isBlank()) {
            throw new BizException(400, "当前项目暂无世界观设定，请先完善世界观再拟定标准字段数据");
        }
        String prompt = renderPrompt(userId, projectId, PromptCatalog.CODE_CROWD_CATEGORY,
                ph("world_name", worldName(projectId), "world_setting", world));
        log.info("[字段字典] 任务开始：项目={}", projectId);
        long start = System.currentTimeMillis();
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                // 首次用标准提示词；输出为空时追加补全要求，避免同一段提示词反复得到空字典
                String attemptPrompt = attempt == 1 ? prompt : prompt + EMPTY_DICT_RETRY_HINT;
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", systemPrompt(userId, projectId,
                                PromptCatalog.CODE_CROWD_CATEGORY,
                                ph("world_name", worldName(projectId), "world_setting", world))),
                        new AiChatRequest.ChatMessage("user", attemptPrompt)), 0.3, DICT_MAX_TOKENS, true);
                AiChatResult result = tracedAiCall("crowd_category_gen", null, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req));
                FieldDictPreviewVO preview = parseFieldDict(result.content());
                int tokenIn = result.promptTokens() == null ? 0 : result.promptTokens();
                int tokenOut = result.completionTokens() == null ? 0 : result.completionTokens();
                log.info("[字段字典] AI 输出：{}", result.content());
                // 空输出同样是一次真实调用，用量照记，便于成本账本对齐
                recordUsage(userId, projectId, null, result.providerId(), result.model(), "crowd_category_gen",
                        result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - start));
                int total = dictSize(preview);
                if (total > 0) {
                    log.info("[字段字典] 任务结束：项目={} 耗时={}ms tokens={}/{} 主字段={} 次字段={} race={} affiliation={} occupation={}",
                            projectId, System.currentTimeMillis() - start, tokenIn, tokenOut,
                            preview.primaryField(), preview.secondaryField(),
                            preview.fields().getOrDefault(FIELD_RACE, List.of()).size(),
                            preview.fields().getOrDefault(FIELD_AFFILIATION, List.of()).size(),
                            preview.fields().getOrDefault(FIELD_OCCUPATION, List.of()).size());
                    return preview;
                }
                lastError = new BizException(400, "AI 输出空字段字典（0 条）");
                log.warn("[字段字典] 项目 {} 第 {} 次输出为空（0 条），{}", projectId, attempt,
                        attempt < MAX_RETRY ? "追加补全要求后重试" : "改用角色名册兜底");
            } catch (Exception e) {
                lastError = e;
                log.warn("[字段字典] 项目 {} 第 {} 次失败: {}", projectId, attempt, e.getMessage());
            }
        }
        // 初始化链路不能因为一次「模型偷懒」整步失败：用既有角色名册拼一套可用值，
        // 保证普通居民仍能生成，而不是把世界卡在「没有普通 NPC」的半成品状态。
        FieldDictPreviewVO fallback = buildFallbackFieldDict(
                npcRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0));
        log.warn("[字段字典] AI 拟定未产出有效值，改用角色名册兜底：项目={} 耗时={}ms 条数={} 原因={}",
                projectId, System.currentTimeMillis() - start, dictSize(fallback),
                lastError == null ? "未知错误" : lastError.getMessage());
        return fallback;
    }

    /** 字段字典条目总数（race + affiliation + occupation）。 */
    static int dictSize(FieldDictPreviewVO preview) {
        if (preview == null || preview.fields() == null) {
            return 0;
        }
        return preview.fields().values().stream().mapToInt(list -> list == null ? 0 : list.size()).sum();
    }

    /**
     * 角色名册兜底：AI 未产出字段字典时，用既有角色的种族/归属/职业拼出一套可用值。
     *
     * <p>取值全部来自库内已有角色档案，不凭空编造；职业里「磨豆腐，卖豆腐」这类合并写法按
     * 中英文逗号、顿号、斜杠拆开。三个字段都兜底到最低可用值，保证普通居民生成不会被空字典卡死。</p>
     *
     * @param characters 项目内角色（含核心角色；可为空列表）
     *
     * @return 兜底后的字段字典预览（主字段=归属，次字段=职业）
     */
    static FieldDictPreviewVO buildFallbackFieldDict(List<ActorCharacter> characters) {
        Map<String, List<FieldDictVO>> fields = new LinkedHashMap<>();
        fields.put(FIELD_RACE, new ArrayList<>());
        fields.put(FIELD_AFFILIATION, new ArrayList<>());
        fields.put(FIELD_OCCUPATION, new ArrayList<>());
        Set<String> raceSeen = new LinkedHashSet<>();
        Set<String> affiliationSeen = new LinkedHashSet<>();
        Set<String> occupationSeen = new LinkedHashSet<>();
        for (ActorCharacter character : characters == null ? List.<ActorCharacter>of() : characters) {
            if (character == null) {
                continue;
            }
            String name = character.getName() == null ? "" : character.getName();
            String title = character.getTitle() == null ? "" : character.getTitle().trim();
            String source = "角色名册：" + name + (title.isEmpty() ? "" : "（" + title + "）");
            String race = trimToNull(character.getRace());
            if (race != null && raceSeen.add(race) && raceSeen.size() <= DICT_L1_MAX) {
                fields.get(FIELD_RACE).add(new FieldDictVO(FIELD_RACE, truncate(race, RACE_MAX),
                        truncate("本地居民", SUB_RACE_MAX), truncate(source, SOURCE_MAX)));
            }
            for (String affiliation : splitValues(character.getAffiliation())) {
                if (affiliationSeen.add(affiliation) && affiliationSeen.size() <= DICT_L1_MAX) {
                    fields.get(FIELD_AFFILIATION).add(new FieldDictVO(FIELD_AFFILIATION,
                            truncate(affiliation, AFFILIATION_MAX), null, truncate(source, SOURCE_MAX)));
                }
            }
            for (String occupation : splitValues(character.getOccupation())) {
                if (occupationSeen.add(occupation) && occupationSeen.size() <= DICT_L1_MAX) {
                    fields.get(FIELD_OCCUPATION).add(new FieldDictVO(FIELD_OCCUPATION,
                            truncate(occupation, OCCUPATION_MAX), null, truncate(source, SOURCE_MAX)));
                }
            }
        }
        if (fields.get(FIELD_RACE).isEmpty()) {
            fields.get(FIELD_RACE).add(new FieldDictVO(FIELD_RACE, "人类", "本地居民", "兜底：按人类聚落推断"));
        }
        if (fields.get(FIELD_AFFILIATION).isEmpty()) {
            fields.get(FIELD_AFFILIATION).add(new FieldDictVO(FIELD_AFFILIATION, "本镇街坊", null,
                    "兜底：按镇内街坊关系推断"));
        }
        if (fields.get(FIELD_OCCUPATION).isEmpty()) {
            fields.get(FIELD_OCCUPATION).add(new FieldDictVO(FIELD_OCCUPATION, "农户", null,
                    "兜底：按农业聚落常见营生推断"));
        }
        return new FieldDictPreviewVO(FIELD_AFFILIATION, FIELD_OCCUPATION, fields);
    }

    /** 多值字段拆分（角色档案里「磨豆腐，卖豆腐」这类合并写法）。 */
    private static List<String> splitValues(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split("[，,、/]")) {
            String value = part.trim();
            if (!value.isEmpty() && !"无固定归属".equals(value) && !"无".equals(value)) {
                out.add(value);
            }
        }
        return out;
    }

    /** 去空白；空白串返回 null。 */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 保存字段字典（预览确认后整体替换）+ 保存主/次分类字段（写 actor_crowd_runtime）。
     *
     * @param projectId 项目 ID
     *
     * @param preview 确认后的预览（fields + classification）
     *
     * @return 保存后的字段字典分组
     */
    @Transactional
    public Map<String, List<FieldDictVO>> saveFieldDict(Long projectId, FieldDictPreviewVO preview) {
        requireProject(projectId);
        if (preview == null) throw new BizException(400, "字段字典内容不能为空");
        String primary = normalizeField(preview.primaryField());
        String secondary = normalizeField(preview.secondaryField());
        if (primary == null || secondary == null) {
            throw new BizException(400, "请选择主/次分类字段（从 种族/归属/职业 中各选一个）");
        }
        if (primary.equals(secondary)) {
            throw new BizException(400, "主分类字段与次分类字段不能相同");
        }
        fieldDictRepository.deleteByProjectId(projectId);
        Map<String, List<FieldDictVO>> cleaned = cleanFieldDict(preview.fields());
        int sort = 0;
        for (Map.Entry<String, List<FieldDictVO>> e : cleaned.entrySet()) {
            for (FieldDictVO v : e.getValue()) {
                ActorNpcFieldDict d = new ActorNpcFieldDict();
                d.setProjectId(projectId);
                d.setField(e.getKey());
                d.setLevel1(v.level1());
                d.setLevel2(v.level2());
                d.setSource(v.source());
                d.setSortOrder(sort++);
                fieldDictRepository.save(d);
            }
        }
        ActorCrowdRuntime rt = runtime(projectId);
        rt.setPrimaryField(primary);
        rt.setSecondaryField(secondary);
        runtimeRepository.save(rt);
        log.info("[字段字典] 项目 {} 保存 {} 条（主={} 次={}）", projectId, cleaned.values().stream()
                .mapToInt(List::size).sum(), primary, secondary);
        return fieldDict(projectId);
    }

    /**
     * 手动新增一条字段字典。
     *
     * @param projectId 项目 ID
     *
     * @param entry 条目（field/level1/level2/source）
     *
     * @return 新增后的条目
     */
    @Transactional
    public FieldDictVO addFieldDictEntry(Long projectId, FieldDictVO entry) {
        requireProject(projectId);
        String field = normalizeField(entry == null ? null : entry.field());
        if (field == null) throw new BizException(400, "字段名不合法（应为 race/affiliation/occupation）");
        String l1 = truncate(entry.level1(), RACE_MAX);
        String l2 = field.equals(FIELD_RACE) ? truncate(entry.level2(), SUB_RACE_MAX) : null;
        if (l1 == null || l1.isBlank()) throw new BizException(400, "一级值不能为空");
        int maxSort = fieldDictRepository.findByProjectIdAndFieldOrderBySortOrderAscIdAsc(projectId, field).stream()
                .mapToInt(d -> d.getSortOrder() == null ? 0 : d.getSortOrder()).max().orElse(-1);
        ActorNpcFieldDict d = new ActorNpcFieldDict();
        d.setProjectId(projectId);
        d.setField(field);
        d.setLevel1(l1);
        d.setLevel2(l2);
        d.setSource(truncate(entry.source(), SOURCE_MAX));
        d.setSortOrder(maxSort + 1);
        fieldDictRepository.save(d);
        return new FieldDictVO(field, l1, l2, d.getSource());
    }

    /**
     * 手动删除一条字段字典（race 二级删除需传 level2；其余字段 level2 空）。
     *
     * @param projectId 项目 ID
     *
     * @param field 字段名
     *
     * @param l1 一级值
     *
     * @param l2 二级值（可空）
     */
    @Transactional
    public void deleteFieldDictEntry(Long projectId, String field, String l1, String l2) {
        requireProject(projectId);
        String f = normalizeField(field);
        if (f == null) return;
        fieldDictRepository.findByProjectIdAndFieldOrderBySortOrderAscIdAsc(projectId, f).stream()
                .filter(d -> d.getLevel1() != null && d.getLevel1().equals(l1)
                        && (l2 == null || l2.isBlank() || "undefined".equals(l2) || (d.getLevel2() != null && d.getLevel2().equals(l2))))
                .findFirst()
                .ifPresent(d -> {
                    fieldDictRepository.delete(d);
                    log.info("[字段字典] 项目 {} 删除 {} / {} / {}", projectId, f, l1, l2);
                });
    }

    /**
     * 字段名归一（race/affiliation/occupation，其余返回 null）
     * <p>收口：白名单与归一逻辑收敛到 {@link com.holzyn.actor.domain.npc.profile.NpcClassifyFields}，
     * 导入路径与运行路径共用一份口径（此前导入会把白名单外的字段名原样落库）。</p>
     */
    private static String normalizeField(String field) {
        return com.holzyn.actor.domain.npc.profile.NpcClassifyFields.normalize(field);
    }

    /**
     * 解析 AI 拟定的字段字典预览（纯静态可测）。
     * <p>输出结构：{ "classification": {"primary":"race","secondary":"affiliation"},
     * 清洗：字段名归一、一级非空、race 二级容错、去重、数量与长度兜底。</p>
     *
     * @param content AI 输出文本
     *
     * @return 拟定预览（fields 为空时也返回空的 race/affiliation/occupation 列表）
     */
    static FieldDictPreviewVO parseFieldDict(String content) {
        String primary = null;
        String secondary = null;
        Map<String, List<FieldDictVO>> fields = new LinkedHashMap<>();
        fields.put(FIELD_RACE, new ArrayList<>());
        fields.put(FIELD_AFFILIATION, new ArrayList<>());
        fields.put(FIELD_OCCUPATION, new ArrayList<>());
        if (content == null || content.isBlank()) {
            return new FieldDictPreviewVO(primary, secondary, fields);
        }
        JsonNode node = parseQuiet(JsonUtil.extractJson(content));
        if (node == null || !node.isObject()) {
            node = parseQuiet(extractArrayOrObject(content));
        }
        if (node == null || !node.isObject()) {
            return new FieldDictPreviewVO(primary, secondary, fields);
        }
        JsonNode cls = node.path("classification");
        if (cls.isObject()) {
            primary = normalizeField(text(cls, "primary"));
            secondary = normalizeField(text(cls, "secondary"));
        }
        JsonNode flds = node.path("fields");
        if (flds.isObject()) {
            for (String f : List.of(FIELD_RACE, FIELD_AFFILIATION, FIELD_OCCUPATION)) {
                JsonNode arr = flds.path(f);
                if (!arr.isArray()) continue;
                Set<String> seen = new LinkedHashSet<>();
                for (JsonNode it : arr) {
                    if (it == null || !it.isObject()) continue;
                    String l1 = text(it, "level1").trim();
                    if (l1.isEmpty()) continue;
                    String l2 = f.equals(FIELD_RACE) ? text(it, "level2").trim() : "";
                    String key = l1 + "|" + l2;
                    if (!seen.add(key)) continue;
                    if (seen.size() > DICT_L1_MAX + 200) break;
                    String src = text(it, "source").trim();
                    if (src.isEmpty()) src = "取自世界观设定";
                    fields.get(f).add(new FieldDictVO(f,
                            truncate(l1, RACE_MAX),
                            l2.isEmpty() ? null : truncate(l2, SUB_RACE_MAX),
                            truncate(src, SOURCE_MAX)));
                }
            }
        }
        return new FieldDictPreviewVO(primary, secondary, fields);
    }

    /** 清洗字段字典（保存前：字段名归一、一级非空、去重、数量兜底） */
    static Map<String, List<FieldDictVO>> cleanFieldDict(Map<String, List<FieldDictVO>> raw) {
        Map<String, List<FieldDictVO>> out = new LinkedHashMap<>();
        out.put(FIELD_RACE, new ArrayList<>());
        out.put(FIELD_AFFILIATION, new ArrayList<>());
        out.put(FIELD_OCCUPATION, new ArrayList<>());
        if (raw == null) return out;
        for (String f : List.of(FIELD_RACE, FIELD_AFFILIATION, FIELD_OCCUPATION)) {
            List<FieldDictVO> list = raw.get(f);
            if (list == null) continue;
            Set<String> seen = new LinkedHashSet<>();
            Map<String, Integer> l1Count = new LinkedHashMap<>();
            for (FieldDictVO v : list) {
                if (v == null) continue;
                String l1 = truncate(v.level1(), RACE_MAX);
                if (l1 == null || l1.isBlank()) continue;
                String l2 = f.equals(FIELD_RACE) ? truncate(v.level2(), SUB_RACE_MAX) : null;
                String key = l1 + "|" + (l2 == null ? "" : l2);
                if (!seen.add(key)) continue;
                if (l1Count.merge(l1, 1, Integer::sum) > DICT_L2_MAX) continue;
                out.get(f).add(new FieldDictVO(f, l1, l2, truncate(v.source(), SOURCE_MAX)));
            }
        }
        return out;
    }

    // ==================== AI batch generation (SSE) ====================

    /**
     * Generates ordinary residents in batches and streams each one out as a preview; nothing is stored
     * here.
     *
     * Structure fields must be picked from the field dictionary and the location list, otherwise the
     * reply reads as out of world; relations are built after the residents exist. Only drafts are
     * produced: the {@code actor_profile} row appears on confirm through {@link #batchSave}, so the
     * eleven-dimension archives are stashed until then and cost no extra AI call. A batch that keeps
     * failing is retried {@link #MAX_RETRY} times and then rescued person by person.
     */
    public void generateStream(Long projectId, int count, GenerateProgress progress) {
        requireProject(projectId);
        Long userId = identityPort.currentUserId();
        int target = Math.max(1, Math.min(MAX_NPC, count));
        // Batch size that still fits an eleven-dimension archive per resident (see effectiveBatchSize).
        int batchSize = effectiveBatchSize();
        Map<String, List<ActorNpcFieldDict>> dict = fieldDictEntities(projectId);
        if (dict.get(FIELD_RACE).isEmpty() || dict.get(FIELD_AFFILIATION).isEmpty()) {
            throw new BizException(400, "请先拟定并确认标准字段数据（至少包含种族与归属），再生成居民");
        }
        String dictText = renderFieldDict(dict);
        String locations = renderLocations(projectId);
        String world = renderWorld(projectId);
        if (world.isBlank()) {
            throw new BizException(400, "当前项目暂无世界观设定，请先完善世界观再生成居民");
        }
        // Names already in use
        Set<String> usedNames = new LinkedHashSet<>();
        npcRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0).forEach(c -> {
            if (c.getName() != null && !c.getName().isBlank()) {
                usedNames.add(c.getName().trim());
            }
        });

        log.info("[居民生成] 任务开始：项目={} 目标={} 每批={}", projectId, target, batchSize);
        RelationFillPlan.Plan fillPlan = relationFillPlan(projectId, target);
        log.info("[居民生成] 补位计划：{}", fillPlan.summary());
        long start = System.currentTimeMillis();
        if (progress != null) progress.onStart(target, batchSize);
        int generated = 0;
        int batchNo = 0;
        int failedBatches = 0;
        int seat = 0;
        List<Integer> plannedAges = new ArrayList<>();
        for (int remaining = target; remaining > 0; ) {
            batchNo++;
            int need = Math.min(batchSize, remaining);
            // A batch never straddles the slot/circle boundary: one circle has to be written by one
            // reply, otherwise half of a group of old acquaintances arrives without the other half.
            List<RelationFillPlan.Unit> seats = fillPlan.slice(seat, need);
            if (!seats.isEmpty()) {
                need = seats.size();
            }
            remaining -= need;
            int offset = seat;
            seat += seats.size();
            boolean batchOk = false;
            Exception lastError = null;
            List<GeneratedResident> valid = new ArrayList<>();
            for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
                try {
                    valid = generateBatch(userId, projectId, need, dictText, locations, world, usedNames,
                            batchNo, need, -1, fillPlan, offset);
                    batchOk = true;
                    break;
                } catch (Exception e) {
                    lastError = e;
                    log.warn("[居民生成] 项目 {} 第 {} 批第 {} 次失败: {}", projectId, batchNo, attempt, e.getMessage());
                }
            }
            if (!batchOk) {
                // A whole batch failed (measured: roughly 23k characters of request against a 16384
                // output ceiling ends in a read timeout). The old behaviour skipped the batch silently,
                // so five requested residents produced four and nobody could tell who was missing.
                // Retrying one person per call rescues whoever can still be generated, and each person
                // that cannot be rescued is logged with the reason.
                log.warn("[居民生成] 第 {} 批失败（已重试 {} 次），改为逐个重试 {} 位：{}", batchNo, MAX_RETRY,
                        need, lastError == null ? "未知错误" : lastError.getMessage());
                int rescued = 0;
                for (int i = 0; i < need; i++) {
                    try {
                        List<GeneratedResident> one = generateBatch(userId, projectId, 1, dictText, locations,
                                world, usedNames, batchNo, need, i, fillPlan, offset + i);
                        valid.addAll(one);
                        rescued += one.size();
                    } catch (Exception e) {
                        log.warn("[居民生成] 第 {} 批单人重试仍失败（第 {}/{} 位）：{}", batchNo, i + 1, need,
                                e.getMessage());
                    }
                }
                if (rescued == 0) {
                    failedBatches++;
                }
                log.info("[居民生成] 第 {} 批逐个重试结果：{} / {}", batchNo, rescued, need);
            } else if (valid.size() < need) {
                // Partial batch: the reply hit the output ceiling, so the completed residents are kept
                // and only the shortfall is asked for, one person per call. Skipping the gap silently
                // is what left the world a few residents short of the requested count.
                int shortfall = need - valid.size();
                log.warn("[居民生成] 第 {} 批只得到 {}/{} 位，逐个补齐 {} 位", batchNo, valid.size(), need, shortfall);
                int rescued = 0;
                for (int i = 0; i < shortfall; i++) {
                    try {
                        List<GeneratedResident> one = generateBatch(userId, projectId, 1, dictText, locations,
                                world, usedNames, batchNo, need, valid.size() + i, fillPlan,
                                offset + valid.size() + i);
                        valid.addAll(one);
                        rescued += one.size();
                    } catch (Exception e) {
                        log.warn("[居民生成] 第 {} 批补齐第 {}/{} 位失败：{}", batchNo, i + 1, shortfall,
                                e.getMessage());
                    }
                }
                if (rescued < shortfall) {
                    failedBatches++;
                }
            }
            for (GeneratedResident r : valid) {
                OrdinaryNpcDraftVO d = r.draft();
                generated++;
                plannedAges.add(d.age());
                // The archive is stashed as raw text: profileId only exists once the user confirms (see pendingPersonaJson)
                if (r.personaJson() == null || r.personaJson().isBlank()) {
                    log.warn("[居民生成] 居民 {} 的 AI 输出未含 11 维档案 dims"
                            + "（结构列照常入库、档案本次跳过）：项目={}", d.name(), projectId);
                } else {
                    stashPersona(projectId, d.name(), r.personaJson());
                }
                log.info("[居民生成] 已生成居民 #{}：{}（{} / {} / {}）", generated,
                        d.name(), d.race(), d.subRace(), d.affiliation());
                if (progress != null) progress.onNpc(d, generated);
            }
        }
        log.info("[居民生成] 任务结束：项目={} 目标={} 实际生成={} 失败批次={} 耗时={}ms", projectId, target,
                generated, failedBatches, System.currentTimeMillis() - start);
        log.info("[居民生成] 年龄分布：{}", com.holzyn.actor.shared.util.AgeDemography.distribution(
                "residents", plannedAges, com.holzyn.actor.shared.util.AgeDemography.Mode.RESIDENT));
        if (progress != null) progress.onDone(target, generated, failedBatches);
    }

    /**
     * Runs one AI call: builds the prompt, parses the reply, drops duplicate names and returns the usable
     * residents.
     *
     * It is a method of its own because a failed batch is retried one person at a time and the two paths
     * differ only in {@code need}; two copies would drift apart, and the retry copy is the one that
     * forgets to meter usage and to filter duplicate names.
     *
     * planTotal and slotIndex carry the age plan: a whole batch keeps its own plan, while a person-by-person
     * rescue reuses the slot it stands for, otherwise every rescued resident comes back as a mature adult.
     * The reply may hold fewer residents than asked for; an empty list means the model produced nothing
     * usable.
     *
     * The seats of the fill plan are what the batch is for: a slot seat asks for one missing person,
     * a circle seat for one member of a group that already knows each other. In slot mode the ages
     * come from the slots, so the cohort plan is not used at all; both plans would otherwise write
     * two different ages for the same line.
     */
    private List<GeneratedResident> generateBatch(Long userId, Long projectId, int need, String dictText,
                                                  String locations, String world, Set<String> usedNames,
                                                  int batchNo, int planTotal, int slotIndex,
                                                  RelationFillPlan.Plan fillPlan, int seat) throws Exception {
        long start = System.currentTimeMillis();
        List<RelationFillPlan.Unit> seats = fillPlan == null ? List.of() : fillPlan.slice(seat, need);
        List<RelationSlotView> slots = fillPlan == null ? List.of() : fillPlan.slotsOf(seats);
        AgeDemography.Plan agePlan = slots.isEmpty()
                ? residentAgePlan(projectId, planTotal, batchNo, slotIndex) : null;
        String existingText = usedNames.isEmpty() ? "（暂无）" : String.join("、", usedNames);
        Map<String, Object> placeholders = ph(
                "world_name", worldName(projectId),
                "world_setting", world,
                "field_dict", dictText,
                "locations", locations,
                "existing_names", existingText,
                "count", String.valueOf(need));
        String prompt = renderPrompt(userId, projectId, PromptCatalog.CODE_CROWD_NPC_GEN, placeholders);
        String life = com.holzyn.actor.shared.util.LifeCondition.batchBlock(need);
        if (!life.isBlank()) {
            prompt = prompt + "\n\n" + life;
        }
        String cohort = AgeDemography.promptBlockForResidents(agePlan);
        if (!cohort.isBlank()) {
            prompt = prompt + "\n\n" + cohort;
        }
        String fillBlock = AgeDemography.promptBlockForFill(slots);
        if (!fillBlock.isBlank()) {
            prompt = prompt + "\n\n" + fillBlock;
        }
        String circleBlock = fillPlan == null ? "" : RelationFillPlan.promptBlockForCircles(fillPlan.circlesOf(seats));
        if (!circleBlock.isBlank()) {
            prompt = prompt + "\n\n" + circleBlock;
        }
        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", systemPrompt(userId, projectId,
                        PromptCatalog.CODE_CROWD_NPC_GEN, placeholders)),
                new AiChatRequest.ChatMessage("user", prompt)), 0.5, NPC_MAX_TOKENS, false);
        // jsonMode=false: this scene answers with a top-level JSON array. Under response_format=json_object
        // the model folded a batch of residents into a single object (one resident per call), and it only
        // returns the whole array once that constraint is dropped.
        AiChatResult result = tracedAiCall("ordinary_npc_gen", null, () ->
                aiChatGateway.chatCompletion(userId, projectId, null, req));
        List<GeneratedResident> parsed = parseGeneratedResidents(result.content());
        if (parsed.isEmpty()) {
            log.warn("[居民生成] 第 {} 批解析不到居民（输出 {} tokens，上限 {}，疑似被输出上限截断）", batchNo,
                    result.completionTokens() == null ? 0 : result.completionTokens(), NPC_MAX_TOKENS);
        }
        parsed = alignAgesToPlan(parsed, agePlan, batchNo);
        parsed = alignAgesToSlots(parsed, slots, batchNo);
        rememberFills(projectId, parsed, fillPlan, seats);
        List<GeneratedResident> valid = new ArrayList<>();
        for (GeneratedResident r : parsed) {
            String nm = r.draft().name() == null ? "" : r.draft().name().trim();
            if (nm.isEmpty() || !usedNames.add(nm)) {
                continue;
            }
            valid.add(r);
        }
        log.info("[居民生成] 第 {} 批（要 {} 位）完成：识别 {} 条 有效 {} 条 耗时={}ms tokens={}/{}",
                batchNo, need, parsed.size(), valid.size(), System.currentTimeMillis() - start,
                result.promptTokens() == null ? 0 : result.promptTokens(),
                result.completionTokens() == null ? 0 : result.completionTokens());
        recordUsage(userId, projectId, null, result.providerId(), result.model(), "ordinary_npc_gen",
                result.promptTokens(), result.completionTokens(),
                result.cacheHitTokens(), result.cacheMissTokens(),
                (int) (System.currentTimeMillis() - start));
        return valid;
    }

    /**
     * Age plan of one generation call.
     *
     * A whole batch is planned at once, so the reply covers the planned age mix instead of five adults of
     * the same age. A single-person retry reuses the slot it stands for: planning that person on its own
     * would always answer with a mature slot, and a batch rescued person by person would come back all
     * middle aged.
     */
    static AgeDemography.Plan residentAgePlan(Long projectId, int planTotal, int batchNo, int slotIndex) {
        if (projectId == null || planTotal <= 0) {
            return new AgeDemography.Plan(AgeDemography.Mode.RESIDENT, List.of());
        }
        AgeDemography.Plan batch = AgeDemography.planResidents(projectId, planTotal, batchNo);
        if (slotIndex < 0 || batch.size() == 0) {
            return batch;
        }
        AgeDemography.Slot slot = batch.slots().get(Math.floorMod(slotIndex, batch.size()));
        return new AgeDemography.Plan(AgeDemography.Mode.RESIDENT, List.of(new AgeDemography.Slot(
                0, slot.age(), slot.male(), slot.cohort())));
    }

    /**
     * Rewrites the ages a reply put outside the planned bands.
     *
     * <p>The structure columns and the 11-dimension archive come from the same reply, so a rewritten age
     * can disagree with the appearance or the key events written around it. That trade is accepted on
     * purpose: the band is what makes the world look alive, and it only moves the entries the model
     * ignored.</p>
     *
     * @param residents parsed residents in reply order
     *
     * @param plan age plan of this call (may be empty)
     *
     * @param batchNo batch number (logging)
     *
     * @return residents whose ages follow the plan
     */
    static List<GeneratedResident> alignAgesToPlan(List<GeneratedResident> residents,
                                                           AgeDemography.Plan plan, int batchNo) {
        if (residents == null || residents.isEmpty() || plan == null || plan.size() == 0) {
            return residents;
        }
        List<Integer> ages = new ArrayList<>(residents.size());
        for (GeneratedResident r : residents) {
            ages.add(r.draft().age());
        }
        AgeDemography.Correction correction = AgeDemography.align(ages, plan);
        if (!correction.touched()) {
            return residents;
        }
        List<GeneratedResident> out = new ArrayList<>(residents.size());
        for (int i = 0; i < residents.size(); i++) {
            GeneratedResident r = residents.get(i);
            Integer age = correction.ages().get(i);
            if (java.util.Objects.equals(age, r.draft().age())) {
                out.add(r);
                continue;
            }
            OrdinaryNpcDraftVO d = r.draft();
            out.add(new GeneratedResident(new OrdinaryNpcDraftVO(d.name(), d.gender(), d.race(), d.subRace(),
                    age, d.affiliation(), d.location(), d.occupation(), d.detail()), r.personaJson()));
        }
        log.info("[居民生成] 第 {} 批年龄校正 {} 位 | {}", batchNo, correction.changed(),
                AgeDemography.distribution("batch", correction.ages(), AgeDemography.Mode.RESIDENT));
        return out;
    }

    /**
     * Clamps the ages of a fill batch into the band each slot declared.
     *
     * The band is the promise the relation web made: a mother younger than her child is exactly the
     * failure the slot exists to prevent. A reply that ignores the band is corrected rather than
     * dropped, because the person is still usable once the age fits, and the band was derived from
     * the anchor's age rather than from a distribution.
     */
    static List<GeneratedResident> alignAgesToSlots(List<GeneratedResident> residents,
                                                    List<RelationSlotView> slots, int batchNo) {
        if (residents == null || residents.isEmpty() || slots == null || slots.isEmpty()) {
            return residents;
        }
        int changed = 0;
        List<Integer> ages = new ArrayList<>(residents.size());
        for (int i = 0; i < residents.size(); i++) {
            Integer age = i < slots.size()
                    ? clampToSlot(residents.get(i).draft().age(), slots.get(i))
                    : residents.get(i).draft().age();
            if (!java.util.Objects.equals(age, residents.get(i).draft().age())) {
                changed++;
            }
            ages.add(age);
        }
        if (changed == 0) {
            return residents;
        }
        List<GeneratedResident> out = new ArrayList<>(residents.size());
        for (int i = 0; i < residents.size(); i++) {
            GeneratedResident resident = residents.get(i);
            Integer age = ages.get(i);
            if (java.util.Objects.equals(age, resident.draft().age())) {
                out.add(resident);
                continue;
            }
            OrdinaryNpcDraftVO d = resident.draft();
            out.add(new GeneratedResident(new OrdinaryNpcDraftVO(d.name(), d.gender(), d.race(), d.subRace(),
                    age, d.affiliation(), d.location(), d.occupation(), d.detail()), resident.personaJson()));
        }
        log.info("[居民生成] 第 {} 批按槽位年龄带校正 {} 位", batchNo, changed);
        return out;
    }

    /** Age forced into the slot band; a missing age takes the band floor, a missing band takes 18-70. */
    static Integer clampToSlot(Integer age, RelationSlotView slot) {
        if (slot == null) {
            return age;
        }
        int min = slot.ageMin() == null ? AgeDemography.MIN_AGE : slot.ageMin();
        int max = slot.ageMax() == null ? AgeDemography.MAX_AGE : slot.ageMax();
        if (min > max) {
            return age;
        }
        int value = age == null ? min : age;
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Remembers which seat each generated name was written for.
     *
     * The reply is positional, so the mapping is taken by index before duplicate names are filtered:
     * filtering first would shift every later person onto the wrong seat, and the wrong seat means
     * the wrong anchor.
     */
    private void rememberFills(Long projectId, List<GeneratedResident> residents,
                               RelationFillPlan.Plan fillPlan, List<RelationFillPlan.Unit> seats) {
        if (fillPlan == null || seats.isEmpty() || residents.isEmpty()) {
            return;
        }
        int paired = Math.min(residents.size(), seats.size());
        for (int i = 0; i < paired; i++) {
            RelationFillPlan.Unit unit = seats.get(i);
            relationFillSettlement.remember(projectId, residents.get(i).draft().name(), unit.slot(),
                    unit.circle(), unit.circle() >= 0 ? fillPlan.circles().get(unit.circle()) : null);
        }
        if (residents.size() != seats.size()) {
            log.warn("[居民生成] 补位批次人数与计划不一致：计划 {} 位，回复 {} 位（多出的人按自由居民处理）",
                    seats.size(), residents.size());
        }
    }

    /** The split of one request: which seats fill slots, which ones start a new circle. */
    private RelationFillPlan.Plan relationFillPlan(Long projectId, int target) {
        return RelationFillPlan.plan(target, commonNpcs(projectId).isEmpty(),
                pendingSlots(projectId, target), castCandidates(projectId), placeNames(projectId));
    }

    /** Slots the relation web still waits for; an unreadable web leaves this batch free-form. */
    private List<RelationSlotView> pendingSlots(Long projectId, int limit) {
        try {
            List<RelationSlotView> slots = relationWebPort.pendingSlots(projectId, limit);
            return slots == null ? List.of() : slots;
        } catch (RuntimeException e) {
            log.warn("[居民生成] 读取待补槽位失败（本批按自由居民生成）：project={}，原因={}",
                    projectId, e.getMessage());
            return List.of();
        }
    }

    /** Core cast of the project, used as the outward link of a new circle. */
    private List<RelationFillPlan.CastCandidate> castCandidates(Long projectId) {
        List<RelationFillPlan.CastCandidate> out = new ArrayList<>();
        for (ActorCharacter character : npcRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0)) {
            if (character.getName() == null || character.getName().isBlank()
                    || NpcRefs.isCommonType(character.getType())) {
                continue;
            }
            out.add(new RelationFillPlan.CastCandidate(character.getName(), character.getLocation()));
        }
        return out;
    }

    /** Place names of the world, cycled through by the new circles. */
    private List<String> placeNames(Long projectId) {
        List<String> out = new ArrayList<>();
        for (WorldLocationView location : worldLocationRepository.locationsOf(projectId)) {
            if (location.name() != null && !location.name().isBlank()) {
                out.add(location.name());
            }
        }
        return out;
    }

    /**
     * 普通型 NPC 生成进度回调（供 SSE 流式推送：任务开始 / 每条居民 / 完成）。
     */
    public interface GenerateProgress {
        /**
         * 任务开始。
         *
         * @param total 目标生成数量
         *
         * @param batchSize 每批大小
         */
        default void onStart(int total, int batchSize) {
        }

        /**
         * 每生成一条居民回调一次。
         *
         * @param draft 已生成并清洗的草稿
         *
         * @param index 当前累计序号（从 1 开始）
         */
        void onNpc(OrdinaryNpcDraftVO draft, int index);

        /**
         * 全部完成。
         *
         * @param total 目标生成数量
         *
         * @param generated 实际生成数量
         *
         * @param failedBatches 失败批次（可能少于目标，可再次生成补齐）
         */
        default void onDone(int total, int generated, int failedBatches) {
        }
    }

    // ==================== 调度 ====================

    /**
     * 程序化状态机调度（定时任务 + AI 失败降级路径，零 AI 成本）。
     * 按当前真实小时推进项目全部普通型 NPC 状态（walk/stop/talk/rest）与行动描述，并生成环境快照。
     *
     * @param projectId 项目 ID
     *
     * @return 调度结果 Map（mode/hour/states/summary）
     */
    // ⚠️ 世界运行抓修：本方法体内有 AI 调用（人群分层驱动的 npc_crowd_decision，
// 实测 avg 6.2s/max 7.1s × 每次调度多个居民；ultimate 档还会走 generateCrowdPlanAi 生成日计划），
// 原 @Transactional 让整个「一批居民的调度」共用一个事务——事务从第一次写 actor_state 起就一直
// 持有行锁，直到最后一个居民的 AI 决策返回才提交。
// 后果（jstack/日志实证）：情绪评估（NpcStateService 的 virtual-* 线程）写 actor_state 时反复
// 撞上 10s 锁超时 → 重试 3 次仍失败 → 本轮 AI 情绪白做（世界运行实测 17 次锁超时、2 次情绪丢失）。
// 修法与 PlanningService 同口径：「AI 在事务外，写阶段短事务」——去掉本层事务后，循环内的每个
// 写入点各自成短事务（applyCrowdAction/onCrowdSchedule/setActivities/setDailyPlans/
// syncCrowdStates 均自带 @Transactional），锁只在自己那次写入的毫秒级窗口内存在。
    public Map<String, Object> scheduleProgrammatic(Long projectId) {
        return scheduleProgrammaticByGameHour(projectId, LocalDateTime.now().getHour());
    }

    /**
     * 程序化状态机调度（世界模拟用，按游戏小时驱动，替代真实小时）。
 * <p>（世界推进引擎）：保留双参数版供手动调试入口调用（事件 game_hour 回退世界时钟当前值）；
     * 引擎逐时推进请用三参数版。
     * <p>时间口径统一：手动入口的时间基准也改取<b>引擎推进位置</b>
     * （currentEngineGameHour=lastGameHour）而非流动时钟（currentGameHour=速率×真实流逝的显示钟）——
     * 流动时钟在锚点久远/高速率下可能远超引擎位置（本冒烟：455h vs 引擎 47h），会把 crowd 状态行
     * 一次性虚假衰减数百小时（hunger/energy 归零、mood 崩盘），与状态模块「单一时间源=引擎推进位置」
     * 原则冲突；事件 game_hour 一并取引擎位置，与三参数版口径一致。</p>
     *
     * @param projectId 项目 ID
     *
     * @param hour 推进用的小时（0-23，游戏小时）
     *
     * @return 调度结果 Map（mode/hour/states/summary）
     */
    // ⚠️ 世界运行抓修：同上——本方法委托三参版（内含人群 AI 决策），不得在本层开事务
    // （否则 AI 又在事务里跑，锁争用问题原样复现）。
    public Map<String, Object> scheduleProgrammaticByGameHour(Long projectId, int hour) {
        return scheduleProgrammaticByGameHour(projectId, hour, engineGameHour(projectId));
    }

    /**
 * 程序化状态机调度（世界推进引擎用，按<b>引擎传入的游戏时刻</b>驱动）。
     * <p>与双参数版差异：居民活动聚合事件的 game_hour/source_key 使用引擎推进到的游戏时刻
     * （显式 gameHour），而非世界时钟当前值——逐时回补推进时事件时刻与推进位置一致
     * （修 -2 真实钟分叉；source_key={@code npc:{projectId}:{gameHour}} 幂等防重复发布，
     * 统一前缀见 {@link NpcRefs#of(Long)}）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param hour 推进用的小时（0-23，游戏小时）
     *
     * @param gameHour 引擎推进到的游戏时刻（小时数，自纪元起；事件 game_hour 与幂等键用）
     *
     * @return 调度结果 Map（mode/hour/states/summary）
     */
    // ⚠️ 世界运行抓修：本方法是「AI 调用在事务内」的最长持有者，去掉 @Transactional。
    // 证据：世界运行日志出现 17 次 `Timeout trying to lock table "actor_state"`，全部来自
    // 情绪评估的 virtual-* 线程（每次锁超时 = 10s 无进展），其中 2 次重试 3 次后彻底失败、
    // 已付费的 AI 情绪结果被丢弃；同一时刻本方法正在循环里为多个居民做 AI 决策，
    // 事务持锁等待 AI（每个 6s 级、多个累加）。
    // 语义不变性：本方法自身只做「读 → 决策 → 委托写入」，所有写都由下游自带事务的服务完成，
    // 去掉外层事务不会产生半截写入；代价是极端失败下「部分居民已调度、部分未调度」，
    // 但下一游戏小时会重新调度（幂等），远优于持锁数十秒拖垮整世界的状态写回。
    public Map<String, Object> scheduleProgrammaticByGameHour(Long projectId, int hour, Long gameHour) {
        requireProject(projectId);
        // ：居民 = 统一主表 type='common' 且未软删的行
        List<ActorCharacter> npcs = commonNpcs(projectId);
        if (npcs.isEmpty()) {
            return Map.of("mode", "programmatic", "hour", hour, "states", Map.of(), "summary", "（暂无普通型 NPC）");
        }
        // 运行态批量取全（1 次查询）：计划（当日计划判定）+ 状态（收尾计数）循环内只读内存
        // （拷贝为可变 Map：ensureDailyPlan 会把本轮新生成的计划同步进来，供本轮状态机立即读到）
        Map<String, String> planByRef = new LinkedHashMap<>(npcActivityStateService.dailyPlanByRef(projectId));
        // ：先确保「当日计划」（机制化/AI，run_mode=ultimate 时 AI），状态机优先读计划（行为不再重复单一化）
        ensureDailyPlan(projectId, npcs, gameHour, planByRef);
        // 事件感知：查询本游戏小时内的重要事件（重要度≥阈值），计划被事件打断一次（当日小时行动变更）
        Long disruptEventId = significantEventAt(projectId, gameHour);
        Map<String, Long> stateCounts = new LinkedHashMap<>();
        // ：本轮程序化路径的运行态写回缓冲（循环内只写内存，循环结束一次性批量落 actor_state）
        Map<String, NpcActivityStateService.ActivityUpdate> writes = new LinkedHashMap<>();
        // 分层驱动（§8.2）：驱动动作统一按引擎推进到的游戏时刻（秒）应用
        Long driveGameSecond = gameHour == null ? null : gameHour * 3600L;
        // ：本轮已由分层驱动（AI/概率化）完成行动恢复的 NPC id 集合——作息挂钩对其跳过
        // rest 双恢复（驱动 rest 动作已经 onNpcAction 恢复睡眠， 冒烟抓修）
        java.util.Set<Long> actionRecoveredIds = new java.util.HashSet<>();
        for (ActorCharacter n : npcs) {
            String npcRef = NpcRefs.of(n.getId());
            // 分层驱动：场景人数 ≤ ai-crowd-threshold → AI 建议式（BudgetGuard 门控，失败回退程序化）；
            // 场景人数 > 阈值 → 概率化需求满足 + 需求-地点/对象评分（Sims 模型，零 AI 成本）；
            // 状态模块未启用/无候选 → 程序化状态机兜底（对齐既有 computeState）
            if (npcStateService != null) {
                CrowdDecisionParse.CrowdAction drive = null;
                // ：all-npc-hourly=true 时 crowd 批量 AI 运行时停用——
                // 普通 NPC 由世界引擎逐人决策，本批次只走程序化状态机兜底（dormant 语义）
                if (!crowdBatchAiDisabled() && npcStateService.isCrowdAiEligible(projectId, npcRef)) {
                    // AI 建议式：预算不足 → 程序化兜底（预算即成本控制，不冻结）
                    if (engineRepository.tryConsumeAiBudget(projectId)) {
                        drive = npcStateService.decideCrowdAction(projectId, n, driveGameSecond);
                    }
                } else if (npcStateService.isProbabilisticDriveEnabled()) {
                    drive = npcStateService.probabilisticDrive(projectId, n, driveGameSecond,
                            randomStream("crowd.drive", projectId, n.getId(), driveGameSecond));
                }
                if (drive != null) {
                    // 应用驱动动作：状态模块把 state/lastAction 写 actor_state + onNpcAction 恢复需求/情绪
                    //
                    npcStateService.applyCrowdAction(projectId, n, drive, driveGameSecond);
                    // 宏观社会演化系统：人群行动微观入账（规则映射；旁路增强
                    // 失败仅告警不阻断调度主流程）
                    try {
                        macroLedgerService.recordCrowdAction(projectId, npcRef,
                                n.getName(), drive.action(), drive.actionType(), driveGameSecond);
                    } catch (Exception e) {
                        log.warn("[人群] 宏观入账挂钩失败（隔离继续）: npc={} : {}", n.getId(), e.getMessage());
                    }
                    actionRecoveredIds.add(n.getId());
                    // 状态计数不在此处合并：驱动分支的状态由状态模块写入 actor_state，收尾统一批量读口径
                    continue;
                }
            }
            String state = computeState(planByRef.get(npcRef), hour,
                    randomStream("crowd.state", projectId, n.getId(), driveGameSecond), disruptEventId);
            String action = describeAction(n, state, hour);
            // ：只进内存缓冲，循环结束批量写 actor_state（替代原逐 NPC 实体回写 + saveAll）
            writes.put(npcRef, new NpcActivityStateService.ActivityUpdate(state, action));
            // 宏观社会演化系统：程序化作息路径同样入账（按行动文本关键词映射；
            // 旁路增强失败仅告警）
            try {
                macroLedgerService.recordCrowdAction(projectId, npcRef, n.getName(), action, null, driveGameSecond);
            } catch (Exception e) {
                log.warn("[人群] 宏观入账挂钩失败（隔离继续）: npc={} : {}", n.getId(), e.getMessage());
            }
        }
        // ：程序化路径运行态批量写回（1 次载入 + 1 次 saveAll；驱动分支由状态模块各自落库）
        npcActivityStateService.setActivities(projectId, writes);
        // 状态计数：以 actor_state 为唯一权威，收尾批量读一次（含驱动分支刚写入的行），
        // 避免逐 NPC 查库、也避免从实体读已迁走的字段
        Map<String, String> finalStates = npcActivityStateService.activityStateByRef(projectId);
        for (ActorCharacter n : npcs) {
            stateCounts.merge(finalStates.getOrDefault(NpcRefs.of(n.getId()), NpcActivityStateService.DEFAULT_ACTIVITY),
                    1L, Long::sum);
        }
        // 世界沙盘 S1：人群调度后同步沙盘状态（惰性建行 + 动作/游戏时刻刷新；失败隔离不阻断调度）
        try {
            worldSandboxStateService.syncCrowdStates(projectId, gameHour == null ? null : gameHour * 3600L);
        } catch (Exception e) {
            log.warn("[人群调度] 沙盘状态同步失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
        // 状态；失败隔离不阻断调度）
        if (npcStateService != null) {
            try {
                npcStateService.onCrowdSchedule(projectId, gameHour == null ? null : gameHour * 3600L, npcs, actionRecoveredIds);
            } catch (Exception e) {
                log.warn("[人群调度] 状态衰减/恢复挂钩失败（隔离继续）: project={} : {}", projectId, e.getMessage());
            }
        }
        String summary = buildSnapshot(npcs, stateCounts, hour);
        ActorCrowdRuntime rt = runtime(projectId);
        rt.setLatestSummary(summary);
        rt.setLastScheduleAt(LocalDateTime.now());
        runtimeRepository.save(rt);
        log.info("[人群调度] 程序化推进：项目={} 居民={} 时段={}点 状态={} 事件打断={}",
                projectId, npcs.size(), hour, stateCounts, disruptEventId != null);
        // （世界事件总线）：居民活动聚合事件（kind=居民活动类型，每小时 1 条/项目，不逐人）——
        // 修断链3（L-03）：普通 NPC 产出进事件流，他角色可查询/感知；source_key={npc:{projectId}}:{gameHour}
        // 幂等防重复发布；事件发布开关关闭时 publish 返回 null（回到 前：仅 latestSummary 字符串）。
        publishCrowdEvent(projectId, hour, stateCounts, summary, gameHour);
        return Map.of("mode", "programmatic", "hour", hour, "states", stateCounts, "summary", summary);
    }

    /**
 * 发布居民活动聚合事件。
     * <p>kind/source={@link #CONTRACT_TYPE_COMMON}（对外事件契约值，见该常量注释）、visibility=global
     * 、payload=居民状态计数 JSON、game_hour=世界时钟当前游戏时刻（统一时间口径）、
     * source_key={code npc:{projectId}:{gameHour}}（每小时 1 条幂等，双推进线并发不重复发布）。</p>
 * <p>：新增显式 gameHour 重载——引擎逐时推进时传入引擎推进到的游戏时刻，
     * 事件时刻与推进位置一致；双参数版回退世界时钟当前值（手动调试入口用）。</p>
     * <p>发布失败仅告警不阻断状态机推进（事件流是旁路增强）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param hour 推进用小时（0-23，游戏小时）
     *
     * @param stateCounts 状态计数（walk/stop/talk/rest → 人数）
     *
     * @param summary 环境快照文本（buildSnapshot 产出，作事件内容）
     *
     * @param gameHour 引擎推进到的游戏时刻（小时数；null=回退世界时钟当前值）
     */
    private void publishCrowdEvent(Long projectId, int hour, Map<String, Long> stateCounts, String summary, Long gameHour) {
        try {
            Long gh = gameHour != null ? gameHour : engineGameHour(projectId);
            com.holzyn.actor.shared.dto.project.ProjectView project = projectPort.projectOf(projectId);
            Long ownerId = project == null ? identityPort.currentUserId() : project.userId();
            worldEventPublishPort.publish(ownerId, projectId, new com.holzyn.actor.shared.dto.world.WorldEventCommand(
                    CONTRACT_TYPE_COMMON,
                    CONTRACT_TYPE_COMMON,
                    "global",
                    "居民活动",
                    summary == null || summary.isBlank() ? "居民按作息正常活动。" : summary,
                    null,
                    gh,
                    NpcRefs.of(projectId) + ":" + (gh == null ? hour : gh),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    writeJson(stateCounts),
                    null,
                    null));
        } catch (Exception e) {
            log.warn("[人群调度] 居民活动事件发布失败: project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 发布居民活动聚合事件（双参数版，手动调试入口用：game_hour 回退世界时钟当前值）。
     *
     * @param projectId 项目 ID
     *
     * @param hour 推进用小时（0-23，游戏小时）
     *
     * @param stateCounts 状态计数
     *
     * @param summary 环境快照文本
     */
    private void publishCrowdEvent(Long projectId, int hour, Map<String, Long> stateCounts, String summary) {
        publishCrowdEvent(projectId, hour, stateCounts, summary, null);
    }

    // ====================：普通 NPC 当日计划 + 事件感知 ====================

    /**
     * 确保项目全部普通 NPC 的「当日计划」（{@code actor_state.daily_plan_json}，）：
     * 计划缺失或游戏日过期时重新生成——run_mode=ultimate 时优先 AI 生成（预算门控、失败回退机制），
     * 否则机制化确定性生成（零 AI 成本）；生成后 computeState 优先读计划（行为不再重复单一化）。
     * <p><b>批量口径</b>：既有计划由调用方用
     * {@link NpcActivityStateService#dailyPlanByRef} 一次取全后以 {@code planByRef} 传入（内存判定），
     * 本轮新生成/更新的计划收集到 {@code writes} 后<b>一次性批量写回</b>
     * （{@link NpcActivityStateService#setDailyPlans}）——不再逐 NPC 查库、也不再把计划写回主表实体。
     * 新计划同时<b>回填进 {@code planByRef}</b>，保证本轮状态机（{@code computeState}）立刻读到当日计划，
     * 与改造前"生成即可用"的行为一致。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcs 项目全部普通 NPC（type=common）
     *
     * @param gameHour 当前游戏小时（计划所属游戏日编号基准；可空=世界时钟）
     *
     * @param planByRef 既有当日计划（npcRef → daily_plan_json；可变 Map，本轮新计划会回填进来）
     */
    private void ensureDailyPlan(Long projectId, List<ActorCharacter> npcs, Long gameHour, Map<String, String> planByRef) {
        if (npcs == null || npcs.isEmpty()) {
            return;
        }
        Long gh = gameHour != null ? gameHour : engineGameHour(projectId);
        if (gh == null) {
            gh = 0L;
        }
        long gameDay = Math.floorDiv(gh, 24);
        boolean ultimate = engineRepository.isUltimateRunMode(projectId);
        Map<String, String> writes = new LinkedHashMap<>();
        for (ActorCharacter n : npcs) {
            String npcRef = NpcRefs.of(n.getId());
            String existing = planByRef == null ? null : planByRef.get(npcRef);
            if (existing != null && !existing.isBlank() && dailyPlanForDay(existing, gameDay)) {
                continue; // 当日计划已存在
            }
            String plan;
            int seed = crowdSeed(n);
            if (ultimate && engineRepository.tryConsumeAiBudget(projectId)) {
                plan = generateCrowdPlanAi(projectId, n, gameDay);
                if (plan == null) {
                    plan = mechanismDailyPlan(gameDay, seed, planStream(seed, gameDay));
                }
            } else {
                plan = mechanismDailyPlan(gameDay, seed, planStream(seed, gameDay));
            }
            writes.put(npcRef, plan);
            if (planByRef != null) {
                planByRef.put(npcRef, plan);
            }
        }
        // ：本轮生成/更新的计划一次性批量落 actor_state（1 次载入 + 1 次 saveAll）
        npcActivityStateService.setDailyPlans(projectId, writes);
    }

    /**
 * 本类唯一的随机源入口：按 {@code (聚合, 游戏秒, 用途)} 派生确定性随机流。
     *
     * <p><b>聚合引用口径</b>：{@code project:<projectId>:npc:<characterId>}（契约 Javadoc 规则 4：
     * 需要世界作用域时固定拼这一种写法）。用途至少三种：{@code crowd.drive}（分层驱动抽样）、
     * {@code crowd.state}（状态机个体差异）、{@code crowd.plan}（机制化当日计划）。</p>
     *
     * @param purpose 用途
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param gameSecond 游戏秒（可空→按 0）
     *
     * @return 随机流
     */
    private Random randomStream(String purpose, Long projectId, Long characterId, Long gameSecond) {
        return deterministicRandom.randomOf(RANDOM_MODULE,
                "project:" + projectId + ":npc:" + characterId,
                gameSecond != null ? gameSecond : 0L, purpose);
    }

    /**
 * 机制化当日计划的随机流：种子式与改造前一致（{@code seed * 31 + gameDay}）。
     *
     * <p>这一处刻意<b>不</b>改成四参派生：`mechanismDailyPlan` 的确定性由「个体 id + 游戏日」
     * 显式表达，换派生口径会让全部存量计划文本变化，而它本来就与时钟无关。守卫要的是
     * 「业务代码不再自己 new Random」，不是「所有调用点都必须走四参」。</p>
     *
     * @param seed 个体稳定种子（npc.id）
     *
     * @param gameDay 游戏日
     *
     * @return 随机流（= {@code new Random(seed * 31 + gameDay)}）
     */
    private Random planStream(int seed, long gameDay) {
        return deterministicRandom.randomOf(seed * 31L + gameDay);
    }

    /**
     * 普通 NPC 机制化当日计划（，零 AI 成本，静态可测）：确定性生成 5~8 个时段条目
     * （对齐既有作息规则），个体差异由 seed（npc.id + 游戏日）微调——同一小时不再反复重算相同状态。
     *
 * <p><b>：随机流改为入参</b>。原来方法体里 {@code new Random(seed * 31L + gameDay)} 自带种子，
     * 唯一的问题是「构造随机源」这个动作直接出现在业务代码里，随机源守卫无法区分
     * 「有意的确定性种子」和「忘了给种子」。现在调用方传
     * {@code deterministicRandom.randomOf(seed * 31L + gameDay)}——<b>种子算法一字未改</b>，
     * 因此生成的计划与改造前逐字节一致（{@code OrdinaryNpcServiceC19Test} 的确定性断言原样通过）。</p>
     *
     * @param gameDay 游戏日编号（>=0）
     *
     * @param seed 个体稳定种子（npc.id）
     *
     * @param rng 随机流（必填，由调用方按 {@code seed * 31 + gameDay} 派生）
     *
     * @return 当日计划 JSON
     */
    static String mechanismDailyPlan(long gameDay, int seed, Random rng) {
        int n = 5 + rng.nextInt(4); // 5~8 条
        List<Map<String, Object>> items = new ArrayList<>();
        int[] anchors = {6, 8, 11, 13, 15, 18, 20, 23};
        for (int i = 0; i < n && i < anchors.length; i++) {
            int hour = anchors[i];
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("hour", hour);
            switch (i) {
                case 0 -> {
                    item.put("state", "walk");
                    item.put("action", "晨起出门，前往日常活动地点");
                }
                case 1 -> {
                    item.put("state", "stop");
                    item.put("action", "从事上午的劳作");
                }
                case 2 -> {
                    item.put("state", rng.nextBoolean() ? "talk" : "stop");
                    item.put("action", rng.nextBoolean() ? "与邻里交谈交换消息" : "采购或处理生活事务");
                }
                case 3 -> {
                    item.put("state", "rest");
                    item.put("action", "午间小憩歇息");
                }
                case 4 -> {
                    item.put("state", "stop");
                    item.put("action", "继续下午的事务");
                }
                case 5 -> {
                    item.put("state", "walk");
                    item.put("action", "收工归途，返回住处");
                }
                case 6 -> {
                    item.put("state", "talk");
                    item.put("action", "在茶楼/广场与熟人攀谈");
                }
                default -> {
                    item.put("state", "rest");
                    item.put("action", "就寝歇息");
                }
            }
            items.add(item);
        }
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("date_game_day", gameDay);
        plan.put("items", items);
        try {
            return MAPPER.writeValueAsString(plan);
        } catch (Exception e) {
            return "{\"date_game_day\":" + gameDay + ",\"items\":[]}";
        }
    }

    /**
     * 判定计划 JSON 是否属于指定游戏日（静态可测）。
     *
     * @param planJson 计划 JSON（可空）
     *
     * @param gameDay 目标游戏日编号
     *
     * @return true=属于该游戏日
     */
    static boolean dailyPlanForDay(String planJson, long gameDay) {
        if (planJson == null || planJson.isBlank()) {
            return false;
        }
        try {
            JsonNode node = MAPPER.readTree(planJson);
            return node != null && node.path("date_game_day").asLong(-1) == gameDay;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 读取计划在指定小时的条目（静态可测）：返回 {state,action}；无匹配返回 null。
     *
     * @param planJson 计划 JSON（可空）
     *
     * @param hour 当日小时（0-23）
     *
     * @return 匹配条目（state/action 可空）或 null
     */
    static Map<String, Object> planItemAt(String planJson, int hour) {
        if (planJson == null || planJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(planJson);
            JsonNode items = node == null ? null : node.path("items");
            if (items == null || !items.isArray()) {
                return null;
            }
            for (JsonNode it : items) {
                if (it.path("hour").asInt(-1) == hour) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("state", it.path("state").asText(null));
                    m.put("action", it.path("action").asText(null));
                    return m;
                }
            }
        } catch (Exception e) {
            // 解析失败视为无计划
        }
        return null;
    }

    /**
     * 事件感知：查询本游戏小时内的重要事件（重要度 ≥ 事件感知阈值），
     * 命中则当日计划可被事件打断一次（该小时行动变更为应对事件）。
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 当前游戏小时
     *
     * @return 命中事件 ID（无命中返回 null）
     */
    private Long significantEventAt(Long projectId, Long gameHour) {
        if (gameHour == null) {
            return null;
        }
        try {
            return worldEventQueryPort.query(projectId,
                            new com.holzyn.actor.shared.dto.world.WorldEventQuery(null, null, null, null, gameHour, gameHour, 10))
                    .stream()
                    .filter(e -> e.importance() != null && e.importance() >= crowdEventImportanceThreshold)
                    .map(e -> e.id())
                    .findFirst().orElse(null);
        } catch (Exception e) {
            log.warn("[人群调度] 事件感知查询失败: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /** 项目运行模式（无引擎行回退 standard； 走运行时端口） */
    private String runModeOf(Long projectId) {
        return engineRepository.runModeOf(projectId);
    }

    /** 普通 NPC 稳定种子（npc.id） */
    private int crowdSeed(ActorCharacter n) {
        return n.getId() == null ? 1 : (int) (n.getId() & 0x7fffffff);
    }

    /**
     * 普通 NPC AI 日计划（ultimate 模式，scene=plan_day 用量）：按居民档案+世界观生成当日计划 JSON。
     * 失败返回 null（调用方回退机制计划）。
     */
    private String generateCrowdPlanAi(Long projectId, ActorCharacter n, long gameDay) {
        Long userId = identityPort.currentUserId();
        WorldSettingView setting = latestSetting(projectId);
        String world = setting == null || setting.freeText() == null ? "" : setting.freeText();
        Map<String, Object> placeholders = new LinkedHashMap<>();
        placeholders.put("character_info", crowdInfo(n));
        placeholders.put("world_setting", world.isBlank() ? "（项目暂无世界观设定）" : world);
        placeholders.put("current_state", "当前游戏日：" + (gameDay + 1)
                + "；职业：" + (n.getOccupation() == null || n.getOccupation().isBlank() ? "未知" : n.getOccupation())
                + "；所在地：" + (n.getLocation() == null || n.getLocation().isBlank() ? "未知" : n.getLocation()));
        placeholders.put("goals", "（普通居民，无长期目标）");
        placeholders.put("date_game_day", gameDay + 1);
        try {
            String prompt = renderPrompt(userId, projectId, PromptCatalog.CODE_PLAN_DAY, placeholders);
            String sys = systemPrompt(userId, projectId, PromptCatalog.CODE_PLAN_DAY, null);
            AiChatResult result = tracedAiCall("plan_day", null, () ->
                    aiChatGateway.chatCompletion(userId, projectId, null,
                            new AiChatRequest(null, chatMessages(prompt, sys), 0.3, 1024, true)));
            recordUsage(userId, projectId, null, result.providerId(), result.model(), "plan_day",
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0);
            String json = JsonUtil.extractJson(result.content());
            if (json == null) {
                return null;
            }
            JsonNode node = MAPPER.readTree(json);
            if (node == null || !node.path("items").isArray() || node.path("items").size() == 0) {
                return null;
            }
            // 重写游戏日并保持结构（AI 可能给出不同日号）
            JsonNode arr = node.path("items");
            List<Map<String, Object>> items = new ArrayList<>();
            for (JsonNode it : arr) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("hour", Math.floorMod(it.path("hour").asInt(8), 24));
                m.put("state", validCrowdState(it.path("state").asText("stop")));
                m.put("action", truncate(it.path("action").asText("日常活动"), ACTION_MAX));
                items.add(m);
            }
            Map<String, Object> plan = new LinkedHashMap<>();
            plan.put("date_game_day", gameDay);
            plan.put("items", items);
            return objectMapper.writeValueAsString(plan);
        } catch (Exception e) {
            log.warn("[人群调度] 普通 NPC AI 日计划失败，回退机制: npc={} : {}", n.getName(), e.getMessage());
            return null;
        }
    }

    /** 普通居民档案摘要（AI 日计划输入） */
    private String crowdInfo(ActorCharacter n) {
        return "姓名：" + n.getName()
                + (n.getRace() == null || n.getRace().isBlank() ? "" : "；种族：" + n.getRace())
                + (n.getOccupation() == null || n.getOccupation().isBlank() ? "" : "；职业：" + n.getOccupation())
                + (n.getAffiliation() == null || n.getAffiliation().isBlank() ? "" : "；归属：" + n.getAffiliation())
                + (n.getDetail() == null || n.getDetail().isBlank() ? "" : "；详情：" + n.getDetail());
    }

    /** 合法状态过滤 */
    private String validCrowdState(String s) {
        return s != null && Set.of("idle", "walk", "stop", "talk", "rest").contains(s.trim()) ? s.trim() : "stop";
    }

    /** AI 消息组装（system 存在则前置） */
    private List<AiChatRequest.ChatMessage> chatMessages(String prompt, String sys) {
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        if (sys != null && !sys.isBlank()) {
            messages.add(new AiChatRequest.ChatMessage("system", sys));
        }
        messages.add(new AiChatRequest.ChatMessage("user", prompt));
        return messages;
    }

    /**
     * 对象 → JSON 文本（payload 载荷序列化；失败返回 null）。
     */
    private String writeJson(Object value) {
        try {
            return value == null ? null : objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 两级 AI 集体调度。
     * <p>① 项目级 AI：输入含【主分类字段分组概况 + 次分类字段分组概况 + 归属概况 + 世界观 + 当前时刻】，
     * 输出 summary + 按主分类字段的分组指令（如“人族：午后集会游行”）+ 按归属的分组指令（不同归属立场不同）；
     * ② 归属级 AI：为每个归属把「该归属指令 + 该归属成员所属主分类分组的指令」合并注入，
     * 逐人输出状态/行动；单归属失败自动降级程序化，整体失败抛出后由调用方降级。</p>
     * <p><b>三项口径</b>：</p>
     * <ul>
     * <li>居民取自主表 {@code type='common'}；</li>
     * <li><b>输入升级</b>：归属级名单里每个居民不再只有扁平字段，而是拼入
     * {@code PersonaService.renderShardsForScene(id, "npc_crowd_decision")} 的 11 维档案分片
     * （S1 身份/S2 人格/S4 生理/S6 习惯/S8 面具），无档案（空串）才回退扁平字段；</li>
     * <li><b>状态读写</b>：运行态（state/lastAction）循环内只读
     * {@link NpcActivityStateService#activityStateByRef} 的批量 Map、只写内存缓冲，
     * 全部归属处理完一次性 {@link NpcActivityStateService#setActivities} 落 actor_state。</li>
     * </ul>
     *
     * @param projectId 项目 ID
     *
     * @return 调度结果 Map（mode/summary/hour/updated/affiliations/primaryGroups）
     */
    @Transactional
    public Map<String, Object> scheduleWithAi(Long projectId) {
        requireProject(projectId);
        Long userId = identityPort.currentUserId();
        List<ActorCharacter> npcs = commonNpcs(projectId);
        if (npcs.isEmpty()) {
            throw new BizException(400, "项目暂无普通型 NPC，请先生成");
        }
        ActorCrowdRuntime rt = runtime(projectId);
        String primary = rt.getPrimaryField();
        String secondary = rt.getSecondaryField();
        if (primary == null || secondary == null || !CLASSIFY_FIELDS.contains(primary) || !CLASSIFY_FIELDS.contains(secondary)) {
            throw new BizException(400, "请先拟定并确认标准字段数据（含主/次分类字段），再执行 AI 调度");
        }
        int hour = LocalDateTime.now().getHour();
        long start = System.currentTimeMillis();
        String world = renderWorld(projectId);
        // ：运行态与当日计划各批量取一次（循环内零查库）
        Map<String, String> stateByRef = npcActivityStateService.activityStateByRef(projectId);
        Map<String, String> planByRef = npcActivityStateService.dailyPlanByRef(projectId);
        // ：本轮运行态写回缓冲（所有归属处理完一次性落 actor_state）
        Map<String, NpcActivityStateService.ActivityUpdate> writes = new LinkedHashMap<>();
        String primaryOverview = fieldGroupOverview(npcs, primary);
        String secondaryOverview = fieldGroupOverview(npcs, secondary);
        String affOverview = affiliationOverview(npcs, stateByRef);

        // ① 项目级 AI 调度（一次调用：主分类分组指令 + 归属指令 + 全局 summary）
        log.info("[人群AI调度] 任务开始：项目={} 阶段=项目级 居民={} 主字段={} 次字段={}",
                projectId, npcs.size(), primary, secondary);
        String projectPrompt = renderPrompt(userId, projectId,
                PromptCatalog.CODE_CROWD_SCHEDULE_PROJECT, ph(
                        "world_name", worldName(projectId),
                        "world_setting", world,
                        "hour", String.valueOf(hour),
                        "primary_field", fieldLabel(primary),
                        "primary_overview", primaryOverview,
                        "secondary_field", fieldLabel(secondary),
                        "secondary_overview", secondaryOverview,
                        "affiliation_overview", affOverview));
        ProjectSchedule projectPlan = callProjectSchedule(userId, projectId, projectPrompt, start);

        // 主分类分组指令索引（按分组名）
        Map<String, String> groupDirectives = projectPlan.primaryGroups().stream()
                .collect(Collectors.toMap(ProjectGroup::group, ProjectGroup::directive, (a, b) -> a, LinkedHashMap::new));

        // ② 归属级 AI 调度（每归属一次调用；合并归属指令 + 该归属成员所属主分类分组的指令）
        int updated = 0;
        Map<String, Object> affResults = new LinkedHashMap<>();
        for (ProjectAffiliation af : projectPlan.affiliations()) {
            List<ActorCharacter> group = npcs.stream()
                    .filter(n -> af.affiliation().equals(normalizeAffiliation(n)))
                    .toList();
            if (group.isEmpty()) {
                log.warn("[人群AI调度] 归属 {} 无匹配居民，跳过", af.affiliation());
                continue;
            }
            // 该归属成员涉及的主分类分组指令（去重合并）
            Set<String> groupDirectiveTexts = new LinkedHashSet<>();
            for (ActorCharacter n : group) {
                String g = fieldValue(n, primary);
                String dir = groupDirectives.get(g);
                if (dir != null && !dir.isBlank()) groupDirectiveTexts.add("- " + g + "：" + dir);
            }
            String groupDirectivesText = groupDirectiveTexts.isEmpty() ? "（无相关人群指令）"
                    : String.join("\n", groupDirectiveTexts);

            // ：名单条目升级为「扁平画像 + 11 维档案分片（npc_crowd_decision，每条目 ≤400 字符）」
            String membersText = renderMembers(group, stateByRef);
            String affPrompt = renderPrompt(userId, projectId,
                    PromptCatalog.CODE_CROWD_SCHEDULE_AFFILIATION, ph(
                            "world_name", worldName(projectId),
                            "affiliation", af.affiliation(),
                            "directive", af.directive(),
                            "group_directives", groupDirectivesText,
                            "hour", String.valueOf(hour),
                            "members", membersText));
            log.info("[人群AI调度] 任务开始：项目={} 阶段=归属级 归属={} 居民={}", projectId, af.affiliation(), group.size());
            long afStart = System.currentTimeMillis();
            Map<String, ActorCharacter> byName = indexByName(group, ActorCharacter::getName);
            try {
                List<NpcAction> actions = callAffiliationSchedule(userId, projectId, af.affiliation(), affPrompt, afStart);
                int applied = 0;
                for (NpcAction a : actions) {
                    ActorCharacter n = byName.get(a.name());
                    if (n == null) continue;
                    // ：运行态写内存缓冲（循环内零查库/零 flush），收尾批量落 actor_state
                    writes.put(NpcRefs.of(n.getId()),
                            new NpcActivityStateService.ActivityUpdate(a.state(), truncate(a.action(), ACTION_MAX)));
                    applied++;
                }
                updated += applied;
                affResults.put(af.affiliation(), Map.of("residents", group.size(), "applied", applied));
            } catch (Exception e) {
                log.warn("[人群AI调度] 归属级失败降级程序化：归属={} 原因={}", af.affiliation(), e.getMessage());
                degradeGroup(projectId, group, hour, planByRef, writes);
                affResults.put(af.affiliation(), Map.of("residents", group.size(), "applied", 0, "degraded", true));
            }
        }
        // ：全部归属处理完一次性批量写回运行态（1 次载入 + 1 次 saveAll）
        npcActivityStateService.setActivities(projectId, writes);

        rt.setLatestSummary(projectPlan.summary());
        rt.setLastScheduleAt(LocalDateTime.now());
        runtimeRepository.save(rt);
        log.info("[人群AI调度] 任务结束：项目={} 主分组={} 归属={} 更新={} 耗时={}ms summary={}",
                projectId, projectPlan.primaryGroups().size(), projectPlan.affiliations().size(),
                updated, System.currentTimeMillis() - start, projectPlan.summary());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("mode", "ai");
        r.put("hour", hour);
        r.put("summary", projectPlan.summary());
        r.put("updated", updated);
        r.put("affiliations", affResults);
        r.put("primaryGroups", projectPlan.primaryGroups());
        return r;
    }

    /**
     * 环境摘要（对话/行动注入）：优先取项目级调度快照，无快照时给静态概况。
     * <p>只统计统一主表 {@code type='common'} 的行。</p>
     *
     * @param projectId 项目 ID
     */
    @Transactional(readOnly = true)
    public Map<String, Object> envSummary(Long projectId) {
        requireProject(projectId);
        List<ActorCharacter> npcs = commonNpcs(projectId);
        ActorCrowdRuntime rt = runtimeRepository.findByProjectId(projectId).orElse(null);
        boolean hasSnapshot = rt != null && rt.getLatestSummary() != null && !rt.getLatestSummary().isBlank();
        String summary = hasSnapshot ? rt.getLatestSummary() : defaultSummary(npcs);
        return Map.of(
                "projectId", projectId,
                "summary", summary,
                "total", npcs.size(),
                "hasSnapshot", hasSnapshot
        );
    }

    /**
     * 设置项目级定时调度开关。
     *
     * @param projectId 项目 ID
     *
     * @param enabled 是否启用
     */
    @Transactional
    public void setEnabled(Long projectId, boolean enabled) {
        requireProject(projectId);
        ActorCrowdRuntime rt = runtime(projectId);
        rt.setEnabled(enabled ? 1 : 0);
        runtimeRepository.save(rt);
        log.info("[人群调度] 项目 {} 定时调度开关 → {}", projectId, enabled ? "开启" : "关闭");
    }

    /**
     * 项目级调度运行时信息（开关/主次分类字段/上次调度/环境快照）。
     *
     * @param projectId 项目 ID
     */
    @Transactional(readOnly = true)
    public Map<String, Object> runtimeInfo(Long projectId) {
        requireProject(projectId);
        ActorCrowdRuntime rt = runtimeRepository.findByProjectId(projectId).orElse(null);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("enabled", rt != null && Integer.valueOf(1).equals(rt.getEnabled()));
        r.put("primaryField", rt == null ? null : rt.getPrimaryField());
        r.put("secondaryField", rt == null ? null : rt.getSecondaryField());
        r.put("lastScheduleAt", rt == null ? null : rt.getLastScheduleAt());
        r.put("latestSummary", rt == null ? null : rt.getLatestSummary());
        return r;
    }

    // ==================== AI 调度私有方法 ====================

    /** 项目级 AI 调度调用（含用量记录 + 控制台日志，对齐 [对话] 风格；失败重试后抛出） */
    private ProjectSchedule callProjectSchedule(Long userId, Long projectId, String prompt, long start) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", systemPrompt(userId, projectId,
                                PromptCatalog.CODE_CROWD_SCHEDULE_PROJECT, null)),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.4, SCHEDULE_MAX_TOKENS, true);
                AiChatResult result = tracedAiCall("crowd_ai", null, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req));
                ProjectSchedule plan = parseProjectSchedule(result.content());
                int tokenIn = result.promptTokens() == null ? 0 : result.promptTokens();
                int tokenOut = result.completionTokens() == null ? 0 : result.completionTokens();
                log.info("[人群AI调度] 范围=project：{}", result.content());
                log.info("[人群AI调度] 任务结束：项目={} 阶段=项目级 耗时={}ms tokens={}/{} 主分组={} 归属={}",
                        projectId, System.currentTimeMillis() - start, tokenIn, tokenOut,
                        plan.primaryGroups().size(), plan.affiliations().size());
                recordUsage(userId, projectId, null, result.providerId(), result.model(), "crowd_ai",
                        result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - start));
                return plan;
            } catch (Exception e) {
                lastError = e;
                log.warn("[人群AI调度] 项目 {} 项目级第 {} 次失败: {}", projectId, attempt, e.getMessage());
            }
        }
        log.warn("[人群AI调度] 任务失败：项目={} 阶段=项目级 耗时={}ms：{}", projectId,
                System.currentTimeMillis() - start, lastError == null ? "未知错误" : lastError.getMessage());
        throw new BizException(400, "项目级调度失败：" + friendlyError(lastError) + "，已降级程序化");
    }

    /** 归属级 AI 调度调用（含用量记录 + 控制台日志；失败重试后抛出，由调用方降级） */
    private List<NpcAction> callAffiliationSchedule(Long userId, Long projectId, String affiliation, String prompt, long start) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", systemPrompt(userId, projectId,
                                PromptCatalog.CODE_CROWD_SCHEDULE_AFFILIATION, null)),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.4, SCHEDULE_MAX_TOKENS, true);
                AiChatResult result = tracedAiCall("crowd_ai", null, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req));
                List<NpcAction> actions = parseAffiliationSchedule(result.content());
                int tokenIn = result.promptTokens() == null ? 0 : result.promptTokens();
                int tokenOut = result.completionTokens() == null ? 0 : result.completionTokens();
                log.info("[人群AI调度] 范围=affiliation 归属={}：{}", affiliation, result.content());
                log.info("[人群AI调度] 任务结束：项目={} 阶段=归属级 归属={} 耗时={}ms tokens={}/{} 行动={}",
                        projectId, affiliation, System.currentTimeMillis() - start, tokenIn, tokenOut, actions.size());
                recordUsage(userId, projectId, null, result.providerId(), result.model(), "crowd_ai",
                        result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - start));
                return actions;
            } catch (Exception e) {
                lastError = e;
                log.warn("[人群AI调度] 归属 {} 第 {} 次失败: {}", affiliation, attempt, e.getMessage());
            }
        }
        log.warn("[人群AI调度] 任务失败：归属={} 耗时={}ms：{}", affiliation,
                System.currentTimeMillis() - start, lastError == null ? "未知错误" : lastError.getMessage());
        throw new BizException(400, "归属级调度失败：" + friendlyError(lastError) + "，已降级程序化");
    }

    /**
     * 某归属 AI 调度失败时降级：程序化状态机推进该组。
     * <p>只写调用方传入的内存缓冲（{@code writes}），由 {@code scheduleWithAi} 收尾一次性
     * 批量落 actor_state；计划从批量 Map {@code planByRef} 取（循环内零查库）。</p>
     *
     * @param group 该归属居民
     *
     * @param hour 推进用小时（0-23）
     *
     * @param planByRef 当日计划批量 Map（npcRef → daily_plan_json，可空）
     *
     * @param writes 运行态写回缓冲（npcRef → {state,lastAction}）
     */
    private void degradeGroup(Long projectId, List<ActorCharacter> group, int hour,
                              Map<String, String> planByRef,
                              Map<String, NpcActivityStateService.ActivityUpdate> writes) {
        for (ActorCharacter n : group) {
            String npcRef = NpcRefs.of(n.getId());
            String state = computeState(planByRef == null ? null : planByRef.get(npcRef), hour,
                    randomStream("crowd.state", projectId, n.getId(), hour * 3600L), null);
            writes.put(npcRef, new NpcActivityStateService.ActivityUpdate(state, describeAction(n, state, hour)));
        }
    }

    /** 归属级调度行动记录（解析结果） */
    record NpcAction(String name, String state, String action) {
    }

    /** 项目级调度结果（解析结果） */
    record ProjectSchedule(String summary, List<ProjectGroup> primaryGroups, List<ProjectAffiliation> affiliations) {
    }

    /** 项目级调度：主分类字段分组指令 */
    record ProjectGroup(String group, String directive) {
    }

    /** 项目级调度：单归属指令 */
    record ProjectAffiliation(String affiliation, String directive) {
    }

    // ==================== 纯逻辑（可单测） ====================

    /**
     * 程序化状态机：按小时 + 个体随机变化计算成员状态。
     * <p>时段规则：0-5 休息 / 6-7 行走（出门）/ 8-11 停留或交谈（忙活）/
     * 12-13 休息（午休）/ 14-17 停留或交谈（继续忙活）/ 18-19 行走（收工回家）/
     * 20-22 交谈（茶馆串门）/ 23 休息（就寝）。</p>
     *
     * @param hour 当前小时（0-23）
     *
     * @param rng 随机源（个体差异）
     *
     * @return 状态：walk/stop/talk/rest
     */
    public static String computeState(int hour, Random rng) {
        if (hour >= 0 && hour <= 5) return "rest";
        if (hour >= 6 && hour <= 7) return "walk";
        if (hour >= 8 && hour <= 11) {
            return rng.nextInt(10) < 2 ? "talk" : "stop";
        }
        if (hour >= 12 && hour <= 13) return "rest";
        if (hour >= 14 && hour <= 17) {
            return rng.nextInt(10) < 2 ? "talk" : "stop";
        }
        if (hour >= 18 && hour <= 19) return "walk";
        if (hour >= 20 && hour <= 22) return "talk";
        return "rest";
    }

    /**
     * 程序化状态机（计划优先版）：优先读该 NPC 当日计划（{@code actor_state.daily_plan_json}）
     * 当前小时条目，无计划条目回退纯时段规则 {@link #computeState(int, Random)}；
     * 事件打断（disruptEventId 非空）时该小时强制「talk（应对事件/议论）」一次。
     * <p>入参由"实体"改为<b>计划 JSON 文本</b>——计划已不在主表实体上，
     * 由调用方从 {@link NpcActivityStateService#dailyPlanByRef} 的批量 Map 中取（循环内零查库），
     * 纯静态逻辑与单测语义保持不变。</p>
     *
     * @param dailyPlanJson 该 NPC 当日计划 JSON（可空=无计划）
     *
     * @param hour 当前小时（0-23）
     *
     * @param rng 随机源（个体差异）
     *
     * @param disruptEventId 事件感知命中的打断事件 ID（null=无打断）
     *
     * @return 状态：walk/stop/talk/rest
     */
    public static String computeState(String dailyPlanJson, int hour, Random rng, Long disruptEventId) {
        // 事件打断优先：重大事件发生时该小时居民停下议论/应对（感知到事件）
        if (disruptEventId != null) {
            return "talk";
        }
        Map<String, Object> item = planItemAt(dailyPlanJson, hour);
        if (item != null) {
            String state = (String) item.get("state");
            if (state != null && Set.of("walk", "stop", "talk", "rest").contains(state)) {
                return state;
            }
        }
        return computeState(hour, rng);
    }

    /**
     * 生成普通型 NPC 行动描述（结合职业/所在地与状态）。
     *
     * @param npc 普通型 NPC
     *
     * @param state 当前状态
     *
     * @param hour 当前小时
     *
     * @return 行动描述文本（≤255）
     */
    static String describeAction(ActorCharacter npc, String state, int hour) {
        String occ = npc.getOccupation() == null || npc.getOccupation().isBlank() ? "忙活生计" : npc.getOccupation();
        String loc = npc.getLocation() == null || npc.getLocation().isBlank() ? "附近" : npc.getLocation();
        return switch (state) {
            case "walk" -> "正在前往" + loc + "（" + occ + "）";
            case "stop" -> "在" + loc + "从事" + occ;
            case "talk" -> "在" + loc + "与旁人攀谈";
            case "rest" -> (hour >= 20 || hour <= 5) ? "歇息就寝" : "小憩歇息";
            default -> "闲逛中";
        };
    }

    /**
     * 构建群体快照文本（环境摘要）：按状态统计 + 时段总述。
     *
     * @param npcs 项目全部普通型 NPC
     *
     * @param stateCounts 状态人数统计
     *
     * @param hour 当前小时
     *
     * @return 快照文本
     */
    static String buildSnapshot(List<ActorCharacter> npcs, Map<String, Long> stateCounts, int hour) {
        long total = npcs.size();
        long walking = stateCounts.getOrDefault("walk", 0L);
        long talking = stateCounts.getOrDefault("talk", 0L);
        long resting = stateCounts.getOrDefault("rest", 0L);
        long stopping = stateCounts.getOrDefault("stop", 0L);
        return timeDesc(hour) + "，" + total + " 名普通居民中："
                + walking + " 人在路上，"
                + stopping + " 人驻足劳作，"
                + talking + " 人在攀谈，"
                + resting + " 人在歇息。";
    }

    /** 无调度快照时的静态概况（环境注入兜底） */
    static String defaultSummary(List<ActorCharacter> npcs) {
        if (npcs.isEmpty()) return "（暂无普通型 NPC）";
        Map<String, Long> byAff = new LinkedHashMap<>();
        Map<String, Long> byOcc = new LinkedHashMap<>();
        for (ActorCharacter n : npcs) {
            String aff = n.getAffiliation() == null || n.getAffiliation().isBlank() ? "未知归属" : n.getAffiliation();
            String occ = n.getOccupation() == null || n.getOccupation().isBlank() ? "未知职业" : n.getOccupation();
            byAff.merge(aff, 1L, Long::sum);
            byOcc.merge(occ, 1L, Long::sum);
        }
        String topAff = byAff.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("未知");
        return "项目共有 " + npcs.size() + " 名普通居民，涉及 " + byOcc.size() + " 种职业，主要归属 " + topAff + "。";
    }

    /** 时段描述 */
    private static String timeDesc(int hour) {
        if (hour >= 0 && hour <= 5) return "深夜";
        if (hour >= 6 && hour <= 7) return "清晨";
        if (hour >= 8 && hour <= 11) return "上午";
        if (hour >= 12 && hour <= 13) return "正午";
        if (hour >= 14 && hour <= 17) return "下午";
        if (hour >= 18 && hour <= 19) return "傍晚";
        if (hour >= 20 && hour <= 22) return "夜晚";
        return "深夜";
    }

    /** 按分类字段分组概况（项目级调度 AI 输入；纯静态可测） */
    static String fieldGroupOverview(List<ActorCharacter> npcs, String field) {
        if (field == null || !CLASSIFY_FIELDS.contains(field)) return "（未配置该分类字段）";
        Map<String, List<ActorCharacter>> by = npcs.stream()
                .collect(Collectors.groupingBy(n -> fieldValue(n, field), LinkedHashMap::new, Collectors.toList()));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<ActorCharacter>> e : by.entrySet()) {
            List<ActorCharacter> group = e.getValue();
            Map<String, Long> occ = new LinkedHashMap<>();
            Map<String, Long> sub = new LinkedHashMap<>();
            for (ActorCharacter n : group) {
                String o = n.getOccupation() == null || n.getOccupation().isBlank() ? "未知职业" : n.getOccupation();
                occ.merge(o, 1L, Long::sum);
                String s = n.getSubRace() == null || n.getSubRace().isBlank() ? "无" : n.getSubRace();
                sub.merge(s, 1L, Long::sum);
            }
            sb.append("- ").append(e.getKey()).append("：共 ").append(group.size()).append(" 人，次级种族构成 ")
                    .append(sub).append("，职业构成 ").append(occ).append("\n");
        }
        return sb.toString();
    }

    /** 按字段取值（未配置/空值归一；纯静态可测） */
    static String fieldValue(ActorCharacter n, String field) {
        String v = switch (field == null ? "" : field) {
            case FIELD_RACE -> n.getRace();
            case FIELD_AFFILIATION -> n.getAffiliation();
            case FIELD_OCCUPATION -> n.getOccupation();
            default -> null;
        };
        return v == null || v.isBlank() ? (FIELD_OCCUPATION.equals(field) ? "未知职业" : "未分类") : v.trim();
    }

    /**
     * 各归属概况文本（项目级调度 AI 输入）：按归属分组统计人数/职业/状态。
     * <p>当前状态来自 {@code actor_state.activity_state} 的批量 Map
     * （{@code stateByRef}）——运行态已不在主表实体上，调用方一次取全后传入（纯静态可测）。</p>
     *
     * @param npcs 项目全部普通型 NPC
     *
     * @param stateByRef npcRef → 活动状态（批量读取结果，可空=全部按 idle）
     *
     * @return 各归属概况文本
     */
    static String affiliationOverview(List<ActorCharacter> npcs, Map<String, String> stateByRef) {
        Map<String, List<ActorCharacter>> byAff = npcs.stream()
                .collect(Collectors.groupingBy(OrdinaryNpcService::normalizeAffiliation, LinkedHashMap::new, Collectors.toList()));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<ActorCharacter>> e : byAff.entrySet()) {
            List<ActorCharacter> group = e.getValue();
            Map<String, Long> occ = new LinkedHashMap<>();
            Map<String, Long> states = new LinkedHashMap<>();
            for (ActorCharacter n : group) {
                String o = n.getOccupation() == null || n.getOccupation().isBlank() ? "未知职业" : n.getOccupation();
                occ.merge(o, 1L, Long::sum);
                states.merge(stateOf(n, stateByRef), 1L, Long::sum);
            }
            sb.append("- ").append(e.getKey()).append("：共 ").append(group.size()).append(" 人，职业构成 ")
                    .append(occ).append("，当前状态 ").append(states).append("\n");
        }
        return sb.toString();
    }

    /** 归属归一（null → 未知归属） */
    private static String normalizeAffiliation(ActorCharacter n) {
        return n.getAffiliation() == null || n.getAffiliation().isBlank() ? "未知归属" : n.getAffiliation().trim();
    }

    /** 从批量运行态 Map 取状态（缺失按 idle 兜底） */
    private static String stateOf(ActorCharacter n, Map<String, String> stateByRef) {
        String s = stateByRef == null ? null : stateByRef.get(NpcRefs.of(n.getId()));
        return s == null || s.isBlank() ? NpcActivityStateService.DEFAULT_ACTIVITY : s;
    }

    /**
     * 该归属居民名单文本。
     * <p><b>条目结构</b>（每个 NPC 一条）：</p>
     * <pre>
     * - 姓名（种族：人族 / 汉族，职业：渔夫，归属：临江渔村，当前状态：stop）
     * 档案分片：S1 身份锚定…（PersonaService.renderShardsForScene(id, "npc_crowd_decision")）
     * </pre>
 * <p><b> 决策</b>：不设单条字数硬边界——档案分片全量注入（不再按条截断），
     * 确保 AI 拿到的每个居民身份信息完整（此前按 {@code MEMBER_ENTRY_MAX} 截断常切在分片中间）。</p>
     * <p><b>无档案兜底（数据缺失兜底，非兼容层）</b>：分片渲染返回空串（该 NPC 尚未建档/档案为空）时，
     * 回退到原有扁平字段画像，详情全量注入，保证 AI 至少拿到姓名/种族/职业/归属/状态/详情六项。</p>
     *
     * @param group 该归属居民
     *
     * @param stateByRef npcRef → 活动状态（批量读取结果，可空）
     *
     * @return 名单文本（每行一条居民）
     */
    private String renderMembers(List<ActorCharacter> group, Map<String, String> stateByRef) {
        StringBuilder sb = new StringBuilder();
        for (ActorCharacter n : group) {
            StringBuilder line = new StringBuilder();
            line.append("- ").append(n.getName())
                    .append("（种族：").append(nvl(n.getRace())).append(" / ").append(nvl(n.getSubRace()))
                    .append("，职业：").append(n.getOccupation() == null || n.getOccupation().isBlank() ? "未知" : n.getOccupation())
                    .append("，归属：").append(nvl(n.getAffiliation()))
                    .append("，当前状态：").append(stateOf(n, stateByRef))
                    .append("）");
            // 档案分片（11 维按 npc_crowd_decision 场景组合）；无档案返回空串 → 扁平字段兜底
            // 决策：不设单条字数硬边界，档案分片全量注入（不再按 MEMBER_ENTRY_MAX 截断）
            String shards = personaShardsQuietly(n.getId());
            String detailLine;
            if (shards.isBlank()) {
                detailLine = "\n  画像：" + flatProfile(n);
            } else {
                detailLine = "\n  档案分片：" + shards;
            }
            sb.append(line).append(detailLine).append("\n");
        }
        return sb.toString();
    }

    /**
     * 读取某居民的 11 维档案分片（场景 {@link #SCENE_NPC_CROWD_DECISION}）。
     * <p>失败/无档案返回空串（调用方回退扁平字段），绝不阻断调度 Prompt 组装。</p>
     *
     * @param profileId actor_profile.id（即 npc:{id} 的数字部分）
     *
     * @return 分片文本（S1/S2/S4/S6/S8）；无档案或异常返回空串
     */
    private String personaShardsQuietly(Long profileId) {
        if (personaPort == null || profileId == null) {
            return "";
        }
        try {
            String text = personaPort.renderShardsForScene(profileId, SCENE_NPC_CROWD_DECISION);
            return text == null ? "" : text.trim();
        } catch (Exception e) {
            log.warn("[人群AI调度] 档案分片渲染失败（回退扁平字段）: profile={} : {}", profileId, e.getMessage());
            return "";
        }
    }

    /** 扁平字段画像（无档案兜底）：种族/次级种族/职业/归属/详情（决策：不设字数硬边界，详情全量） */
    private static String flatProfile(ActorCharacter n) {
        StringBuilder sb = new StringBuilder();
        sb.append("种族 ").append(nvl(n.getRace())).append("/").append(nvl(n.getSubRace()))
                .append("，职业 ").append(n.getOccupation() == null || n.getOccupation().isBlank() ? "未知" : n.getOccupation())
                .append("，归属 ").append(nvl(n.getAffiliation()));
        String detail = n.getDetail() == null ? "" : n.getDetail().trim();
        if (!detail.isEmpty()) {
            sb.append("，详情 ").append(detail);
        }
        return sb.toString();
    }

    // ==================== 字段字典/地点渲染 ====================

    /** 字段字典实体按字段分组（race/affiliation/occupation） */
    private Map<String, List<ActorNpcFieldDict>> fieldDictEntities(Long projectId) {
        Map<String, List<ActorNpcFieldDict>> out = new LinkedHashMap<>();
        out.put(FIELD_RACE, new ArrayList<>());
        out.put(FIELD_AFFILIATION, new ArrayList<>());
        out.put(FIELD_OCCUPATION, new ArrayList<>());
        for (ActorNpcFieldDict d : fieldDictRepository.findByProjectIdOrderByFieldAscSortOrderAscIdAsc(projectId)) {
            out.computeIfAbsent(d.getField(), k -> new ArrayList<>()).add(d);
        }
        return out;
    }

    /** Field dictionary as prompt text: races with their sub-races, affiliations and occupations. */
    private static String renderFieldDict(Map<String, List<ActorNpcFieldDict>> dict) {
        StringBuilder sb = new StringBuilder();
        sb.append("【Races (with sub-races)】\n");
        Map<String, List<String>> byRace = new LinkedHashMap<>();
        for (ActorNpcFieldDict d : dict.getOrDefault(FIELD_RACE, List.of())) {
            byRace.computeIfAbsent(nvl(d.getLevel1()), k -> new ArrayList<>()).add(nvl(d.getLevel2()));
        }
        byRace.forEach((l1, l2s) -> sb.append("- ").append(l1).append(": ")
                .append(l2s.isEmpty() ? "(no sub-race)" : String.join(", ", l2s)).append("\n"));
        sb.append("【Affiliations】\n");
        dict.getOrDefault(FIELD_AFFILIATION, List.of())
                .forEach(d -> sb.append("- ").append(nvl(d.getLevel1())).append("\n"));
        sb.append("【Occupations】\n");
        dict.getOrDefault(FIELD_OCCUPATION, List.of())
                .forEach(d -> sb.append("- ").append(nvl(d.getLevel1())).append("\n"));
        return sb.toString();
    }

    /** World location list for resident generation; the current location is preferred but may be extended. */
    private String renderLocations(Long projectId) {
        List<WorldLocationView> locs = worldLocationRepository.locationsOf(projectId);
        if (locs.isEmpty()) {
            return "(no location list yet: pick a location that fits the world setting)";
        }
        StringBuilder sb = new StringBuilder();
        for (WorldLocationView l : locs) {
            sb.append("- ").append(nvl(l.name()))
                    .append(l.type() == null || l.type().isBlank() ? "" : " (" + l.type() + ")")
                    .append("\n");
        }
        return sb.toString();
    }

    // ==================== 解析（纯静态可测） ====================

    /**
     * AI 生成的一条居民（结构列草稿 + 该居民的 11 维档案原文）。
     * <p>为什么档案存的是<b>原文</b>而不是解析后的 {@link PersonaProfile}：跨"预览 → 确认"两个请求的
     * 暂存只应当是不可变文本（不共享可变对象）；解析动作留在真正落库的那一刻
     * （{@code PersonaJson.readQuietly} → {@code PersonaService.savePersona}），与契约的落库口径一致。</p>
     *
     * @param draft 结构列草稿（预览 + 落 {@code actor_profile} 表列用）
     *
     * @param personaJson 该居民的 11 维档案 JSON 原文（契约三键在元素顶层，可直接解析）；
     * AI 未按 v2 契约输出 {@code dims} 时为 null（结构列照常可用）
     */
    record GeneratedResident(OrdinaryNpcDraftVO draft, String personaJson) {
    }

    /**
     * 解析 AI 输出的居民草稿数组（纯静态可测）。
     * <p>兼容：顶层数组 / 顶层对象含 residents 数组 / Markdown 代码块 / 首尾说明文字；
     * 清洗：名称非空、字段截断、subRace 兼容 sub_race 命名。</p>
     * <p>收口后模板元素还带 {@code schema_version/dims/_sources} 三个契约键，本方法
     * <b>只取结构列</b>（档案走 {@link #parseGeneratedResidents}）——既有语义与调用方零改动。</p>
     *
     * @param content AI 输出文本
     *
     * @return 居民草稿列表
     */
    static List<OrdinaryNpcDraftVO> parseDrafts(String content) {
        List<OrdinaryNpcDraftVO> out = new ArrayList<>();
        for (JsonNode it : draftElements(content)) {
            OrdinaryNpcDraftVO d = toDraft(it);
            if (d != null) {
                out.add(d);
            }
        }
        return out;
    }

    /**
     * 解析 AI 输出的居民数组（结构列草稿 + 每人 11 维档案原文；纯静态可测）。
     * <p>元素形态（{@code ordinary_npc_gen} v2 契约）：9 个结构列键与契约三键
     * （{@code schema_version} / {@code dims} 11 键 / {@code _sources} 11 键）<b>同处元素顶层</b>——
     * 因此 {@code PersonaJson.readQuietly(元素 JSON)} 可直接把元素解析为 11 维档案
     * （多余的结构列键被 Jackson 忽略）。</p>
     * <p><b>零阻断</b>：元素缺 name → 丢弃该元素；元素没有非空 {@code dims} → {@code personaJson}=null
     * （结构列照常返回，落库时只跳过档案，绝不因为档案缺失而丢居民）。</p>
     *
     * @param content AI 输出文本
     *
     * @return 居民列表（顺序与 AI 输出一致）；无有效元素返回空列表
     */
    static List<GeneratedResident> parseGeneratedResidents(String content) {
        List<GeneratedResident> out = new ArrayList<>();
        for (JsonNode it : draftElements(content)) {
            OrdinaryNpcDraftVO d = toDraft(it);
            if (d == null) {
                continue;
            }
            out.add(new GeneratedResident(d, personaJsonOfElement(it)));
        }
        return out;
    }

    /**
     * Locates the resident elements in a model reply: a top-level array, an object with a
     * {@code residents} array, one bare resident object, a fenced block, or JSON wrapped in prose.
     *
     * A reply cut off at the output ceiling cannot be parsed as a whole, so the objects that were
     * completed before the cut are salvaged one by one. Without that, one truncated batch yields zero
     * residents and the required initialisation step fails even though four of five people arrived
     * complete; that is what happened with a verbose local model at the 16384-token ceiling.
     *
     * @param content model reply text
     *
     * @return element nodes, empty when none can be located
     */
    private static List<JsonNode> draftElements(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        JsonNode node = parseQuiet(JsonUtil.extractJson(content));
        if (node == null || (node.isObject() && !node.path("residents").isArray())) {
            JsonNode wider = parseQuiet(extractArrayOrObject(content));
            if (wider != null) {
                node = wider;
            }
        }
        List<JsonNode> out = residentsOf(node);
        if (!out.isEmpty()) {
            return out;
        }
        // Strict JSON refused the reply, so the shapes a model actually produces are retried before
        // giving up: literal newlines inside long text values, a trailing comma, a wrapped array.
        StringBuilder parseError = new StringBuilder();
        JsonNode relaxed = parseLenient(JsonUtil.extractJson(content), parseError);
        if (relaxed == null) {
            relaxed = parseLenient(extractArrayOrObject(content), parseError);
        }
        out = residentsOf(relaxed);
        if (!out.isEmpty()) {
            log.info("[居民生成] 回复不是严格 JSON，已按宽松口径解析出 {} 条", out.size());
            return out;
        }
        // Third pass: stop parsing the document and frame the objects instead. The reply is meant to
        // be one object per line, and the same framing also reads an array reply, where a broken
        // member used to invalidate every other member.
        out = framedObjects(content);
        if (!out.isEmpty()) {
            return out;
        }
        // Last resort: keep the objects that closed before the reply degraded, dropping the rest.
        for (String json : JsonUtil.completeObjects(content)) {
            JsonNode it = parseQuiet(json);
            if (it == null) {
                it = parseLenient(json, parseError);
            }
            if (it != null && it.isObject()) {
                out.add(it);
            }
        }
        // A reply that is one resident object is that one resident: the top-up path asks for a single
        // person, and a stray quote inside that object would stop the framing pass from closing it.
        if (out.isEmpty()) {
            JsonNode single = parseQuiet(JsonUtil.extractJson(content));
            if (single == null) {
                single = parseLenient(JsonUtil.extractJson(content), parseError);
            }
            if (single != null && single.isObject() && !text(single, "name").isBlank()) {
                log.info("[居民生成] 回复是单条居民对象，已按 1 条解析");
                out.add(single);
            }
        }
        if (out.isEmpty()) {
            if (node != null) {
                // Valid JSON, wrong shape: an object without a residents array and no usable element.
                log.warn("[居民生成] 回复是合法 JSON 但取不到居民：顶层类型={} 首={}",
                        node.getNodeType(), truncate(content, PARSE_LOG_LIMIT));
            } else {
                // Head and tail together separate a syntax error from a reply cut off mid-way.
                log.warn("[居民生成] 回复无法解析为居民（严格与宽松均失败）：错误={} 首={} 尾={}",
                        parseError, truncate(content, PARSE_LOG_LIMIT), tail(content, PARSE_LOG_LIMIT));
            }
        }
        return out;
    }

    /**
     * Collects the resident objects by framing them one at a time, ignoring the wrapper.
     *
     * A reply is read as a single JSON document, so one bad brace in the third resident makes the
     * whole batch unparsable and the step yields nobody. Framing every top-level object on its own
     * keeps the damage local, which is also what the template asks for (one resident per line).
     *
     * Two repairs stay local to one object. An object closed with {@code ]} instead of {@code }} is
     * still that object's close, so the glyph is rewritten while the rest of the text is untouched.
     * A brace where a key belongs ({@code {}} or {@code ,} followed by another brace) cannot be
     * valid, so it is taken as the start of the next resident and the object in flight is dropped
     * rather than swallowing its neighbours.
     *
     * A third repair ends a record that lost only its tail braces at the end of its line, once the
     * next object is shown to follow. Five residents written one per line and each missing its final
     * {@code }} used to merge into a single buffer that parsed as nothing, so the batch yielded zero
     * residents although every dimension of every resident was on screen.
     *
     * @param content model reply
     *
     * @return the objects that parsed on their own, in reply order
     */
    private static List<JsonNode> framedObjects(String content) {
        List<JsonNode> out = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return out;
        }
        Deque<Character> closers = new ArrayDeque<>();
        StringBuilder buf = new StringBuilder();
        boolean inString = false;
        boolean escaped = false;
        char prev = 0;
        int dropped = 0;
        int repaired = 0;
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (closers.isEmpty()) {
                // Outside an object: the array brackets and the commas between residents are noise.
                if (c == '{') {
                    closers.push('}');
                    buf.setLength(0);
                    buf.append(c);
                    prev = c;
                }
                continue;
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
            if (c == '\n') {
                JsonNode closed = closeLostTail(buf, closers, nextNonSpace(content, i + 1));
                if (closed != null) {
                    out.add(closed);
                    repaired++;
                    buf.setLength(0);
                    closers.clear();
                    prev = 0;
                    continue;
                }
            }
            if (c == '"') {
                inString = true;
                buf.append(c);
            } else if (c == '{') {
                if (closers.peek() == '}' && (prev == '{' || prev == ',')) {
                    dropped++;
                    buf.setLength(0);
                    closers.clear();
                }
                closers.push('}');
                buf.append(c);
            } else if (c == '[') {
                closers.push(']');
                buf.append(c);
            } else if (c == '}' || c == ']') {
                buf.append(closers.pop());
                if (closers.isEmpty()) {
                    JsonNode it = parseQuiet(buf.toString());
                    if (it == null) {
                        it = parseLenient(buf.toString(), new StringBuilder());
                    }
                    if (it != null && it.isObject()) {
                        out.add(it);
                    } else {
                        dropped++;
                    }
                    buf.setLength(0);
                }
            } else {
                buf.append(c);
            }
            if (!Character.isWhitespace(c)) {
                prev = c;
            }
        }
        if (!closers.isEmpty()) {
            JsonNode closed = closeLostTail(buf, closers, (char) 0);
            if (closed != null) {
                out.add(closed);
                repaired++;
                buf.setLength(0);
                closers.clear();
            }
        }
        if (dropped > 0 || repaired > 0) {
            log.info("[居民生成] 逐对象框架解析：补齐 {} 条缺失收尾，丢弃 {} 个坏对象，恢复 {} 个",
                    repaired, dropped, out.size());
        }
        return out;
    }

    /**
     * Closes a line that carries a complete record except its tail braces.
     *
     * Only the end of the container is appended, no value is rewritten: a record whose {@code _sources}
     * block is already written has every dimension behind it, so the frames still open are the tail of
     * the record itself. A line that is not followed by another object, or that left more than
     * {@link #MAX_REPAIRED_CLOSERS} frames open, is left alone — a reply cut off mid-record would
     * otherwise be stored as a whole archive with half its dimensions.
     *
     * @param buf the object in flight, without its tail braces
     *
     * @param closers frames still open, innermost first
     *
     * @param next next non-whitespace character after the line, or {@code 0} at the end of the reply
     *
     * @return the closed object, or null when the line is not repaired
     */
    private static JsonNode closeLostTail(StringBuilder buf, Deque<Character> closers, char next) {
        if (closers.isEmpty() || closers.size() > MAX_REPAIRED_CLOSERS) {
            return null;
        }
        if (next != 0 && next != '{') {
            return null;
        }
        String text = buf.toString().strip();
        while (text.endsWith(",")) {
            text = text.substring(0, text.length() - 1).stripTrailing();
        }
        if (!text.endsWith("}") || !text.contains("\"_sources\"")) {
            return null;
        }
        StringBuilder tail = new StringBuilder(text);
        for (char closer : closers) {
            tail.append(closer);
        }
        JsonNode node = parseQuiet(tail.toString());
        if (node == null) {
            node = parseLenient(tail.toString(), new StringBuilder());
        }
        return node != null && node.isObject() ? node : null;
    }

    /**
     * Returns the next non-whitespace character, or {@code 0} when the text ends.
     *
     * @param content full text
     *
     * @param from index to start reading at
     *
     * @return the character, or 0 at the end
     */
    private static char nextNonSpace(String content, int from) {
        for (int i = from; i < content.length(); i++) {
            char c = content.charAt(i);
            if (!Character.isWhitespace(c)) {
                return c;
            }
        }
        return 0;
    }

    /**
     * Collects the resident objects of a parsed reply.
     *
     * @param node parsed reply, may be null
     *
     * @return the resident objects in reply order
     */
    private static List<JsonNode> residentsOf(JsonNode node) {
        List<JsonNode> out = new ArrayList<>();
        if (node == null) {
            return out;
        }
        JsonNode arr = node.isArray() ? node : node.path("residents");
        if (arr != null && arr.isArray()) {
            for (JsonNode it : arr) {
                if (it != null && it.isObject()) {
                    out.add(it);
                }
            }
        }
        return out;
    }

    /**
     * Parses with the tolerant reader, recording why it failed.
     *
     * Two text-level repairs run first, both for mistakes that cannot be read as JSON at all: a
     * property whose opening quote is missing keeps the trailing quote as part of the key, and an
     * array bracket written before a key shifts every frame behind it.
     *
     * @param content JSON text
     *
     * @param error collects the parser message (line and column of the first bad token)
     *
     * @return parsed node, or null
     */
    private static JsonNode parseLenient(String content, StringBuilder error) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String repaired = MISSING_KEY_QUOTE.matcher(content).replaceAll("$1\"$2\"$3");
        repaired = STRAY_ARRAY_OPEN.matcher(repaired).replaceAll("$1");
        try {
            return LENIENT.readTree(repaired);
        } catch (Exception e) {
            error.setLength(0);
            error.append(e.getMessage());
            return null;
        }
    }

    /**
     * Parses with the tolerant reader (null when even that fails).
     *
     * @param content JSON text
     *
     * @return parsed node, or null
     */
    private static JsonNode parseLenient(String content) {
        return parseLenient(content, new StringBuilder());
    }



    /**
     * 单个元素 → 结构列草稿（名称为空即无效；其余字段截断兜底）。
     *
     * @param it 元素节点
     *
     * @return 草稿；名称为空返回 null
     */
    private static OrdinaryNpcDraftVO toDraft(JsonNode it) {
        String name = text(it, "name").trim();
        if (name.isEmpty()) {
            return null;
        }
        return new OrdinaryNpcDraftVO(
                truncate(name, NAME_MAX),
                truncate(text(it, "gender"), GENDER_MAX),
                truncate(text(it, "race"), RACE_MAX),
                truncate(text(it, "subRace"), SUB_RACE_MAX),
                intOrNull(it, "age"),
                truncate(text(it, "affiliation"), AFFILIATION_MAX),
                truncate(text(it, "location"), LOCATION_MAX),
                truncate(text(it, "occupation"), OCCUPATION_MAX),
                truncate(text(it, "detail"), DETAIL_MAX));
    }

    /**
     * Reads the 11-dimension archive carried by one resident element.
     *
     * <p>The element holds the nine structure keys and the contract block ({@code schema_version} /
     * {@code dims} / {@code _sources}) at top level, so the element text is handed over as-is and
     * parsed when it is stored.</p>
     *
     * <p>{@code dims} counts as present whether it is an object or an array: a model that answers with
     * a one-element array is still describing the same archive, and the tolerant reader folds it.
     * Rejecting the array shape here meant the archive was never even stashed.</p>
     *
     * @param it element node
     *
     * @return archive JSON text; null when the element carries no {@code dims} at all
     */
    private static String personaJsonOfElement(JsonNode it) {
        JsonNode dims = it.path("dims");
        boolean present = !dims.isMissingNode() && !dims.isNull() && dims.size() > 0
                && (dims.isObject() || dims.isArray());
        if (!present) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(hoistNestedSources(it, dims));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Moves a {@code _sources} block that the model wrote inside {@code dims} back to the element root.
     *
     * The contract puts {@code _sources} beside {@code dims}. Nesting it inside that object still
     * parses, but the archive reader looks for the declaration at the root, so every dimension would
     * fall back to the default provenance and the declaration the model did write would be wasted.
     * Only the container shape changes; no value is rewritten.
     *
     * @param element resident element
     *
     * @param dims the element's {@code dims} node
     *
     * @return the element itself, or a copy with the declaration moved up
     */
    private static JsonNode hoistNestedSources(JsonNode element, JsonNode dims) {
        JsonNode sources = dims.path("_sources");
        if (!element.isObject() || !dims.isObject() || element.has("_sources")
                || !sources.isObject() || sources.isEmpty()) {
            return element;
        }
        ObjectNode copy = ((ObjectNode) element).deepCopy();
        ((ObjectNode) copy.path("dims")).remove("_sources");
        copy.set("_sources", sources);
        return copy;
    }

    /**
     * 解析项目级调度结果（纯静态可测）。
     * 非法抛出中文异常。</p>
     *
     * @param content AI 输出文本
     *
     * @return 项目调度结果（summary + 主分类分组指令 + 归属指令）
     */
    static ProjectSchedule parseProjectSchedule(String content) {
        JsonNode node = parseQuiet(JsonUtil.extractJson(content));
        if (node == null || !node.isObject()) {
            throw new BizException("AI 未返回有效项目级调度 JSON");
        }
        String summary = node.path("summary").asText("").trim();
        List<ProjectGroup> groups = new ArrayList<>();
        JsonNode gArr = node.path("primaryGroups");
        if (gArr != null && gArr.isArray()) {
            for (JsonNode it : gArr) {
                String g = text(it, "group").trim();
                String dir = text(it, "directive").trim();
                if (g.isEmpty() || dir.isEmpty()) continue;
                groups.add(new ProjectGroup(truncate(g, RACE_MAX), truncate(dir, DIRECTIVE_MAX)));
            }
        }
        List<ProjectAffiliation> affiliations = new ArrayList<>();
        JsonNode arr = node.path("affiliations");
        if (arr != null && arr.isArray()) {
            for (JsonNode it : arr) {
                String aff = text(it, "affiliation").trim();
                String dir = text(it, "directive").trim();
                if (aff.isEmpty() || dir.isEmpty()) continue;
                affiliations.add(new ProjectAffiliation(truncate(aff, AFFILIATION_MAX), truncate(dir, DIRECTIVE_MAX)));
            }
        }
        return new ProjectSchedule(summary, groups, affiliations);
    }

    /**
     * 解析归属级调度结果（纯静态可测）。
     *
     * @param content AI 输出文本
     *
     * @return 居民行动列表（name/state/action，state 非法值过滤）
     */
    static List<NpcAction> parseAffiliationSchedule(String content) {
        if (content == null || content.isBlank()) return List.of();
        JsonNode node = parseQuiet(JsonUtil.extractJson(content));
        if (node == null || (node.isObject() && !node.path("actions").isArray())) {
            JsonNode wider = parseQuiet(extractArrayOrObject(content));
            if (wider != null) node = wider;
        }
        if (node == null) return List.of();
        JsonNode arr = node.isArray() ? node : node.path("actions");
        if (arr == null || !arr.isArray()) return List.of();
        Set<String> VALID_STATES = Set.of("idle", "walk", "stop", "talk", "rest");
        List<NpcAction> out = new ArrayList<>();
        for (JsonNode it : arr) {
            if (it == null || !it.isObject()) continue;
            String name = text(it, "name").trim();
            if (name.isEmpty()) continue;
            String state = text(it, "state").trim();
            if (!VALID_STATES.contains(state)) continue;
            String action = text(it, "action").trim();
            out.add(new NpcAction(truncate(name, NAME_MAX), state, truncate(action, ACTION_MAX)));
        }
        return out;
    }

    /** 宽松提取 JSON 数组/对象：剥代码块 + 取首个 [..] 或 {..} */
    private static String extractArrayOrObject(String content) {
        String t = content.replaceAll("(?s)```[a-zA-Z0-9]*\\s*", "").replace("```", "");
        int start = t.indexOf('[');
        int end = t.lastIndexOf(']');
        if (start >= 0 && end > start) return t.substring(start, end + 1);
        int s = t.indexOf('{');
        int e = t.lastIndexOf('}');
        if (s >= 0 && e > s) return t.substring(s, e + 1);
        return null;
    }

    /** 静默解析 JSON（失败返回 null） */
    private static JsonNode parseQuiet(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** 节点字段安全取文本（兼容 camelCase 与 snake_case） */
    private static String text(JsonNode item, String field) {
        JsonNode v = item.path(field);
        if (v.isMissingNode() || v.isNull()) {
            String snake = field.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
            if (!snake.equals(field)) v = item.path(snake);
        }
        return v.isMissingNode() || v.isNull() ? "" : v.asText();
    }

    /** 节点整数安全取值（缺失/非法返回 null） */
    private static Integer intOrNull(JsonNode item, String field) {
        JsonNode v = item.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        if (v.isNumber()) return Math.max(0, Math.min(10000, v.asInt()));
        try {
            return Math.max(0, Math.min(10000, Integer.parseInt(v.asText().trim())));
        } catch (Exception e) {
            return null;
        }
    }

    /** 按名称建索引（首条胜出） */
    private static <T> Map<String, T> indexByName(List<T> list, Function<T, String> nameFn) {
        Map<String, T> index = new LinkedHashMap<>();
        for (T item : list) {
            String n = nameFn.apply(item);
            if (n == null || n.isBlank()) continue;
            index.putIfAbsent(n.trim(), item);
        }
        return index;
    }

    // ==================== 收口：居民 11 维档案的暂存与落库（契约 §7 缺口） ====================

    /**
     * 本次生成的有效批大小：配置值按 [1, {@link #BATCH_SIZE}] 夹紧（缺省/非法回退
     * {@link #GEN_PERSONA_BATCH_DEFAULT}），绝不放大到超过 30 人/批。
     *
     * @return 有效批大小（1..BATCH_SIZE）
     */
    private int effectiveBatchSize() {
        int configured = npcPersonaBatchSize <= 0 ? GEN_PERSONA_BATCH_DEFAULT : npcPersonaBatchSize;
        if (configured > BATCH_SIZE) {
            log.warn("[居民生成] npc-persona-batch-size={} 超过硬上限 {}（30 人 × 11 维会撞输出上限），已收窄",
                    configured, BATCH_SIZE);
            configured = BATCH_SIZE;
        }
        return configured;
    }

    /**
     * 暂存一位居民的 11 维档案原文（生成 → 确认之间的过渡态；见 {@link #pendingPersonaJson}）。
     *
     * @param projectId 项目 ID
     *
     * @param name 居民姓名（落库时按同名取回）
     *
     * @param personaJson 档案 JSON 原文（空则忽略）
     */
    private void stashPersona(Long projectId, String name, String personaJson) {
        if (projectId == null || name == null || name.isBlank() || personaJson == null || personaJson.isBlank()) {
            return;
        }
        String key = personaStashKey(projectId, name);
        synchronized (pendingPersonaJson) {
            // 上限兜底：用户放弃确认时暂存不会自动清空，超限按插入顺序淘汰最旧的一批
            while (pendingPersonaJson.size() >= PENDING_PERSONA_MAX) {
                Iterator<String> it = pendingPersonaJson.keySet().iterator();
                if (!it.hasNext()) {
                    break;
                }
                it.next();
                it.remove();
            }
            pendingPersonaJson.put(key, personaJson);
        }
    }

    /**
     * 取回并移除一位居民的暂存档案（取走即消费：重复落库不会写第二遍）。
     *
     * @param projectId 项目 ID
     *
     * @param name 居民姓名
     *
     * @return 档案 JSON 原文；无暂存返回 null
     */
    private String takePendingPersona(Long projectId, String name) {
        if (projectId == null || name == null || name.isBlank()) {
            return null;
        }
        synchronized (pendingPersonaJson) {
            return pendingPersonaJson.remove(personaStashKey(projectId, name));
        }
    }

    /** 暂存键（项目 + 姓名；同一项目内重名在入库时已按名称去重，故不会互相覆盖）。 */
    private static String personaStashKey(Long projectId, String name) {
        return projectId + "\u0000" + name.trim();
    }

    /**
     * 落库一位新居民后补建 11 维档案（零阻断；这是"AI 生成 → 11 维档案落库"的最后一环）。
     * <p>链路：取回生成期暂存 → {@link PersonaJson#readQuietly} 解析为 {@link PersonaProfile} →
     * 维度全空判定 → {@link PersonaService#savePersona(Long, PersonaProfile, String)}
     * （source={@code generated}；③⑤⑥ 由它分派到各自权威模块，落库前剥离 ③ 维与 ⑩.lineage）。</p>
     * <p><b>零阻断</b>：暂存缺失、解析失败、维度全空、savePersona 未生效、任何异常——一律
     * {@code log.warn} 后返回，绝不抛异常、绝不阻断批量入库、绝不写脏档案（居民结构列已落库，
     * 档案可稍后由 {@code PersonaBootstrapService} 补建）。</p>
     * <p><b>事务说明</b>：兜底建档分支（{@link #bootstrapPersonaQuietly}）
     * 含数十秒级 AI 调用——因此 <b>{@link #batchSave} 已去掉 @Transactional</b>（架构不变量：
     * 任何含 AI 调用的方法都不得带事务；batchSave 的"整批原子性"让位于该不变量，单行写库各自
     * 原子，中途失败只影响该行，后续行继续）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npc 刚落库的居民行（id 已生成）
     */
    private void persistPersonaQuietly(Long projectId, ActorCharacter npc) {
        String personaJson = takePendingPersona(projectId, npc.getName());
        if (personaJson == null || personaJson.isBlank()) {
            if (npcPersonaFallbackBootstrap) {
                bootstrapPersonaQuietly(projectId, npc);
            } else {
                log.warn("[居民入库] 无暂存的 11 维档案（结构列已入库、档案本次跳过；如需 100% 建档请开启 "
                        + "holzyn.actor.crowd.npc-persona-fallback-bootstrap，成本=2 次 AI 调用/人）：npc={} 名称={}",
                        npc.getId(), npc.getName());
            }
            ensureVoiceQuietly(personaPort, projectId, npc.getId(), npc.getName(), "生成入库-无暂存档案");
            return;
        }
        if (!personaPort.hasAnyDimContent(personaJson)) {
            log.warn("[居民入库] AI 输出的档案无法成为有效 11 维档案（已跳过、不落库、不阻断）："
                            + "npc={} 名称={} 原因=解析结果 11 维全无内容或 JSON 不可解析 原文={}",
                    npc.getId(), npc.getName(), truncate(personaJson, RAW_LOG_LIMIT));
            ensureVoiceQuietly(personaPort, projectId, npc.getId(), npc.getName(), "生成入库-档案不可用");
            return;
        }
        try {
            // 落库唯一出口：档案服务按 _sources 分派（③→actor_state、⑤→actor_goal、⑥→actor_knowledge_doc）
            int version = personaPort.savePersona(npc.getId(), personaJson, SOURCE_GENERATED, null, null);
            if (version <= 0) {
                log.warn("[居民入库] 档案未落库（savePersona 返回 {}，已跳过、不阻断）：npc={} 名称={}",
                        version, npc.getId(), npc.getName());
                ensureVoiceQuietly(personaPort, projectId, npc.getId(), npc.getName(), "生成入库-档案未落库");
                return;
            }
            log.info("[居民入库] 11 维档案已落库：npc={} 名称={} 版本={}", npc.getId(), npc.getName(), version);
        } catch (Exception e) {
            log.warn("[居民入库] 档案落库异常（已跳过、不阻断入库）：npc={} 名称={} 原因={}",
                    npc.getId(), npc.getName(), e.getMessage());
        }
        // 生成侧可能给了完整档案却把 voice 写空（模型漏字段时解析层不会报错）：
        // 已覆盖则零 AI 调用，缺了才补这一次——居民说话不能没有自己的腔调。
        ensureVoiceQuietly(personaPort, projectId, npc.getId(), npc.getName(), "生成入库");
    }

    /**
     * 提交后补建语言指纹（人工新增路径用；无活动事务时立即执行）。
     *
     * @param projectId 项目 ID
     *
     * @param profileId 居民主键
     *
     * @param name 居民姓名（仅日志）
     *
     * @param reason 触发场景（仅日志）
     */
    private void ensureVoiceAfterCommit(Long projectId, Long profileId, String name, String reason) {
        if (personaPort == null || profileId == null) {
            return;
        }
        try {
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                voiceBackfillExecutor.submit(() -> ensureVoiceQuietly(
                                        personaPort, projectId, profileId, name, reason));
                            }
                        });
                return;
            }
        } catch (Exception e) {
            log.warn("[居民建档] 语言指纹提交后补建注册失败（改为立即补）：npc={} 原因={}",
                    profileId, e.getMessage());
        }
        ensureVoiceQuietly(personaPort, projectId, profileId, name, reason);
    }

    /**
     * 语言指纹兜底（静态便于单测）：档案里 voice 维为空就补建（1 次 AI 调用；已覆盖则零调用）。
     *
     * <p><b>为什么要单独兜这一维</b>：居民的 11 维档案来自三处——AI 批量生成、人工新增、世界初始化补档，
     * 前两处都可能产出「10 维齐全但没有 voice」的档案，而这种档案在对话里表现为「这个人没有腔调」，
     * 恰恰是活人感最容易被察觉的一处。补全按维进行，既不重跑整份档案，也不覆盖已有内容
     * （{@code completeDims} 只填缺）。</p>
     *
     * <p><b>零阻断</b>：任何异常只 {@code log.warn}，不影响已落库的居民行。</p>
     *
     * @param personaPort 档案端口（可空=未装配，直接跳过）
     *
     * @param projectId 项目 ID（可空，按 0 传）
     *
     * @param profileId 居民主键
     *
     * @param name 居民姓名（仅日志）
     *
     * @param reason 触发场景（仅日志）
     */
    static void ensureVoiceQuietly(com.holzyn.actor.shared.port.growth.PersonaPort personaPort, Long projectId,
                                   Long profileId, String name, String reason) {
        if (personaPort == null || profileId == null) {
            return;
        }
        try {
            com.holzyn.actor.shared.dto.growth.PersonaBootstrapView result = personaPort.completeDims(
                    projectId == null ? 0L : projectId, profileId, VOICE_DIM);
            if (result == null || !result.generated()) {
                log.warn("[居民建档] 语言指纹未补建（不阻断后续）：npc={} 名称={} 场景={}",
                        profileId, name, reason);
                return;
            }
            log.info("[居民建档] 语言指纹已就绪：npc={} 名称={} 版本={} 场景={}",
                    profileId, name, result.version(), reason);
        } catch (Exception e) {
            log.warn("[居民建档] 语言指纹补建异常（已跳过、不阻断）：npc={} 名称={} 原因={}",
                    profileId, name, e.getMessage());
        }
    }

    /**
     * 兜底路径：逐人两段式 AI 建档（<b>成本 2 次 AI 调用/人</b>；仅在
     * {@link #npcPersonaFallbackBootstrap} 打开且暂存缺失时触发）。
     *
     * @param projectId 项目 ID
     *
     * @param npc 居民行
     */
    private void bootstrapPersonaQuietly(Long projectId, ActorCharacter npc) {
        try {
            com.holzyn.actor.shared.dto.growth.PersonaBootstrapView result = personaPort.bootstrap(
                    projectId, npc.getId(), npc.getDetail(), false);
            if (result == null || !result.generated()) {
                log.warn("[居民入库] 兜底两段式建档未产出有效档案（已跳过、不阻断）：npc={} 名称={}",
                        npc.getId(), npc.getName());
            } else {
                log.info("[居民入库] 兜底两段式建档完成：npc={} 名称={} 版本={}",
                        npc.getId(), npc.getName(), result.version());
            }
        } catch (Exception e) {
            log.warn("[居民入库] 兜底两段式建档异常（已跳过、不阻断）：npc={} 名称={} 原因={}",
                    npc.getId(), npc.getName(), e.getMessage());
        }
    }

    // ==================== 内部工具 ====================

    /**
     * 位置归一（）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private LocationQueryPort locationNormalizationService;

    /** 校验 DTO：名称必填 + 非空 */
    private void validate(OrdinaryNpcDTO dto) {
        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new BizException(400, "名称不能为空");
        }
    }

    /** DTO → 实体字段（截断兜底） */
    private void apply(ActorCharacter e, OrdinaryNpcDTO dto) {
        e.setName(truncate(dto.name(), NAME_MAX));
        e.setGender(truncate(com.holzyn.actor.shared.util.GenderTexts.normalize(dto.gender()), GENDER_MAX));
        e.setRace(truncate(dto.race(), RACE_MAX));
        e.setSubRace(truncate(dto.subRace(), SUB_RACE_MAX));
        e.setAge(com.holzyn.actor.shared.util.CharacterAges.normalize(dto.age()));
        e.setAffiliation(truncate(dto.affiliation(), AFFILIATION_MAX));
        e.setLocation(truncate(dto.location(), LOCATION_MAX));
        // 位置归一：按地点表匹配落 location_id（未命中 null，自由文本兜底）
        e.setLocationId(normalizeLocationId(e.getProjectId(), e.getLocation()));
        e.setOccupation(truncate(dto.occupation(), OCCUPATION_MAX));
        e.setDetail(truncate(dto.detail(), DETAIL_MAX));
    }

    /**
     * 位置归一落地点 ID（；归一服务缺失/未命中返回 null，保留自由文本兜底）。
     *
     * @param projectId 项目 ID
     *
     * @param location 自由文本位置（可空）
     *
     * @return 地点表 ID 或 null
     */
    private Long normalizeLocationId(Long projectId, String location) {
        if (projectId == null || location == null || location.isBlank()) {
            return null;
        }
        try {
            return locationNormalizationService.locationIdOf(projectId, location);
        } catch (Exception e) {
            log.warn("[位置归一] 普通 NPC 位置归一失败（保留自由文本）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /** 最新世界观设定（契约视图；从未保存过/服务缺席返回 null） */
    private WorldSettingView latestSetting(Long projectId) {
        if (worldSettingRepository == null || projectId == null) {
            return null;
        }
        return worldSettingRepository.latestSetting(projectId);
    }

    /**
     * 引擎游戏小时（世界时间唯一读口径 = {@code SimClock}）。
     * <p>读不到时钟返回 null（与 legacy {@code currentEngineGameHour} 口径一致）：调度按「未知时刻」
     * 降级，不阻断本轮推进。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 当前游戏小时；时钟缺席/读取失败为 {@code null}
     */
    private Long engineGameHour(Long projectId) {
        if (worldClockService == null || projectId == null) {
            return null;
        }
        try {
            return worldClockService.gameHour(projectId);
        } catch (Exception e) {
            log.debug("[人群调度] 引擎小时读取失败（按未知）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    /** 世界观实体 → 紧凑文本（名称/题材/时代/地理/势力/规则/文化/历史/补充） */
    private String renderWorld(Long projectId) {
        WorldSettingView setting = latestSetting(projectId);
        return setting == null ? "" : renderWorld(setting);
    }

    /**
     * World setting text for crowd generation, through the shared digest.
     *
     * A crowd member invented in the wrong age is the cheapest way to break a world: they show up
     * with the wrong clothes, the wrong money and the wrong daily work. The digest guarantees the
     * declared era and technology reach this prompt.
     */
    private String renderWorld(WorldSettingView w) {
        String body = com.holzyn.actor.shared.util.WorldSettingDigest.render(
                w, com.holzyn.actor.shared.util.WorldSettingDigest.Budget.SCENE);
        return body;
    }

    /** 世界观名称（模板占位） */
    private String worldName(Long projectId) {
        WorldSettingView setting = latestSetting(projectId);
        return setting == null || setting.name() == null || setting.name().isBlank() ? "未知世界" : setting.name();
    }


    /** 项目运行时行（不存在则创建） */
    private ActorCrowdRuntime runtime(Long projectId) {
        return runtimeRepository.findByProjectId(projectId).orElseGet(() -> {
            ActorCrowdRuntime rt = new ActorCrowdRuntime();
            rt.setProjectId(projectId);
            return runtimeRepository.save(rt);
        });
    }

    private void recordUsage(Long userId, Long projectId, Long characterId, Long providerId, String model,
                             String scene, Integer tokenIn, Integer tokenOut, Integer cacheHit,
                             Integer cacheMiss, Integer durationMs) {
        if (usageMeter == null) {
            return;
        }
        usageMeter.record(new com.holzyn.actor.shared.dto.ai.AiUsageRecord(userId, projectId, characterId,
                providerId, model, scene, tokenIn, tokenOut, cacheHit, cacheMiss, durationMs));
    }

    /**
     * 带追踪的 AI 调用（把 {@code AiCallContext.run} 换成契约入口；追踪端口缺席时直接执行）。
     *
     * @param scene 场景码
     *
     * @param characterId 角色 ID（可空）
     *
     * @param action AI 调用
     *
     * @return 调用结果
     */
    private AiChatResult tracedAiCall(String scene, Long characterId,
                                      java.util.function.Supplier<AiChatResult> action) {
        return traceContextPort == null ? action.get() : traceContextPort.traceAiCall(scene, characterId, action);
    }

    /**
     * 渲染用户提示词（{@code PromptTemplateService} → {@code PromptCatalog} 的唯一入口）。
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param code 模板编码
     *
     * @param vars 模板变量（可空）
     *
     * @return 渲染文本
     */
    private String renderPrompt(Long userId, Long projectId, String code, java.util.Map<String, ?> vars) {
        return promptCatalog.render(userId, projectId, code, com.holzyn.actor.shared.dto.platform.PromptVars.fromMap(vars));
    }

    /**
     * 渲染系统提示词（同上；null 变量表按空表处理）。
     *
     * @param userId 用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param code 模板编码
     *
     * @param vars 模板变量（可空）
     *
     * @return 渲染文本
     */
    private String systemPrompt(Long userId, Long projectId, String code, java.util.Map<String, ?> vars) {
        return promptCatalog.systemMessage(userId, projectId, code,
                com.holzyn.actor.shared.dto.platform.PromptVars.fromMap(vars));
    }

    /** 校验项目归属当前用户（越权抛 404） */
    private void requireProject(Long projectId) {
        Long userId = identityPort.currentUserId();
        if (!projectPort.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }

    /**
     * 按 id + 项目归属定位实体（不存在/越权/非普通型 均抛 404）。
     * <p>统一主表后"普通型"不再由表区分，必须按 {@code type='common'} 校验——
     * 否则本服务的单条改删入口会误伤特殊型角色（type=special 的行）。</p>
     *
     * @param id 主键
     *
     * @return 普通型 NPC 实体
     */
    private ActorCharacter requireOwned(Long id) {
        ActorCharacter n = npcRepository.findById(id)
                .filter(ActorCharacter::isCommon)
                .orElseThrow(() -> new BizException(404, "普通型 NPC 不存在或无权访问"));
        requireProject(n.getProjectId());
        return n;
    }

    /** 字符串截断（null 安全，空串返回 null 便于存库为 NULL） */
    private static String truncate(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    /**
     * Keeps the end of a value instead of its start.
     *
     * <p>A reply cut off at the output ceiling looks perfectly healthy at the front; only the tail
     * shows the cut. Whitespace runs are flattened so a multi-line reply stays on one log line.</p>
     *
     * @param s text, may be null
     *
     * @param max number of characters to keep
     *
     * @return the flattened tail, or null when there is nothing to show
     */
    private static String tail(String s, int max) {
        if (s == null) return null;
        String t = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(t.length() - max) : t;
    }

    /** 字符串包含（null 安全） */
    private static boolean contains(String s, String k) {
        return s != null && s.contains(k);
    }

    /**
     * null 安全的占位符 Map 构造（Prompt 渲染用）。
     * <p>理由：{@link Map#of} 不接受 null 值，而 truncate 对空串返回 null；
     * PromptTemplateService.render 对 null 占位符值会替换为空串，故必须用可变 Map 承载。</p>
     *
     * @param kv 键值对（偶数个参数：key, value, key, value, ...）
     *
     * @return LinkedHashMap（保持插入顺序，可含 null 值）
     */
    private static Map<String, Object> ph(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    /** 分类字段中文标签（调度 Prompt 展示） */
    static String fieldLabel(String field) {
        return switch (field == null ? "" : field) {
            case FIELD_RACE -> "种族";
            case FIELD_AFFILIATION -> "归属";
            case FIELD_OCCUPATION -> "职业";
            default -> field == null ? "" : field;
        };
    }

    /** null 安全 */
    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    /** 供应商错误文案收敛（AI 调用失败 → 友好提示） */
    private String friendlyError(Exception e) {
        if (e instanceof BizException be) return be.getMessage();
        if (e instanceof com.holzyn.actor.shared.error.AiCallException ae && ae.getMessage() != null && !ae.getMessage().isBlank()) {
            return ae.getMessage();
        }
        return e == null || e.getMessage() == null || e.getMessage().isBlank() ? "未知错误" : e.getMessage();
    }
}
