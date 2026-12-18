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

package com.holzyn.actor.domain.agent.thinking.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.domain.agent.runtime.BudgetGuard;
import com.holzyn.actor.shared.util.RunModes;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.util.WorldTimeText;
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
import java.util.Random;
import com.holzyn.actor.domain.agent.thinking.DecisionService;

/**
 * 思考规划组件（阶段 D，domain/agent/thinking）——目标/日计划/重排。
 * <p>定位：把 Perception+Memory 输入转化为
 * <b>有方向、可连贯</b>的行动——单步决策（{@link DecisionService}）之上叠加：</p>
 * <ul>
 * <li><b>目标</b>（{@code actor_character_goal}）：AI 全自动生成（跨日/新建，预算内失败静默）
 * + 手动 CRUD；状态流转 = 反思 AI 判断 + 手动双通道；</li>
 * <li><b>日计划/行动序列</b>（对齐 Smallville 层级规划）：记忆流 kind=plan（单条 JSON：
 * date_game_day + items[{hour,action,target,location,state}]），WorldEngine 跨日自动生成 +
 * 决策时惰性补生成（双保险）；</li>
 * <li><b>计划中断重排</b>：世界事件打断时 AI 重排当前时段后的条目（plan_replan 模板）；</li>
 * <li><b>感知注入</b>：{@link #goalsSummary}/{@link #planSummary} 供 PerceptionService 组装
 * 【当前目标】+【今日计划】段（行动决策/对话都带方向性）。</li>
 * </ul>
 * <p>预算/模式：AI 调用一律经 {@link BudgetGuard#tryConsume} 门控（无窗口/用尽回退机制化）；
 * run_mode=minimal 时系统自动能力降为机制化（目标不自动生成/计划机制生成），standard 正常 AI，
 * ultimate 全量 AI。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanningService {

    /** AI 生成最大输出 token */
    private static final int AI_MAX_TOKENS = 1024;

    /** 生成失败最大重试次数 */
    private static final int MAX_RETRY = 2;

    /** 感知注入的 active 目标上限 */
    private static final int GOALS_SUMMARY_MAX = 2;

    /** 无外层预算窗口时自开的预算值（手动「AI 生成目标/日计划」路径，对齐 AgentRuntime ownsTick 模式） */
    private static final int SELF_BUDGET = 5;

    // ==================== 目标状态机（P0-3） ====================

    /** 目标状态：进行中 */
    public static final String STATUS_ACTIVE = "active";
    /** 目标状态：已有进展之外的另一面——<b>卡住了</b>（连续 N 个游戏日无进展，还没到放弃） */
    public static final String STATUS_BLOCKED = "blocked";
    /** 目标状态：已达成 */
    public static final String STATUS_DONE = "done";
    /** 目标状态：已放弃 */
    public static final String STATUS_ABANDONED = "abandoned";

    /** 全部合法状态（手动 CRUD / 反思流转 / 生命周期扫描同口径） */
    private static final List<String> GOAL_STATUSES =
            List.of(STATUS_ACTIVE, STATUS_BLOCKED, STATUS_DONE, STATUS_ABANDONED);

    /**
     * 卡住阈值（游戏日）：连续这么多天没有任何行动命中目标 → blocked。
     * <p>为什么是 3：二日实跑的观测粒度是一日一次跨日规划，1 天太容易误判（今天没轮到），
     * 2 天仍在正常波动范围内；3 天没碰这件事，已经可以称之为「卡住了」。</p>
     */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.thinking.goal.stall-days:3}")
    private int goalStallDays = 3;

    /** 放弃阈值（游戏日）：卡住之后再无进展这么多天 → abandoned（认了，不再空耗） */
    @org.springframework.beans.factory.annotation.Value("${holzyn.actor.thinking.goal.abandon-days:7}")
    private int goalAbandonDays = 7;

    /** 判定「有进展」时回看的行动条数（够覆盖一个游戏日的行动密度，又不至于全表扫） */
    private static final int PROGRESS_LOOKBACK_ACTIONS = 40;

    /** 卡住目标注入决策的上限条数 */
    private static final int STALLED_INJECT_MAX = 2;

    /** 【你刚做过的事】段列举条数上限（D1③：够表达「别重复」又不吃 token） */
    private static final int RECENT_ACTION_INJECT_MAX = 3;

    /**
     * 行动日志端口（P0-3 进展判定：目标标题关键词命中近期行动 = 有进展）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private ActionLogPort actionLogPort;



    /** 日计划条目数（对齐 Smallville 5~8 条） */
    private static final int PLAN_ITEMS_MIN = 5;
    private static final int PLAN_ITEMS_MAX = 8;

    private final CharacterGoalPort characterGoalPort;
    private final MemoryQueryPort memoryRepository;
    private final CharacterQueryPort characterQueryPort;
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private final WorldEngineConfigPort engineConfigPort;
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private final BrainProfileService brainProfileService;
    private final WorldClockReadPort worldClockService;
    private final PromptCatalog promptTemplateService;
    private final AiGateway aiChatGateway;
    private final UsageMeter usageLogService;
    private final MemoryPort agentMemoryService;
    private final BudgetGuard budgetGuard;
    private final ObjectMapper objectMapper;

    /**
 * 确定性随机源（施工图 §4.6 / P150）：机制化日计划的显式种子入口。
     *
     * <p>机制计划本来就是确定性的（{@code seed * 31 + gameDay}），改造只是把「构造随机源」
     * 从静态方法里挪到容器：{@code randomOf(seed)} 与 {@code new Random(seed)} 逐位同序列，
     * 所以计划文本与改造前完全一致，而业务代码里不再出现 {@code new Random}。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 活动运行态端口（D10：日计划生成后同步写 {@code actor_state.daily_plan_json}）。
     *
     * <p>为什么需要它：计划过去只写记忆流（{@code kind=plan}），而 {@code daily_plan_json}
     * 只有读方、没有写方，实测两轮世界该列全 NULL——「角色有自己的日程」在页面上等于不存在。</p>
     *
     * <p>为什么用构造器注入而不是 {@code @Autowired} 字段：字段注入会被 ArchUnit R03 记成
     * <b>新增违规</b>（冻结库只减不增）。本类构造点只有 Spring 装配与一个测试各一处，
     * 按约定「构造点 ≤ 2 → 改构造器注入」。声明在 final 块末尾，`@RequiredArgsConstructor`
     * 会把它排在参数表最后，既有调用点只需补一个实参。</p>
     */
    private final com.holzyn.actor.shared.port.character.NpcActivityPort npcActivityPort;

    /**
     * 统一 AI 上下文注入器（日计划/重排属「角色视角」生成——world_setting 占位符
     * 升级为注入器按 actor_world_setting 拼装的世界观简报；字段注入保持构造器不变；
     * null=未装配回退 project.summary 旧口径）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.agent.context.AiContextInjector aiContextInjector;

    // ==================== 目标 ====================

    /**
     * 列出角色目标（前端目标 Tab 用，全部状态）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @return 目标列表（新在前）
     */
    public List<CharacterGoalView> listGoals(Long projectId, String characterRef) {
        requireProject(projectId);
        if (characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        return characterGoalPort.goalsOfAgent(projectId, characterRef.trim());
    }

    /**
     * 手动创建目标。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param title 目标标题
     *
     * @param description 目标描述（可空）
     *
     * @param priority 优先级（1-5，可空=3）
     *
     * @return 新建目标
     */
    @Transactional
    public CharacterGoalView createGoal(Long projectId, String characterRef, String title, String description,
                                        Integer priority) {
        requireProject(projectId);
        if (characterRef == null || characterRef.isBlank()) {
            throw new BizException(400, "角色引用不能为空");
        }
        if (title == null || title.isBlank()) {
            throw new BizException(400, "目标标题不能为空");
        }
        Long goalId = characterGoalPort.createGoal(projectId, characterRef.trim(), title.trim(), description,
                priority, "active");
        return characterGoalPort.goalOf(goalId);
    }

    /**
     * 手动更新目标状态（active/done/abandoned）或标题/描述/优先级。
     *
     * @param goalId 目标 ID
     *
     * @param status 目标状态（可空=不改）
     *
     * @param title 标题（可空=不改）
     *
     * @param priority 优先级（可空=不改）
     *
     * @return 更新后的目标
     */
    @Transactional
    public CharacterGoalView updateGoal(Long goalId, String status, String title, Integer priority) {
        CharacterGoalView g = characterGoalPort.goalOf(goalId);
        if (g == null) {
            throw new BizException(404, "目标不存在：" + goalId);
        }
        requireProject(g.projectId());
        if (status != null && !status.isBlank() && !GOAL_STATUSES.contains(status)) {
            throw new BizException(400, "目标状态非法：" + status);
        }
        characterGoalPort.updateGoal(goalId, status, title, priority);
        return characterGoalPort.goalOf(goalId);
    }

    /**
     * 手动删除目标（软删）。
     *
     * @param goalId 目标 ID
     */
    @Transactional
    public void deleteGoal(Long goalId) {
        CharacterGoalView g = characterGoalPort.goalOf(goalId);
        if (g == null) {
            throw new BizException(404, "目标不存在：" + goalId);
        }
        requireProject(g.projectId());
        characterGoalPort.softDeleteGoal(goalId);
    }

    /**
     * AI 生成目标（goal_gen 模板，scene=goal_gen 用量）：按角色档案+世界观+当前状态生成 1~3 个
     * active 目标落库。run_mode=minimal 或预算不可用/失败时静默跳过（不阻断）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @param gameHour 当前游戏小时（可空=世界时钟当前值）
     *
     * @return 新建目标数（0=未生成）
     */
    // ⚠️ jstack 抓修：本方法体内有 AI 调用（goal_gen，HTTP 最长 130s），原 @Transactional
    // 让事务开在 AI 之前——事务全程持有表锁，且被 AgentRuntime 决策链（@Transactional）嵌套调用时把
    // 「决策事务」拉长到跨 AI 存活。
    // 改为「无事务读 → AI 在事务外 → 短事务写」：读走只读查询，写由 repository 自身的短事务兜住
    // （多条目标各自提交；AI 已付费成功，部分落库也优于整批回滚丢掉结果）。
    public int generateGoal(Long projectId, String characterRef, Long gameHour) {
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否特殊型查 actor_profile.type，普通型不生成目标）
        if (projectId == null || characterRef == null || !characterQueryPort.isSpecialNpc(projectId, characterRef)) {
            return 0;
        }
        String runMode = runModeOf(projectId);
        if (RunModes.isMinimal(runMode)) {
            log.debug("[规划] minimal 模式目标不自动生成: project={} ref={}", projectId, characterRef);
            return 0;
        }
        // 已有 active 目标则不再重复生成
        List<CharacterGoalView> active = characterGoalPort.goalsOfAgentInStatus(projectId, characterRef, "active");
        if (!active.isEmpty()) {
            return 0;
        }
        if (!tryConsumeBudget(projectId)) {
            log.debug("[规划] 目标生成预算不可用（无窗口/用尽），跳过: project={} ref={}", projectId, characterRef);
            return 0;
        }
        CharacterProfileView ch = resolveSpecial(characterRef);
        if (ch == null) {
            return 0;
        }
        Long userId = projectOwner(projectId);
        Map<String, Object> placeholders = new LinkedHashMap<>();
        placeholders.put("character_info", characterInfo(ch));
        placeholders.put("world_setting", worldSetting(projectId));
        placeholders.put("current_state", currentState(ch, gameHour));
        placeholders.put("existing_goals", "(none yet)");
        String prompt = promptTemplateService.render(userId, projectId, PromptCatalog.CODE_GOAL_GEN,
                PromptVars.fromMap(placeholders));
        String sys = promptTemplateService.systemMessage(userId, projectId, PromptCatalog.CODE_GOAL_GEN, null);
        // 批5 世界与叙事：目标生成属「角色视角」生成——前置 V2.0 段1A+1C+2D+2E
        // （memoryChainContext：世界观+角色核心卡+当前世界动态+当前状态；未装配/失败零阻断）
        String goalCtx = aiContextInjector == null ? ""
                : aiContextInjector.memoryChainContext(projectId, characterRef,
                        gameHour == null ? null : gameHour * 3600L);
        String finalPrompt = goalCtx.isBlank() ? prompt : goalCtx + "\n\n" + prompt;
        try {
            AiChatResult result = AgentCallContext.run("goal_gen", ch.characterId(), () ->
                    aiChatGateway.chatCompletion(userId, projectId, null,
                            chatRequest(finalPrompt, sys)));
            usageLogService.record(new AiUsageRecord(userId, projectId, ch.characterId(),
                    result.providerId(), result.model(), "goal_gen", result.promptTokens(),
                    result.completionTokens(), result.cacheHitTokens(), result.cacheMissTokens(), 0));
            List<GoalDraft> drafts = parseGoals(result.content());
            int created = 0;
            for (GoalDraft d : drafts) {
                if (created >= 3) {
                    break;
                }
                if (d.title() == null || d.title().isBlank()) {
                    continue;
                }
                characterGoalPort.createGoal(projectId, characterRef.trim(), truncate(d.title().trim(), 200),
                        d.description(), d.priority(), "active");
                created++;
            }
            log.info("[规划] 目标 AI 生成：project={} ref={} 新建 {} 个", projectId, characterRef, created);
            return created;
        } catch (Exception e) {
            log.warn("[规划] 目标 AI 生成失败（静默跳过）: project={} ref={} : {}", projectId, characterRef, e.getMessage());
            return 0;
        }
    }

    // ==================== 日计划（记忆流 kind=plan） ====================

    /**
     * 惰性补生成（双保险）：决策/跨日前调用——若该角色当天尚无计划记忆则生成日计划。
     * 供 WorldEngine 跨日边界与 AgentRuntime 决策循环（惰性）调用。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameHour 当前游戏小时（计划所属游戏日编号基准）
     *
     * @return 生成的计划 JSON 文本（当天已有计划返回 null）
     */
    // ⚠️ jstack 抓修：本方法只做「查有没有 → 委托 planDay」，而 planDay 内含 AI 调用；
    // 原 @Transactional 会把一个纯读检查升级成包住整次 AI 生成的长事务（同 planDay 的问题）。
    // 去事务后语义不变：findPlanForDay 为只读查询，写入由 planDay 内部的短事务负责。
    public String ensurePlanDay(Long projectId, String characterRef, Long gameHour) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return null;
        }
        Long gh = gameHour != null ? gameHour : worldClockService.currentGameHour(projectId);
        if (gh == null) {
            gh = 0L;
        }
        long gameDay = Math.floorDiv(gh, 24);
        if (findPlanForDay(projectId, characterRef.trim(), gameDay) != null) {
            return null; // 当天已有计划
        }
        return planDay(projectId, characterRef.trim(), gameDay);
    }

    /**
     * 生成/刷新某游戏日的日计划（kind=plan 记忆流）：AI（plan_day 模板，预算门控）优先，
     * 失败/minimal 回退机制化确定性计划（基于角色/时段规则）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameDay 游戏日编号（floorDiv(gameHour,24)）
     *
     * @return 生成的计划 JSON 文本
     */
    // ⚠️ jstack 抓修（本方法即世界冻结的直接现场）：原 @Transactional 让事务包住
    // plan_day AI 调用（该场景 avg 42s/max 65s，HTTP 上限 130s）。被 AgentRuntime.loop 的
    // 「惰性补计划」路径嵌套调用时，一次日计划生成就独占数据库事务 40~65 秒：期间其它角色的
    // actor_state 写全部排队（锁超时），jstack 里 world-dispatch-2 线程正 RUNNABLE 在本方法的
    // AI 读取上、而世界引擎线程在 FutureTask.get() 等它。去事务后：AI 完全在事务外跑，写阶段
    // 由 agentMemoryService.recordPlan（已加 @Transactional）以毫秒级短事务完成。
    public String planDay(Long projectId, String characterRef, long gameDay) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return null;
        }
        String runMode = runModeOf(projectId);
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否特殊型查 actor_profile.type；
        // 普通型只走机制计划，无角色档案可注入 AI）
        CharacterProfileView ch = characterQueryPort.isSpecialNpc(projectId, characterRef) ? resolveSpecial(characterRef) : null;
        PlanData plan;
        // AI 生成（非 minimal 且预算可用；无窗口时自开）
        if (!RunModes.isMinimal(runMode) && tryConsumeBudget(projectId)) {
            plan = generatePlanAi(projectId, characterRef, ch, gameDay);
            if (plan == null) {
                plan = mechanismPlan(gameDay, seedOf(characterRef), planStream(seedOf(characterRef), gameDay));
            }
        } else {
            plan = mechanismPlan(gameDay, seedOf(characterRef), planStream(seedOf(characterRef), gameDay));
        }
        // 归属日归一化：AI 模板以「gameDay+1（展示日号）」为占位，AI 输出 date_game_day=gameDay+1，
        // 而查询侧统一用 0 基 floorDiv(gameHour,24) —— 归一化回 0 基，避免 findPlanForDay 匹配不上
        //
        if (plan.gameDay() != gameDay) {
            plan = plan.withGameDay(gameDay);
        }
        String json = toJson(plan);
        agentMemoryService.recordPlan(projectId, characterRef, json,
                plan.importance() == null ? 3 : plan.importance());
        // D10：把同一份计划同步落到 actor_state.daily_plan_json（该列此前只有读方、没有写方，
        // 实测两轮世界全 NULL）。失败只告警——计划已经在记忆流里，不能因为投影写失败就丢计划。
        syncDailyPlan(projectId, characterRef, json);
        log.info("[规划] 日计划生成：project={} ref={} 游戏日={} 条目={} AI={}",
                projectId, characterRef, gameDay, plan.items().size(), plan.fromAi());
        return json;
    }

    /**
     * 把日计划投影到 {@code actor_state.daily_plan_json}（D10；端口未装配/写入失败仅告警）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param json 计划 JSON 原文
     */
    private void syncDailyPlan(Long projectId, String characterRef, String json) {
        if (npcActivityPort == null || json == null || json.isBlank()) {
            return;
        }
        try {
            npcActivityPort.setDailyPlan(projectId, characterRef, json);
        } catch (Exception e) {
            log.warn("[规划] 当日计划写运行态列失败（不阻断计划本身）: ref={} : {}",
                    characterRef, e.getMessage());
        }
    }

    /**
     * 计划中断重排（世界事件打断时）：以「当前小时 + 事件摘要」为输入，AI 重排当前时段后的
     * 条目并写入一条新的 kind=plan 记忆（覆盖式推进，当天后续执行按新计划）。AI 失败回退机制
     * 计划（至少保证有可执行计划）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameHour 当前游戏小时
     *
     * @param eventText 打断事件摘要（可空）
     *
     * @return 重排后的计划 JSON 文本（当天无原计划时返回 null）
     */
    // ⚠️ jstack 抓修：同 planDay——本方法含 replan AI 调用，事务不得跨 AI 存活。
    public String replanOnDisruption(Long projectId, String characterRef, Long gameHour, String eventText) {
        if (projectId == null || characterRef == null || characterRef.isBlank() || gameHour == null) {
            return null;
        }
        long gameDay = Math.floorDiv(gameHour, 24);
        MemoryEvidenceView oldPlan = findPlanForDay(projectId, characterRef.trim(), gameDay);
        if (oldPlan == null) {
            return null; // 当天无计划，无需重排
        }
        String runMode = runModeOf(projectId);
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否特殊型查 actor_profile.type；
        // 普通型只走机制计划，无角色档案可注入 AI）
        CharacterProfileView ch = characterQueryPort.isSpecialNpc(projectId, characterRef) ? resolveSpecial(characterRef) : null;
        PlanData plan;
        if (!RunModes.isMinimal(runMode) && tryConsumeBudget(projectId)) {
            plan = generateReplanAi(projectId, characterRef, ch, gameDay, (int) Math.floorMod(gameHour, 24), eventText);
            if (plan == null) {
                plan = mechanismPlan(gameDay, seedOf(characterRef), planStream(seedOf(characterRef), gameDay));
            }
        } else {
            plan = mechanismPlan(gameDay, seedOf(characterRef), planStream(seedOf(characterRef), gameDay));
        }
        // 归属日归一化（同 planDay：AI 模板输出 date_game_day=gameDay+1，归一化回 0 基查询口径）
        if (plan.gameDay() != gameDay) {
            plan = plan.withGameDay(gameDay);
        }
        String json = toJson(plan);
        agentMemoryService.recordPlan(projectId, characterRef, json,
                plan.importance() == null ? 3 : plan.importance());
        // D10：重排后的计划同样投影到 actor_state.daily_plan_json（否则打断后运行态列还是旧日程）
        syncDailyPlan(projectId, characterRef, json);
        log.info("[规划] 计划中断重排：project={} ref={} 游戏日={} 事件={}",
                projectId, characterRef, gameDay, eventText == null ? "" : eventText);
        return json;
    }

    // ==================== 目标状态机（P0-3） ====================

    /**
     * 目标生命周期扫描（跨日执行一次）：按「最近一次有进展的游戏日」推进目标状态。
     *
     * <p><b>为什么必须做这件事</b>：澄江镇二日实跑的目标审计是「零状态流转」——
     * 51 个目标全程 {@code active}，达成 0、放弃 0、卡住 0。目标在 prompt 里只是一行装饰：
     * 既不会因为推进而向前，也不会因为做不到而退场，于是行动层永远围着生理需求打转。
     * 目标系统真正缺的不是状态枚举，而是<b>时间轴</b>。</p>
     *
     * <p><b>状态流转规则</b>（只对 active/blocked 生效，done/abandoned 是终态）：</p>
     * <ul>
     * <li>首次被扫描到（{@code progressGameDay} 为空）→ 记当天为基准日，先观察；</li>
     * <li>近期行动文本命中目标标题关键词（≥2 个二字片段）→ 视为<b>有进展</b>：基准日推到当天，
     * 若此前 blocked 则恢复 active 并清空原因（卡住的东西有人动了一下，就不该继续卡着）；</li>
     * <li>连续 {@code goalStallDays}（默认 3）个游戏日无进展 → {@code blocked}；</li>
     * <li>连续 {@code goalAbandonDays}（默认 7）个游戏日无进展 → {@code abandoned}。</li>
     * </ul>
     *
     * <p><b>为什么用行动文本命中而不是等 AI 判断</b>：AI 判断（反思链 goal_updates）是双通道之一，
     * 但它依赖反思触发与预算，实跑里一次都没发生；确定性超时是<b>兜底地板</b>——
     * 「三天没碰这件事」不需要模型也会被发现。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏时刻（秒；空/非法则跳过，不猜日号）
     *
     * @return 本次流转的目标数（0=无变化/未装配）
     */
    @Transactional
    public int sweepGoalLifecycle(Long projectId, Long gameSecond) {
        if (projectId == null || gameSecond == null || gameSecond <= 0) {
            return 0;
        }
        long day = Math.floorDiv(gameSecond, 86400L);
        int changed = 0;
        List<CharacterGoalView> goals;
        try {
            goals = characterGoalPort.goalsOfProject(projectId);
        } catch (Exception e) {
            log.warn("[规划] 目标生命周期扫描读取失败: project={} : {}", projectId, e.getMessage());
            return 0;
        }
        // 行动文本按角色缓存一次（同一角色的多个目标共用一份回看窗口，避免 N 次查询）
        Map<String, String> actionTextCache = new java.util.HashMap<>();
        for (CharacterGoalView g : goals) {
            try {
                if (g == null || g.goalId() == null) {
                    continue;
                }
                if (!STATUS_ACTIVE.equals(g.status()) && !STATUS_BLOCKED.equals(g.status())) {
                    continue;
                }
                if (g.progressGameDay() == null) {
                    characterGoalPort.markGoalProgress(g.goalId(), day);
                    continue;
                }
                long idle = day - g.progressGameDay();
                if (idle <= 0) {
                    continue;
                }
                String actions = actionTextCache.computeIfAbsent(
                        g.agentRef() == null ? "" : g.agentRef(), ref -> recentActionText(ref));
                if (mentionsAny(actions, g.title())) {
                    characterGoalPort.markGoalProgress(g.goalId(), day);
                    changed++;
                    continue;
                }
                int stall = goalStallDays > 0 ? goalStallDays : 3;
                int abandon = goalAbandonDays > stall ? goalAbandonDays : stall + 4;
                if (idle >= abandon && !STATUS_ABANDONED.equals(g.status())) {
                    characterGoalPort.markGoalAbandoned(g.goalId(),
                            "连续 " + idle + " 个游戏日没有进展，认了");
                    changed++;
                } else if (idle >= stall && STATUS_ACTIVE.equals(g.status())) {
                    characterGoalPort.markGoalBlocked(g.goalId(), "连续 " + idle + " 个游戏日没有进展");
                    changed++;
                }
            } catch (Exception e) {
                log.warn("[规划] 目标生命周期扫描单条失败（隔离继续）: goal={} : {}",
                        g == null ? null : g.goalId(), e.getMessage());
            }
        }
        if (changed > 0) {
            log.info("[规划] 目标生命周期扫描: project={} day={} 流转 {} 条", projectId, day, changed);
        }
        return changed;
    }

    /**
     * 【卡住的目标】决策注入段：把「这件事卡住了」摆到决策桌面上，让角色自己选择换法子/认了。
     *
     * <p>为什么要有这一段：{@link #sweepGoalLifecycle} 只改状态，状态本身不会进 prompt——
     * 只有 {@code active} 目标会经 {@link #goalsSummary} 注入【当前目标】。
     * 卡住的目标如果只是从 active 名单里消失，角色会像什么都没发生一样继续过日子，
     * 那就把「受挫」变成了「遗忘」。这一段的作用是把受挫<b>变成一次可决策的机会</b>：
     * 要么换个法子（继续 active），要么认了（abandoned），要么先放着（blocked）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameSecond 当前游戏时刻（秒；可空）
     *
     * @return 段文本（无卡住目标/未装配返回空串）
     */
    public String stalledGoalsSegment(Long projectId, String characterRef, Long gameSecond) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        try {
            if (!characterQueryPort.isSpecialNpc(projectId, characterRef)) {
                return "";
            }
            List<CharacterGoalView> blocked = characterGoalPort.goalsOfAgentInStatus(
                    projectId, characterRef, STATUS_BLOCKED);
            if (blocked.isEmpty()) {
                return "";
            }
            long day = gameSecond == null || gameSecond <= 0 ? -1L : Math.floorDiv(gameSecond, 86400L);
            StringBuilder sb = new StringBuilder(PromptSections.STALLED_GOALS);
            int n = 0;
            for (CharacterGoalView g : blocked) {
                if (n >= STALLED_INJECT_MAX) {
                    break;
                }
                sb.append("\n- \"").append(g.title()).append('"');
                if (day > 0 && g.progressGameDay() != null) {
                    long idle = day - g.progressGameDay();
                    if (idle > 0) {
                        sb.append(" has not moved for ").append(idle).append(" days");
                    }
                }
                sb.append(". Either find another way or give it up; do not keep burning time on it.");
                n++;
            }
            return n == 0 ? "" : sb.toString();
        } catch (Exception e) {
            log.warn("[规划] 卡住目标段组装失败（跳过）: project={} ref={} : {}",
                    projectId, characterRef, e.getMessage());
            return "";
        }
    }

    /**
     * 段【刚做过的事】：把本角色最近几条行动摆到决策桌面上，并明确要求「别重复、别写空话」。
     *
     * <p><b>为什么要这一段</b>（D1③）：实测两轮世界里，25 个角色的决策提示词有 85% 是逐字相同的
     * 常驻前缀（名册/亲属/地点/民情），真正随角色变化的部分只有一两百字——模型拿到的「差异信号」
     * 太弱，产出的行为自然收敛到同一批模板句（「…附近稍候片刻」占 26–39%）。常驻前缀是缓存收益的
     * 来源，不能删；能做的是把<b>决策相关</b>的那一小段做得更具体：这个人上一小时到底做了什么。</p>
     *
     * <p><b>为什么把「别写空话」也塞进这一段</b>：模型对「负面清单」的服从度明显高于正面描述
     * （与对话链 段3I 行为护栏同一原理）。句子短、位置靠后（靠近输出契约），成本约 100–150 字。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param limit 最多列举几条（&lt;=0 用默认 3）
     *
     * @return 段落文本（无行动记录/未装配/异常 → 空串）
     */
    public String recentActionsSegment(Long projectId, String characterRef, int limit) {
        if (characterRef == null || characterRef.isBlank()) {
            return "";
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return "";
        }
        int max = limit > 0 ? limit : RECENT_ACTION_INJECT_MAX;
        try {
            List<ActionLogView> logs = actionLogPort.logsOfCharacter(id);
            if (logs == null || logs.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder(
                    PromptSections.WHAT_YOU_DID + " Do not do any of it again this hour:");
            int n = 0;
            for (ActionLogView l : logs) {
                if (n >= max) {
                    break;
                }
                String text = l.summary() == null ? "" : l.summary().trim();
                if (text.isEmpty()) {
                    continue;
                }
                sb.append("\n- ").append(text.length() > 40 ? text.substring(0, 40) + "…" : text);
                n++;
            }
            if (n == 0) {
                return "";
            }
            sb.append("\nPick something different from the list above and more concrete."
                    + " Do not write filler such as \"wait a moment\" or \"idle about\";"
                    + " say where, with whom and what.");
            return sb.toString();
        } catch (Exception e) {
            log.debug("[规划] 近期行动段组装失败（跳过）: project={} ref={} : {}",
                    projectId, characterRef, e.getMessage());
            return "";
        }
    }

    /** 某角色近期行动文本（summary 拼接，最多 {@link #PROGRESS_LOOKBACK_ACTIONS} 条；失败返回空串）。 */
    private String recentActionText(String agentRef) {        if (agentRef == null || agentRef.isBlank()) {
            return "";
        }
        Long id = NpcRefs.idOf(agentRef);
        if (id == null) {
            return "";
        }
        try {
            List<ActionLogView> logs = actionLogPort.logsOfCharacter(id);
            if (logs == null || logs.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (ActionLogView l : logs) {
                if (n >= PROGRESS_LOOKBACK_ACTIONS) {
                    break;
                }
                if (l.summary() != null) {
                    sb.append(l.summary()).append('；');
                }
                if (l.detail() != null) {
                    sb.append(l.detail()).append('；');
                }
                n++;
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[规划] 近期行动文本读取失败（按无进展处理）: ref={} : {}", agentRef, e.getMessage());
            return "";
        }
    }

    /**
     * 目标标题是否被行动文本「碰到」（P0-3 进展判定，纯静态可单测）。
     *
     * <p>判据取标题的<b>二字片段</b>，命中 ≥2 个不同片段才算有进展：
     * 单个片段太容易误命中（「去河边」与「攒钱娶媳妇」共享一个「钱」字就断言有进展，显然不对），
     * 两个片段才构成语义锚点。宁可漏判（目标多卡一天）也不误判（把无关行动当成推进）。</p>
     *
     * @param actionText 行动文本拼串（可空）
     *
     * @param title 目标标题（可空）
     *
     * @return true=有进展迹象
     */
    public static boolean mentionsAny(String actionText, String title) {
        if (actionText == null || actionText.isBlank() || title == null || title.isBlank()) {
            return false;
        }
        String t = title.trim();
        if (t.length() < 2) {
            return actionText.contains(t);
        }
        java.util.Set<String> distinct = new java.util.HashSet<>();
        int hits = 0;
        for (int i = 0; i + 2 <= t.length(); i++) {
            String bigram = t.substring(i, i + 2);
            if (!distinct.add(bigram)) {
                continue;
            }
            if (actionText.contains(bigram) && ++hits >= 2) {
                return true;
            }
        }
        return false;
    }

    // ==================== 感知注入文本（目标 + 计划） ====================

    /**
     * 感知【当前目标】摘要：该角色 active 目标 top2（按优先级 desc + 新）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @return 摘要文本（无目标返回空串）；普通型无目标表返回空串
     */
    public String goalsSummary(Long projectId, String characterRef) {
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否特殊型查 actor_profile.type，普通型无目标）
        if (projectId == null || characterRef == null || !characterQueryPort.isSpecialNpc(projectId, characterRef)) {
            return "";
        }
        try {
            List<CharacterGoalView> goals = new java.util.ArrayList<>(
                    characterGoalPort.goalsOfAgentInStatus(projectId, characterRef, "active"));
            if (goals.isEmpty()) {
                return "";
            }
            goals.sort(java.util.Comparator
                    .comparingInt((CharacterGoalView g) -> g.priority() == null ? 3 : g.priority()).reversed()
                    .thenComparing(g -> g.createdAt() == null ? java.time.LocalDateTime.MIN : g.createdAt(),
                            java.util.Comparator.reverseOrder()));
            StringBuilder sb = new StringBuilder(PromptSections.CURRENT_GOAL);
            int n = 0;
            for (CharacterGoalView g : goals) {
                if (n >= GOALS_SUMMARY_MAX) {
                    break;
                }
                sb.append("\n- [").append(g.priority() == null ? 3 : g.priority()).append("] ").append(g.title());
                if (g.description() != null && !g.description().isBlank()) {
                    // The goal description is injected in full: there is no character cap on it.
                    sb.append(" (").append(g.description()).append(")");
                }
                n++;
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("[规划] 目标摘要查询失败: project={} ref={} : {}", projectId, characterRef, e.getMessage());
            return "";
        }
    }

    /**
     * 感知【今日计划】摘要：该角色当天计划的当前时段条目（含未来 1~2 条预告）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameHour 当前游戏小时（可空=世界时钟）
     *
     * @return 摘要文本（无计划返回空串）
     */
    public String planSummary(Long projectId, String characterRef, Long gameHour) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        Long gh = gameHour != null ? gameHour : worldClockService.currentGameHour(projectId);
        if (gh == null) {
            return "";
        }
        long gameDay = Math.floorDiv(gh, 24);
        try {
            MemoryEvidenceView planMem = findPlanForDay(projectId, characterRef.trim(), gameDay);
            if (planMem == null) {
                return "";
            }
            PlanData plan = parsePlan(planMem.content());
            if (plan == null || plan.items() == null || plan.items().isEmpty()) {
                return "";
            }
            int hourOfDay = (int) Math.floorMod(gh, 24);
            PlanItem current = null;
            List<PlanItem> upcoming = new ArrayList<>();
            for (PlanItem it : plan.items()) {
                if (it.hour() <= hourOfDay) {
                    current = it;
                } else if (upcoming.size() < 2) {
                    upcoming.add(it);
                }
            }
            StringBuilder sb = new StringBuilder(PromptSections.TODAYS_PLAN);
            if (current != null) {
                sb.append("\n- now (").append(current.hour()).append(":00): ")
                        .append(current.action() == null || current.action().isBlank()
                                ? "ordinary daily activity" : current.action());
            } else if (!plan.items().isEmpty()) {
                PlanItem first = plan.items().get(0);
                sb.append("\n- next (").append(first.hour()).append(":00): ")
                        .append(first.action() == null || first.action().isBlank()
                                ? "ordinary daily activity" : first.action());
            }
            // When there is no current item the first upcoming entry is already shown as "next",
            // so the rest start from the second one.
            int skip = (current == null && !upcoming.isEmpty()) ? 1 : 0;
            for (int i = skip; i < upcoming.size(); i++) {
                PlanItem it = upcoming.get(i);
                sb.append("\n- later (").append(it.hour()).append(":00): ")
                        .append(it.action() == null || it.action().isBlank()
                                ? "ordinary daily activity" : it.action());
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("[规划] 计划摘要查询失败: project={} ref={} : {}", projectId, characterRef, e.getMessage());
            return "";
        }
    }

    /**
     * 当日计划全文（角色页「目标/计划」Tab 展示用）：返回当天 kind=plan 记忆的 JSON 内容
     * （含 date_game_day/fromAi/items）；无计划返回空串。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @return 计划 JSON 文本（无计划空串）
     */
    public String planToday(Long projectId, String characterRef) {
        if (projectId == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        Long gh = worldClockService.currentGameHour(projectId);
        if (gh == null) {
            return "";
        }
        long gameDay = Math.floorDiv(gh, 24);
        MemoryEvidenceView planMem = findPlanForDay(projectId, characterRef.trim(), gameDay);
        return planMem == null ? "" : planMem.content();
    }

    // ==================== AI 生成内部 ====================

    /**
     * 星期提示（V1.1.4 时间性验证）：形如「第 3 日，周三，工作日」。
     * <p>只陈述事实、不指示行为差异——工作日/周末的分布差异必须由模型自发产生，
     * 否则审计测到的是提示词而非时间理解。</p>
     *
     * @param gameSecond 规划基准游戏秒（与世界历同源）
     *
     * @return 星期提示文本
     */
    private String weekdayHint(long gameSecond) {
        long dayIndex = Math.floorDiv(gameSecond, 86400L);
        int weekday = WorldTimeText.weekdayIndex(gameSecond);
        String kind = WorldTimeText.isWeekend(weekday) ? "weekend" : "weekday";
        return "day " + (dayIndex + 1) + ", " + WorldTimeText.weekdayLabel(weekday) + ", " + kind;
    }

    /** AI 生成日计划（plan_day 模板，scene=plan_day 用量）；失败返回 null（调用方回退机制） */
    private PlanData generatePlanAi(Long projectId, String characterRef, CharacterProfileView ch, long gameDay) {
        Long userId = projectOwner(projectId);
        Map<String, Object> placeholders = new LinkedHashMap<>();
        placeholders.put("character_info", characterInfo(ch));
        placeholders.put("world_setting", worldSetting(projectId));
        placeholders.put("current_state", currentState(ch, gameDay * 24L + 8));
        placeholders.put("goals", goalsSummary(projectId, characterRef));
        placeholders.put("date_game_day", gameDay + 1);
        placeholders.put("weekday_hint", weekdayHint(gameDay * 86400L + 8 * 3600L));
        String prompt = promptTemplateService.render(userId, projectId, PromptCatalog.CODE_PLAN_DAY,
                PromptVars.fromMap(placeholders));
        String sys = promptTemplateService.systemMessage(userId, projectId, PromptCatalog.CODE_PLAN_DAY, null);
        // 批5 世界与叙事：日计划生成属「角色视角」生成——前置 V2.0 段1A+1C+2D+2E
        // （memoryChainContext：世界观+角色核心卡+当前世界动态+当前状态；未装配/失败零阻断）
        String planCtx = aiContextInjector == null ? ""
                : aiContextInjector.memoryChainContext(projectId, characterRef, (gameDay * 24L + 8) * 3600L);
        String finalPrompt = planCtx.isBlank() ? prompt : planCtx + "\n\n" + prompt;
        try {
            AiChatResult result = AgentCallContext.run("plan_day", ch == null ? null : ch.characterId(), () ->
                    aiChatGateway.chatCompletion(userId, projectId, null, chatRequest(finalPrompt, sys)));
            usageLogService.record(new AiUsageRecord(userId, projectId,
                    ch == null ? null : ch.characterId(), result.providerId(), result.model(), "plan_day",
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0));
            PlanData plan = parsePlan(result.content());
            if (plan == null || plan.items() == null || plan.items().isEmpty()) {
                return null;
            }
            return plan.withFromAi(true);
        } catch (Exception e) {
            log.warn("[规划] 日计划 AI 生成失败，回退机制: project={} ref={} : {}", projectId, characterRef, e.getMessage());
            return null;
        }
    }

    /** AI 重排（plan_replan 模板，scene=plan_replan 用量）；失败返回 null */
    private PlanData generateReplanAi(Long projectId, String characterRef, CharacterProfileView ch, long gameDay,
                                      int hourOfDay, String eventText) {
        Long userId = projectOwner(projectId);
        MemoryEvidenceView oldPlan = findPlanForDay(projectId, characterRef.trim(), gameDay);
        Map<String, Object> placeholders = new LinkedHashMap<>();
        placeholders.put("character_info", characterInfo(ch));
        placeholders.put("world_setting", worldSetting(projectId));
        placeholders.put("current_state", currentState(ch, gameDay * 24L + hourOfDay));
        placeholders.put("goals", goalsSummary(projectId, characterRef));
        placeholders.put("date_game_day", gameDay + 1);
        placeholders.put("current_hour", hourOfDay);
        placeholders.put("weekday_hint", weekdayHint(gameDay * 86400L + hourOfDay * 3600L));
        placeholders.put("disruption_event", eventText == null || eventText.isBlank() ? "(none)" : eventText);
        placeholders.put("old_plan", oldPlan == null ? "(none)" : oldPlan.content());
        String prompt = promptTemplateService.render(userId, projectId, PromptCatalog.CODE_PLAN_REPLAN,
                PromptVars.fromMap(placeholders));
        String sys = promptTemplateService.systemMessage(userId, projectId, PromptCatalog.CODE_PLAN_REPLAN, null);
        // 批5 世界与叙事：计划中断重排属「角色视角」生成——前置 V2.0 段1A+1C+2D+2E
        // （memoryChainContext：世界观+角色核心卡+当前世界动态+当前状态；未装配/失败零阻断）
        String replanCtx = aiContextInjector == null ? ""
                : aiContextInjector.memoryChainContext(projectId, characterRef,
                        (gameDay * 24L + hourOfDay) * 3600L);
        String finalPrompt = replanCtx.isBlank() ? prompt : replanCtx + "\n\n" + prompt;
        try {
            AiChatResult result = AgentCallContext.run("plan_replan", ch == null ? null : ch.characterId(), () ->
                    aiChatGateway.chatCompletion(userId, projectId, null, chatRequest(finalPrompt, sys)));
            usageLogService.record(new AiUsageRecord(userId, projectId,
                    ch == null ? null : ch.characterId(), result.providerId(), result.model(), "plan_replan",
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), 0));
            PlanData plan = parsePlan(result.content());
            if (plan == null || plan.items() == null || plan.items().isEmpty()) {
                return null;
            }
            return plan.withFromAi(true);
        } catch (Exception e) {
            log.warn("[规划] 计划重排 AI 生成失败，回退机制: project={} ref={} : {}", projectId, characterRef, e.getMessage());
            return null;
        }
    }

    /** 组装 AI 请求（system 提示词存在则前置） */
    private AiChatRequest chatRequest(String prompt, String sys) {
        List<AiChatRequest.ChatMessage> messages = new ArrayList<>();
        if (sys != null && !sys.isBlank()) {
            messages.add(new AiChatRequest.ChatMessage("system", sys));
        }
        messages.add(new AiChatRequest.ChatMessage("user", prompt));
        return new AiChatRequest(null, messages, 0.3, AI_MAX_TOKENS, true);
    }

    // ==================== 机制化计划（零 AI 成本，确定性） ====================

    /**
     * 机制化日计划（零 AI 成本）：按游戏日/角色 seed 确定性生成 5~8 个时段条目——
     * 对齐既有作息规则（0-5 休息 / 6-7 出行 / 8-11 劳作 / 12-13 午休 / 14-17 劳作 / 18-19 归途 / 20-22 社交 / 23 就寝），
     * 个体差异由 seed 微调（去「同一小时反复重算相同状态」的单一化，）。静态可测。
     *
     * @param gameDay 游戏日编号（>=0）
     *
     * @param seed 角色稳定种子（如 characterRef.hashCode 或 npc.id）
     *
 * @param rng 随机流（由调用方按 {@code seed * 31 + gameDay} 派生，种子式保持不变）
     *
     * @return 计划数据
     */
    public static PlanData mechanismPlan(long gameDay, int seed, Random rng) {
        int n = PLAN_ITEMS_MIN + rng.nextInt(PLAN_ITEMS_MAX - PLAN_ITEMS_MIN + 1);
        List<PlanItem> items = new ArrayList<>();
        int[] anchors = {6, 8, 11, 13, 15, 18, 20, 23};
        int idx = 0;
        for (int i = 0; i < n && idx < anchors.length; i++) {
            int hour = anchors[idx] + (idx == 0 && rng.nextBoolean() ? 0 : 0);
            String action = switch (idx) {
                case 0 -> "晨起出门，前往日常活动地点";
                case 1 -> "从事上午的工作/劳作";
                case 2 -> rng.nextBoolean() ? "采购或处理生活事务" : "与邻里交谈交换消息";
                case 3 -> "午间小憩，短暂歇息";
                case 4 -> "继续下午的事务";
                case 5 -> "收工归途，返回住处";
                case 6 -> rng.nextBoolean() ? "在茶楼/广场与熟人攀谈" : "整理今日见闻，做准备";
                default -> "就寝歇息";
            };
            items.add(new PlanItem(hour, action, "驻地附近", null, idx == 2 ? "talk" : (idx == 3 ? "rest" : "stop")));
            idx++;
        }
        return new PlanData(gameDay, items, 3, false);
    }

    /**
 * 计划随机流：容器随机源按 {@code seed * 31 + gameDay} 派生——与改造前
     * {@code new Random(seed * 31L + gameDay)} 逐位同序列，同一角色同一游戏日的机制计划完全可复现。
     *
     * @param seed 角色稳定种子（见 {@link #seedOf(String)}）
     *
     * @param gameDay 游戏日编号
     *
     * @return 该角色该日的计划随机流
     */
    Random planStream(int seed, long gameDay) {
        return deterministicRandom.randomOf(seed * 31L + gameDay);
    }

    /** 角色稳定种子（统一引用 {@code npc:{id}} 用 id，其他用 hash） */
    public static int seedOf(String characterRef) {
        if (characterRef == null) {
            return 1;
        }
        // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
        // （保持原有 & 0x7fffffff 位运算与「非法 → hash 兜底」语义）
        Long id = NpcRefs.idOf(characterRef);
        if (id != null) {
            return (int) (id & 0x7fffffff);
        }
        return Math.abs(characterRef.hashCode()) + 1;
    }

    // ==================== 纯逻辑（可单测） ====================

    /**
     * 解析 AI 目标输出 JSON 数组（静态可测）：剥代码块/说明文字，提取 [{title,description,priority}]。
     * 失败/非法返回空列表。
     */
    public static List<GoalDraft> parseGoals(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        JsonNode node;
        try {
            String json = JsonUtil.extractJson(content);
            if (json == null) {
                return List.of();
            }
            node = new ObjectMapper().readTree(json);
        } catch (Exception e) {
            return List.of();
        }
        List<GoalDraft> out = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode it : node) {
                out.add(new GoalDraft(it.path("title").asText(null),
                        it.path("description").asText(null),
                        it.path("priority").isInt() ? it.path("priority").asInt(3) : null));
            }
        } else if (node != null && node.isObject()) {
            // 兼容单对象输出
            out.add(new GoalDraft(node.path("title").asText(null),
                    node.path("description").asText(null),
                    node.path("priority").isInt() ? node.path("priority").asInt(3) : null));
        }
        return out;
    }

    /**
     * 解析日计划 JSON（静态可测）：{"date_game_day":N,"items":[{"hour":8,"action":"...","target":"...","location":"...","state":"..."}]}。
     * 非法/缺 items 返回 null。
     */
    public static PlanData parsePlan(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        try {
            JsonNode node = new ObjectMapper().readTree(content);
            if (node == null || !node.isObject()) {
                return null;
            }
            long gameDay = node.path("date_game_day").asLong(0);
            boolean fromAi = node.path("fromAi").asBoolean(false);
            List<PlanItem> items = new ArrayList<>();
            JsonNode arr = node.path("items");
            if (!arr.isArray()) {
                return null;
            }
            for (JsonNode it : arr) {
                if (!it.path("hour").isInt()) {
                    continue;
                }
                int hour = Math.floorMod(it.path("hour").asInt(0), 24);
                items.add(new PlanItem(hour,
                        it.path("action").asText(null),
                        it.path("target").asText(null),
                        it.path("location").asText(null),
                        it.path("state").asText(null)));
            }
            if (items.isEmpty()) {
                return null;
            }
            return new PlanData(gameDay, items, 3, fromAi);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 查找某游戏日的计划记忆（type=plan + date_game_day 匹配）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用
     *
     * @param gameDay 游戏日编号
     *
     * @return 匹配的计划记忆（无返回 null）
     */
    MemoryEvidenceView findPlanForDay(Long projectId, String characterRef, long gameDay) {
        // 端口自带「ref 查不到 → 按 character_id 再查一次」的旧双轨兜底（见 MemoryQueryPort#memoriesOf）
        List<MemoryEvidenceView> plans = memoryRepository.memoriesOf(projectId, characterRef, "plan", 0);
        for (MemoryEvidenceView m : plans) {
            PlanData p = parsePlan(m.content());
            if (p != null && p.gameDay() == gameDay) {
                return m;
            }
        }
        return null;
    }

    // ==================== 私有辅助 ====================

    /** 解析角色档案实体 */
    private CharacterProfileView resolveSpecial(String characterRef) {
        // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return null;
        }
        return characterQueryPort.profileOf(id);
    }

    /** Character profile summary handed to the model. */
    private String characterInfo(CharacterProfileView ch) {
        if (ch == null) {
            return "(character profile missing)";
        }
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
            java.util.List<String> bits = new ArrayList<>();
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "personality", "traits_summary"));
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "values", "life_goals"));
            bits.addAll(personaService.newTextsOf(ch.characterId(), bits, 3, "dims", "habits", "micro_movements"));
            if (!bits.isEmpty()) {
                sb.append("；人设：").append(String.join("、", bits));
            }
        } catch (Exception ignored) {
            // 忽略角色卡解析失败
        }
        return sb.toString();
    }

    /**
     * 角色档案摘要（characterRef 版，公开——ReflectionService 反思输入用）。
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @return 档案摘要文本
     */
    public String characterInfoText(String characterRef) {
        if (characterRef == null || characterRef.isBlank()) {
            return "（角色信息缺失）";
        }
        // ：npc:{id} 不再编码类型，此处按意图 B 处理（是否普通型查 actor_profile.type；
        // 上游无 projectId → 走不做项目校验的宽松解析，解析不到回退 special 口径）
        if (NpcRefs.TYPE_COMMON.equals(characterQueryPort.typeOfLenient(characterRef))) {
            // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
            Long id = NpcRefs.idOf(characterRef);
            CharacterProfileView npc = id == null ? null : characterQueryPort.profileOf(id);
            if (npc == null) {
                return "（角色信息缺失）";
            }
            return "姓名：" + npc.name()
                    + (npc.race() == null || npc.race().isBlank() ? "" : "；种族：" + npc.race())
                    + (npc.occupation() == null || npc.occupation().isBlank() ? "" : "；职业：" + npc.occupation())
                    + (npc.affiliation() == null || npc.affiliation().isBlank() ? "" : "；归属：" + npc.affiliation())
                    + (npc.location() == null || npc.location().isBlank() ? "" : "；位置：" + npc.location())
                    + (npc.detail() == null || npc.detail().isBlank() ? "" : "；详情：" + npc.detail());
        }
        CharacterProfileView ch = resolveSpecial(characterRef);
        return characterInfo(ch);
    }

    /** 当前状态文本（AI 生成输入；特殊型=角色状态/普通型=居民档案） */
    private String currentState(CharacterProfileView ch, Long gameHour) {
        if (ch == null) {
            return "（当前状态未知）";
        }
        String time = gameHour == null ? "未知时刻" : WorldTimeText.formatGameTime(gameHour);
        return "当前游戏时刻：" + time
                + "；角色状态：" + (ch.currentActivity() == null || ch.currentActivity().isBlank()
                ? "空闲" : ch.currentActivity())
                + (ch.location() == null || ch.location().isBlank() ? "" : "；位置：" + ch.location());
    }

    /** 世界观设定文本（截断；优先注入器按 actor_world_setting 拼装的世界观简报，回退 project.summary） */
    private String worldSetting(Long projectId) {
        if (aiContextInjector != null) {
            try {
                String brief = aiContextInjector.worldBrief(projectId);
                if (brief != null && !brief.isBlank()) {
                    return brief;
                }
            } catch (Exception e) {
                log.debug("[规划] 世界观简报读取失败（回退 project.summary）: project={} : {}", projectId, e.getMessage());
            }
        }
        String summary = projectPort.summaryOf(projectId);
        return summary == null ? "" : summary.trim();
    }

    /** 项目归属用户（AI 调用凭据） */
    private Long projectOwner(Long projectId) {
        com.holzyn.actor.shared.dto.project.ProjectView view = projectPort.projectOf(projectId);
        return view == null ? null : view.userId();
    }

    /** 项目运行模式（无引擎行回退 standard） */
    private String runModeOf(Long projectId) {
        return engineConfigPort.runModeOf(projectId);
    }

    /**
     * 预算消耗（手动/事件路径自开窗口，对齐 AgentRuntime ownsTick 模式）：
     * 无外层预算窗口（世界引擎未在 tick）时自开一个默认窗口并消耗一次后立即关闭，
     * 否则复用共享窗口（世界引擎 tick 进行中，预算统一进门面，修）。
     *
     * @param projectId 项目 ID
     *
     * @return true=预算充足并已消耗
     */
    private boolean tryConsumeBudget(Long projectId) {
        if (projectId == null) {
            return false;
        }
        boolean ownsTick = budgetGuard.budgetTotal(projectId) < 0;
        if (ownsTick) {
            budgetGuard.beginTick(projectId, SELF_BUDGET);
        }
        boolean ok;
        try {
            ok = budgetGuard.tryConsume(projectId);
        } finally {
            if (ownsTick) {
                budgetGuard.endTick(projectId);
            }
        }
        return ok;
    }

    /** 校验项目归属当前用户（越权抛 404；单用户 id=1 无登录场景走 project 存在性校验） */
    private void requireProject(Long projectId) {
        if (!projectPort.exists(projectId)) {
            throw new BizException(404, "项目不存在或已删除");
        }
    }

    /** 数组字段到摘要片段 */
    private void appendBits(java.util.List<String> bits, JsonNode node, int max) {
        if (node != null && node.isArray()) {
            node.forEach(n -> {
                String v = n.asText("");
                if (!v.isBlank() && bits.size() < max) {
                    bits.add(v);
                }
            });
        }
    }

    /** 截断 */
    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() > max) {
            return t.substring(0, max);
        }
        return t;
    }

    /** 计划 JSON 序列化 */
    private String toJson(PlanData plan) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date_game_day", plan.gameDay());
            m.put("fromAi", plan.fromAi());
            List<Map<String, Object>> items = new ArrayList<>();
            for (PlanItem it : plan.items()) {
                Map<String, Object> im = new LinkedHashMap<>();
                im.put("hour", it.hour());
                im.put("action", it.action());
                im.put("target", it.target());
                im.put("location", it.location());
                im.put("state", it.state());
                items.add(im);
            }
            m.put("items", items);
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return "{\"date_game_day\":" + plan.gameDay() + ",\"items\":[]}";
        }
    }

    // ==================== 内部记录 ====================

    /** 目标草稿（AI 解析结果） */
    record GoalDraft(String title, String description, Integer priority) {
    }

    /** 计划条目 */
    public record PlanItem(int hour, String action, String target, String location, String state) {
    }

    /** 计划数据（游戏日 + 条目 + 重要度 + 是否 AI） */
    public record PlanData(long gameDay, List<PlanItem> items, Integer importance, boolean fromAi) {
        PlanData withFromAi(boolean ai) {
            return new PlanData(gameDay, items, importance, ai);
        }

        PlanData withGameDay(long day) {
            return new PlanData(day, items, importance, fromAi);
        }
    }
}
