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

package com.holzyn.actor.domain.world.dispatch.service;

import com.holzyn.actor.domain.world.adjudicate.service.ActionAdjudicationService;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.view.ActionDispatchReport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 到期行动派发（P5：容器调度所有权的落点，路线图 B-05）。
 *
 * <p><b>它替谁干活</b>：迁移前这四件事写在容器的 {@code WorldTickScheduler} 里——
 * 扫 `actor_action_plan` 的到期行（owner=npc）、按角色解析项目（owner=npc）、
 * 读时钟判暂停（owner=world）、判实时决策是否激活（owner=agent），最后经
 * `ActionExecutionPort`（owner=agent）或裁决门执行。四个 owner 分属三个引擎，实现却在容器，
 * 于是一条负向承诺（「暂停/未激活的世界里角色不行动」）的实现细节散在三个端口的语义里：
 * 谁收窄一次契约，都可能把它改坏，而改坏的现场看起来完全正常。</p>
 *
 * <p><b>为什么不在容器里保留「薄壳 + 端口」两套</b>：薄壳只转发一次也能满足「容器不 import CE」，
 * 但扫描/暂停/激活的<b>顺序</b>与<b>跳过语义</b>仍在容器 → 下次改动又会有人去改容器。
 * 顺序本身就是业务口径：先判暂停再判激活（暂停时不去问激活状态，避免未激活日志刷屏），
 * 单条失败隔离（一条炸掉不能带走同批）。这些只能有一处。</p>
 *
 * <p><b>与迁移前逐条对齐的三条负向承诺</b>：</p>
 * <ol>
 *   <li>世界暂停（`clock.paused=1`）→ 计划不执行，留在 {@code planned} 等世界恢复；</li>
 *   <li>实时决策未激活 → 计划不执行（世界没在运行，角色不应继续行动）；</li>
 *   <li>角色行缺失（历史脏行）→ 视为「未暂停」，照常执行（不能让脏行让计划永远卡住）。</li>
 * </ol>
 *
 * <p><b>为什么依赖全是 {@link ObjectProvider}</b>：本服务在裁剪上下文（单测、无物品域的世界、
 * 未装裁决服务的部署）里也要能构造出来——缺席时的降级语义写在 {@link #dispatchDueRealTimePlans()}
 * 里，而不是靠构造失败表达。「构造不出来」会让整个容器定时器起不来，那是把可选能力做成了硬依赖。</p>
 *
 * <p><b>事务边界</b>：本类<b>不开事务</b>（T2，端口实现/调度编排不拥有写事务）。真正的写入在
 * {@code ActionAdjudicationService.executeGated}（裁决+执行+结论）与
 * {@code AgentActionService.execute}（行动本体）各自的事务里。</p>
 */
@Slf4j
@Service
public class DueActionDispatchService {

    /** 计划表只读面（到期行，真实时间口径：游戏时刻排程行由端口剔除）。 */
    private final ObjectProvider<ActionPlanPort> actionPlanProvider;

    /** 角色档案只读面（角色 → 项目归属）。 */
    private final ObjectProvider<CharacterQueryPort> characterQueryProvider;

    /** 世界运行时（读时钟行的暂停位）。 */
    private final ObjectProvider<WorldRuntimePort> worldRuntimeProvider;

    /** 实时决策激活闸门（可缺席=不做激活判定，与迁移前的可空依赖同义）。 */
    private final ObjectProvider<DecisionActivationPort> decisionActivationProvider;

    /** 裁决门（本模块服务；缺席时回落「只执行本体」）。 */
    private final ObjectProvider<ActionAdjudicationService> adjudicationProvider;

    /** 行动本体执行（agent 提供；缺席时本轮计为失败，绝不假装处理过）。 */
    private final ObjectProvider<ActionExecutionPort> executionProvider;

    /**
     * 构造（新类，全部走构造器注入）。
     *
     * @param actionPlanProvider 计划只读面
     *
     * @param characterQueryProvider 角色档案
     *
     * @param worldRuntimeProvider 世界运行时
     *
     * @param decisionActivationProvider 实时决策激活闸门（可缺席）
     *
     * @param adjudicationProvider 裁决门（可缺席）
     *
     * @param executionProvider 行动本体执行（可缺席）
     */
    public DueActionDispatchService(ObjectProvider<ActionPlanPort> actionPlanProvider,
                                    ObjectProvider<CharacterQueryPort> characterQueryProvider,
                                    ObjectProvider<WorldRuntimePort> worldRuntimeProvider,
                                    ObjectProvider<DecisionActivationPort> decisionActivationProvider,
                                    ObjectProvider<ActionAdjudicationService> adjudicationProvider,
                                    ObjectProvider<ActionExecutionPort> executionProvider) {
        this.actionPlanProvider = actionPlanProvider;
        this.characterQueryProvider = characterQueryProvider;
        this.worldRuntimeProvider = worldRuntimeProvider;
        this.decisionActivationProvider = decisionActivationProvider;
        this.adjudicationProvider = adjudicationProvider;
        this.executionProvider = executionProvider;
    }

    /**
     * 派发一轮到期的实时行动计划。
     *
     * <p>顺序固定：扫到期 → 逐条（暂停 → 激活 → 裁决/本体）。任何一条抛异常只让 {@code failed} 加一，
     * 同批其余照跑——这条隔离是迁移前 {@code WorldTickScheduler} 的内层 try，位置换了、语义没换。</p>
     *
     * @return 本轮计数报告（永不 {@code null}）
     */
    public ActionDispatchReport dispatchDueRealTimePlans() {
        ActionPlanPort plans = actionPlanProvider.getIfAvailable();
        if (plans == null) {
            log.debug("[调度] 计划端口未装配，本轮零派发");
            return ActionDispatchReport.EMPTY;
        }
        List<ActionPlanView> due;
        try {
            due = plans.dueRealTimePlans("planned", LocalDateTime.now());
        } catch (RuntimeException e) {
            // 扫库即失败：本轮零动作（下一次扫描自然重试），但不能让异常穿到定时器
            log.warn("[调度] 到期计划扫描失败（本轮零派发）: {}", e.getMessage());
            return ActionDispatchReport.EMPTY;
        }
        if (due == null || due.isEmpty()) {
            return ActionDispatchReport.EMPTY;
        }
        ActionAdjudicationService adjudication = adjudicationProvider.getIfAvailable();
        ActionExecutionPort execution = executionProvider.getIfAvailable();
        int dispatched = 0;
        int skippedPaused = 0;
        int skippedInactive = 0;
        int failed = 0;
        for (ActionPlanView plan : due) {
            if (plan == null || plan.planId() == null) {
                failed++;
                continue;
            }
            try {
                Long projectId = projectIdOf(plan.characterId());
                if (paused(projectId)) {
                    skippedPaused++;
                    log.info("[调度] 到期行动跳过（世界已暂停）: plan={} char={}",
                            plan.planId(), plan.characterId());
                    continue;
                }
                if (!active(projectId)) {
                    skippedInactive++;
                    log.info("[调度] 到期行动跳过（实时决策未激活）: plan={} char={}",
                            plan.planId(), plan.characterId());
                    continue;
                }
                if (!dispatchOne(plan, adjudication, execution)) {
                    failed++;
                    continue;
                }
                dispatched++;
            } catch (RuntimeException e) {
                // 单条失败隔离：一条计划炸掉不能带走同批其余计划
                failed++;
                log.warn("[调度] 到期行动派发失败（隔离继续）: plan={} : {}",
                        plan.planId(), e.getMessage());
            }
        }
        ActionDispatchReport report = new ActionDispatchReport(due.size(), dispatched,
                skippedPaused, skippedInactive, failed);
        if (report.acted() || report.failed() > 0 || report.skippedPaused() > 0
                || report.skippedInactive() > 0) {
            log.info("[调度] 到期行动派发完成：due={} dispatched={} paused={} inactive={} failed={}",
                    report.due(), report.dispatched(), report.skippedPaused(),
                    report.skippedInactive(), report.failed());
        }
        return report;
    }

    /**
     * 派发单条：有裁决门就门控执行，否则按行执行本体。
     *
     * <p><b>为什么裁决门优先</b>：裁决门内部包含「开关关闭直接执行」「效果落地」「结论三列」，
     * 走它就是走 P4 的唯一结论出口；只有当整个裁决服务缺席（裁剪上下文）时才退回按行执行——
     * 这与迁移前容器「裁决口缺席即回落」的语义一致，区别只是判据从「端口是否装配」变成
     * 「服务是否装配」，因为容器已经不再认识端口。</p>
     *
     * @param plan 计划视图
     *
     * @param adjudication 裁决门（可空）
     *
     * @param execution 行动本体执行端口（可空）
     *
     * @return true=已交给某个执行入口；false=两个入口都缺席（计入 failed，绝不假装处理过）
     */
    private boolean dispatchOne(ActionPlanView plan, ActionAdjudicationService adjudication,
                                ActionExecutionPort execution) {
        if (adjudication != null) {
            adjudication.executeGated(plan.planId());
            return true;
        }
        if (execution != null && execution.available()) {
            execution.executePlan(plan);
            return true;
        }
        log.warn("[调度] 到期行动无执行入口（裁决服务与执行端口都缺席）: plan={}", plan.planId());
        return false;
    }

    /**
     * 角色所属项目（无角色/端口缺席返回 {@code null}）。
     *
     * @param characterId 角色 ID（可空）
     *
     * @return 项目 ID 或 {@code null}
     */
    private Long projectIdOf(Long characterId) {
        if (characterId == null) {
            return null;
        }
        CharacterQueryPort characters = characterQueryProvider.getIfAvailable();
        if (characters == null) {
            return null;
        }
        try {
            return characters.projectIdOf(characterId);
        } catch (RuntimeException e) {
            log.debug("[调度] 角色归属解析失败（按无项目处理）: char={} : {}", characterId, e.getMessage());
            return null;
        }
    }

    /**
     * 世界是否暂停（无项目/无时钟/端口缺席一律视为未暂停，与迁移前一致）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @return true=世界已暂停
     */
    private boolean paused(Long projectId) {
        if (projectId == null) {
            return false;
        }
        WorldRuntimePort runtime = worldRuntimeProvider.getIfAvailable();
        if (runtime == null) {
            return false;
        }
        try {
            var clock = runtime.findClockView(projectId);
            return clock != null && Integer.valueOf(1).equals(clock.paused());
        } catch (RuntimeException e) {
            log.debug("[调度] 暂停位读取失败（按未暂停处理）: project={} : {}", projectId, e.getMessage());
            return false;
        }
    }

    /**
     * 实时决策是否激活（端口缺席/无项目 = 不做判定，直接放行）。
     *
     * @param projectId 项目 ID（可空）
     *
     * @return true=可以执行
     */
    private boolean active(Long projectId) {
        if (projectId == null) {
            return true;
        }
        DecisionActivationPort activation = decisionActivationProvider.getIfAvailable();
        if (activation == null) {
            return true;
        }
        try {
            return activation.isActive(projectId);
        } catch (RuntimeException e) {
            log.debug("[调度] 激活判定失败（按激活放行）: project={} : {}", projectId, e.getMessage());
            return true;
        }
    }
}
