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

package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.dto.character.FieldDictSummary;
import com.holzyn.actor.shared.dto.character.OrdinaryNpcDraft;
import com.holzyn.actor.shared.dto.character.RelationConsistencySummary;
import com.holzyn.actor.shared.dto.character.RelationGenerationSummary;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcProvisionPort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.memory.KnowledgeIngestPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.shared.dto.world.WorldLocationCommand;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 世界初始化工作流服务（新建项目解析重构配套）。
 * <p>职责：按 {@link WorldInitStep} 定义的固定顺序逐步初始化一个已落库的世界（全部程序运行同时输出后端终端日志 + 工作流回调日志）：
 * ① 根据世界观地理设定生成结构化地点（复用地点 AI 提取 + 全量/合并入库）；
 * ② 按世界观设定由 AI 生成核心角色阵容与彼此的关系网（复用 character 工作流；角色卡的前置，缺了必卡角色卡）；
 * ③ 生成角色结构化角色卡及其 Prompt（复用角色卡生成，默认跳过已生成 / 重建时全量）；
 * ④ 生成普通型 NPC 字段字典，再按关系网空位补生成普通居民（复用字段字典拟定保存 + 居民生成入库）；
 * ⑤ 落关系边并按关系目录校验整张拓扑（复用关系网设计 + 一致性修正）；
 * ⑥ 生成世界地图 + 角色住所（AI 地图生成 + 按人分配住所，机制兜底）；
 * ⑦ 补齐成长档案并建立基因档案（不新建婚姻与亲子边）；
 * ⑧ 根据世界观信息（历史脉络/时代背景）由 AI 推断当前世界历时间点并设置（不从零开始）；
 * ⑨ 将知识库中的世界观文件尝试向量化。</p>
 * <p>执行策略：全自动一次跑完；任一步骤失败不阻断后续（记录日志后跳过继续）。
 * rebuild=false 时对已生成数据采取幂等跳过（地点合并新增/角色卡补缺/字段字典与居民已存在则跳过/关系补充模式/已向量化跳过）；
 * rebuild=true 时全量重建（地点整表替换/角色卡全量重生成/字段字典与居民重建/关系重建模式/世界时间覆盖/向量化重跑）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldInitService {

    /**
     * Lower bound on residents.
     *
     * Resident generation is a required step whose completion test is "resident rows > 0" (see
     * {@code WorldInitStatusService#liveSatisfied}). Allowing zero would make that step unsatisfiable forever
     * and leave the world stuck at "not initialised" with nothing on screen explaining why, so the floor is
     * one person rather than "zero means skip".
     */
    public static final int MIN_NPC_COUNT = 1;

    /** Cast size when the caller does not name one: one lead plus five supporting characters. */
    static final int INIT_CAST_COUNT = 6;

    /** Upper bound on cast size; one initialisation should not burn quota on a mistyped number. */
    static final int MAX_CAST_COUNT = 20;

    /** Upper bound on residents. */
    static final int MAX_NPC_COUNT = 40;

    /**
     * Run parameters of one initialisation (world scale).
     *
     * A parameter object rather than two extra ints per method: both counts travel through
     * {@link #runInit}, {@link #runStep} and {@link #executeStep}, so per-method arguments grow the
     * signatures three times over, and the next switch ("generate a map at all") would repeat the exercise.
     * Collecting them here keeps every later switch to one edit.
     *
     * @param castCount target cast size; 0 or less falls back to {@link #INIT_CAST_COUNT}, values above
     *                  {@link #MAX_CAST_COUNT} are clamped
     *
     * @param npcCount target resident count; negative means "not provided" and follows the cast size, so a
     *                 world of N core characters starts with N residents. Explicit values are clamped into
     *                 [{@link #MIN_NPC_COUNT}, {@link #MAX_NPC_COUNT}].
     */
    public record InitRunOptions(int castCount, int npcCount) {

        /** Default scale: cast size {@link #INIT_CAST_COUNT} and the same number of residents. */
        public static final InitRunOptions DEFAULT = new InitRunOptions(INIT_CAST_COUNT, -1);

        /**
         * Normalises both counts.
         *
         * Validation lives in the constructor because three entry points (interface, command line, internal
         * retry) can each pass 0, a negative number or an absurd one, and checking at every call site
         * eventually misses one: the symptom is "AI generated no characters" or "it generated 500 at once".
         *
         * The two counts read differently on zero. Cast zero means "not specified". Resident zero is a
         * caller explicitly asking for no residents, which leaves the required resident step unsatisfiable,
         * so it lands on the floor of one. A negative resident count means "not specified" and follows the
         * cast size, because a world with eight core characters and five residents reads as under-populated
         * once the relation web leaves open slots for about that many people.
         */
        public InitRunOptions {
            castCount = castCount <= 0 ? INIT_CAST_COUNT : Math.min(castCount, MAX_CAST_COUNT);
            npcCount = npcCount < 0 ? clampNpcCount(castCount) : clampNpcCount(npcCount);
        }

        /**
         * Clamps a resident count into the allowed range.
         *
         * @param npcCount target count
         *
         * @return the count inside [{@link #MIN_NPC_COUNT}, {@link #MAX_NPC_COUNT}]
         */
        public static int clampNpcCount(int npcCount) {
            return Math.max(MIN_NPC_COUNT, Math.min(npcCount, MAX_NPC_COUNT));
        }
    }

    /** 第 ③ 步等待 character 工作流落库的最长秒数（超时按未成功处理，可在向导里重跑该步） */
    static final int CAST_WAIT_SECONDS = 900;

    /**
     * 正在执行初始化的世界（值 = 该次执行的开始时间戳）。
     *
     * <p>用途：步骤落库的状态是 RUNNING 时，只有这里登记过才算「真的在跑」。应用被关闭、后端重启或
     * 执行线程异常死亡时不会有 markFailed 调用，存档里的 RUNNING 会永久停留，前端只能显示
     * 「正在执行…」且重试按钮不可用——这正是「初始化卡在角色卡」的第二种成因，因此读状态时用本表
     * 把孤儿 RUNNING 判为可重试的失败态。</p>
     */
    private static final java.util.concurrent.ConcurrentHashMap<Long, Long> RUNNING_PROJECTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** RUNNING 状态超过该时长仍无结果，视为执行线程已死（单步最长 CAST 等待 900s，留足余量） */
    static final long RUNNING_STALE_MILLIS = 90L * 60L * 1000L;

    /**
     * 某世界此刻是否真有初始化步骤在跑。
     *
     * <p>状态判定用它区分「真的在执行」与「存档里的孤儿 RUNNING」：后者只可能来自进程退出、后端重启或
     * 执行线程死亡，必须呈现为可重试的失败态，否则界面会永远停在「正在执行…」。</p>
     *
     * @param projectId 项目 ID
     *
     * @return true = 有登记且未超时
     */
    public static boolean isInitRunning(Long projectId) {
        if (projectId == null) {
            return false;
        }
        Long since = RUNNING_PROJECTS.get(projectId);
        if (since == null) {
            return false;
        }
        if (System.currentTimeMillis() - since > RUNNING_STALE_MILLIS) {
            RUNNING_PROJECTS.remove(projectId);
            return false;
        }
        return true;
    }

    /** AI 世界时间推断最大输出 token */
    private static final int TIME_MAX_TOKENS = 1024;

    /** AI 调用最大重试次数 */
    private static final int MAX_RETRY = 2;

    /** 历史脉络送入 AI 推断时间的最大长度 */
    private static final int HISTORY_MAX = 8000;

    /**
     * 起始历法的确定性偏移上限（游戏日）。
     *
     * <p>AI 推断本身不稳定：同一份设定可能给出同一天，换模型又可能给出完全不同的粒度。
     * 用世界身份算一个 ±45 天的偏移，把「新世界的起始历法必须彼此不同」变成可测的确定事实
     * （45 天约一个半月，只挪月日、不动年代判断）。</p>
     */
    static final int MAX_START_OFFSET_DAYS = 45;

    /** 地点提取输入上限（世界观多分节拼装后的总长；超出只截尾，不截地理） */
    static final int LOCATION_SOURCE_MAX = 8000;

    /** 按角色档案补地点时，单个世界最多补这么多条（防一次初始化把地点表刷爆） */
    static final int MAX_RECONCILED_LOCATIONS = 12;

    /** 单个角色档案里最多取这么多个场所 */
    static final int MAX_VENUES_PER_CHARACTER = 6;

    /** 角色档案里可能出现「在哪讨生活」的锚点行 */
    private static final String[] VENUE_ANCHORS = {"身份：", "身份:", "出身：", "出身:", "职业：", "职业:"};

    /**
     * 场所后缀（场所名词形的右半部分）。
     *
     * <p>只收「字号+行业后缀」这种固定构词，不做通用名词抽取——这条规则要的是精确，
     * 不是召回：漏一个不影响世界运行，误补一条脏地点会让地图与在场判定一起变脏。</p>
     */
    private static final String[] VENUE_SUFFIXES = {
            "药铺", "药堂", "医馆", "铁匠铺", "木匠铺", "铺子", "米行", "粮行", "茶楼", "茶馆",
            "酒肆", "酒铺", "客栈", "当铺", "布庄", "绸缎庄", "油坊", "磨坊", "染坊", "酒坊",
            "豆腐坊", "作坊", "工坊", "书院", "学堂", "衙门", "粮仓", "渡口", "码头", "船坞"
    };

    /** 字号最多取这么多个字（再长就不是字号，是句子） */
    private static final int VENUE_PREFIX_MAX = 3;

    /** 字号向左的停止字（行政/方位/虚词：出现即说明左边不再是字号的一部分） */
    private static final String VENUE_PREFIX_BOUNDARY =
            "镇村县城市街巷路府州郡省国在到往去回从向离的了和与及、，。：；！？（）()【】「」 ";

    /**
     * 前缀里的句子成分（动词/虚词/代词）：是最左一个「不是字号」的字。
     *
     * <p>与 {@link #VENUE_PREFIX_BOUNDARY} 的分工：边界字决定「往回取到哪儿停」，
     * 这张表决定「取回来的三字里哪一段不是字号」。实测「出身：家里是开豆腐坊的」按边界字
     * 一路回退到行首，取到「家是开」——三个字都不在边界表里，但整段是句子。</p>
     */
    private static final String VENUE_PREFIX_STOP = "是有开了在的和与及就也都很挺他她它我你您";

    /**
 * 角色卡生成与建档计数（入边批次：原直连 {@code CharacterCardService} / {@code CharacterService}）。
     */
    private final CharacterCommandPort characterProvisionPort;
    /** NPC 播种端口（字段字典 / 居民草稿与入库 / 关系拓扑，四步同一入口）。 */
    private final NpcProvisionPort npcProvisionPort;
    private final WorldRuntimePort worldRuntimePort;
    /** 知识库写入端口（P128；：世界设定同步 / 人物卡同步 / 原始文档 / 向量化四件事）。 */
    private final KnowledgeIngestPort knowledgeIngestPort;
    /** 角色只读查询端口（原直连 {@code ActorCharacterRepository}）。 */
    private final CharacterQueryPort characterRepository;
    private final WorldSeedPort worldSeedPort;
    private final AiGateway aiChatGateway;
    /** 提示词目录（P15；：替代 PromptTemplateService）。 */
    private final PromptCatalog promptCatalog;
    /** 用量记账（P22；：替代 UsageLogService）。 */
    private final UsageMeter usageMeter;
    /** AI 追踪（P25；：替代 AiCallContext 静态调用）。 */
    private final TraceContextPort traceContextPort;
    private final com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;
    private final ObjectMapper objectMapper;

    /** 地图生成端口（AI 地图生成 + 住所；初始化第 5 步调用，机制兜底不阻断） */
    private final com.holzyn.actor.shared.port.map.MapGenerationPort worldMapGenerationService;

    /**
     * 角色阵容生成端口（初始化第 ② 步「生成角色」复用它现成的 character 工作流）。
     *
     * <p><b>为什么是 {@link org.springframework.beans.factory.ObjectProvider} 构造器参数，而不是
     * {@code @Lazy} 字段注入</b>：本类由 {@code @RequiredArgsConstructor} 生成构造器，字段注入会被
     * R03（禁止 {@code @Autowired} 字段）记成新增违规；而 worldgen 的完整模式又会经
     * {@code WorldGenPipelineService} → {@code WorldLifecyclePort} 回调本服务，直接注入实现类型会成环。
     * {@code ObjectProvider} 天生延迟解析——构造期只登记提供者、不创建目标 Bean，等价于把
     * {@code @Lazy} 的语义下沉到参数类型里，且不必为 Lombok 配置注解拷贝。</p>
     *
     * <p>未装配（{@code getIfAvailable() == null}）时该步退化为「按现有角色数判定」，其余步骤照常。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<com.holzyn.actor.shared.port.worldgen.WorldGenCastPort>
            worldGenCastPortProvider;

    /**
     * 真实地图管线（S1–S5，写 actor_world_map / actor_map_feature / actor_npc_routine）。字段注入（{@code
     * required=false}）而不是构造器参数：AGENTS §8.1.2 禁止改既有构造器签名。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.MapGenerationPort mapGenOrchestrator;

    /**
     * 开局供给（V1.2 M×I 对接）：初始化末尾给新世界的角色发随身家伙、给地点铺货。
     *
     * <p><b>为什么必须在初始化末尾补一次</b>：供给原本只挂在「打开世界」上，而新建世界的
     * 真实顺序是「建空世界 → 立刻自动打开（此时一个人都没有）→ 初始化才把角色和地点造出来」。
     * 只挂打开时，整世界第一次跑起来时所有人都是赤手空拳，直到用户关掉再打开一次才补上。
     * 供给本身按 {@code provision:{holder}:{item}:{bag|worn}} 幂等，重复调用是 no-op。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.item.ItemProvisionPort itemProvisionPort;

    /**
     * 开局家族与基因建档（第 ⑤ 步）。字段注入（{@code required=false}）而不是构造器参数：本类构造器由 {@code @RequiredArgsConstructor} 生成，AGENTS 8.1.2
     * 禁止改既有构造器签名 （会打断既有测试的构造点）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.GrowthLineagePort growthLineagePort;

    /**
     * 初始化状态服务（步骤状态行 + 完成度判定 + 严格顺序门禁的数据源）。
     *
     * <p>字段注入 {@code required=false}：本类构造器由 {@code @RequiredArgsConstructor} 生成，
     * AGENTS §8.1.2 禁止改既有构造器签名（会打断既有测试的构造点）。未装配时（单测直接 new、
     * 或做一些与初始化无关的静态工具调用）跳过状态记录与门禁，各步骤照常执行，
     * 行为退化回旧版"只跑不记账"。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorldInitStatusService worldInitStatusService;

    /**
     * 世界记忆端口（编年史的「世界诞生」锚点）。
     *
     * <p><b>为什么初始化路径也要补这一条</b>：编年史的另外两条通路都不覆盖「第一天」——
     * 每日批量提炼要等游戏日 01:00，即时提炼只吃重要度达阈值的世界事件。于是世界从上午开局、
     * 连续跑 8 小时（08:00→16:10、194 条时间线记录），编年史仍然是 0 条：用户点开「编年史」
     * 看到的是空白，等于「这个世界没有历史」。世界诞生是世界史的第一条事实，它与后续条目
     * 是否提炼无关，属于静态锚点，必须在这里写。</p>
     *
     * <p><b>为什么是 {@link org.springframework.beans.factory.ObjectProvider} 构造器参数</b>：
     * 与本类的 {@code worldGenCastPortProvider} 同因——字段注入会被 R03（禁止 {@code @Autowired}
     * 字段）记成新增违规，而「世界记忆」实现由 world 模块的插件配置提供，直接注入实现类型会在
     * 纯 project 装配（单测、未挂世界）下起不来。{@code ObjectProvider} 构造期只登记提供者，
     * 解析不到就跳过（初始化其余步骤照常）。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<com.holzyn.actor.shared.port.world.WorldMemoryPort>
            worldMemoryPortProvider;


    /**
     * 角色阵容生成端口的延迟解析入口（与构造器参数配套，见字段注释）。
     *
     * <p>每次调用都走 {@code getIfAvailable()}：插件未装配时返回 {@code null}，
     * 初始化第 ② 步因此可以「跳过并继续」，而不是让整个向导起不来。</p>
     *
     * @return 端口实现；未装配返回 {@code null}
     */
    private com.holzyn.actor.shared.port.worldgen.WorldGenCastPort worldGenCastPort() {
        return worldGenCastPortProvider == null ? null : worldGenCastPortProvider.getIfAvailable();
    }

    /**
 * 玩家同构（V1.2 §4.4.3）：初始化末尾幂等创建 {@code controller='player'} 的
     * {@code actor_profile} 行。
     *
 * <p><b> 入边批次</b>：原为 {@code @Autowired(required=false)} 字段直连
     * {@code PlayerCharacterService}（npc 实体），现改走 {@link CharacterCommandPort#ensurePlayerCharacter}——
     * 端口在「开关关闭/未装配/建行失败」时同样返回 {@code null}，语义不变；
     * 顺带把这一个 {@code @Autowired} 字段从 ArchUnit 冻结台账里消掉（构造注入，不再记违规）。</p>
     */

    /**
     * 世界初始化主入口：按 {@link WorldInitStep} 定义的固定顺序逐步执行。
     *
     * <p><b>严格顺序（本版语义变更）</b>：必需步骤失败即<b>中止</b>后续步骤（旧版是
     * "失败静默跳过、后面照跑"，结果用户看到的是一堆半成品）。中止后用户修复问题、
     * 在初始化向导里从失败那一步继续，不会重复烧前面的 AI。</p>
     *
     * <p><b>幂等</b>：{@code rebuild=false} 时已满足的步骤直接跳过（判定含实时数据校验，
     * 见 {@link WorldInitStatusService#satisfied}）；{@code rebuild=true} 时全部重跑。</p>
     *
     * <p>标注"含 AI 调用"：本方法内会调用网关，<b>不得</b>加 {@code @Transactional}
     * （AGENTS §8.1.1，H2 行锁跨 AI 时长会锁超时并丢掉已付费的结果）。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param rebuild true=全量重建 / false=跳过已生成（幂等）
     *
     * @param wf 工作流日志回调（可为 null；后端终端日志始终输出）
     *
     * @return 初始化结果 VO
     */
    public WorldInitResultVO runInit(Long userId, Long projectId, boolean rebuild, WorkflowLog wf) {
        return runInit(userId, projectId, rebuild, wf, InitRunOptions.DEFAULT);
    }

    /**
     * 世界初始化主入口（带世界规模参数）。
     *
     * <p>参数对象里只有「一次世界要造多少人」这类规模信息，执行顺序仍由 {@link WorldInitStep} 唯一决定。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param rebuild true=全量重建 / false=跳过已生成（幂等）
     *
     * @param wf 工作流日志回调（可为 null；后端终端日志始终输出）
     *
     * @param options 世界规模参数（核心角色 / 普通居民人数）
     *
     * @return 初始化结果 VO
     */
    public WorldInitResultVO runInit(Long userId, Long projectId, boolean rebuild, WorkflowLog wf,
                                     InitRunOptions options) {
        try (com.holzyn.actor.shared.i18n.RequestLanguage.Scope ignored =
                     com.holzyn.actor.shared.i18n.RequestLanguage.scope(worldLanguage(projectId))) {
            return runInitScoped(userId, projectId, rebuild, wf, options);
        }
    }

    private WorldInitResultVO runInitScoped(Long userId, Long projectId, boolean rebuild, WorkflowLog wf,
                                            InitRunOptions options) {
        long taskStart = System.currentTimeMillis();
        InitRunOptions opts = options == null ? InitRunOptions.DEFAULT : options;
        info(wf, text("[世界初始化] 任务开始：项目=" + projectId + "，模式="
                + (rebuild ? "全量重建" : "跳过已生成（幂等）")
                + "，规模=核心角色 " + opts.castCount() + " 位 / 普通居民 " + opts.npcCount() + " 位",
                "[World init] Task started: world=" + projectId + ", mode="
                        + (rebuild ? "full rebuild" : "skip what exists")
                        + ", scale=" + opts.castCount() + " core characters / " + opts.npcCount() + " residents"));
        RunAccumulator acc = new RunAccumulator();
        boolean aborted = false;
        for (WorldInitStep step : WorldInitStep.values()) {
            if (aborted) {
                info(wf, text("[世界初始化] 已中止，跳过第 " + step.index() + " 步「" + label(step)
                                + "」（前置必需步骤未完成，严格顺序不允许继续）",
                        "[World init] Aborted, skipping step " + step.index() + " \"" + label(step)
                                + "\": an earlier required step did not finish and the order is strict"));
                continue;
            }
            if (!rebuild && satisfied(projectId, step)) {
                // A skipped step still has to appear in the result: the relation count is read back
                // from the table, otherwise an idempotent rerun reports zero relations for a world
                // that has them.
                if (step == WorldInitStep.RELATIONS) {
                    acc.relations = worldInitStatusService == null
                            ? 0 : worldInitStatusService.relationRowCount(projectId);
                }
                info(wf, text("[世界初始化] 第 " + step.index() + " 步「" + label(step)
                                + "」数据已存在，跳过（需要重做请切「全量重建」）",
                        "[World init] Step " + step.index() + " \"" + label(step)
                                + "\" already has data, skipped (switch to a full rebuild to redo it)"));
                continue;
            }
            stage(wf, label(step), step.index(), WorldInitStep.total());
            StepOutcome outcome = executeStep(userId, projectId, step, rebuild, wf, acc, opts);
            if (!outcome.ok() && step.required()) {
                aborted = true;
                info(wf, text("[世界初始化] 第 " + step.index() + " 步「" + label(step)
                                + "」是必需步骤且执行失败：后续步骤不再执行（修复后可从本步继续）",
                        "[World init] Step " + step.index() + " \"" + label(step)
                                + "\" is required and failed: later steps are not run (fix it and continue"
                                + " from this step)"));
            }
        }
        if (!aborted) {
            ensurePlayerCharacter(projectId, userId, wf);
            provisionOpeningItems(projectId, wf);
            recordWorldBirth(projectId, acc, wf);
        }
        info(wf, text("[世界初始化] 任务结束：耗时 " + (System.currentTimeMillis() - taskStart) + "ms，" + acc.summary(),
                "[World init] Task finished in " + (System.currentTimeMillis() - taskStart) + " ms; "
                        + acc.summary()));
        return new WorldInitResultVO(projectId, acc.locations, acc.cast, acc.cards, acc.npcs, acc.relations,
                acc.gameTimeText == null ? text("未设置", "not set") : acc.gameTimeText, acc.vectorized);
    }

    /**
     * Text for the init console in the language in scope.
     *
     * <p>The scope is the world's own content language, published by the entry points below, so every
     * line of a world's initialisation console reads in that world's language instead of Chinese
     * inside an English interface.</p>
     *
     * @param chinese text for Chinese worlds
     *
     * @param english text for English worlds
     *
     * @return the matching text
     */
    private static String text(String chinese, String english) {
        return com.holzyn.actor.shared.i18n.LocalizedText.current(chinese, english);
    }

    /**
     * Step label in the language in scope.
     *
     * @param step step definition
     *
     * @return the Localised label
     */
    private static String label(WorldInitStep step) {
        return step.label(com.holzyn.actor.shared.i18n.RequestLanguage.resolve(
                com.holzyn.actor.shared.view.ContentLanguage.DEFAULT));
    }

    /**
     * Content language of the world being initialised.
     *
     * <p>Falls back to whatever language is already in scope, then to the default: a missing setting
     * must never stop an initialisation, only render it in the fallback language.</p>
     *
     * @param projectId world being initialised, may be null
     *
     * @return the language to render this run in
     */
    private com.holzyn.actor.shared.view.ContentLanguage worldLanguage(Long projectId) {
        if (projectId == null || worldSettingPort == null) {
            return com.holzyn.actor.shared.i18n.RequestLanguage.resolve(null);
        }
        try {
            com.holzyn.actor.shared.view.ContentLanguage language = worldSettingPort.contentLanguage(projectId);
            return language == null ? com.holzyn.actor.shared.i18n.RequestLanguage.resolve(null) : language;
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.i18n.RequestLanguage.resolve(null);
        }
    }

    /**
 * 初始化末尾确保玩家角色存在（V1.2；失败不阻断世界初始化）。
     *
     * @param projectId 项目 ID
     *
     * @param userId    玩家账号 ID
     *
     * @param wf        工作流日志（可空）
     */
    private void ensurePlayerCharacter(Long projectId, Long userId, WorkflowLog wf) {
        if (characterProvisionPort == null) {
            return;
        }
        try {
            Long playerId = characterProvisionPort.ensurePlayerCharacter(projectId, userId);
            if (playerId != null) {
                var player = characterRepository.profileOf(playerId);
                String name = player == null ? ("npc:" + playerId) : player.name();
                info(wf, text("[世界初始化] 玩家角色就绪：" + name + "（npc:" + playerId + "）",
                        "[World init] Player character ready: " + name + " (npc:" + playerId + ")"));
                assignPlayerStartingPlace(projectId, playerId, wf);
            }
        } catch (Exception e) {
            log.warn("[世界初始化] 玩家角色创建失败（不影响世界初始化，下次对话入口重试）: project={} : {}",
                    projectId, e.getMessage());
            info(wf, text("[世界初始化] 玩家角色创建失败（可继续，进入对话时会重试）：" + e.getMessage(),
                    "[World init] Player character creation failed (continuing; the dialogue entry retries): "
                            + e.getMessage()));
        }
    }

    /**
     * 给玩家角色一个真实存在的落脚点（地点表里的地标，已有地点则不改）。
     *
     * <p><b>为什么必须有这一步</b>：玩家角色行是「人」，但没有 location 时，所有按地点联动的
     * 能力（在场感知、同地点对话、直播状态行、地图落位）都只能退化成占位文案——实测直播里
     * 出现了一个世界里根本不存在的「驻地」。初始化末尾地点表已经稳定，这里把它落到最重要的
     * 那处地点（同重要度取排序靠前者，即地标/镇口一类），玩家一进世界就站在某个真实的去处。</p>
     *
     * @param projectId 项目 ID
     *
     * @param playerId  玩家角色 ID
     *
     * @param wf        工作流日志（可空）
     */
    private void assignPlayerStartingPlace(Long projectId, Long playerId, WorkflowLog wf) {
        try {
            List<WorldLocationView> locations = worldSeedPort.locationsOf(projectId);
            WorldLocationView entry = null;
            for (WorldLocationView location : locations) {
                if (location == null || location.id() == null) {
                    continue;
                }
                if (entry == null
                        || (location.importance() == null ? 0 : location.importance())
                        > (entry.importance() == null ? 0 : entry.importance())
                        || ((location.importance() == null ? 0 : location.importance())
                        == (entry.importance() == null ? 0 : entry.importance())
                        && (location.sortOrder() == null ? 0 : location.sortOrder())
                        < (entry.sortOrder() == null ? 0 : entry.sortOrder()))) {
                    entry = location;
                }
            }
            if (entry == null) {
                return;
            }
            // 名字和 ID 一起写：只写 ID 时 `actor_character.location` 仍是空串，读的人
            // （直播状态行/角色卡/世界日志）拼「位于 X」就拼不出来，玩家明明站在石桥却显示「还没落脚」。
            var before = characterRepository.profileOf(playerId);
            boolean located = before != null
                    && ((before.locationId() != null)
                    || (before.location() != null && !before.location().isBlank()));
            if (!located) {
                characterProvisionPort.applyWhereabouts(playerId, entry.name(), entry.id(),
                        before == null ? null : before.currentActivity());
            }
            info(wf, text("[世界初始化] 玩家落脚点：" + entry.name() + "（世界地标）",
                    "[World init] Player starts at " + entry.name() + " (a landmark of this world)"));
        } catch (Exception e) {
            log.warn("[世界初始化] 玩家落脚点写入失败（不影响初始化）: project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 初始化末尾写入「世界诞生」编年史条目（幂等；失败不阻断世界初始化）。
     *
     * <p>编年史是给玩家读的世界史，第一条必须是「这个世界从哪儿开始」——世界名、时代、
     * 有几处去处、住着多少人。它不依赖任何 AI 提炼：像「世界诞生」这种事实不需要模型总结。</p>
     *
     * @param projectId 项目 ID
     *
     * @param acc       本次初始化累加器（规模信息）
     *
     * @param wf        工作流日志（可空）
     */
    private void recordWorldBirth(Long projectId, RunAccumulator acc, WorkflowLog wf) {
        com.holzyn.actor.shared.port.world.WorldMemoryPort worldMemoryPort =
                worldMemoryPortProvider == null ? null : worldMemoryPortProvider.getIfAvailable();
        if (worldMemoryPort == null) {
            return;
        }
        try {
            WorldSettingView setting = worldSeedPort.latestSetting(projectId);
            boolean english = com.holzyn.actor.shared.i18n.LocalizedText.isEnglish(
                    com.holzyn.actor.shared.i18n.RequestLanguage.current());
            String worldName = setting == null || setting.getName() == null || setting.getName().isBlank()
                    ? text("这个世界", "this world") : setting.getName().trim();
            String era = setting == null || setting.getEra() == null || setting.getEra().isBlank()
                    ? "" : setting.getEra().trim() + (english ? ". " : "，");
            int locations = worldSeedPort.locationsOf(projectId).size();
            StringBuilder content = new StringBuilder();
            if (english) {
                content.append(era).append("The story of ").append(worldName).append(" begins here.");
                content.append(" The town now holds ").append(locations).append(" places");
                if (acc != null && acc.cast > 0) {
                    content.append(", ").append(acc.cast).append(" named characters");
                }
                if (acc != null && acc.npcs > 0) {
                    content.append(" and ").append(acc.npcs).append(" ordinary residents");
                }
                content.append(".");
            } else {
                content.append(era).append("「").append(worldName).append("」的故事从这里开始。");
                content.append("此时镇上有 ").append(locations).append(" 处去处");
                if (acc != null && acc.cast > 0) {
                    content.append("，").append(acc.cast).append(" 位有名有姓的人物");
                }
                if (acc != null && acc.npcs > 0) {
                    content.append("，另有 ").append(acc.npcs).append(" 位寻常居民");
                }
                content.append("。");
            }
            boolean wrote = worldMemoryPort.recordWorldGenChronicle(projectId,
                    text("世界诞生 · ", "The world begins · ") + worldName, content.toString());
            if (wrote) {
                log.info("[世界初始化] 已写入世界诞生编年史：project={} name={}", projectId, worldName);
                info(wf, text("[世界初始化] 已写入编年史首条「世界诞生 · " + worldName + "」",
                        "[World init] First chronicle entry written: \"The world begins · " + worldName + "\""));
            }
        } catch (Exception e) {
            log.warn("[世界初始化] 世界诞生编年史写入失败（不影响初始化）: project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 初始化末尾补一次开局供给（V1.2 M×I 对接；失败不阻断世界初始化）。
     *
     * <p>与 {@link #ensurePlayerCharacter} 同口径：这是「世界刚有居民」的那一刻，
     * 不在这里发，第一批居民就要赤手空拳地活到用户下一次关开世界。</p>
     *
     * @param projectId 项目 ID
     *
     * @param wf        工作流日志（可空）
     */
    private void provisionOpeningItems(Long projectId, WorkflowLog wf) {
        try {
            // The seeded catalogue names its currency after copper cash; this is the one moment the
            // world's own age is known and the catalogue row can be relabelled for it.
            itemProvisionPort.relabelCurrency(projectId, eraLevelOf(projectId));
            com.holzyn.actor.shared.dto.project.ProvisionReportView report =
                    itemProvisionPort.provision(projectId, 0L);
            if (report == null || report.noop()) {
                return;
            }
            String line = text("[世界初始化] 开局供给：角色 " + report.characters() + " 位 / 地点 "
                            + report.locations() + " 处 / 发放 " + report.grants() + " 笔 / 上身 "
                            + report.worn() + " 件",
                    "[World init] Opening provisions: " + report.characters() + " characters / "
                            + report.locations() + " places / " + report.grants() + " grants / "
                            + report.worn() + " worn");
            log.info("{}", line);
            info(wf, line);
        } catch (Exception e) {
            log.warn("[世界初始化] 开局供给失败（不影响世界初始化，下次打开世界会补）: project={} : {}",
                    projectId, e.getMessage());
        }
    }

    /**
     * 世界声明的时代档（读世界设定摘要里的 {@code tech_level}；读不到返回空串）。
     *
     * @param projectId 项目 ID
     *
     * @return 时代档（premodern / industrial / modern / future / fantasy），未知为空串
     */
    private String eraLevelOf(Long projectId) {
        try {
            WorldSettingView setting = projectId == null ? null : worldSeedPort.latestSetting(projectId);
            String text = com.holzyn.actor.shared.util.WorldSettingDigest.render(
                    setting, com.holzyn.actor.shared.util.WorldSettingDigest.Budget.SCENE);
            return com.holzyn.actor.shared.util.WorldProfile.levelOf(text);
        } catch (RuntimeException e) {
            log.debug("[世界初始化] 读取时代档失败：{}", e.getMessage());
            return "";
        }
    }

    /**
     * 执行单个初始化步骤（初始化向导「执行本步」入口）。
     *
     * <p><b>严格顺序门禁</b>：执行第 N 步前，所有 {@code index < N} 的必需步骤必须已满足，
     * 否则抛 400「请先完成第 K 步」——向导据此把按钮置灰并提示上一步，
     * 避免用户跳着点出一堆半成品数据。</p>
     *
     * <p>含 AI 调用，<b>不得</b>加 {@code @Transactional}（AGENTS §8.1.1）。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param stepCode 步骤编码（{@link WorldInitStep#code()}）
     *
     * @param rebuild true=全量重建 / false=跳过已生成（幂等）
     *
     * @param wf 工作流日志回调（可为 null）
     *
     * @return 本步执行结果（其余字段为 0）
     *
     * @throws BizException 步骤编码未知 / 前置步骤未完成 / 本步执行失败
     */
    public WorldInitResultVO runStep(Long userId, Long projectId, String stepCode, boolean rebuild, WorkflowLog wf) {
        return runStep(userId, projectId, stepCode, rebuild, wf, InitRunOptions.DEFAULT);
    }

    /**
     * 执行单个初始化步骤（带世界规模参数；向导「执行本步」与新建世界的一键串行共用）。
     *
     * @param userId    归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param stepCode  步骤编码（{@link WorldInitStep#code()}）
     *
     * @param rebuild   true=全量重建 / false=跳过已生成（幂等）
     *
     * @param wf        工作流日志回调（可为 null）
     *
     * @param options   世界规模参数（核心角色 / 普通居民人数）
     *
     * @return 本步执行结果（其余字段为 0）
     *
     * @throws BizException 步骤编码未知 / 前置步骤未完成 / 本步执行失败
     */
    public WorldInitResultVO runStep(Long userId, Long projectId, String stepCode, boolean rebuild, WorkflowLog wf,
                                     InitRunOptions options) {
        try (com.holzyn.actor.shared.i18n.RequestLanguage.Scope ignored =
                     com.holzyn.actor.shared.i18n.RequestLanguage.scope(worldLanguage(projectId))) {
            return runStepScoped(userId, projectId, stepCode, rebuild, wf, options);
        }
    }

    private WorldInitResultVO runStepScoped(Long userId, Long projectId, String stepCode, boolean rebuild,
                                            WorkflowLog wf, InitRunOptions options) {
        WorldInitStep step = WorldInitStep.of(stepCode)
                .orElseThrow(() -> new BizException(400, text("未知的初始化步骤：", "Unknown initialisation step: ")
                        + stepCode));
        // 同一世界同一时刻只允许一个初始化步骤在执行：刷新页面会让前端重新发起当前步骤，
        // 若不拦，同一个 AI 步骤会被跑两遍（既烧钱又可能写重）。前端收到 409 后改为轮询等它结束。
        if (isInitRunning(projectId)) {
            throw new BizException(409, text("「" + label(step)
                            + "」这一步正在执行中（可能由上一个页面发起），请等待它结束后刷新状态",
                    "Step \"" + label(step) + "\" is already running (the previous page may have started it);"
                            + " wait for it to finish and refresh"));
        }
        ensurePreviousRequiredSatisfied(projectId, step);
        RunAccumulator acc = new RunAccumulator();
        stage(wf, label(step), step.index(), WorldInitStep.total());
        StepOutcome outcome = executeStep(userId, projectId, step, rebuild, wf, acc,
                options == null ? InitRunOptions.DEFAULT : options);
        if (!outcome.ok()) {
            throw new BizException(400, text("第 " + step.index() + " 步「" + label(step) + "」执行失败：",
                    "Step " + step.index() + " \"" + label(step) + "\" failed: ") + outcome.message());
        }
        finalizeIfComplete(userId, projectId, acc, wf);
        return new WorldInitResultVO(projectId, acc.locations, acc.cast, acc.cards, acc.npcs, acc.relations,
                acc.gameTimeText == null ? text("未设置", "not set") : acc.gameTimeText, acc.vectorized);
    }

    /**
     * Runs the closing steps once the wizard reports the world complete.
     *
     * The step-by-step endpoint used to stop after the last step, so a world built through the wizard
     * never got a player character, an opening kit or its first chronicle entry - and its currency row
     * stayed named after copper cash. Every closing step is idempotent, so re-running on later steps
     * costs a few reads and changes nothing.
     *
     * @param userId    player whose character is ensured
     * @param projectId world being initialised
     * @param acc       counters of the step just run, used for the chronicle wording
     * @param wf        workflow log, may be null
     */
    private void finalizeIfComplete(Long userId, Long projectId, RunAccumulator acc, WorkflowLog wf) {
        if (worldInitStatusService == null) {
            return;
        }
        try {
            if (!worldInitStatusService.refreshStatus(projectId).complete()) {
                return;
            }
            ensurePlayerCharacter(projectId, userId, wf);
            provisionOpeningItems(projectId, wf);
            recordWorldBirth(projectId, acc, wf);
        } catch (RuntimeException e) {
            log.warn("[世界初始化] 收尾步骤失败（不影响已完成的步骤）: project={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 跳过某个可选步骤（初始化向导「跳过此步」入口）。
     *
     * <p>必需步骤<b>不允许</b>跳过：它们是"这个世界能不能跑起来"的最低配置，
     * 允许跳过等于允许交付一个空世界。跳过后该步骤视为已满足，不再阻塞后续步骤。</p>
     *
     * @param projectId 项目 ID
     *
     * @param stepCode 步骤编码
     *
     * @return 跳过后的最新初始化状态
     *
     * @throws BizException 步骤编码未知 / 该步骤是必需步骤（不能跳过）
     */
    public com.holzyn.actor.domain.project.vo.WorldInitStatusVO skipStep(Long projectId, String stepCode) {
        WorldInitStep step = WorldInitStep.of(stepCode)
                .orElseThrow(() -> new BizException(400, "未知的初始化步骤：" + stepCode));
        if (step.required()) {
            throw new BizException(400, "「" + step.label() + "」是必需步骤，不能跳过；请修复后重试");
        }
        WorldInitStatusService state = worldInitStatusService;
        if (state == null) {
            throw new BizException(500, "初始化状态服务未装配，无法跳过步骤");
        }
        state.markSkipped(projectId, step, "用户在初始化向导中跳过");
        return state.status(projectId);
    }

    /**
     * 计算世界初始化状态（"是否完全初始化完成"的唯一判定入口）。
     *
     * @param projectId 项目 ID
     *
     * @return 初始化状态（含逐步状态与结论）
     */
    public com.holzyn.actor.domain.project.vo.WorldInitStatusVO status(Long projectId) {
        WorldInitStatusService state = worldInitStatusService;
        if (state == null) {
            throw new BizException(500, "初始化状态服务未装配，无法读取初始化状态");
        }
        // 走 refreshStatus：世界已挂载时顺手校正目录库快照（画廊角标），未挂载时 service 自己跳过写入
        return state.refreshStatus(projectId);
    }

    /**
     * 严格顺序门禁：检查本步之前的所有<b>必需</b>步骤是否已完成。
     *
     * <p>为什么只拦必需步骤：可选步骤（家族/地图/宏观/向量化）本就是"能跳过"的，
     * 把它们也纳入门禁会让用户永远走不到世界时间——那不是严格，是卡死。</p>
     *
     * @param projectId 项目 ID
     *
     * @param step      待执行步骤
     *
     * @throws BizException 存在未完成的必需前置步骤
     */
    private void ensurePreviousRequiredSatisfied(Long projectId, WorldInitStep step) {
        WorldInitStatusService state = worldInitStatusService;
        if (state == null) {
            return;
        }
        for (WorldInitStep prev : WorldInitStep.values()) {
            if (prev.index() >= step.index()) {
                break;
            }
            if (!prev.required()) {
                continue;
            }
            if (!state.satisfied(projectId, prev)) {
                throw new BizException(400, "请先完成第 " + prev.index() + " 步「" + prev.label()
                        + "」，再执行第 " + step.index() + " 步「" + step.label() + "」");
            }
        }
    }

    /**
     * 执行单步的公共骨架：标记运行中 → 分派具体步骤 → 落状态行 → 输出日志。
     *
     * <p>把"落状态 + 打日志"从各步骤里提出来，是为了保证 10 个步骤的状态语义完全一致
     * （漏一处就会出现"向导显示未跑到、实际数据已生成"的错位）。</p>
     *
     * @param userId    归属用户 ID
     * @param projectId 项目 ID
     * @param step      步骤
     * @param rebuild   是否全量重建
     * @param wf        日志回调
     * @param acc       结果累加器（本步产出写回）
     *
     * @return 单步执行结果
     */
    private StepOutcome executeStep(Long userId, Long projectId, WorldInitStep step, boolean rebuild,
                                    WorkflowLog wf, RunAccumulator acc, InitRunOptions options) {
        WorldInitStatusService state = worldInitStatusService;
        RUNNING_PROJECTS.put(projectId, System.currentTimeMillis());
        if (state != null) {
            state.markRunning(projectId, step);
        }
        long startAt = System.currentTimeMillis();
        int count = 0;
        boolean ok;
        String message;
        try {
            switch (step) {
                case WORLDVIEW: {
                    ok = liveSatisfied(projectId, step);
                    count = ok ? 1 : 0;
                    message = ok
                            ? text("世界观设定已就绪（名称与分节内容完整）",
                            "World setting is ready (name and sections are complete)")
                            : text("世界观设定不完整：请至少填写名称与 3 个分节（地理/势力/规则/文化/历史/补充）",
                            "World setting is incomplete: fill in at least the name and three sections"
                                    + " (geography, factions, rules, culture, history, notes)");
                    break;
                }
                case LOCATIONS: {
                    LocationsOutcome locations = initLocations(userId, projectId, rebuild, wf);
                    acc.locations = locations.saved();
                    StepOutcome placed = describeLocationsStep(locations, liveSatisfied(projectId, step));
                    count = placed.count();
                    ok = placed.ok();
                    message = placed.message();
                    break;
                }
                case CAST: {
                    int n = initCastCharacters(userId, projectId, rebuild, wf, options.castCount());
                    acc.cast = n;
                    // 角色落库后补齐「角色档案点名的场所」：地点步只读世界观分节，而角色档案里
                    // 常写着店铺/作坊/医馆（「身份：陈家药铺掌柜」），这些去处不在地点表里时，
                    // 角色回自家铺子会连续失败（TARGET_NOT_FOUND）。
                    acc.reconciledLocations = reconcileCastLocations(projectId, wf);
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok
                            ? text("已生成核心角色 " + n + " 位"
                                    + (acc.reconciledLocations > 0
                                    ? "（按档案补齐地点 " + acc.reconciledLocations + " 处）" : ""),
                            "Designed " + n + " core characters"
                                    + (acc.reconciledLocations > 0
                                    ? " (" + acc.reconciledLocations + " places added from their archives)" : ""))
                            : text("未能生成角色：请确认已配置文本模型、且世界观设定已保存（第 1 步）",
                            "No character was designed: check that a text model is configured and that the"
                                    + " world setting is saved (step 1)");
                    break;
                }
                case CHARACTERS: {
                    int n = initCharacterCards(userId, projectId, rebuild, wf);
                    acc.cards = n;
                    count = n;
                    // 有档案就算这一步成功（后续步骤要用）；是否「全部角色都建档」单独表述——
                    // 把「部分建档」当成失败会因一次上游抖动而中止整个初始化，代价太大。
                    boolean complete = liveSatisfied(projectId, step);
                    ok = n > 0 || complete;
                    message = complete
                            ? text("已生成角色卡 " + n + " 张（全部角色均已建档）",
                            "Generated " + n + " character cards (every character now has a profile)")
                            : text("已建档 " + n + " 位，仍有角色缺档案（重试本步只补缺的）",
                            "Archived " + n + " characters; some still have no profile (retrying fills only"
                                    + " the missing ones)");
                    break;
                }
                case NPCS: {
                    int n = initFieldDictAndNpcs(userId, projectId, rebuild, wf, options.npcCount());
                    acc.npcs = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok
                            ? text("已生成普通 NPC " + n + " 个", "Generated " + n + " residents")
                            : text("未生成普通 NPC：字段字典或居民生成失败（需要先有地点与角色卡）",
                            "No resident was generated: the field dictionary or the resident run failed"
                                    + " (places and character cards are required first)");
                    break;
                }
                case RELATIONS: {
                    int n = initRelations(userId, projectId, rebuild, wf);
                    acc.relations = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok
                            ? text("已生成关系 " + n + " 条", "Wrote " + n + " relations")
                            : text("未生成任何关系：AI 未返回有效关系草稿（需要先有角色卡）",
                            "No relation was written: the model returned no usable draft (character cards"
                                    + " are required first)");
                    break;
                }
                case FAMILY: {
                    com.holzyn.actor.shared.dto.growth.FamilyGenesisView family =
                            initFamilyGenesis(userId, projectId, wf);
                    acc.family = family;
                    count = family == null ? 0 : family.genomes();
                    ok = true;
                    message = family == null
                            ? text("家族与基因步骤已跳过（服务未装配）",
                            "Family and genes step skipped (the service is not wired)")
                            : text("基因建档 " + family.genomes() + " 份（补档案 " + family.profilesFixed()
                                    + " 人；不落婚姻与亲子边）",
                            "Stored " + family.genomes() + " genomes (filled " + family.profilesFixed()
                                    + " archives; no marriage or parentage edge is created)");
                    break;
                }
                case WORLD_MAP: {
                    int[] map = initWorldMap(userId, projectId, wf);
                    acc.map = map;
                    count = map[0];
                    ok = true;
                    message = text("世界地图 " + map[0] + " 个区域 / " + map[1] + " 间住所（"
                                    + map[2] + " 人入住，" + (map[3] == 1 ? "AI" : "机制") + "）",
                            "World map: " + map[0] + " regions, " + map[1] + " homes (" + map[2]
                                    + " occupied, " + (map[3] == 1 ? "AI" : "mechanical") + ")");
                    break;
                }
                case WORLD_TIME: {
                    WorldTimeOutcome outcome = initWorldTime(userId, projectId, wf);
                    boolean unset = WorldTimeOutcome.UNSET.equals(outcome.text());
                    acc.gameTimeText = unset ? null : outcome.text();
                    count = unset ? 0 : 1;
                    ok = count > 0 || liveSatisfied(projectId, step);
                    if (!ok) {
                        message = text("世界时间未能写入（AI 推断与兜底起点都失败）：请在设置页手动校准世界时间后重试",
                                "World time could not be written (both the inference and the fallback start"
                                        + " point failed): set it manually on the settings page and retry");
                    } else if (outcome.estimated()) {
                        message = text("世界时间已用兜底起点 " + outcome.text() + "（AI 推断未成功，可在设置页重新校准）",
                                "World time set to the fallback start " + outcome.text() + " (the inference did"
                                        + " not succeed; it can be recalibrated on the settings page)");
                    } else {
                        message = text("世界时间已设置为 " + outcome.text(),
                                "World time set to " + outcome.text());
                    }
                    break;
                }
                case MACRO: {
                    // 世界模式门禁：日常世界不生成宏观模板——"不该有的内容一次都不出现"，
                    // 所以这里不是失败而是"按模式跳过"，跳过不算未完成（WorldInitStep.MACRO 本就是可选步）。
                    // 界面侧该步在日常世界直接不展示（WorldInitStep.visibleIn），这里保留跳过分支
                    // 是为了兼容直接调接口与旧向导。
                    if (worldSettingPort != null && worldSettingPort.macroTemplateSkipped(projectId)) {
                        String modeLabel = worldSettingPort.worldMode(projectId).label();
                        String skipMsg = text("该模式不生成宏观模板（世界模式：" + modeLabel + "），已按设定跳过",
                                "This world mode has no macro template (mode: " + modeLabel
                                        + "), skipped as designed");
                        info(wf, text("[世界初始化] 第 " + step.index() + " 步「" + label(step)
                                        + "」已跳过：" + skipMsg,
                                "[World init] Step " + step.index() + " \"" + label(step)
                                        + "\" skipped: " + skipMsg));
                        // 直接落 SKIPPED 而不是 DONE：向导里要显示"跳过"而不是"完成"，
                        // 但它不是失败，也不影响"世界已初始化完成"的判定（可选步）。
                        if (state != null) {
                            state.markSkipped(projectId, step, skipMsg);
                        }
                        return new StepOutcome(true, 0, skipMsg);
                    }
                    boolean done = false;
                    if (worldSettingPort != null) {
                        worldSettingPort.ensureMacroState(projectId);
                        info(wf, text("[世界初始化] 宏观社会模板已推导落位（"
                                        + worldSettingPort.macroTemplateName(projectId) + "）",
                                "[World init] Macro social template derived ("
                                        + worldSettingPort.macroTemplateName(projectId) + ")"));
                        done = true;
                    }
                    count = done ? 1 : 0;
                    ok = true;
                    message = done
                            ? text("宏观社会模板已落位", "Macro social template is in place")
                            : text("宏观模板服务未装配，已跳过",
                            "Macro template service is not wired, skipped");
                    break;
                }
                case KNOWLEDGE: {
                    int synced = 0;
                    try {
                        synced = knowledgeIngestPort.syncWorldSetting(userId, projectId);
                        if (synced > 0) {
                            info(wf, text("[世界初始化-知识同步] 世界设定已同步为项目级知识文档 " + synced + " 份",
                                    "[World init · knowledge] World setting synced into " + synced
                                            + " project knowledge documents"));
                        }
                    } catch (Exception e) {
                        log.warn("[世界初始化-知识同步] 失败（跳过继续）：{}", e.getMessage());
                        info(wf, text("[世界初始化-知识同步] 失败（跳过继续）：" + e.getMessage(),
                                "[World init · knowledge] Sync failed (skipped): " + e.getMessage()));
                    }
                    acc.knowledgeSynced = synced;
                    int vectorized = initKnowledgeVectorize(userId, projectId, wf);
                    acc.vectorized = vectorized;
                    int cardCount = 0;
                    try {
                        cardCount = knowledgeIngestPort.syncAllCharacterCards(userId, projectId);
                        if (cardCount > 0) {
                            info(wf, text("[世界初始化-知识卡] 人物知识卡已同步 " + cardCount + " 张",
                                    "[World init · knowledge] Synced " + cardCount + " character cards"));
                        }
                    } catch (Exception e) {
                        log.warn("[世界初始化-知识卡] 失败（跳过继续）：{}", e.getMessage());
                        info(wf, text("[世界初始化-知识卡] 失败（跳过继续）：" + e.getMessage(),
                                "[World init · knowledge] Character card sync failed (skipped): "
                                        + e.getMessage()));
                    }
                    acc.knowledgeCards = cardCount;
                    count = Math.max(vectorized, cardCount);
                    ok = true;
                    message = text("知识文档 " + synced + " 份 / 向量化 " + vectorized + " 条 / 人物知识卡 "
                                    + cardCount + " 张" + (vectorized == 0 ? "（未配置向量服务时属正常降级）" : ""),
                            "Knowledge documents " + synced + " / vectorised " + vectorized
                                    + " / character cards " + cardCount
                                    + (vectorized == 0
                                    ? " (a normal degradation when no embedding model is configured)" : ""));
                    break;
                }
                default: {
                    ok = false;
                    message = text("未实现的初始化步骤：", "Initialisation step not implemented: ") + step.code();
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("[世界初始化] 第 {} 步「{}」执行异常：{}", step.index(), label(step), e.getMessage());
            ok = false;
            count = 0;
            message = text("执行异常：", "Execution failed: ")
                    + (e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            // Released before the status bookkeeping on purpose: branches inside the switch return early
            // (a daily world skips the macro step), and a leaked entry answers 409 to every later step
            // until the stale timeout expires.
            RUNNING_PROJECTS.remove(projectId);
        }
        long cost = System.currentTimeMillis() - startAt;
        if (state != null) {
            if (ok) {
                state.markDone(projectId, step, count, message + text("（" + cost + "ms）", " (" + cost + " ms)"));
            } else {
                state.markFailed(projectId, step, message);
            }
        }
        log.info("[世界初始化] 第 {}/{} 步「{}」{}：{}（{}ms）", step.index(), WorldInitStep.total(),
                label(step), ok ? text("完成", "done") : text("失败", "failed"), message, cost);
        info(wf, text("[世界初始化] 第 " + step.index() + "/" + WorldInitStep.total() + " 步「" + label(step)
                        + "」" + (ok ? "完成" : "失败") + "：" + message,
                "[World init] Step " + step.index() + "/" + WorldInitStep.total() + " \"" + label(step)
                        + "\" " + (ok ? "done" : "failed") + ": " + message));
        return new StepOutcome(ok, count, message);
    }

    /** 单步执行结果（ok=是否成功；count=产出条数；message=面向用户的结论） */
    record StepOutcome(boolean ok, int count, String message) {
    }

    /**
     * Outcome of the places step.
     *
     * <p>{@code failure} is non-null only when the extraction itself failed, which is what separates
     * "the model returned garbage" from "this world genuinely has no places". The first must be
     * retried; the second only needs the user to write a geography section.</p>
     *
     * @param saved number of places written
     *
     * @param failure reason the extraction failed, or null when it did not fail
     */
    record LocationsOutcome(int saved, String failure) {
    }

    /**
     * Outcome of a places extraction, visible to the step test.
     *
     * @param saved places written
     *
     * @param failure reason the extraction failed, or null
     *
     * @return the outcome
     */
    static LocationsOutcome locationsExtracted(int saved, String failure) {
        return new LocationsOutcome(saved, failure);
    }

    /**
     * Verdict and message of the places step.
     *
     * <p>A failed extraction is a failure even when the world already has places from an earlier run:
     * the step produced nothing this time, and reporting it as done is how the original defect let a
     * broken run look healthy.</p>
     *
     * @param locations outcome of the extraction
     *
     * @param liveSatisfied whether the world already holds places
     *
     * @return the step verdict and its user-facing message
     */
    static StepOutcome describeLocationsStep(LocationsOutcome locations, boolean liveSatisfied) {
        LocationsOutcome outcome = locations == null ? new LocationsOutcome(0, null) : locations;
        if (outcome.failure() != null) {
            return new StepOutcome(false, outcome.saved(), text(
                    "地点提取失败（本步未产出，可重试本步）：" + outcome.failure(),
                    "Place extraction failed; this step produced nothing and can be retried: "
                            + outcome.failure()));
        }
        boolean ok = outcome.saved() > 0 || liveSatisfied;
        String message = ok
                ? text("已生成世界观地点 " + outcome.saved() + " 个",
                "Generated " + outcome.saved() + " world places")
                : text("未生成任何地点：请先补全世界观「地理设定」（为空或 AI 未返回有效结果）",
                "No place was generated: fill in the geography section first (it is empty, or the model"
                        + " returned nothing usable)");
        return new StepOutcome(ok, outcome.saved(), message);
    }

    /**
     * 初始化结果累加器：各步骤产出写回此处，最后统一汇总成一条日志与结果 VO。
     *
     * <p>为什么用可变累加器而不是让每步返回结果对象：步骤签名各异（int / int[] / String /
     * Result），统一改成同一返回类型会改动 8 个既有步骤方法的签名与所有日志，收益不抵风险。</p>
     */
    private static final class RunAccumulator {

        /** 本次入库地点数 */
        int locations;

        /** 本次由 AI 生成的核心角色数（第 ③ 步；已有角色时为 0） */
        int cast;

        /** 本次按角色档案补齐的地点条数（第 ③ 步尾巴；无缺口为 0） */
        int reconciledLocations;

        /** 本次生成角色卡数 */
        int cards;

        /** 本次生成普通 NPC 数 */
        int npcs;

        /** 本次写入关系数 */
        int relations;

        /** 家族与基因结果（未执行为 null） */
        com.holzyn.actor.shared.dto.growth.FamilyGenesisView family;

        /** 世界地图结果 [区域, 住所, 入住, 是否AI] */
        int[] map;

        /** 世界时间文本 */
        String gameTimeText;

        /** 同步的知识文档数 */
        int knowledgeSynced;

        /** 人物知识卡数 */
        int knowledgeCards;

        /** 向量化文档数 */
        int vectorized;

        /** 汇总文本（与原「任务结束」日志同格式，便于老日志检索） */
        String summary() {
            int[] m = map == null ? new int[]{0, 0, 0, 0} : map;
            boolean english = com.holzyn.actor.shared.i18n.LocalizedText.isEnglish(
                    com.holzyn.actor.shared.i18n.RequestLanguage.current());
            if (english) {
                String familyText = family == null ? "genes 0 (archives filled 0)"
                        : "genes " + family.genomes() + " (archives filled " + family.profilesFixed() + ")";
                return "places " + locations + " / core characters " + cast + " / cards " + cards
                        + " / residents " + npcs + " / relations " + relations + " / family and genes "
                        + familyText + " / map " + m[0] + " regions, " + m[1] + " homes (" + m[2]
                        + " occupied, " + (m[3] == 1 ? "AI" : "mechanical") + ") / world time "
                        + (gameTimeText == null ? "not set" : gameTimeText) + " / knowledge cards "
                        + knowledgeCards + " / vectorised " + vectorized;
            }
            String familyText = family == null ? "基因 0 份（补档 0 人）"
                    : "基因 " + family.genomes() + " 份（补档 " + family.profilesFixed() + " 人）";
            return "地点 " + locations + " 个 / 核心角色 " + cast + " 位 / 角色卡 " + cards + " 张 / 普通 NPC " + npcs + " 个 / 关系 "
                    + relations + " 条 / 家族与基因 " + familyText + " / 世界地图 " + m[0] + " 个区域·" + m[1]
                    + " 间住所（" + m[2] + " 人入住，" + (m[3] == 1 ? "AI" : "机制") + "） / 世界时间 "
                    + (gameTimeText == null ? "未设置" : gameTimeText) + " / 知识卡 " + knowledgeCards
                    + " 张 / 向量化 " + vectorized + " 条";
        }
    }

    /** 某步骤是否已满足（状态行或实时数据；状态服务未装配时一律 false） */
    private boolean satisfied(Long projectId, WorldInitStep step) {
        WorldInitStatusService state = worldInitStatusService;
        return state != null && state.satisfied(projectId, step);
    }

    /** 某步骤的实时数据是否已存在（状态服务未装配时一律 false） */
    private boolean liveSatisfied(Long projectId, WorldInitStep step) {
        WorldInitStatusService state = worldInitStatusService;
        return state != null && state.liveSatisfied(projectId, step);
    }

    // ==================== ① 世界观地点 ====================

    /**
     * 第 1 步：根据世界观设定 AI 生成结构化地点并入库。
     * 无地理设定 → 跳过；rebuild 或原无地点 → 整表替换；否则按名称合并追加（幂等）。
     *
     * <p><b>为什么输入是「世界观设定」而不是只有「地理设定」</b>：场所不总是写在地理分节里。
     * 实测世界里「开药铺的陈家」写在<b>势力</b>分节、药铺名字写进角色档案，地理分节只提到
     * 「北岸是桑田和老街，南岸是渡口、米行与祠堂」——只喂地理，AI 就只吐出这 9 处，
     * 「陈家药铺」永远不存在，角色回自家铺子只能失败（同一件事连失败五次）。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param rebuild 是否全量重建
     *
     * @param wf 日志回调
     *
     * @return 本次入库地点数
     */
    private LocationsOutcome initLocations(Long userId, Long projectId, boolean rebuild, WorkflowLog wf) {
        WorldSettingView setting = worldSeedPort.latestSetting(projectId);
        String geography = setting == null ? "" : setting.getGeography();
        if (geography == null || geography.isBlank()) {
            log.warn("[世界初始化-地点] 项目 {} 暂无地理设定，跳过地点生成", projectId);
            info(wf, text("[世界初始化-地点] 当前项目暂无「地理设定」，跳过地点生成",
                    "[World init · places] The world has no geography section yet, place generation skipped"));
            return new LocationsOutcome(0, null);
        }
        String source = locationSourceText(setting);
        try {
            info(wf, text("[世界初始化-地点] 从「世界观设定」提取地点（地理 " + geography.length()
                            + " 字 / 合计输入 " + source.length() + " 字，AI 提取中）…",
                    "[World init · places] Extracting places from the world setting (geography "
                            + geography.length() + " chars / total input " + source.length()
                            + " chars, model running)…"));
            long startAt = System.currentTimeMillis();
            List<WorldLocationView> extracted = worldSeedPort.extractLocationsFromGeography(userId, source);
            java.util.List<String> extractedNames = new ArrayList<>();
            for (WorldLocationView v : extracted) {
                if (v != null && v.name() != null && !v.name().isBlank()) {
                    extractedNames.add(v.name());
                }
            }
            info(wf, text("[世界初始化-地点] AI 返回候选地点 " + extracted.size() + " 个（耗时 "
                            + elapsedText(startAt) + "）"
                            + (extractedNames.isEmpty() ? "" : "：" + joinNames(extractedNames, 12)),
                    "[World init · places] The model returned " + extracted.size() + " candidate places ("
                            + elapsedText(startAt) + ")"
                            + (extractedNames.isEmpty() ? "" : ": " + joinNames(extractedNames, 12))));
            List<WorldLocationView> existing = worldSeedPort.locationsOf(projectId);
            List<WorldLocationCommand> toSave;
            if (existing.isEmpty() || rebuild) {
                toSave = toLocationCommands(projectId, extracted);
                info(wf, text("[世界初始化-地点] AI 提取 " + extracted.size() + " 个地点，"
                                + (rebuild ? "全量重建" : "首次生成") + "入库",
                        "[World init · places] " + extracted.size() + " places extracted, storing them with a "
                                + (rebuild ? "full rebuild" : "first-time write")));
            } else {
                // 幂等：合并去重（保留已有 + 追加新名称）
                List<WorldLocationCommand> merged = new ArrayList<>();
                Set<String> names = new LinkedHashSet<>();
                existing.forEach(l -> {
                    names.add(norm(l.name()));
                    merged.add(new WorldLocationCommand(projectId, l.name(), l.type(), l.intro(),
                            l.importance(), l.sortOrder()));
                });
                int added = 0;
                java.util.List<String> addedNames = new ArrayList<>();
                for (WorldLocationView d : extracted) {
                    if (d == null || d.name() == null || !names.add(norm(d.name()))) {
                        continue;
                    }
                    merged.add(new WorldLocationCommand(projectId, d.name(), d.type(), d.intro(),
                            d.importance(), d.sortOrder()));
                    added++;
                    addedNames.add(d.name());
                }
                toSave = merged;
                info(wf, text("[世界初始化-地点] AI 提取 " + extracted.size() + " 个地点，合并新增 " + added
                                + " 个（其余已存在）"
                                + (addedNames.isEmpty() ? "" : "：" + joinNames(addedNames, 10)),
                        "[World init · places] " + extracted.size() + " places extracted, " + added
                                + " of them new (the rest already exist)"
                                + (addedNames.isEmpty() ? "" : ": " + joinNames(addedNames, 10))));
            }
            if (toSave.isEmpty()) {
                info(wf, text("[世界初始化-地点] 未识别到明确地点（AI 返回空），跳过入库",
                        "[World init · places] No explicit place was recognised (the model returned nothing),"
                                + " nothing stored"));
                return new LocationsOutcome(0, null);
            }
            worldSeedPort.replaceLocations(projectId, toSave);
            info(wf, text("[世界初始化-地点] 完成：入库地点 " + toSave.size() + " 个（已耗时 "
                            + elapsedText(startAt) + "）",
                    "[World init · places] Done: stored " + toSave.size() + " places ("
                            + elapsedText(startAt) + ")"));
            progress(wf, text("地点", "places"), toSave.size(), toSave.size());
            return new LocationsOutcome(toSave.size(), null);
        } catch (Exception e) {
            log.warn("[世界初始化-地点] 提取失败（本步未产出，可重试）：{}", e.getMessage());
            info(wf, text("[世界初始化-地点] 提取失败（本步未产出，可重试本步）：" + e.getMessage(),
                    "[World init · places] Extraction failed; this step produced nothing and can be retried: "
                            + e.getMessage()));
            return new LocationsOutcome(0, e.getMessage());
        }
    }

    /** 地点名称归一（去空格，判重用）。 */
    private String norm(String name) {
        return name == null ? "" : name.trim();
    }

    /**
     * 地点视图 → 写入命令（补齐项目 ID；空元素跳过）。
     *
     * @param projectId 项目 ID
     *
     * @param views 提取出的地点视图（未落库）
     *
     * @return 写入命令列表
     */
    private static List<WorldLocationCommand> toLocationCommands(Long projectId, List<WorldLocationView> views) {
        List<WorldLocationCommand> out = new ArrayList<>();
        if (views == null) {
            return out;
        }
        for (WorldLocationView v : views) {
            if (v == null) {
                continue;
            }
            out.add(new WorldLocationCommand(projectId, v.name(), v.type(), v.intro(),
                    v.importance(), v.sortOrder()));
        }
        return out;
    }

    // ==================== ② 角色卡 ====================

    /**
     * 世界观设定 → 地点提取输入文本（按「地理优先、其余分节补充」拼装，总长受 {@link #LOCATION_SOURCE_MAX} 约束）。
     *
     * <p>分节用方括号标注，模型因此知道每段是什么，而不是把「势力」「历史」当地理描写读。
     * 拼接顺序即重要性：地理设定永远在最前（它是地点密度最高的一段），后面依次补势力、规矩、
     * 风土、历史、常识、自由设定——总长超限时后面的分节被截断，而不是把地理截掉。</p>
     *
     * @param setting 世界观设定（可空）
     *
     * @return 提取输入文本（地理为空时返回空串）
     */
    static String locationSourceText(WorldSettingView setting) {
        if (setting == null) {
            return "";
        }
        // The shared digest carries every section, not just geography: venue names live in the
        // factions and history sections as often as in geography, and the era profile decides which
        // kinds of place can exist at all.
        StringBuilder sb = new StringBuilder(com.holzyn.actor.shared.util.WorldSettingDigest.render(
                setting, com.holzyn.actor.shared.util.WorldSettingDigest.Budget.FULL));
        String common = setting.getCommonKnowledge();
        if (common != null && !common.isBlank()) {
            sb.append("\n\n【Local knowledge】\n").append(common.trim());
        }
        String text = sb.toString().trim();
        return text.length() <= LOCATION_SOURCE_MAX ? text : text.substring(0, LOCATION_SOURCE_MAX);
    }

    /**
     * 按角色档案补齐地点表（确定性，零 AI）：档案里写成「身份：陈家药铺掌柜」这类场所，
     * 地点表里没有就补一条。
     *
     * <p><b>为什么这条必须存在</b>：地点提取只读世界观文本，而「人物在哪儿讨生活」写在角色档案里。
     * 两者对不上时，世界不会报错——它只会让角色每次回自家铺子都失败（实测同一角色 5 次
     * {@code TARGET_NOT_FOUND}），玩家看到的是「这个人连自己家都找不到」。</p>
     *
     * <p><b>为什么是确定性规则而不是再调一次 AI</b>：这一步的判据是「档案里点名了、表里没有」，
     * 是纯文本比对，用 AI 反而引入不确定；只认档案的「身份/出身/职业」锚点行，避免把动作描写里
     * 的「他走进铺子」也当成地名。</p>
     *
     * @param projectId 项目 ID
     *
     * @param wf        工作流日志（可空）
     *
     * @return 本次补入的地点条数
     */
    private int reconcileCastLocations(Long projectId, WorkflowLog wf) {
        if (worldSeedPort == null || characterRepository == null) {
            return 0;
        }
        try {
            List<WorldLocationView> existing = worldSeedPort.locationsOf(projectId);
            Set<String> known = new LinkedHashSet<>();
            int maxSort = 0;
            for (WorldLocationView location : existing) {
                if (location == null || location.name() == null) {
                    continue;
                }
                known.add(norm(location.name()));
                maxSort = Math.max(maxSort, location.sortOrder() == null ? 0 : location.sortOrder());
            }
            Set<String> added = new LinkedHashSet<>();
            for (com.holzyn.actor.shared.dto.character.CharacterProfileView profile
                    : characterRepository.profilesOfProject(projectId)) {
                if (profile == null || profile.detail() == null || profile.detail().isBlank()) {
                    continue;
                }
                for (String venue : venueNamesOf(profile.detail())) {
                    if (added.size() >= MAX_RECONCILED_LOCATIONS || covered(known, venue)) {
                        continue;
                    }
                    worldSeedPort.appendLocation(new WorldLocationCommand(projectId, venue,
                            venueTypeOf(venue), null, 3, ++maxSort));
                    added.add(venue);
                }
            }
            if (added.isEmpty()) {
                return 0;
            }
            info(wf, text("[世界初始化-地点] 按角色档案补齐地点 " + added.size() + " 处：" + joinNames(added, 10),
                    "[World init · places] Added " + added.size() + " places named by character archives: "
                            + joinNames(added, 10)));
            log.info("[世界初始化-地点] 按角色档案补齐 {} 处：{}", added.size(), added);
            return added.size();
        } catch (Exception e) {
            log.warn("[世界初始化-地点] 按角色档案补齐失败（跳过继续）：{}", e.getMessage());
            return 0;
        }
    }

    /** 地点表里是否已有这个场所（精确或包含即算覆盖：表里「石桥」够用，不必再补「石桥码头」）。 */
    private static boolean covered(Set<String> known, String venue) {
        for (String name : known) {
            if (name.isEmpty()) {
                continue;
            }
            if (name.equals(venue) || venue.contains(name) || name.contains(venue)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从角色档案文本里抽出「点名的场所」。
     *
     * <p>只看锚点行（{@code 身份：} / {@code 出身：} / {@code 职业：}）——这几行的值都是名词短语，
     * 抽取噪声最小；动作描写行（「他走进铺子」「回药柜前」）不参与，避免把动词短语当地名。</p>
     *
     * <p><b>为什么按后缀反向取字号</b>：中文场所名是「字号 + 行业后缀」（陈家药铺 / 孙记米行），
     * 后缀固定、字号 2–3 字。正向正则会把前面的修饰语一起吞进来（「渡口镇陈家药铺」会取出
     * 「镇陈家药铺」）；反向从后缀往前取，遇边界字（镇/村/街/的/了/，…）即停，得到的才是字号。</p>
     *
     * @param detail 角色深度档案（可空）
     *
     * @return 场所名（保持出现顺序、已去重）
     */
    static Set<String> venueNamesOf(String detail) {
        Set<String> out = new LinkedHashSet<>();
        if (detail == null || detail.isBlank()) {
            return out;
        }
        for (String line : detail.split("\\r?\\n")) {
            String value = anchorValue(line);
            if (value == null || value.isBlank()) {
                continue;
            }
            for (String suffix : VENUE_SUFFIXES) {
                int from = 0;
                while (out.size() < MAX_VENUES_PER_CHARACTER) {
                    int at = value.indexOf(suffix, from);
                    if (at < 0) {
                        break;
                    }
                    from = at + suffix.length();
                    String name = venueNameAt(value, at, suffix);
                    if (name != null) {
                        out.add(name);
                    }
                }
            }
        }
        return out;
    }

    /**
     * 从「后缀出现位置」往回取出字号，拼成一个场所名。
     *
     * <p><b>为什么要再切一次虚词</b>：锚点行常常是句子而不是名词短语——实测档案写
     * 「出身：家里是开豆腐坊的」，按后缀回退三字取到「家是开」，拼出「家是开豆腐坊」这条
     * 根本不存在的地名。边界字表只能处理「镇/街/的」这类分隔符，处理不了「是/有/开」这种
     * 句子成分；所以取到前缀后再按虚词切掉一次，剩下的仍不足两字就判定「这不是字号」。</p>
     *
     * @param text 锚点行的值
     *
     * @param suffixAt 后缀在 {@code text} 中的起始下标
     *
     * @param suffix 场所后缀
     *
     * @return 场所名；字号不足（少于 2 字）或为纯虚词时返回 null
     */
    private static String venueNameAt(String text, int suffixAt, String suffix) {
        int start = suffixAt;
        while (start > 0 && suffixAt - start < VENUE_PREFIX_MAX
                && VENUE_PREFIX_BOUNDARY.indexOf(text.charAt(start - 1)) < 0) {
            start--;
        }
        String prefix = text.substring(start, suffixAt);
        // 句子里最后一个虚词之后才是字号（「家里是开豆腐坊」→「」；「镇上陈家开的药铺」→「」）
        int cut = -1;
        for (int i = 0; i < prefix.length(); i++) {
            if (VENUE_PREFIX_STOP.indexOf(prefix.charAt(i)) >= 0) {
                cut = i;
            }
        }
        if (cut >= 0) {
            prefix = prefix.substring(cut + 1);
        }
        if (prefix.length() < 2) {
            return null;
        }
        return prefix + suffix;
    }

    /** 锚点行的值（`身份：xxx` / `身份: xxx`）；非锚点行返回 null。 */
    private static String anchorValue(String line) {
        if (line == null) {
            return null;
        }
        String text = line.trim();
        for (String anchor : VENUE_ANCHORS) {
            int at = text.indexOf(anchor);
            if (at >= 0 && at <= 6) { // 锚点必须在行首附近（允许「- 身份：」这类列表前缀）
                String value = text.substring(at + anchor.length()).trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return null;
    }

    /** 场所名 → 地点类型（只做粗分类：名字后缀已经说明它是什么，不必再细分）。 */
    static String venueTypeOf(String venue) {
        if (venue == null) {
            return "场所";
        }
        if (venue.endsWith("渡口") || venue.endsWith("码头") || venue.endsWith("船坞")) {
            return "港口";
        }
        if (venue.endsWith("祠堂")) {
            return "宗祠";
        }
        if (venue.endsWith("书院") || venue.endsWith("学堂")) {
            return "书院";
        }
        if (venue.endsWith("衙门")) {
            return "官署";
        }
        if (venue.endsWith("粮仓") || venue.endsWith("仓")) {
            return "仓储";
        }
        return "商业场所";
    }

    // ==================== ③ 生成角色（角色卡的前置） ====================

    /**
     * 第 3 步：按世界观设定由 AI 生成核心角色阵容（复用 character 工作流，不另写提示词）。
     *
     * <p><b>为什么必须在角色卡之前</b>：character 工作流产出的就是角色行 + 逐角色深度档案；
     * 而角色卡步骤（第 4 步）只处理「项目内已存在的角色」，没有角色时它必然返回 0，
     * 但它又是必需步——于是初始化永远卡在角色卡（用户实测现象）。</p>
     *
     * <p><b>幂等</b>：已有角色且非重建 → 直接跳过，绝不覆盖用户手工建的角色；
     * 重建时也只「补生成」（工作流内部按同项目同名幂等跳过），不删既有角色。</p>
     *
     * @param userId    归属用户 ID（日志用）
     *
     * @param projectId 项目 ID
     *
     * @param rebuild   是否全量重建
     *
     * @param wf        日志回调
     *
     * @param castCount 目标核心角色人数（&lt;=0 或越界时回落默认值）
     *
     * @return 本次新增角色数
     */
    private int initCastCharacters(Long userId, Long projectId, boolean rebuild, WorkflowLog wf, int castCount) {
        int target = castCount <= 0 ? INIT_CAST_COUNT : Math.min(castCount, MAX_CAST_COUNT);
        int before = countSpecialCharacters(projectId);
        java.util.Set<String> namesBefore = characterNames(projectId);
        if (before > 0 && !rebuild) {
            info(wf, text("[世界初始化-生成角色] 项目内已有角色 " + before + " 位，跳过生成（需要重造请切「全量重建」）",
                    "[World init · cast] The world already has " + before + " characters, generation skipped"
                            + " (switch to a full rebuild to redo it)"));
            return 0;
        }
        com.holzyn.actor.shared.port.worldgen.WorldGenCastPort castPort = worldGenCastPort();
        if (castPort == null) {
            info(wf, text("[世界初始化-生成角色] 工作流服务未装配，跳过生成（已有角色 " + before + " 位）",
                    "[World init · cast] The workflow service is not wired, generation skipped ("
                            + before + " characters exist)"));
            return 0;
        }
        int settingChars = worldSettingChars(projectId);
        info(wf, text("[世界初始化-生成角色] 目标阵容 " + target + " 位（主角 + 重要配角）；世界观输入 "
                        + settingChars + " 字",
                "[World init · cast] Target cast: " + target + " (protagonist plus major supporting roles);"
                        + " world setting input " + settingChars + " chars"));
        info(wf, text("[世界初始化-生成角色] 阶段一：AI 设计角色阵容（名字/社会定位/重要度/种族/归属）…",
                "[World init · cast] Stage one: the model designs the cast (name, social role, importance,"
                        + " people, affiliation)…"));
        Long taskId;
        try {
            taskId = castPort.startCharacterCast(projectId, true, target);
        } catch (Exception e) {
            log.warn("[世界初始化-生成角色] 工作流任务创建失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-生成角色] 工作流任务创建失败（跳过继续）：" + e.getMessage(),
                    "[World init · cast] Could not create the workflow task (skipped): " + e.getMessage()));
            return 0;
        }
        if (taskId == null) {
            info(wf, text("[世界初始化-生成角色] 工作流任务未返回 ID，跳过生成",
                    "[World init · cast] The workflow task returned no id, generation skipped"));
            return 0;
        }
        info(wf, text("[世界初始化-生成角色] 工作流任务 #" + taskId + " 已创建（阵容设计 → 逐角色深度档案 → 落库）",
                "[World init · cast] Workflow task #" + taskId + " created (cast design, depth archive per"
                        + " character, then persistence)"));
        boolean ok = awaitCastTask(castPort, taskId, wf);
        int after = countSpecialCharacters(projectId);
        int created = Math.max(0, after - before);
        java.util.Set<String> added = characterNames(projectId);
        added.removeAll(namesBefore);
        info(wf, text("[世界初始化-生成角色] " + (ok ? "完成" : "未成功")
                        + "：新增角色 " + created + " 位（现共 " + after + " 位）"
                        + (added.isEmpty() ? "" : "：" + joinNames(added, 12)),
                "[World init · cast] " + (ok ? "Done" : "Did not succeed")
                        + ": " + created + " characters added (" + after + " in total)"
                        + (added.isEmpty() ? "" : ": " + joinNames(added, 12))));
        return created;
    }

    /** 项目内全部角色名集合（用于算出「本次新增了谁」，失败时返回空集合，不影响主流程） */
    private java.util.Set<String> characterNames(Long projectId) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        try {
            for (com.holzyn.actor.shared.dto.character.CharacterProfileView p
                    : characterRepository.profilesOfProject(projectId)) {
                if (p != null && p.name() != null && !p.name().isBlank()) {
                    names.add(p.name());
                }
            }
        } catch (Exception e) {
            log.debug("[世界初始化] 读取角色名单失败（不影响流程）：{}", e.getMessage());
        }
        return names;
    }

    /** Names joined with the separator of the language in scope; long lists keep the total. */
    private static String joinNames(java.util.Collection<String> names, int limit) {
        java.util.List<String> list = new ArrayList<>(names);
        int show = Math.min(limit, list.size());
        String joined = String.join(text("、", ", "), list.subList(0, show));
        return show < list.size()
                ? joined + text("…（共 " + list.size() + " 位）", "… (" + list.size() + " in total)")
                : joined;
    }

    /** 世界观设定总字数（日志里的「输入规模」，让用户能判断 AI 读到的是不是完整设定） */
    private int worldSettingChars(Long projectId) {
        try {
            WorldSettingView s = worldSeedPort.latestSetting(projectId);
            if (s == null) {
                return 0;
            }
            int total = 0;
            for (String part : new String[]{s.getName(), s.getEra(), s.getGeography(), s.getFactions(),
                    s.getMagicSystem(), s.getCulture(), s.getHistory(), s.getFreeText()}) {
                if (part != null) {
                    total += part.length();
                }
            }
            return total;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 等 character 工作流跑到终态（每 2s 查一次，最长 {@link #CAST_WAIT_SECONDS} 秒）。
     *
     * <p>为什么必须阻塞等：初始化是严格顺序流程，角色没落库就跑角色卡只会生成 0 张；
     * 但也不能无限等——超时按未成功处理，用户可在向导里单独重跑该步。</p>
     *
     * @param castPort 角色阵容生成端口
     *
     * @param taskId      任务 ID
     *
     * @param wf          日志回调
     *
     * @return true=任务成功结束
     */
    private boolean awaitCastTask(com.holzyn.actor.shared.port.worldgen.WorldGenCastPort castPort,
                                  Long taskId, WorkflowLog wf) {
        int lastDone = -1;
        long startAt = System.currentTimeMillis();
        for (int tick = 0; tick < CAST_WAIT_SECONDS / 2; tick++) {
            com.holzyn.actor.shared.dto.worldgen.CastProgress progress = null;
            try {
                progress = castPort.progressOf(taskId);
            } catch (Exception e) {
                // 世界库瞬时不可读等偶发问题不该判死：继续下一轮
                log.debug("[世界初始化-生成角色] 任务状态查询失败（继续等待）：{}", e.getMessage());
            }
            if (progress != null) {
                if (progress.succeededNodes() != lastDone && progress.lastSucceededLabel() != null) {
                    lastDone = progress.succeededNodes();
                    info(wf, text("[世界初始化-生成角色] 节点 " + progress.succeededNodes() + "/"
                                    + progress.totalNodes() + "「" + progress.lastSucceededLabel() + "」完成（已耗时 "
                                    + elapsedText(startAt) + "）",
                            "[World init · cast] Node " + progress.succeededNodes() + "/"
                                    + progress.totalNodes() + " \"" + progress.lastSucceededLabel()
                                    + "\" done (" + elapsedText(startAt) + ")"));
                    progress(wf, text("核心角色", "core characters"), progress.succeededNodes(),
                            progress.totalNodes());
                }
                if ("succeeded".equals(progress.status())) {
                    info(wf, text("[世界初始化-生成角色] 工作流全部节点完成，耗时 " + elapsedText(startAt),
                            "[World init · cast] Every workflow node finished in " + elapsedText(startAt)));
                    return true;
                }
                if ("failed".equals(progress.status()) || "canceled".equals(progress.status())) {
                    info(wf, text("[世界初始化-生成角色] 工作流任务 #" + taskId + " 结束状态：" + progress.status()
                                    + "（已耗时 " + elapsedText(startAt) + "）",
                            "[World init · cast] Workflow task #" + taskId + " ended as " + progress.status()
                                    + " (" + elapsedText(startAt) + ")"));
                    return false;
                }
            }
            // 每 30 秒报一次「还在跑」，避免长时间无输出被误读成卡死（角色深度生成按人串行，耗时可达数分钟）
            if (tick > 0 && tick % 15 == 0) {
                info(wf, text("[世界初始化-生成角色] 仍在执行：已等待 " + elapsedText(startAt)
                                + (progress == null || progress.lastSucceededLabel() == null
                                ? "（尚未有节点完成）"
                                : "，最后完成节点「" + progress.lastSucceededLabel() + "」"),
                        "[World init · cast] Still running after " + elapsedText(startAt)
                                + (progress == null || progress.lastSucceededLabel() == null
                                ? " (no node finished yet)"
                                : "; last finished node \"" + progress.lastSucceededLabel() + "\"")));
            }
            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        info(wf, text("[世界初始化-生成角色] 等待超时（" + CAST_WAIT_SECONDS + " 秒），任务可能仍在后台执行",
                "[World init · cast] Waited " + CAST_WAIT_SECONDS + " seconds and gave up waiting; the task may"
                        + " still be running in the background"));
        return false;
    }

    /** 项目内特殊角色数（手建 + AI 生成同口径） */
    private int countSpecialCharacters(Long projectId) {
        try {
            return (int) characterRepository.countActiveOfProject(projectId,
                    com.holzyn.actor.shared.util.NpcRefs.TYPE_SPECIAL);
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * 第 2 步：生成角色结构化角色卡及其 Prompt。
     * rebuild=false → 只补生成未生成的角色卡；rebuild=true → 全量重新生成。
     *
     * @param userId 归属用户 ID（日志用）
     *
     * @param projectId 项目 ID
     *
     * @param rebuild 是否全量重建
     *
     * @param wf 日志回调
     *
     * @return 本次新生成角色卡数
     */
    private int initCharacterCards(Long userId, Long projectId, boolean rebuild, WorkflowLog wf) {
        // Cast characters only: ordinary residents arrive in the next step and are archived by the
        // resident pipeline. Counting them here made this step's verdict drift after it had passed.
        List<com.holzyn.actor.shared.dto.character.CharacterProfileView> chars =
                characterRepository.profilesOfProject(projectId, null,
                        com.holzyn.actor.shared.util.NpcRefs.TYPE_SPECIAL);
        // The player avatar is typed special but is not a cast card: it has no archive and is created
        // on demand, so counting it here would report a permanent gap.
        chars = chars.stream().filter(c -> c != null && !c.player()).toList();
        if (chars.isEmpty()) {
            info(wf, text("[世界初始化-角色卡] 当前项目暂无角色，跳过角色卡生成",
                    "[World init · cards] The world has no character yet, card generation skipped"));
            return 0;
        }
        try {
            java.util.List<String> missingNames = new ArrayList<>();
            int archived = 0;
            for (com.holzyn.actor.shared.dto.character.CharacterProfileView c : chars) {
                if (c == null) {
                    continue;
                }
                if (c.personaJson() != null && !c.personaJson().isBlank()) {
                    archived++;
                } else if (c.name() != null) {
                    // Names only, for the same reason as below: a bare count hides which ones are open.
                    missingNames.add(c.name());
                }
            }
            info(wf, text("[世界初始化-角色卡] 角色 " + chars.size() + " 位：已有档案 " + archived
                            + " 位 / 缺档 " + missingNames.size() + " 位"
                            + (missingNames.isEmpty() ? "" : "（" + joinNames(missingNames, 12) + "）"),
                    "[World init · cards] " + chars.size() + " characters: " + archived + " archived / "
                            + missingNames.size() + " missing"
                            + (missingNames.isEmpty() ? "" : " (" + joinNames(missingNames, 12) + ")")));
            info(wf, text("[世界初始化-角色卡] 开始逐角色生成 11 维角色卡（"
                            + (rebuild ? "全量重新生成" : "仅补生成未建档的") + "，每位一次 AI 调用）…",
                    "[World init · cards] Building the eleven-dimension card per character ("
                            + (rebuild ? "full regeneration" : "only the missing ones")
                            + ", one model call each)…"));
            long startAt = System.currentTimeMillis();
            com.holzyn.actor.shared.dto.character.CardGenerationSummary card = characterProvisionPort.generateCards(projectId, rebuild);
            // Recount: the archive is judged on the character row's persona_json, so the only way to
            // know how many archives exist is to read the rows back.
            int archivedAfter = 0;
            for (com.holzyn.actor.shared.dto.character.CharacterProfileView c
                    : characterRepository.profilesOfProject(projectId, null,
                    com.holzyn.actor.shared.util.NpcRefs.TYPE_SPECIAL)) {
                if (c != null && !c.player() && c.personaJson() != null && !c.personaJson().isBlank()) {
                    archivedAfter++;
                }
            }
            info(wf, text("[世界初始化-角色卡] 完成：本轮新生成 " + card.generated() + " 张"
                            + (card.skipped() > 0 ? "（已有档案跳过 " + card.skipped() + " 张）" : "")
                            + "，世界内共 " + archivedAfter + "/" + chars.size() + " 位有档案（耗时 "
                            + elapsedText(startAt) + "）",
                    "[World init · cards] Done: " + card.generated() + " new cards"
                            + (card.skipped() > 0 ? " (" + card.skipped() + " skipped, already archived)" : "")
                            + ", " + archivedAfter + "/" + chars.size() + " characters archived ("
                            + elapsedText(startAt) + ")"));
            if (card.generated() == 0 && card.skipped() == 0) {
                info(wf, text("[世界初始化-角色卡] 未生成任何角色卡：请确认角色列表不为空、且已配置文本模型",
                        "[World init · cards] No card was generated: check that the cast is not empty and that"
                                + " a text model is configured"));
            }
            if (archivedAfter < chars.size()) {
                info(wf, text("[世界初始化-角色卡] 仍有 " + (chars.size() - archivedAfter)
                                + " 位角色缺档案：本步不通过，可重试（只补缺的，不会重复生成）",
                        "[World init · cards] " + (chars.size() - archivedAfter) + " characters still have no"
                                + " archive, so this step does not pass; a retry fills only the missing ones"));
            }
            progress(wf, text("角色卡", "character cards"), archivedAfter, chars.size());
            // 产出数按「世界里有几张档案」算，而不是「这一轮新写了几张」：
            // 角色阵容工作流落库时可能已经建过档案，重跑时新生成 0 张并不代表世界里没有档案
            return archivedAfter;
        } catch (Exception e) {
            log.warn("[世界初始化-角色卡] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-角色卡] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · cards] Failed (skipped, continuing): " + e.getMessage()));
            return 0;
        }
    }

    // ==================== ③ 字段字典 + 5 个普通 NPC ====================

    /**
     * Resident step: build the field dictionary, then fill the residents.
     *
     * An existing dictionary is reused unless the run rebuilds; resident generation needs it (race and
     * affiliation) plus the worldview.
     *
     * @param userId owner of the AI usage
     *
     * @param projectId project id
     *
     * @param rebuild whether to rebuild from scratch
     *
     * @param wf log sink
     *
     * @param npcCount target resident count, already normalised by the caller
     *
     * @return residents written in this run
     */
    private int initFieldDictAndNpcs(Long userId, Long projectId, boolean rebuild, WorkflowLog wf, int npcCount) {
        int target = InitRunOptions.clampNpcCount(npcCount);
        try {
            boolean hasDict = npcProvisionPort.hasFieldDict(projectId);
            if (hasDict && !rebuild) {
                info(wf, text("[世界初始化-字段字典] 字段字典已存在，跳过拟定",
                        "[World init · taxonomy] The field dictionary already exists, drafting skipped"));
            } else {
                info(wf, text("[世界初始化-字段字典] AI 依据世界观拟定标准字段数据（种族/归属/职业）…",
                        "[World init · taxonomy] The model drafts the standard field data from the world"
                                + " setting (people / affiliation / occupation)…"));
                FieldDictSummary dict = npcProvisionPort.generateAndSaveFieldDict(projectId);
                info(wf, text("[世界初始化-字段字典] 完成：race=" + dict.raceCount()
                                + " / affiliation=" + dict.affiliationCount()
                                + " / occupation=" + dict.occupationCount()
                                + "，主分类=" + dict.primaryField() + "，次分类=" + dict.secondaryField(),
                        "[World init · taxonomy] Done: race=" + dict.raceCount()
                                + " / affiliation=" + dict.affiliationCount()
                                + " / occupation=" + dict.occupationCount()
                                + ", primary=" + dict.primaryField() + ", secondary="
                                + dict.secondaryField()));
            }
        } catch (Exception e) {
            log.warn("[世界初始化-字段字典] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-字段字典] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · taxonomy] Failed (skipped, continuing): " + e.getMessage()));
        }

        // 生成普通居民（依赖字段字典，失败不阻断）
        long startAt = System.currentTimeMillis();
        try {
            info(wf, text("[世界初始化-普通NPC] 目标 " + target + " 位普通居民，开始 AI 生成（分批执行，每批逐条落库校验）…",
                    "[World init · residents] Target " + target + " residents; generation starts in batches,"
                            + " each row validated as it is stored…"));
            List<OrdinaryNpcDraft> drafts = npcProvisionPort.generateDrafts(projectId, target,
                    new NpcProvisionPort.ProgressListener() {
                        @Override
                        public void onStart(int total, int batchSize) {
                            info(wf, text("[世界初始化-普通NPC] 生成开始：目标 " + total + " 个，每批 "
                                            + batchSize + " 个",
                                    "[World init · residents] Generation started: " + total + " target, "
                                            + batchSize + " per batch"));
                        }

                        @Override
                        public void onDraft(OrdinaryNpcDraft d, int index) {
                            info(wf, text("[世界初始化-普通NPC] 已生成 #" + index + "：" + d.name()
                                            + "（" + (d.race() == null ? "" : d.race()) + " / "
                                            + (d.affiliation() == null ? "" : d.affiliation()) + "）",
                                    "[World init · residents] Generated #" + index + ": " + d.name()
                                            + " (" + (d.race() == null ? "" : d.race()) + " / "
                                            + (d.affiliation() == null ? "" : d.affiliation()) + ")"));
                            progress(wf, text("普通居民", "residents"), index, target);
                        }

                        @Override
                        public void onDone(int total, int generated, int failedBatches) {
                            info(wf, text("[世界初始化-普通NPC] 生成结束：共 " + generated + " 个（失败批次 "
                                            + failedBatches + "，耗时 " + elapsedText(startAt) + "）",
                                    "[World init · residents] Generation finished: " + generated
                                            + " produced (" + failedBatches + " failed batches, "
                                            + elapsedText(startAt) + ")"));
                        }
                    });
            if (drafts.isEmpty()) {
                info(wf, text("[世界初始化-普通NPC] 未生成到有效居民，跳过入库",
                        "[World init · residents] No usable resident came back, nothing stored"));
                return 0;
            }
            int saved = npcProvisionPort.saveDrafts(projectId, drafts);
            info(wf, text("[世界初始化-普通NPC] 完成：普通 NPC 已入库 " + saved + " 个（草稿 " + drafts.size() + " 个）",
                    "[World init · residents] Done: " + saved + " residents stored (" + drafts.size()
                            + " drafts)"));
            return saved;
        } catch (Exception e) {
            log.warn("[世界初始化-普通NPC] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-普通NPC] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · residents] Failed (skipped, continuing): " + e.getMessage()));
            return 0;
        }
    }

    // ==================== ④ 全局关系拓扑 ====================

    /**
     * 第 4 步：生成全局关系拓扑（复用关系生成预览 + 批量入库）。
     * rebuild=false → 补充模式（追加）；rebuild=true → 重建模式（清空后写入）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param rebuild 是否全量重建
     *
     * @param wf 日志回调
     *
     * @return 本次写入关系数
     */
    private int initRelations(Long userId, Long projectId, boolean rebuild, WorkflowLog wf) {
        RelationConsistencySummary consistency = reconcileRelations(projectId, wf);
        if (consistency.designed()) {
            info(wf, text("[世界初始化-关系] 关系网落边与一致性校验完成：核心角色间 " + consistency.castEdges()
                            + " 条边 / " + consistency.slots() + " 个槽位，写入 " + consistency.written()
                            + " 行；修正（删除 " + consistency.removed() + " / 降级 " + consistency.retyped()
                            + " / 改龄 " + consistency.agesAdjusted() + "），现存 " + consistency.rows()
                            + " 行，遗留违规 " + consistency.violations() + " 条",
                    "[World init · relations] Relation web written and validated: " + consistency.castEdges()
                            + " edges / " + consistency.slots() + " slots among core characters, "
                            + consistency.written() + " rows written; fixes (removed " + consistency.removed()
                            + " / retyped " + consistency.retyped() + " / age adjusted "
                            + consistency.agesAdjusted() + "), " + consistency.rows() + " rows exist, "
                            + consistency.violations() + " violations remain"));
            for (String note : consistency.notes()) {
                info(wf, text("[世界初始化-关系] 遗留：", "[World init · relations] Remaining: ") + note);
            }
            return consistency.rows();
        }
        try {
            info(wf, text("[世界初始化-关系] 该项目没有关系网（旧世界，或关系网步骤未产出），"
                            + "改按 AI 识别全局关系拓扑（范围=全部角色，" + (rebuild ? "重建" : "补充") + "模式）…",
                    "[World init · relations] This world has no relation web (it is older, or that step"
                            + " produced nothing), so the model infers the whole topology instead (over every"
                            + " character, " + (rebuild ? "rebuild" : "append") + " mode)…"));
            RelationGenerationSummary result = npcProvisionPort.generateProjectRelations(projectId, rebuild);
            if (result.recognized() == 0) {
                info(wf, text("[世界初始化-关系] AI 未识别到角色关系（可能角色过少），跳过入库",
                        "[World init · relations] The model recognised no relation (there may be too few"
                                + " characters), nothing stored"));
                return 0;
            }
            info(wf, text("[世界初始化-关系] 完成：识别 " + result.recognized() + " 条，入库 "
                            + result.added() + " 条",
                    "[World init · relations] Done: " + result.recognized() + " recognised, " + result.added()
                            + " stored"));
            return result.added();
        } catch (Exception e) {
            log.warn("[世界初始化-关系] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-关系] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · relations] Failed (skipped, continuing): " + e.getMessage()));
            return 0;
        }
    }

    /**
     * 第 6 步的落边与校验：关系网设计的边先落表，再按关系目录校正整张拓扑。
     *
     * <p>为什么先落边再校验：边在关系网 JSON 里，不先落表就校验的是一张缺了设计的关系表，
     * 报告出来的「零违规」并不成立。落边幂等（按 {@code (from,to,type)} upsert），重复执行不叠加行。</p>
     *
     * <p>读不到关系网（旧世界，或库不可读）时返回空结果，调用方按「没有设计」处理并退回 AI 识别；
     * 一旦确认有关系网，校验失败只会记一条违规，不会把设计换成一版 AI 猜出来的拓扑。</p>
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     *
     * @return 校验结果（未设计关系网或失败时为 {@link RelationConsistencySummary#NONE}）
     */
    private RelationConsistencySummary reconcileRelations(Long projectId, WorkflowLog wf) {
        try {
            return npcProvisionPort.reconcileRelations(projectId);
        } catch (Exception e) {
            log.warn("[世界初始化-关系] 关系网落边/校验失败（回退到 AI 识别）：{}", e.getMessage());
            info(wf, text("[世界初始化-关系] 关系网落边/校验失败（回退到 AI 识别）：" + e.getMessage(),
                    "[World init · relations] Writing or validating the relation web failed, falling back to"
                            + " model inference: " + e.getMessage()));
            return RelationConsistencySummary.NONE;
        }
    }

    // ==================== ⑤ 开局家族与基因建档 ====================

    /**
     * 当前引擎游戏秒（只读；无时钟行返回 null）。
     *
     * <p><b>为什么走 {@code findClockView} 而不是 {@code clockView}</b>：初始化流程里
     * 「还没有时钟行」是合法中间态（世界尚未挂载），此时不能顺手建一行——建档顺序会被打乱。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 引擎游戏秒；无时钟行返回 null
     */
    private Long currentGameSecond(Long projectId) {
        var clock = worldRuntimePort.findClockView(projectId);
        return clock == null ? null : clock.engineGameSecond();
    }

    /**
     * Family step: growth profiles and genome rows only.
     *
     * Kinship edges are skipped on purpose. The relation web and the resident fill step already wrote every
     * kinship edge, and the relation step validated the caps those edges have to respect; building families by
     * surname here would add edges after that check, and the world would start with relations the validator
     * never saw.
     *
     * @param userId owner of the AI usage
     *
     * @param projectId project id
     *
     * @param wf log sink
     *
     * @return counters, empty when the provider is absent or the pass failed
     */
    private com.holzyn.actor.shared.dto.growth.FamilyGenesisView initFamilyGenesis(
            Long userId, Long projectId, WorkflowLog wf) {
        try {
            info(wf, text("[世界初始化-家族] 补齐成长档案 → 基因建档（不落婚姻与亲子边）…",
                    "[World init · family] Filling growth archives, then genome records (no marriage or"
                            + " parentage edge)…"));
            var r = growthLineagePort.ensureFamilyArchive(userId, projectId, currentGameSecond(projectId));
            info(wf, text("[世界初始化-家族] 完成：补档案 " + r.profilesFixed() + " 人 / 基因档案 "
                            + r.genomes() + " 份；婚姻与亲子边由关系网与补位步骤负责，本步不写",
                    "[World init · family] Done: " + r.profilesFixed() + " archives filled / " + r.genomes()
                            + " genomes stored; marriage and parentage edges belong to the relation web and"
                            + " the resident step, nothing is written here"));
            return r;
        } catch (Exception e) {
            log.warn("[世界初始化-家族] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-家族] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · family] Failed (skipped, continuing): " + e.getMessage()));
            return com.holzyn.actor.shared.dto.growth.FamilyGenesisView.EMPTY;
        }
    }

    // ==================== ⑥ 世界地图 + 住所（按人分配） ====================

    /**
     * Map step: world map regions plus one dwelling per character (AI first, mechanism fallback, no events,
     * failures do not block later steps).
     *
     * Needs the first four steps: dwellings are placed against places and the character roster. The step no
     * longer groups characters into households, so it needs no relation input.
     *
     * @param userId owner of the AI usage
     *
     * @param projectId project id
     *
     * @param wf log sink
     *
     * @return [区域数, 住所数, 入住角色数, 是否 AI（1/0）]；无地点时全 0
     */
    private int[] initWorldMap(Long userId, Long projectId, WorkflowLog wf) {
        try {
            info(wf, text("[世界初始化-地图] 开始生成世界地图与角色住所（AI 主通道 + 机制兜底）…",
                    "[World init · map] Generating the world map and a dwelling per character (model first,"
                            + " mechanical fallback)…"));
            var vo = worldMapGenerationService.generateForInit(userId, projectId);
            if ("skipped".equals(vo.source())) {
                info(wf, text("[世界初始化-地图] ", "[World init · map] ") + vo.message());
                return new int[]{0, 0, 0, 0};
            }
            info(wf, text("[世界初始化-地图] 完成：来源=" + ("ai".equals(vo.source()) ? "AI" : "机制")
                            + "，区域 " + vo.regionCount() + " 个 / 道路 " + vo.roadCount() + " 条 / 摆放 "
                            + vo.placementCount() + " 个 / 住所 " + vo.homeCount() + " 间（" + vo.memberCount()
                            + " 人入住）",
                    "[World init · map] Done: source=" + ("ai".equals(vo.source()) ? "AI" : "mechanical")
                            + ", " + vo.regionCount() + " regions / " + vo.roadCount() + " roads / "
                            + vo.placementCount() + " placements / " + vo.homeCount() + " homes ("
                            + vo.memberCount() + " people housed)"));
            // 语义大纲落库 ≠ 真实地图落库：本步只产出「区域/道路/摆放/住所」的语义账本，
            // 真正的地形·路网·建筑·日程（S1–S5，写 actor_world_map / actor_map_feature /
            // actor_map_road / actor_npc_routine）过去只在页面点「生成地图」时才会跑。
            // 结果：不点按钮的世界 actor_world_map=0、actor_npc_position=0，空间审计 12/12 回退沙盘，
            // 角色在物理空间里等于不存在。这里补上"初始化就绪即后台启动真实地图"，
            // 让"世界能跑"不再依赖一次人工点击。
            kickOffRealMap(projectId, wf);
            return new int[]{vo.regionCount(), vo.homeCount(), vo.memberCount(),
                    "ai".equals(vo.source()) ? 1 : 0};
        } catch (Exception e) {
            log.warn("[世界初始化-地图] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-地图] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · map] Failed (skipped, continuing): " + e.getMessage()));
            return new int[]{0, 0, 0, 0};
        }
    }

    /**
     * 后台启动真实地图生成（S1 地形 → S2 资产 → S3 路网 → S4 落位 → S5 合成落库）。
     *
     * <p><b>为什么必须在这里做</b>：初始化只写「语义大纲」（区域/道路/摆放/住所 + actor_npc_home），
     * 真正给角色坐标的 {@code actor_world_map / actor_map_feature / actor_npc_routine} 由地图管线产出。
     * 过去这一步只有页面点「生成地图」才会触发，于是新建世界在没人点按钮时：
     * 空间审计 {@code sandboxFallback=12/12}、{@code actor_npc_position=0}、12 个角色同一坐标——
     * 角色在物理空间里等于不存在。</p>
     *
     * <p>失败隔离：地图管线是异步的，启动失败只记日志，不阻断初始化；已有地图时不重复生成。</p>
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     */
    private void kickOffRealMap(Long projectId, WorkflowLog wf) {
        try {
            if (mapGenOrchestrator.hasMap(projectId)) {
                info(wf, text("[世界初始化-地图] 已存在真实地图，跳过后台生成",
                        "[World init · map] A real map already exists, background generation skipped"));
                return;
            }
            Long mapId = mapGenOrchestrator.generate(projectId, null);
            info(wf, text("[世界初始化-地图] 已后台启动真实地图生成（mapId=" + mapId
                            + "，S1–S5，约数分钟）；完成前角色坐标为空、空间审计会回退沙盘，属预期中间态",
                    "[World init · map] Real map generation started in the background (mapId=" + mapId
                            + ", stages S1 to S5, a few minutes); until it finishes character positions are"
                            + " empty and the space audit falls back to the sandbox, which is expected"));
        } catch (Exception e) {
            log.warn("[世界初始化-地图] 后台启动真实地图失败（不影响初始化）：{}", e.getMessage());
            info(wf, text("[世界初始化-地图] 后台启动真实地图失败（不影响初始化）：" + e.getMessage(),
                    "[World init · map] Could not start real map generation (the init continues): "
                            + e.getMessage()));
        }
    }

    // ==================== ⑥ 世界时间 ====================
    /**
     * 第 5 步：根据世界观信息（历史脉络/时代背景）由 AI 推断当前世界历时间点并设置
     * （不从零开始计算）。换算为 gameSecond 后设置起始游戏时刻（worldStartGameHour）与真实锚点
     * （worldStartAt 反推补足时分秒），使「当前」世界时间即推断结果并继续流动。
     *
     * <p><b>失败口径</b>：AI 不可用、输出无法解析、或写库失败都不能把整个初始化拦在这一步——
     * 世界时间是「引擎推进的起点」，卡在这里等于这个世界永远跑不起来。因此推断失败时按世界观文本
     * 里出现的年代（或世界历元年）落一个确定性起点，并在步骤摘要里标注「兜底」，用户可在设置页
     * 重新校准。只有连兜底起点都写不进去（数据库不可用）才判本步失败。</p>
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     *
     * @return 世界时间结果（{@code text}=「未设置」表示兜底也失败）
     */
    private WorldTimeOutcome initWorldTime(Long userId, Long projectId, WorkflowLog wf) {
        WorldSettingView ws = worldSeedPort.latestSetting(projectId);
        if (ws == null) {
            info(wf, text("[世界初始化-时间] 当前项目无世界观设定，跳过世界时间设置",
                    "[World init · time] The world has no setting yet, world time stays unset"));
            return WorldTimeOutcome.unset();
        }
        // 已经锚定过就不再推断：世界历起点是世界的「原点」，重跑初始化不该把它拨到另一个年代
        // （校准/拨钟是设置页的显式操作）。也不重复消耗一次 AI 推断。
        var existing = worldRuntimePort.findClockView(projectId);
        if (existing != null && existing.engineGameSecond() != null && existing.engineGameSecond() > 0) {
            String text = existing.gameTimeText() == null ? "" : existing.gameTimeText();
            log.info("[世界时间推断] 世界时间已存在（{}），跳过推断：项目={}", text, projectId);
            info(wf, text("[世界初始化-时间] 世界时间已设置为 " + text + "，跳过重新推断（需要调整请在设置页校准）",
                    "[World init · time] World time is already set to " + text + ", inference skipped"
                            + " (recalibrate on the settings page to change it)"));
            return new WorldTimeOutcome(text, false);
        }
        long start = System.currentTimeMillis();
        log.info("[世界时间推断] 任务开始：项目={}", projectId);
        Exception lastError = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                String history = (ws.getHistory() == null || ws.getHistory().isBlank())
                        ? (ws.getFreeText() == null ? "" : ws.getFreeText()) : ws.getHistory();
                Map<String, Object> ph = Map.of(
                        "world_name", nvl(ws.getName()),
                        "genre", nvl(com.holzyn.actor.shared.view.WorldCategory.labelOf(ws.genre(),
                                ws.language())),
                        "era", nvl(ws.getEra()),
                        "history", truncate(history, HISTORY_MAX));
                String prompt = promptCatalog.render(userId, projectId, PromptCatalog.CODE_WORLD_TIME_INFER,
                        PromptVars.fromMap(ph));
                AiChatRequest req = new AiChatRequest(null, List.of(
                        new AiChatRequest.ChatMessage("system", promptCatalog.systemMessage(userId, projectId,
                                PromptCatalog.CODE_WORLD_TIME_INFER, PromptVars.fromMap(ph))),
                        new AiChatRequest.ChatMessage("user", prompt)), 0.3, TIME_MAX_TOKENS, true);
                AiChatResult result = traceContextPort.traceAiCall("world_time_infer", null, () ->
                        aiChatGateway.chatCompletion(userId, projectId, null, req));
                usageMeter.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                        result.model(), "world_time_infer", result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(),
                        (int) (System.currentTimeMillis() - start)));
                int[] inferred = parseWorldTime(result.content());
                int offsetDays = startOffsetDays(projectId, ws.getName());
                int[] t = shiftCalendar(inferred, offsetDays);
                long gameSecond = com.holzyn.actor.shared.util.WorldTimeText.calendarToGameSecond(
                        t[0], t[1], t[2], t[3], t[4], t[5]);
                // 设置世界起点 = 推断时间（时间口径统一）：世界时间权威 = 引擎推进位置，
                // 故此处直接校准引擎位置并把真实锚点重基到该时刻——此前只设锚点（引擎位置仍为 0），
                // 世界实际从 0001年01月01日 00时00分 起跑而时钟显示推断时间，AI 提示词时间感 / 昼夜
                // 光照 / 深夜晚判定与玩家可见时钟互不一致（双时间源缺陷的起点）。
                worldRuntimePort.alignTo(projectId, gameSecond);
                String text = formatWorldTimeText(t, englishNow());
                log.info("[世界时间推断] 第 {} 次成功：耗时 {}ms，gameSecond={}，当前世界时间={}（起始日期确定性偏移 {} 天）",
                        attempt, System.currentTimeMillis() - start, gameSecond, text, offsetDays);
                info(wf, text("[世界初始化-时间] 完成：AI 依据世界观推断当前世界时间 = " + text
                                + "（世界起点已设为该时刻：引擎推进位置与时钟同步，不再从零开始计算；"
                                + "日期已按世界身份做 ±" + MAX_START_OFFSET_DAYS + " 天内的确定性微调，"
                                + "保证不同世界的起始历法不会重合）",
                        "[World init · time] Done: the model inferred the current world date as " + text
                                + " (the world starts there, so the engine position and the clock agree and"
                                + " the calendar no longer begins at year one; the date carries a deterministic"
                                + " offset of up to " + MAX_START_OFFSET_DAYS + " days derived from the world's"
                                + " identity, so two worlds never share a starting date)"));
                return new WorldTimeOutcome(text, false);
            } catch (Exception e) {
                lastError = e;
                if (!retryable(e)) {
                    // 写库/装配类错误重试没有意义：同一句 SQL 再跑一次还是同样的结果。
                    log.warn("[世界时间推断] 第 {} 次失败（不可重试，改用兜底起点）：{}", attempt, describe(e));
                    break;
                }
                log.warn("[世界时间推断] 第 {} 次失败: {}", attempt, describe(e));
            }
        }
        return fallbackWorldTime(projectId, ws, wf, lastError);
    }

    /**
     * 世界时间推断失败后的确定性兜底：按世界观文本里的年代落一个起点，并校准世界时钟。
     *
     * <p>为什么兜底不是「从元年起算」：那正是这套时间口径要修的缺陷——世界从 0001 年起跑，
     * AI 提示词里的时间感与世界观设定的时代完全脱节。这里优先取文本里出现的年代（如「第三纪元」
     * 「公元 1024 年」），取不到才退回世界历元年 01 月 01 日 08:00，并且一定会写进时钟，
     * 保证后续步骤与引擎有可用的时间起点。</p>
     *
     * @param projectId 项目 ID
     *
     * @param ws        世界观设定（提供年代文本）
     *
     * @param wf        日志回调
     *
     * @param cause     触发兜底的原因（可为空）
     *
     * @return 兜底结果（写不进去时 {@code text} 为「未设置」）
     */
    private WorldTimeOutcome fallbackWorldTime(Long projectId, WorldSettingView ws, WorkflowLog wf,
                                               Exception cause) {
        int offsetDays = startOffsetDays(projectId, ws.getName());
        int[] t = shiftCalendar(guessWorldTime(ws), offsetDays);
        String text = formatWorldTimeText(t, englishNow());
        String reason = cause == null ? text("未知原因", "unknown reason") : describe(cause);
        try {
            long gameSecond = com.holzyn.actor.shared.util.WorldTimeText.calendarToGameSecond(
                    t[0], t[1], t[2], t[3], t[4], t[5]);
            worldRuntimePort.alignTo(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界时间推断] 兜底起点写入失败：{}（原因：{}）", describe(e), reason);
            info(wf, text("[世界初始化-时间] 世界时间未能写入：" + describe(e)
                            + "（可在设置页手动校准世界时间后继续）",
                    "[World init · time] World time could not be written: " + describe(e)
                            + " (set it manually on the settings page and continue)"));
            return WorldTimeOutcome.unset();
        }
        log.warn("[世界时间推断] AI 推断失败，已用兜底起点 {}（起始偏移 {} 天，原因：{}）", text, offsetDays, reason);
        info(wf, text("[世界初始化-时间] AI 推断失败，已用兜底起点 " + text
                        + "（取自世界观年代文本或世界历元年；可在设置页重新校准）",
                "[World init · time] The inference failed, so the fallback start " + text + " is used (taken"
                        + " from the era text of the setting or from year one of the world calendar; it can"
                        + " be recalibrated on the settings page)"));
        return new WorldTimeOutcome(text, true);
    }

    /**
     * 起始历法的确定性偏移天数（同一世界永远同值，不同世界几乎必然不同）。
     *
     * <p>只用「项目 ID + 世界观名」做种子：项目 ID 单调递增，保证连续新建的同类世界落在不同日期；
     * 世界观名让同一年代的不同世界也不会重叠。符号由种子奇偶决定，量级由模运算给出，
     * 因此取值落在 {@code [-MAX_START_OFFSET_DAYS, +MAX_START_OFFSET_DAYS]}，可复现、可单测。</p>
     *
     * @param projectId 项目 ID
     *
     * @param worldName 世界观名（可空）
     *
     * @return 偏移天数（正负均可，0 也合法）
     */
    static int startOffsetDays(long projectId, String worldName) {
        long seed = projectId * 1_000_003L + (worldName == null ? 0 : worldName.hashCode());
        int magnitude = (int) Math.floorMod(seed, (long) MAX_START_OFFSET_DAYS + 1);
        return (seed & 1L) == 0L ? magnitude : -magnitude;
    }

    /**
     * 把起始历法按天平移（月/日随时，年只在跨年时顺延，见 {@link #MAX_START_OFFSET_DAYS}）。
     *
     * <p>按时分秒原样保留的原因：偏移只解决「不同世界别落在同一天」，不该顺手改掉 AI 判断的
     * 昼夜时刻（开局撞深夜会被夜间作息判定吃掉半个白天）。</p>
     *
     * @param t          长度为 6 的数组 [年, 月, 日, 时, 分, 秒]
     *
     * @param offsetDays 偏移天数（正=向后，负=向前）
     *
     * @return 平移后的新数组（不修改入参）
     */
    static int[] shiftCalendar(int[] t, int offsetDays) {
        if (offsetDays == 0) {
            return new int[]{t[0], t[1], t[2], t[3], t[4], t[5]};
        }
        long dayIndex = (long) (t[0] - 1) * 360L + (long) (t[1] - 1) * 30L + (t[2] - 1) + offsetDays;
        // 世界历没有第 0 年：向前平移越过元年时停在元年元旦，而不是产出非法日期
        dayIndex = Math.max(0L, dayIndex);
        return new int[]{
                (int) (dayIndex / 360L + 1),
                (int) (dayIndex % 360L / 30L + 1),
                (int) (dayIndex % 30L + 1),
                t[3], t[4], t[5]
        };
    }

    /**
     * 兜底世界时间的确定性推导：年取世界观文本里第一个可识别的年代，月日时取固定值。
     *
     * @param ws 世界观设定
     *
     * @return 长度为 6 的数组 [年, 月, 日, 时, 分, 秒]
     */
    static int[] guessWorldTime(WorldSettingView ws) {
        int year = 1;
        for (String text : new String[]{ws.getEra(), ws.getHistory(), ws.getFreeText()}) {
            Integer parsed = firstYear(text);
            if (parsed != null) {
                year = Math.max(1, Math.min(999999, parsed));
                break;
            }
        }
        // 08:00 起局：让「当前世界时间」落在白天，避免一开局就撞上深夜判定与夜间作息
        return new int[]{year, 1, 1, 8, 0, 0};
    }

    /**
     * 从文本中取第一个年代数字（支持「第三纪元」「公元 1024 年」「1024年」「公元前 300 年」等写法）。
     *
     * <p>只做「第一个可识别年代」这一件事：兜底时间本来就是近似值，这里再猜月日时只会让结果更难解释。
     * 阿拉伯数字优先，其次把「第三纪元」这类汉字序数换算成数字。</p>
     *
     * @param text 文本（可空）
     *
     * @return 年代数字；没有可识别年代返回 {@code null}
     */
    private static Integer firstYear(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        java.util.regex.Matcher digits = YEAR_DIGITS.matcher(text);
        if (digits.find()) {
            for (int group = 1; group <= digits.groupCount(); group++) {
                String value = digits.group(group);
                if (value != null) {
                    return Integer.parseInt(value);
                }
            }
        }
        java.util.regex.Matcher chinese = YEAR_CHINESE.matcher(text);
        if (chinese.find()) {
            String value = chinese.group(1) != null ? chinese.group(1) : chinese.group(2);
            return chineseNumber(value);
        }
        return null;
    }

    /** 年代写法（阿拉伯数字；顺序有意义：先认「第 N 纪元 / 公元 N 年 / N 年」，避免把「3 个部族」当年代） */
    private static final java.util.regex.Pattern YEAR_DIGITS = java.util.regex.Pattern.compile(
            "第\\s*([0-9]{1,6})\\s*(?:纪元|世纪|代)|(?:公元|纪元|历)\\s*([0-9]{1,6})\\s*年?|([0-9]{1,6})\\s*年");

    /** 年代写法（汉字序数：「第三纪元」「公元一〇二四年」） */
    private static final java.util.regex.Pattern YEAR_CHINESE = java.util.regex.Pattern.compile(
            "第\\s*([一二三四五六七八九十百千零〇]{1,6})\\s*(?:纪元|世纪|代)"
                    + "|(?:公元|纪元|历)\\s*([一二三四五六七八九十百千零〇]{1,6})\\s*年");

    /** 汉字数字字符表（下标即数值） */
    private static final String CHINESE_DIGITS = "零一二三四五六七八九";

    /**
     * 汉字数字转整数（覆盖兜底时间可能出现的写法：一〇二四 / 三百 / 二十三 / 十）。
     *
     * @param text 汉字数字（非空）
     *
     * @return 数值；含无法识别的字符时返回 {@code null}
     */
    static Integer chineseNumber(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        boolean hasUnit = text.indexOf('十') >= 0 || text.indexOf('百') >= 0 || text.indexOf('千') >= 0;
        if (!hasUnit) {
            // 逐位写法（一〇二四 = 1024）：没有单位字时每一位都是十进制位
            int value = 0;
            for (char c : text.toCharArray()) {
                int digit = chineseDigit(c);
                if (digit < 0) {
                    return null;
                }
                value = value * 10 + digit;
            }
            return value;
        }
        int value = 0;
        int pending = 0;
        for (char c : text.toCharArray()) {
            int digit = chineseDigit(c);
            if (digit >= 0) {
                pending = digit;
                continue;
            }
            int unit = switch (c) {
                case '十' -> 10;
                case '百' -> 100;
                case '千' -> 1000;
                default -> -1;
            };
            if (unit < 0) {
                return null;
            }
            value += (pending == 0 ? 1 : pending) * unit;
            pending = 0;
        }
        return value + pending;
    }

    /**
     * 单个汉字数字的数值（{@code 零/〇} 都是 0）。
     *
     * @param c 字符
     *
     * @return 数值；不是数字字符返回 -1
     */
    private static int chineseDigit(char c) {
        if (c == '〇') {
            return 0;
        }
        return CHINESE_DIGITS.indexOf(c);
    }

    /** 世界时间文本（供步骤摘要与日志统一格式） */
    private static String formatWorldTimeText(int[] t) {
        return formatWorldTimeText(t, false);
    }

    /**
     * World date text in the given language (used by the init summary and its log line).
     *
     * <p>The Chinese branch keeps the spaced form it has always used; the English one follows the
     * {@code year 1347, month 7, day 19, 06:00} shape of the rest of the English surface.</p>
     *
     * @param t year, month, day, hour, minute
     *
     * @param english true to render in English
     *
     * @return date text
     */
    static String formatWorldTimeText(int[] t, boolean english) {
        if (english) {
            return String.format("year %d, month %d, day %d, %02d:%02d", t[0], t[1], t[2], t[3], t[4]);
        }
        return String.format("%d 年 %d 月 %d 日 %02d 时 %02d 分", t[0], t[1], t[2], t[3], t[4]);
    }

    /**
     * 异常是否值得重试。
     *
     * <p>只重试「同样的调用可能这次成功」的错误（AI 超时、网络抖动、输出不合规）；写库异常
     * （{@link org.springframework.dao.DataAccessException}）重试必然同样失败，只会把日志刷两遍
     * 并把初始化多拖几秒。</p>
     *
     * @param e 异常
     *
     * @return true=可重试
     */
    private static boolean retryable(Exception e) {
        return !(e instanceof org.springframework.dao.DataAccessException);
    }

    /** 异常摘要（用户可见的一句话，避免把整个栈塞进工作流日志） */
    private static String describe(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    /**
     * 世界时间推断结果。
     *
     * @param text      世界历时间文本；「未设置」表示连兜底起点都写不进去
     *
     * @param estimated true=兜底起点（AI 推断未成功），false=AI 推断结果
     */
    private record WorldTimeOutcome(String text, boolean estimated) {

        /** Sentinel used when even the fallback start point could not be written. */
        static final String UNSET = "未设置";

        /** 兜底也失败时的统一表示 */
        static WorldTimeOutcome unset() {
            return new WorldTimeOutcome(UNSET, true);
        }
    }

    /**
     * 解析 AI 世界时间推断输出为 [年, 月, 日, 时, 分, 秒]（容错：字段缺失/非法回退默认值）。
     *
     * @param content AI 输出
     *
     * @return 长度为 6 的数组
     */
    static int[] parseWorldTime(String content) {
        String json = JsonUtil.extractJson(content);
        if (json == null) {
            throw new BizException("AI 未返回有效 JSON");
        }
        JsonNode root;
        try {
            root = new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new BizException("AI 世界时间输出 JSON 解析失败");
        }
        return new int[]{
                clampInt(root, "year", 1, 1, 999999),
                clampInt(root, "month", 1, 1, 12),
                clampInt(root, "day", 1, 1, 30),
                clampInt(root, "hour", 0, 0, 23),
                clampInt(root, "minute", 0, 0, 59),
                clampInt(root, "second", 0, 0, 59)
        };
    }

    /** 取整数节点并夹取范围（缺省用 def）。 */
    private static int clampInt(JsonNode root, String field, int def, int min, int max) {
        int v = root.path(field).asInt(def);
        return Math.max(min, Math.min(max, v));
    }

    // ==================== ⑥ 知识向量化 ====================

    /**
     * 第 6 步：将知识库中的世界观文件尝试向量化（embedding 未配置时内部降级空数组，不抛错）。
     *
     * @param userId 归属用户 ID（日志用）
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     *
     * @return 本次完成向量化的文档数
     */
    private int initKnowledgeVectorize(Long userId, Long projectId, WorkflowLog wf) {
        try {
            info(wf, text("[世界初始化-向量化] 开始尝试向量化知识库文档…",
                    "[World init · vectors] Vectorising the knowledge documents…"));
            int done = knowledgeIngestPort.vectorizeAll(projectId);
            info(wf, text("[世界初始化-向量化] 完成：" + done + " 条文档已向量化"
                            + (done == 0 ? "（无文档或已全部向量化/未配置 embedding）" : ""),
                    "[World init · vectors] Done: " + done + " documents vectorised"
                            + (done == 0 ? " (no documents, all already vectorised, or no embedding model"
                            + " configured)" : "")));
            return done;
        } catch (Exception e) {
            log.warn("[世界初始化-向量化] 失败（跳过继续）：{}", e.getMessage());
            info(wf, text("[世界初始化-向量化] 失败（跳过继续）：" + e.getMessage(),
                    "[World init · vectors] Failed (skipped, continuing): " + e.getMessage()));
            return 0;
        }
    }

    // ==================== 工具 ====================

    /** 工作流日志（后端终端已输出）。 */
    private void info(WorkflowLog wf, String message) {
        if (wf != null) {
            try {
                wf.info(message);
            } catch (Exception e) {
                log.warn("工作流日志推送失败: {}", e.getMessage());
            }
        }
    }

    /** 工作流阶段（同时后端终端输出）。 */
    private void stage(WorkflowLog wf, String name, int index, int total) {
        log.info("[工作流] 阶段 {}/{}：{}", index, total, name);
        if (wf != null) {
            try {
                wf.stage(name, index, total);
            } catch (Exception e) {
                log.warn("工作流阶段推送失败: {}", e.getMessage());
            }
        }
    }

    /** 子进度（某一步内部的「已做/目标」；实现方不支持时由接口默认降级为一行日志）。 */
    private void progress(WorkflowLog wf, String label, int current, int total) {
        if (wf == null) {
            return;
        }
        try {
            wf.progress(label, current, total);
        } catch (Exception e) {
            log.warn("工作流子进度推送失败: {}", e.getMessage());
        }
    }

    /** 耗时文本（秒 / 分秒），用于日志里的「已耗时」。 */
    private static String elapsedText(long startAt) {
        return elapsedTextOf(System.currentTimeMillis() - startAt);
    }

    /**
     * Elapsed time text for the init log, in the request language.
     *
     * <p>The unit words are part of the sentence the reader sees, so an English run must not print
     * {@code 1 分 54 秒} in the middle of an English line.</p>
     *
     * @param ms elapsed milliseconds
     *
     * @return elapsed text
     */
    static String elapsedTextOf(long ms) {
        if (ms < 1000L) {
            return ms + "ms";
        }
        long seconds = ms / 1000L;
        if (englishNow()) {
            return seconds < 60L ? seconds + "s" : (seconds / 60L) + "m " + (seconds % 60L) + "s";
        }
        if (seconds < 60L) {
            return seconds + " 秒";
        }
        return (seconds / 60L) + " 分 " + (seconds % 60L) + " 秒";
    }

    /** Whether the current request renders in English. */
    private static boolean englishNow() {
        return com.holzyn.actor.shared.i18n.LocalizedText.isEnglish(
                com.holzyn.actor.shared.i18n.RequestLanguage.current());
    }

    /** null 安全取字符串。 */
    private String nvl(String s) {
        return s == null ? "" : s;
    }

    /** 字符串截断（null 安全）。 */
    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
