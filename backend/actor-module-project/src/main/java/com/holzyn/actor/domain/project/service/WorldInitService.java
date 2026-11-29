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

import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.dto.FieldDictSummary;
import com.holzyn.actor.shared.dto.OrdinaryNpcDraft;
import com.holzyn.actor.shared.dto.RelationGenerationSummary;
import com.holzyn.actor.shared.port.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.CrowdProgressListener;
import com.holzyn.actor.shared.port.CrowdProvisionPort;
import com.holzyn.actor.shared.port.RelationProvisionPort;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.dto.PromptVars;
import com.holzyn.actor.shared.port.KnowledgeIngestPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.shared.dto.WorldLocationCommand;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.dto.WorldSettingView;
import com.holzyn.actor.shared.port.WorldSeedPort;
import com.holzyn.actor.shared.port.WorldRuntimePort;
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
 * ② 按世界观设定由 AI 生成核心角色阵容（复用 character 工作流；角色卡的前置，缺了必卡角色卡）；
 * ③ 生成角色结构化角色卡及其 Prompt（复用角色卡生成，默认跳过已生成 / 重建时全量）；
 * ④ 生成普通型 NPC 字段字典，再生成 5 个普通 NPC（复用字段字典拟定保存 + 居民生成入库）；
 * ⑤ 生成全局关系拓扑（复用关系生成预览 + 批量入库）；
 * ⑥ 生成世界地图 + 角色住所（AI 地图生成 + 同居共宅分组，机制兜底）；
 * ⑦ 根据世界观信息（历史脉络/时代背景）由 AI 推断当前世界历时间点并设置（不从零开始）；
 * ⑧ 将知识库中的世界观文件尝试向量化。</p>
 * <p>执行策略：全自动一次跑完；任一步骤失败不阻断后续（记录日志后跳过继续）。
 * rebuild=false 时对已生成数据采取幂等跳过（地点合并新增/角色卡补缺/字段字典与居民已存在则跳过/关系补充模式/已向量化跳过）；
 * rebuild=true 时全量重建（地点整表替换/角色卡全量重生成/字段字典与居民重建/关系重建模式/世界时间覆盖/向量化重跑）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldInitService {

    /** 初始化生成的普通型 NPC 数量（默认 5 个；调用方可按世界规模覆盖） */
    static final int INIT_NPC_COUNT = 5;

    /** 核心角色默认人数（未显式指定时按 6 位生成：1 位主角 + 5 位重要配角） */
    static final int INIT_CAST_COUNT = 6;

    /** 核心角色人数上限（一次初始化最多造这么多主角级角色，防止误填烧掉过多 AI 额度） */
    static final int MAX_CAST_COUNT = 20;

    /** 普通居民人数上限 */
    static final int MAX_NPC_COUNT = 40;

    /**
     * 单次初始化的运行参数（世界规模）。
     *
     * <p>为什么单独收成一个 record 而不是给每个方法加两个 int：核心角色与普通居民人数会同时穿过
     * {@link #runInit} / {@link #runStep} / {@link #executeStep} 三层，逐个加参会让签名越来越长，
     * 且后续再想加「是否生成地图」这类开关时又要全链路改一遍。收成参数对象后，新增开关只改这一处。</p>
     *
     * @param castCount 核心角色目标人数（&lt;=0 或越界时回落到默认值，上限 {@link #MAX_CAST_COUNT}）
     *
     * @param npcCount 普通居民目标人数（&lt;0 时回落到默认值，上限 {@link #MAX_NPC_COUNT}）
     */
    public record InitRunOptions(int castCount, int npcCount) {

        /** 默认规模（与历史行为一致：普通居民 5 人，核心角色由本版起可控） */
        public static final InitRunOptions DEFAULT = new InitRunOptions(INIT_CAST_COUNT, INIT_NPC_COUNT);

        /**
         * 规整人数区间。
         *
         * <p>容错放在构造器而不是调用方：API 层、命令行、内部重试三条入口都可能传 0 / 负数 /
         * 超大值，逐个入口校验迟早漏一个，最终表现为「AI 生成 0 个角色」或「一次生成 500 个」。</p>
         */
        public InitRunOptions {
            castCount = castCount <= 0 ? INIT_CAST_COUNT : Math.min(castCount, MAX_CAST_COUNT);
            npcCount = npcCount < 0 ? INIT_NPC_COUNT : Math.min(npcCount, MAX_NPC_COUNT);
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
     * 角色卡生成与建档计数（入边批次：原直连 {@code CharacterCardService} / {@code CharacterService}）。
     */
    private final CharacterCommandPort characterProvisionPort;
    /** 关系拓扑供给端口（原直连 {@code CharacterRelationService}）。 */
    private final RelationProvisionPort relationProvisionPort;
    /** 普通居民供给端口（原直连 {@code OrdinaryNpcService}）。 */
    private final CrowdProvisionPort crowdProvisionPort;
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
    private final com.holzyn.actor.shared.port.WorldSettingPort worldSettingPort;
    private final ObjectMapper objectMapper;

    /** 地图生成端口（M1：AI 地图生成 + 住所；初始化第 5 步调用，机制兜底不阻断） */
    private final com.holzyn.actor.shared.port.MapGenerationPort worldMapGenerationService;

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
    private final org.springframework.beans.factory.ObjectProvider<com.holzyn.actor.shared.port.WorldGenCastPort>
            worldGenCastPortProvider;

    /**
     * 真实地图管线（S1–S5，写 actor_world_map / actor_map_feature / actor_npc_routine）。
     *
     * <p>字段注入（{@code required=false}）而不是构造器参数：AGENTS §8.1.2 禁止改既有构造器签名。
     * 未装配时初始化照常完成，只是不会自动产出真实地图（退化为「页面点生成地图」的旧行为）。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.shared.port.MapGenerationPort mapGenOrchestrator;

    /**
     * 开局供给（V1.2 M×I 对接）：初始化末尾给新世界的角色发随身家伙、给地点铺货。
     *
     * <p><b>为什么必须在初始化末尾补一次</b>：供给原本只挂在「打开世界」上，而新建世界的
     * 真实顺序是「建空世界 → 立刻自动打开（此时一个人都没有）→ 初始化才把角色和地点造出来」。
     * 只挂打开时，整世界第一次跑起来时所有人都是赤手空拳，直到用户关掉再打开一次才补上。
     * 供给本身按 {@code provision:{holder}:{item}:{bag|worn}} 幂等，重复调用是 no-op。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.shared.port.ItemProvisionPort itemProvisionPort;

    /**
     * 开局家族与基因建档（第 ⑤ 步）。
     *
     * <p>字段注入（{@code required=false}）而不是构造器参数：本类构造器由
     * {@code @RequiredArgsConstructor} 生成，AGENTS 8.1.2 禁止改既有构造器签名
     * （会打断既有测试的构造点）。未装配时第 ⑤ 步直接跳过，不影响其余步骤。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.shared.port.GrowthLineagePort growthLineagePort;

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
     * 角色阵容生成端口的延迟解析入口（与构造器参数配套，见字段注释）。
     *
     * <p>每次调用都走 {@code getIfAvailable()}：插件未装配时返回 {@code null}，
     * 初始化第 ② 步因此可以「跳过并继续」，而不是让整个向导起不来。</p>
     *
     * @return 端口实现；未装配返回 {@code null}
     */
    private com.holzyn.actor.shared.port.WorldGenCastPort worldGenCastPort() {
        return worldGenCastPortProvider == null ? null : worldGenCastPortProvider.getIfAvailable();
    }

    /**
     * 玩家同构（V1.2 M0 §4.4.3 / R4）：初始化末尾幂等创建 {@code controller='player'} 的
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
        long taskStart = System.currentTimeMillis();
        InitRunOptions opts = options == null ? InitRunOptions.DEFAULT : options;
        info(wf, "[世界初始化] 任务开始：项目=" + projectId + "，模式=" + (rebuild ? "全量重建" : "跳过已生成（幂等）")
                + "，规模=核心角色 " + opts.castCount() + " 位 / 普通居民 " + opts.npcCount() + " 位");
        RunAccumulator acc = new RunAccumulator();
        boolean aborted = false;
        for (WorldInitStep step : WorldInitStep.values()) {
            if (aborted) {
                info(wf, "[世界初始化] 已中止，跳过第 " + step.index() + " 步「" + step.label()
                        + "」（前置必需步骤未完成，严格顺序不允许继续）");
                continue;
            }
            if (!rebuild && satisfied(projectId, step)) {
                info(wf, "[世界初始化] 第 " + step.index() + " 步「" + step.label()
                        + "」数据已存在，跳过（需要重做请切「全量重建」）");
                continue;
            }
            stage(wf, step.label(), step.index(), WorldInitStep.total());
            StepOutcome outcome = executeStep(userId, projectId, step, rebuild, wf, acc, opts);
            if (!outcome.ok() && step.required()) {
                aborted = true;
                info(wf, "[世界初始化] 第 " + step.index() + " 步「" + step.label()
                        + "」是必需步骤且执行失败：后续步骤不再执行（修复后可从本步继续）");
            }
        }
        if (!aborted) {
            ensurePlayerCharacter(projectId, userId, wf);
            provisionOpeningItems(projectId, wf);
        }
        info(wf, "[世界初始化] 任务结束：耗时 " + (System.currentTimeMillis() - taskStart) + "ms，" + acc.summary());
        return new WorldInitResultVO(projectId, acc.locations, acc.cast, acc.cards, acc.npcs, acc.relations,
                acc.gameTimeText == null ? "未设置" : acc.gameTimeText, acc.vectorized);
    }

    /**
     * 初始化末尾确保玩家角色存在（V1.2 M0；失败不阻断世界初始化）。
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
                info(wf, "[世界初始化] 玩家角色就绪：" + name + "（npc:" + playerId + "）");
            }
        } catch (Exception e) {
            log.warn("[世界初始化] 玩家角色创建失败（不影响世界初始化，下次对话入口重试）: project={} : {}",
                    projectId, e.getMessage());
            info(wf, "[世界初始化] 玩家角色创建失败（可继续，进入对话时会重试）：" + e.getMessage());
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
        if (itemProvisionPort == null) {
            return;
        }
        try {
            com.holzyn.actor.shared.dto.ProvisionReportView report =
                    itemProvisionPort.provision(projectId, 0L);
            if (report == null || report.noop()) {
                return;
            }
            String line = "[世界初始化] 开局供给：角色 " + report.characters() + " 位 / 地点 "
                    + report.locations() + " 处 / 发放 " + report.grants() + " 笔 / 上身 "
                    + report.worn() + " 件";
            log.info("{}", line);
            info(wf, line);
        } catch (Exception e) {
            log.warn("[世界初始化] 开局供给失败（不影响世界初始化，下次打开世界会补）: project={} : {}",
                    projectId, e.getMessage());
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
        WorldInitStep step = WorldInitStep.of(stepCode)
                .orElseThrow(() -> new BizException(400, "未知的初始化步骤：" + stepCode));
        // 同一世界同一时刻只允许一个初始化步骤在执行：刷新页面会让前端重新发起当前步骤，
        // 若不拦，同一个 AI 步骤会被跑两遍（既烧钱又可能写重）。前端收到 409 后改为轮询等它结束。
        if (isInitRunning(projectId)) {
            throw new BizException(409, "「" + step.label()
                    + "」这一步正在执行中（可能由上一个页面发起），请等待它结束后刷新状态");
        }
        ensurePreviousRequiredSatisfied(projectId, step);
        RunAccumulator acc = new RunAccumulator();
        stage(wf, step.label(), step.index(), WorldInitStep.total());
        StepOutcome outcome = executeStep(userId, projectId, step, rebuild, wf, acc,
                options == null ? InitRunOptions.DEFAULT : options);
        if (!outcome.ok()) {
            throw new BizException(400, "第 " + step.index() + " 步「" + step.label() + "」执行失败："
                    + outcome.message());
        }
        return new WorldInitResultVO(projectId, acc.locations, acc.cast, acc.cards, acc.npcs, acc.relations,
                acc.gameTimeText == null ? "未设置" : acc.gameTimeText, acc.vectorized);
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
                    message = ok ? "世界观设定已就绪（名称与分节内容完整）"
                            : "世界观设定不完整：请至少填写名称与 3 个分节（地理/势力/规则/文化/历史/补充）";
                    break;
                }
                case LOCATIONS: {
                    int n = initLocations(userId, projectId, rebuild, wf);
                    acc.locations = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok ? "已生成世界观地点 " + n + " 个"
                            : "未生成任何地点：请先补全世界观「地理设定」（为空或 AI 未返回有效结果）";
                    break;
                }
                case CAST: {
                    int n = initCastCharacters(userId, projectId, rebuild, wf, options.castCount());
                    acc.cast = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok ? "已生成核心角色 " + n + " 位"
                            : "未能生成角色：请确认已配置文本模型、且世界观设定已保存（第 1 步）";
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
                    message = complete ? "已生成角色卡 " + n + " 张（全部角色均已建档）"
                            : "已建档 " + n + " 位，仍有角色缺档案（重试本步只补缺的）";
                    break;
                }
                case NPCS: {
                    int n = initFieldDictAndNpcs(userId, projectId, rebuild, wf, options.npcCount());
                    acc.npcs = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok ? "已生成普通 NPC " + n + " 个"
                            : "未生成普通 NPC：字段字典或居民生成失败（需要先有地点与角色卡）";
                    break;
                }
                case RELATIONS: {
                    int n = initRelations(userId, projectId, rebuild, wf);
                    acc.relations = n;
                    count = n;
                    ok = n > 0 || liveSatisfied(projectId, step);
                    message = ok ? "已生成关系 " + n + " 条"
                            : "未生成任何关系：AI 未返回有效关系草稿（需要先有角色卡）";
                    break;
                }
                case FAMILY: {
                    com.holzyn.actor.shared.dto.FamilyGenesisView family =
                            initFamilyGenesis(userId, projectId, wf);
                    acc.family = family;
                    count = family == null ? 0 : family.families();
                    ok = true;
                    message = family == null ? "家族与基因步骤已跳过（服务未装配）"
                            : "家族 " + family.families() + " 簇（婚姻 " + family.marriages()
                            + " 条 / 亲子 " + family.parentEdges() + " 条 / 基因 " + family.genomes() + " 份）";
                    break;
                }
                case WORLD_MAP: {
                    int[] map = initWorldMap(userId, projectId, wf);
                    acc.map = map;
                    count = map[0];
                    ok = true;
                    message = "世界地图 " + map[0] + " 个区域 / " + map[1] + " 间住所（"
                            + map[2] + " 人入住，" + (map[3] == 1 ? "AI" : "机制") + "）";
                    break;
                }
                case WORLD_TIME: {
                    WorldTimeOutcome outcome = initWorldTime(userId, projectId, wf);
                    acc.gameTimeText = outcome.text();
                    count = "未设置".equals(outcome.text()) ? 0 : 1;
                    ok = count > 0 || liveSatisfied(projectId, step);
                    if (!ok) {
                        message = "世界时间未能写入（AI 推断与兜底起点都失败）：请在设置页手动校准世界时间后重试";
                    } else if (outcome.estimated()) {
                        message = "世界时间已用兜底起点 " + outcome.text() + "（AI 推断未成功，可在设置页重新校准）";
                    } else {
                        message = "世界时间已设置为 " + outcome.text();
                    }
                    break;
                }
                case MACRO: {
                    // 世界程度门禁：休闲/轻度档不生成宏观模板——"不该有的内容一次都不出现"，
                    // 所以这里不是失败而是"按档位跳过"，跳过不算未完成（WorldInitStep.MACRO 本就是可选步）。
                    if (worldSettingPort != null && worldSettingPort.macroTemplateSkipped(projectId)) {
                        String toneLabel = worldSettingPort.worldTone(projectId).label();
                        String skipMsg = "该档位不生成宏观模板（世界程度：" + toneLabel + "），已按设定跳过";
                        info(wf, "[世界初始化] 第 " + step.index() + " 步「" + step.label()
                                + "」已跳过：" + skipMsg);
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
                        info(wf, "[世界初始化] 宏观社会模板已推导落位（"
                                + worldSettingPort.macroTemplateName(projectId) + "）");
                        done = true;
                    }
                    count = done ? 1 : 0;
                    ok = true;
                    message = done ? "宏观社会模板已落位" : "宏观模板服务未装配，已跳过";
                    break;
                }
                case KNOWLEDGE: {
                    int synced = 0;
                    try {
                        synced = knowledgeIngestPort.syncWorldSetting(userId, projectId);
                        if (synced > 0) {
                            info(wf, "[世界初始化-知识同步] 世界设定已同步为项目级知识文档 " + synced + " 份");
                        }
                    } catch (Exception e) {
                        log.warn("[世界初始化-知识同步] 失败（跳过继续）：{}", e.getMessage());
                        info(wf, "[世界初始化-知识同步] 失败（跳过继续）：" + e.getMessage());
                    }
                    acc.knowledgeSynced = synced;
                    int vectorized = initKnowledgeVectorize(userId, projectId, wf);
                    acc.vectorized = vectorized;
                    int cardCount = 0;
                    try {
                        cardCount = knowledgeIngestPort.syncAllCharacterCards(userId, projectId);
                        if (cardCount > 0) {
                            info(wf, "[世界初始化-知识卡] 人物知识卡已同步 " + cardCount + " 张");
                        }
                    } catch (Exception e) {
                        log.warn("[世界初始化-知识卡] 失败（跳过继续）：{}", e.getMessage());
                        info(wf, "[世界初始化-知识卡] 失败（跳过继续）：" + e.getMessage());
                    }
                    acc.knowledgeCards = cardCount;
                    count = Math.max(vectorized, cardCount);
                    ok = true;
                    message = "知识文档 " + synced + " 份 / 向量化 " + vectorized + " 条 / 人物知识卡 "
                            + cardCount + " 张" + (vectorized == 0 ? "（未配置向量服务时属正常降级）" : "");
                    break;
                }
                default: {
                    ok = false;
                    message = "未实现的初始化步骤：" + step.code();
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("[世界初始化] 第 {} 步「{}」执行异常：{}", step.index(), step.label(), e.getMessage());
            ok = false;
            count = 0;
            message = "执行异常：" + (e.getMessage() == null ? e.toString() : e.getMessage());
        }
        long cost = System.currentTimeMillis() - startAt;
        if (state != null) {
            if (ok) {
                state.markDone(projectId, step, count, message + "（" + cost + "ms）");
            } else {
                state.markFailed(projectId, step, message);
            }
        }
        RUNNING_PROJECTS.remove(projectId);
        log.info("[世界初始化] 第 {}/{} 步「{}」{}：{}（{}ms）", step.index(), WorldInitStep.total(),
                step.label(), ok ? "完成" : "失败", message, cost);
        info(wf, "[世界初始化] 第 " + step.index() + "/" + WorldInitStep.total() + " 步「" + step.label()
                + "」" + (ok ? "完成" : "失败") + "：" + message);
        return new StepOutcome(ok, count, message);
    }

    /** 单步执行结果（ok=是否成功；count=产出条数；message=面向用户的结论） */
    private record StepOutcome(boolean ok, int count, String message) {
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

        /** 本次生成角色卡数 */
        int cards;

        /** 本次生成普通 NPC 数 */
        int npcs;

        /** 本次写入关系数 */
        int relations;

        /** 家族与基因结果（未执行为 null） */
        com.holzyn.actor.shared.dto.FamilyGenesisView family;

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
            String familyText = family == null ? "0 簇（婚姻 0 条 / 亲子 0 条 / 基因 0 份）"
                    : family.families() + " 簇（婚姻 " + family.marriages() + " 条 / 亲子 "
                    + family.parentEdges() + " 条 / 基因 " + family.genomes() + " 份）";
            return "地点 " + locations + " 个 / 核心角色 " + cast + " 位 / 角色卡 " + cards + " 张 / 普通 NPC " + npcs + " 个 / 关系 "
                    + relations + " 条 / 家族 " + familyText + " / 世界地图 " + m[0] + " 个区域·" + m[1]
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
     * 第 1 步：根据地理设定 AI 生成结构化地点并入库。
     * 无地理设定 → 跳过；rebuild 或原无地点 → 整表替换；否则按名称合并追加（幂等）。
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
    private int initLocations(Long userId, Long projectId, boolean rebuild, WorkflowLog wf) {
        String geography = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .map(WorldSettingView::getGeography).orElse("");
        if (geography == null || geography.isBlank()) {
            log.warn("[世界初始化-地点] 项目 {} 暂无地理设定，跳过地点生成", projectId);
            info(wf, "[世界初始化-地点] 当前项目暂无「地理设定」，跳过地点生成");
            return 0;
        }
        try {
            info(wf, "[世界初始化-地点] 从「地理设定」提取地点（输入 " + geography.length() + " 字，AI 提取中）…");
            long startAt = System.currentTimeMillis();
            List<WorldLocationView> extracted = worldSeedPort.extractLocationsFromGeography(userId, geography);
            java.util.List<String> extractedNames = new ArrayList<>();
            for (WorldLocationView v : extracted) {
                if (v != null && v.name() != null && !v.name().isBlank()) {
                    extractedNames.add(v.name());
                }
            }
            info(wf, "[世界初始化-地点] AI 返回候选地点 " + extracted.size() + " 个（耗时 "
                    + elapsedText(startAt) + "）"
                    + (extractedNames.isEmpty() ? "" : "：" + joinNames(extractedNames, 12)));
            List<WorldLocationView> existing = worldSeedPort.locationsOf(projectId);
            List<WorldLocationCommand> toSave;
            if (existing.isEmpty() || rebuild) {
                toSave = toLocationCommands(projectId, extracted);
                info(wf, "[世界初始化-地点] AI 提取 " + extracted.size() + " 个地点，" + (rebuild ? "全量重建" : "首次生成") + " 入库");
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
                info(wf, "[世界初始化-地点] AI 提取 " + extracted.size() + " 个地点，合并新增 " + added + " 个（其余已存在）"
                        + (addedNames.isEmpty() ? "" : "：" + joinNames(addedNames, 10)));
            }
            if (toSave.isEmpty()) {
                info(wf, "[世界初始化-地点] 未识别到明确地点（AI 返回空），跳过入库");
                return 0;
            }
            worldSeedPort.replaceLocations(projectId, toSave);
            info(wf, "[世界初始化-地点] 完成：入库地点 " + toSave.size() + " 个（已耗时 " + elapsedText(startAt) + "）");
            progress(wf, "地点", toSave.size(), toSave.size());
            return toSave.size();
        } catch (Exception e) {
            log.warn("[世界初始化-地点] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-地点] 失败（跳过继续）：" + e.getMessage());
            return 0;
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
            info(wf, "[世界初始化-生成角色] 项目内已有角色 " + before + " 位，跳过生成（需要重造请切「全量重建」）");
            return 0;
        }
        com.holzyn.actor.shared.port.WorldGenCastPort castPort = worldGenCastPort();
        if (castPort == null) {
            info(wf, "[世界初始化-生成角色] 工作流服务未装配，跳过生成（已有角色 " + before + " 位）");
            return 0;
        }
        int settingChars = worldSettingChars(projectId);
        info(wf, "[世界初始化-生成角色] 目标阵容 " + target + " 位（主角 + 重要配角）；世界观输入 "
                + settingChars + " 字");
        info(wf, "[世界初始化-生成角色] 阶段一：AI 设计角色阵容（名字/社会定位/重要度/种族/归属）…");
        Long taskId;
        try {
            taskId = castPort.startCharacterCast(projectId, true, target);
        } catch (Exception e) {
            log.warn("[世界初始化-生成角色] 工作流任务创建失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-生成角色] 工作流任务创建失败（跳过继续）：" + e.getMessage());
            return 0;
        }
        if (taskId == null) {
            info(wf, "[世界初始化-生成角色] 工作流任务未返回 ID，跳过生成");
            return 0;
        }
        info(wf, "[世界初始化-生成角色] 工作流任务 #" + taskId + " 已创建（阵容设计 → 逐角色深度档案 → 落库）");
        boolean ok = awaitCastTask(castPort, taskId, wf);
        int after = countSpecialCharacters(projectId);
        int created = Math.max(0, after - before);
        java.util.Set<String> added = characterNames(projectId);
        added.removeAll(namesBefore);
        info(wf, "[世界初始化-生成角色] " + (ok ? "完成" : "未成功")
                + "：新增角色 " + created + " 位（现共 " + after + " 位）"
                + (added.isEmpty() ? "" : "：" + joinNames(added, 12)));
        return created;
    }

    /** 项目内全部角色名集合（用于算出「本次新增了谁」，失败时返回空集合，不影响主流程） */
    private java.util.Set<String> characterNames(Long projectId) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        try {
            for (com.holzyn.actor.shared.dto.CharacterProfileView p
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

    /** 名字集合拼成「A、B、C…（共 N 位）」；超过上限只列前若干个 */
    private static String joinNames(java.util.Collection<String> names, int limit) {
        java.util.List<String> list = new ArrayList<>(names);
        int show = Math.min(limit, list.size());
        String joined = String.join("、", list.subList(0, show));
        return show < list.size() ? joined + "…（共 " + list.size() + " 位）" : joined;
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
    private boolean awaitCastTask(com.holzyn.actor.shared.port.WorldGenCastPort castPort,
                                  Long taskId, WorkflowLog wf) {
        int lastDone = -1;
        long startAt = System.currentTimeMillis();
        for (int tick = 0; tick < CAST_WAIT_SECONDS / 2; tick++) {
            com.holzyn.actor.shared.dto.CastProgress progress = null;
            try {
                progress = castPort.progressOf(taskId);
            } catch (Exception e) {
                // 世界库瞬时不可读等偶发问题不该判死：继续下一轮
                log.debug("[世界初始化-生成角色] 任务状态查询失败（继续等待）：{}", e.getMessage());
            }
            if (progress != null) {
                if (progress.succeededNodes() != lastDone && progress.lastSucceededLabel() != null) {
                    lastDone = progress.succeededNodes();
                    info(wf, "[世界初始化-生成角色] 节点 " + progress.succeededNodes() + "/"
                            + progress.totalNodes() + "「" + progress.lastSucceededLabel() + "」完成（已耗时 "
                            + elapsedText(startAt) + "）");
                    progress(wf, "核心角色", progress.succeededNodes(), progress.totalNodes());
                }
                if ("succeeded".equals(progress.status())) {
                    info(wf, "[世界初始化-生成角色] 工作流全部节点完成，耗时 " + elapsedText(startAt));
                    return true;
                }
                if ("failed".equals(progress.status()) || "canceled".equals(progress.status())) {
                    info(wf, "[世界初始化-生成角色] 工作流任务 #" + taskId + " 结束状态：" + progress.status()
                            + "（已耗时 " + elapsedText(startAt) + "）");
                    return false;
                }
            }
            // 每 30 秒报一次「还在跑」，避免长时间无输出被误读成卡死（角色深度生成按人串行，耗时可达数分钟）
            if (tick > 0 && tick % 15 == 0) {
                info(wf, "[世界初始化-生成角色] 仍在执行：已等待 " + elapsedText(startAt)
                        + (progress == null || progress.lastSucceededLabel() == null
                        ? "（尚未有节点完成）"
                        : "，最后完成节点「" + progress.lastSucceededLabel() + "」"));
            }
            try {
                Thread.sleep(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        info(wf, "[世界初始化-生成角色] 等待超时（" + CAST_WAIT_SECONDS + " 秒），任务可能仍在后台执行");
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
        List<com.holzyn.actor.shared.dto.CharacterProfileView> chars = characterRepository.profilesOfProject(projectId);
        if (chars.isEmpty()) {
            info(wf, "[世界初始化-角色卡] 当前项目暂无角色，跳过角色卡生成");
            return 0;
        }
        try {
            java.util.List<String> missingNames = new ArrayList<>();
            int archived = 0;
            for (com.holzyn.actor.shared.dto.CharacterProfileView c : chars) {
                if (c == null) {
                    continue;
                }
                if (c.personaJson() != null && !c.personaJson().isBlank()) {
                    archived++;
                } else if (c.name() != null) {
                    // 只列缺档的名字：把 12 个名字挂在「缺档 7 位」后面，读起来像 12 位都缺
                    missingNames.add(c.name());
                }
            }
            info(wf, "[世界初始化-角色卡] 角色 " + chars.size() + " 位：已有档案 " + archived
                    + " 位 / 缺档 " + missingNames.size() + " 位"
                    + (missingNames.isEmpty() ? "" : "（" + joinNames(missingNames, 12) + "）"));
            info(wf, "[世界初始化-角色卡] 开始逐角色生成 11 维角色卡（"
                    + (rebuild ? "全量重新生成" : "仅补生成未建档的") + "，每位一次 AI 调用）…");
            long startAt = System.currentTimeMillis();
            com.holzyn.actor.shared.dto.CardGenerationSummary card = characterProvisionPort.generateCards(projectId, rebuild);
            // 重算一次：建档的判定口径是「角色行上的 persona_json」，所以「世界里有几张档案」只能回查
            int archivedAfter = 0;
            for (com.holzyn.actor.shared.dto.CharacterProfileView c : characterRepository.profilesOfProject(projectId)) {
                if (c != null && c.personaJson() != null && !c.personaJson().isBlank()) {
                    archivedAfter++;
                }
            }
            info(wf, "[世界初始化-角色卡] 完成：本轮新生成 " + card.generated() + " 张"
                    + (card.skipped() > 0 ? "（已有档案跳过 " + card.skipped() + " 张）" : "")
                    + "，世界内共 " + archivedAfter + "/" + chars.size() + " 位有档案（耗时 " + elapsedText(startAt) + "）");
            if (card.generated() == 0 && card.skipped() == 0) {
                info(wf, "[世界初始化-角色卡] 未生成任何角色卡：请确认角色列表不为空、且已配置文本模型");
            }
            if (archivedAfter < chars.size()) {
                info(wf, "[世界初始化-角色卡] 仍有 " + (chars.size() - archivedAfter)
                        + " 位角色缺档案：本步不通过，可重试（只补缺的，不会重复生成）");
            }
            progress(wf, "角色卡", archivedAfter, chars.size());
            // 产出数按「世界里有几张档案」算，而不是「这一轮新写了几张」：
            // 角色阵容工作流落库时可能已经建过档案，重跑时新生成 0 张并不代表世界里没有档案
            return archivedAfter;
        } catch (Exception e) {
            log.warn("[世界初始化-角色卡] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-角色卡] 失败（跳过继续）：" + e.getMessage());
            return 0;
        }
    }

    // ==================== ③ 字段字典 + 5 个普通 NPC ====================

    /**
     * 第 3 步：生成普通型 NPC 字段字典，再生成 5 个普通 NPC（复用现有逻辑）。
     * 字段字典已存在且非重建 → 跳过拟定；居民生成需字段字典（种族+归属）与世界观。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param rebuild 是否全量重建
     *
     * @param wf 日志回调
     *
     * @param npcCount 目标普通居民人数（&lt;0 回落默认值，0 表示本次不生成）
     *
     * @return 本次入库普通 NPC 数
     */
    private int initFieldDictAndNpcs(Long userId, Long projectId, boolean rebuild, WorkflowLog wf, int npcCount) {
        int target = npcCount < 0 ? INIT_NPC_COUNT : Math.min(npcCount, MAX_NPC_COUNT);
        if (target == 0) {
            info(wf, "[世界初始化-普通NPC] 本次世界规模未包含普通居民（人数 = 0），跳过生成");
            return 0;
        }
        try {
            boolean hasDict = crowdProvisionPort.hasFieldDict(projectId);
            if (hasDict && !rebuild) {
                info(wf, "[世界初始化-字段字典] 字段字典已存在，跳过拟定");
            } else {
                info(wf, "[世界初始化-字段字典] AI 依据世界观拟定标准字段数据（种族/归属/职业）…");
                FieldDictSummary dict = crowdProvisionPort.generateAndSaveFieldDict(projectId);
                info(wf, "[世界初始化-字段字典] 完成：race=" + dict.raceCount()
                        + " / affiliation=" + dict.affiliationCount()
                        + " / occupation=" + dict.occupationCount()
                        + "，主分类=" + dict.primaryField() + "，次分类=" + dict.secondaryField());
            }
        } catch (Exception e) {
            log.warn("[世界初始化-字段字典] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-字段字典] 失败（跳过继续）：" + e.getMessage());
        }

        // 生成普通居民（依赖字段字典，失败不阻断）
        long startAt = System.currentTimeMillis();
        try {
            info(wf, "[世界初始化-普通NPC] 目标 " + target + " 位普通居民，开始 AI 生成（分批执行，每批逐条落库校验）…");
            List<OrdinaryNpcDraft> drafts = crowdProvisionPort.generateDrafts(projectId, target,
                    new CrowdProgressListener() {
                        @Override
                        public void onStart(int total, int batchSize) {
                            info(wf, "[世界初始化-普通NPC] 生成开始：目标 " + total + " 个，每批 " + batchSize + " 个");
                        }

                        @Override
                        public void onDraft(OrdinaryNpcDraft d, int index) {
                            info(wf, "[世界初始化-普通NPC] 已生成 #" + index + "：" + d.name()
                                    + "（" + (d.race() == null ? "" : d.race()) + " / "
                                    + (d.affiliation() == null ? "" : d.affiliation()) + "）");
                            progress(wf, "普通居民", index, target);
                        }

                        @Override
                        public void onDone(int total, int generated, int failedBatches) {
                            info(wf, "[世界初始化-普通NPC] 生成结束：共 " + generated + " 个（失败批次 "
                                    + failedBatches + "，耗时 " + elapsedText(startAt) + "）");
                        }
                    });
            if (drafts.isEmpty()) {
                info(wf, "[世界初始化-普通NPC] 未生成到有效居民，跳过入库");
                return 0;
            }
            int saved = crowdProvisionPort.saveDrafts(projectId, drafts);
            info(wf, "[世界初始化-普通NPC] 完成：普通 NPC 已入库 " + saved + " 个（草稿 " + drafts.size() + " 个）");
            return saved;
        } catch (Exception e) {
            log.warn("[世界初始化-普通NPC] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-普通NPC] 失败（跳过继续）：" + e.getMessage());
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
        try {
            info(wf, "[世界初始化-关系] 开始 AI 生成全局关系拓扑（范围=全部角色，" + (rebuild ? "重建" : "补充") + "模式）…");
            RelationGenerationSummary result = relationProvisionPort.generateProjectRelations(projectId, rebuild);
            if (result.recognized() == 0) {
                info(wf, "[世界初始化-关系] AI 未识别到角色关系（可能角色过少），跳过入库");
                return 0;
            }
            info(wf, "[世界初始化-关系] 完成：识别 " + result.recognized() + " 条，入库 " + result.added() + " 条");
            return result.added();
        } catch (Exception e) {
            log.warn("[世界初始化-关系] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-关系] 失败（跳过继续）：" + e.getMessage());
            return 0;
        }
    }

    // ==================== ⑤ 开局家族与基因建档 ====================

    /**
     * 第 5 步：开局家族与基因建档（G4 遗传婚育谱系）。
     *
     * <p>做四件事（都在 {@code FamilyGenesisService.ensure} 里，幂等可重入）：
     * ① 补齐每个角色的 {@code gender/age/birth_game_second/stage}（缺这一步婚配永远不会发生，
     * 因为婚龄判定把 null 当 0 岁）；② 按姓氏 +「同族」关系聚成家族簇并分三代；
     * ③ 落婚姻边与亲子边；④ 给每个角色建基因档案（有父母的按孟德尔重组，创始人按 OCEAN 反推）。</p>
     *
     * <p>位置讲究：排在「关系拓扑」之后（要读同族/合作关系做聚类）、「世界地图+住所」之前
     * （住所分配能看见家庭结构，同族才可能同宅）。失败不阻断后续步骤。</p>
     *
     * @param userId 归属用户 ID（AI 精修用量归属）
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     *
     * @return 建档结果（未装配服务/失败时返回空结果）
     */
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

    private com.holzyn.actor.shared.dto.FamilyGenesisView initFamilyGenesis(
            Long userId, Long projectId, WorkflowLog wf) {
        if (growthLineagePort == null) {
            info(wf, "[世界初始化-家族] 未装配家庭建档服务，跳过");
            return com.holzyn.actor.shared.dto.FamilyGenesisView.EMPTY;
        }
        try {
            info(wf, "[世界初始化-家族] 补齐成长档案 → 建立家族谱系 → 基因建档…");
            var r = growthLineagePort.ensureFamily(userId, projectId, currentGameSecond(projectId));
            info(wf, "[世界初始化-家族] 完成：补档案 " + r.profilesFixed() + " 人 / 家族 " + r.families()
                    + " 簇 / 婚姻边 " + r.marriages() + " 条 / 亲子边 " + r.parentEdges()
                    + " 条 / 基因档案 " + r.genomes() + " 份");
            return r;
        } catch (Exception e) {
            log.warn("[世界初始化-家族] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-家族] 失败（跳过继续）：" + e.getMessage());
            return com.holzyn.actor.shared.dto.FamilyGenesisView.EMPTY;
        }
    }

    // ==================== ⑥ 世界地图 + 住所（同居共宅） ====================

    /**
     * 第 5 步：生成世界地图 + 角色住所（AI 主通道 + 机制兜底，静默不发布事件；失败不阻断后续）。
     * 依赖前 4 步（地点/角色卡/普通 NPC/关系）就绪——住所归属需要角色与亲密关系（同居分组）。
     *
     * @param userId 归属用户 ID（AI 用量归属）
     *
     * @param projectId 项目 ID
     *
     * @param wf 日志回调
     *
     * @return [区域数, 住所数, 入住角色数, 是否 AI（1/0）]；无地点时全 0
     */
    private int[] initWorldMap(Long userId, Long projectId, WorkflowLog wf) {
        try {
            info(wf, "[世界初始化-地图] 开始生成世界地图与角色住所（AI 主通道 + 机制兜底）…");
            var vo = worldMapGenerationService.generateForInit(userId, projectId);
            if ("skipped".equals(vo.source())) {
                info(wf, "[世界初始化-地图] " + vo.message());
                return new int[]{0, 0, 0, 0};
            }
            info(wf, "[世界初始化-地图] 完成：来源=" + ("ai".equals(vo.source()) ? "AI" : "机制")
                    + "，区域 " + vo.regionCount() + " 个 / 道路 " + vo.roadCount() + " 条 / 摆放 "
                    + vo.placementCount() + " 个 / 住所 " + vo.homeCount() + " 间（" + vo.memberCount() + " 人入住）");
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
            info(wf, "[世界初始化-地图] 失败（跳过继续）：" + e.getMessage());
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
        if (mapGenOrchestrator == null) {
            return;
        }
        try {
            if (mapGenOrchestrator.hasMap(projectId)) {
                info(wf, "[世界初始化-地图] 已存在真实地图，跳过后台生成");
                return;
            }
            Long mapId = mapGenOrchestrator.generate(projectId, null);
            info(wf, "[世界初始化-地图] 已后台启动真实地图生成（mapId=" + mapId
                    + "，S1–S5，约数分钟）；完成前角色坐标为空、空间审计会回退沙盘，属预期中间态");
        } catch (Exception e) {
            log.warn("[世界初始化-地图] 后台启动真实地图失败（不影响初始化）：{}", e.getMessage());
            info(wf, "[世界初始化-地图] 后台启动真实地图失败（不影响初始化）：" + e.getMessage());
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
            info(wf, "[世界初始化-时间] 当前项目无世界观设定，跳过世界时间设置");
            return WorldTimeOutcome.unset();
        }
        // 已经锚定过就不再推断：世界历起点是世界的「原点」，重跑初始化不该把它拨到另一个年代
        // （校准/拨钟是设置页的显式操作）。也不重复消耗一次 AI 推断。
        var existing = worldRuntimePort.findClockView(projectId);
        if (existing != null && existing.engineGameSecond() != null && existing.engineGameSecond() > 0) {
            String text = existing.gameTimeText() == null ? "" : existing.gameTimeText();
            log.info("[世界时间推断] 世界时间已存在（{}），跳过推断：项目={}", text, projectId);
            info(wf, "[世界初始化-时间] 世界时间已设置为 " + text + "，跳过重新推断（需要调整请在设置页校准）");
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
                        "genre", nvl(ws.getGenre()),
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
                int[] t = parseWorldTime(result.content());
                long gameSecond = com.holzyn.actor.shared.util.WorldTimeText.calendarToGameSecond(
                        t[0], t[1], t[2], t[3], t[4], t[5]);
                // 设置世界起点 = 推断时间（时间口径统一）：世界时间权威 = 引擎推进位置，
                // 故此处直接校准引擎位置并把真实锚点重基到该时刻——此前只设锚点（引擎位置仍为 0），
                // 世界实际从 0001年01月01日 00时00分 起跑而时钟显示推断时间，AI 提示词时间感 / 昼夜
                // 光照 / 深夜晚判定与玩家可见时钟互不一致（双时间源缺陷的起点）。
                worldRuntimePort.alignTo(projectId, gameSecond);
                String text = formatWorldTimeText(t);
                log.info("[世界时间推断] 第 {} 次成功：耗时 {}ms，gameSecond={}，当前世界时间={}",
                        attempt, System.currentTimeMillis() - start, gameSecond, text);
                info(wf, "[世界初始化-时间] 完成：AI 依据世界观推断当前世界时间 = " + text
                        + "（世界起点已设为该时刻：引擎推进位置与时钟同步，不再从零开始计算）");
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
        int[] t = guessWorldTime(ws);
        String text = formatWorldTimeText(t);
        String reason = cause == null ? "未知原因" : describe(cause);
        try {
            long gameSecond = com.holzyn.actor.shared.util.WorldTimeText.calendarToGameSecond(
                    t[0], t[1], t[2], t[3], t[4], t[5]);
            worldRuntimePort.alignTo(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界时间推断] 兜底起点写入失败：{}（原因：{}）", describe(e), reason);
            info(wf, "[世界初始化-时间] 世界时间未能写入：" + describe(e)
                    + "（可在设置页手动校准世界时间后继续）");
            return WorldTimeOutcome.unset();
        }
        log.warn("[世界时间推断] AI 推断失败，已用兜底起点 {}（原因：{}）", text, reason);
        info(wf, "[世界初始化-时间] AI 推断失败，已用兜底起点 " + text
                + "（取自世界观年代文本或世界历元年；可在设置页重新校准）");
        return new WorldTimeOutcome(text, true);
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

        /** 兜底也失败时的统一表示 */
        static WorldTimeOutcome unset() {
            return new WorldTimeOutcome("未设置", true);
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
            info(wf, "[世界初始化-向量化] 开始尝试向量化知识库文档…");
            int done = knowledgeIngestPort.vectorizeAll(projectId);
            info(wf, "[世界初始化-向量化] 完成：" + done + " 条文档已向量化"
                    + (done == 0 ? "（无文档或已全部向量化/未配置 embedding）" : ""));
            return done;
        } catch (Exception e) {
            log.warn("[世界初始化-向量化] 失败（跳过继续）：{}", e.getMessage());
            info(wf, "[世界初始化-向量化] 失败（跳过继续）：" + e.getMessage());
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
        long ms = System.currentTimeMillis() - startAt;
        if (ms < 1000L) {
            return ms + "ms";
        }
        long seconds = ms / 1000L;
        if (seconds < 60L) {
            return seconds + " 秒";
        }
        return (seconds / 60L) + " 分 " + (seconds % 60L) + " 秒";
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
