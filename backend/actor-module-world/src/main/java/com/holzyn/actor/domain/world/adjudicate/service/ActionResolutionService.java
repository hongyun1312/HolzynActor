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

package com.holzyn.actor.domain.world.adjudicate.service;

import com.holzyn.actor.domain.world.adjudicate.model.ActionIntent;
import com.holzyn.actor.domain.world.adjudicate.model.ActionVerdict;
import com.holzyn.actor.domain.world.adjudicate.model.EffectOp;
import com.holzyn.actor.domain.world.adjudicate.model.Verdict;
import com.holzyn.actor.domain.world.effect.model.EffectContext;
import com.holzyn.actor.domain.world.effect.model.EffectReport;
import com.holzyn.actor.domain.world.effect.model.EffectResult;
import com.holzyn.actor.domain.world.effect.service.EffectApplier;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.agent.ActionResolved;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.project.ProjectView;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.agent.ActionResolutionPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 行动结论的唯一出口（P4：世界侧裁决/效果/失败事件的<b>单写入口</b>）。
 *
 * <p><b>它取代了什么</b>：本条链路上原本有两个写结论的地方——世界的 {@code ActionEffectService}
 * 与角色侧的 {@code AgentActionService#executeWithVerdict}。装没装效果服务决定了
 * {@code verdict/reason_code/effects_json} 由谁写、「未成」事件由谁发：</p>
 * <pre>
 * 装效果服务：world 裁决 → world 落效果 → CE 写 verdict（事务里）→ world 再覆盖 effects_json
 * 没装效果服务：world 裁决 → CE 写 verdict + 发失败事件（效果一条都不落，计划却写着 success）
 * </pre>
 * <p>两者都不是「错的代码」，但合起来是<b>错的边界</b>：同一条行动有两个结论写者，
 * 而且「效果被跳过」与「效果落地」在记录上无法区分（路线图 B-08）。P4 把三件事收进本类一个
 * 事务里：<b>行动本体执行（经 P56）→ 效果落地 → 结论三列一次写</b>；失败路径也在这里
 * （写结论 + 发「未成」事件 + 取消计划）。角色侧只剩 {@code executeById}（行动本体）。</p>
 *
 * <p><b>为什么结论在效果之后写</b>：先写 success 再落效果，一旦效果整批回滚，计划上会留下
 * 「成了」而世界没有任何变化——那正是本类要消灭的假成功。现在的顺序让
 * {@code actor_action_plan.verdict} 恒等于「这一刻真实发生的结果」：
 * 效果全落 → {@code success}；落了部分 / 有 op 被跳过 → {@code partial}；一条没落 → {@code partial}
 * 且 {@code reason_code=EFFECTS_SKIPPED}；整批抛错 → 事务回滚 + {@link #concludeEffectFailure}。</p>
 *
 * <p><b>事务边界</b>：{@link #conclude} 带 {@code @Transactional}（内部零 AI——裁决在事务外
 * 由 {@link ActionAdjudicationService} 完成）。{@link #notifyResolved} <b>不带</b>事务：
 * 结论回送是旁路增强，角色侧记忆写失败不能回滚已经落地的世界变更。</p>
 *
 * <p><b>port 实现不在这里</b>：本类不是 {@code plugin} 包里的适配器，它是领域服务；
 * 端口 {@code ActionResolutionPort} 由 agent 实现，本类只调用。</p>
 */
@Slf4j
@Service
public class ActionResolutionService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 「未成」事件的可见性：同地点可知（与行动事件一致）。 */
    private static final String VISIBILITY_LOCATION = "location";

    /** 计划表只读面（执行后回读状态与事件挂载点）。 */
    private final ActionPlanPort actionPlanPort;

    /** 计划表写面（结论三列 / 取消 / 挂事件）。 */
    private final ActionPlanCommandPort actionPlanCommandPort;

    /** 角色档案只读面（项目归属 / 名字 / 地点）。 */
    private final CharacterQueryPort characterQueryPort;

    /** 世界时钟（结论落地的游戏秒）。 */
    private final WorldClockService worldClockService;

    /** 世界事件写入口（「未成」事件由世界侧发布）。 */
    private final WorldEventPublishPort worldEventPublishPort;

    /** 项目归属（事件 owner）。 */
    private final ProjectPort projectPort;

    /** 行动本体执行（agent 提供；可能缺席）。 */
    private final ObjectProvider<ActionExecutionPort> actionExecutionProvider;

    /** 效果落地（本构件提供；可能缺席：裁剪上下文/单测）。 */
    private final ObjectProvider<EffectApplier> effectApplierProvider;

    /** 结论回送（agent 提供；可能缺席）。 */
    private final ObjectProvider<ActionResolutionPort> resolutionPortProvider;

    /**
     * 构造（新类，全部走构造器注入）。
     *
     * @param actionPlanPort 计划只读面
     *
     * @param actionPlanCommandPort 计划写面
     *
     * @param characterQueryPort 角色档案
     *
     * @param worldClockService 世界时钟
     *
     * @param worldEventPublishPort 世界事件写入口
     *
     * @param projectPort 项目归属
     *
     * @param actionExecutionProvider 行动本体执行（可缺席）
     *
     * @param effectApplierProvider 效果落地（可缺席）
     *
     * @param resolutionPortProvider 结论回送（可缺席）
     */
    public ActionResolutionService(ActionPlanPort actionPlanPort,
                                   ActionPlanCommandPort actionPlanCommandPort,
                                   CharacterQueryPort characterQueryPort,
                                   WorldClockService worldClockService,
                                   WorldEventPublishPort worldEventPublishPort,
                                   ObjectProvider<ProjectPort> projectPort,
                                   ObjectProvider<ActionExecutionPort> actionExecutionProvider,
                                   ObjectProvider<EffectApplier> effectApplierProvider,
                                   ObjectProvider<ActionResolutionPort> resolutionPortProvider) {
        this.actionPlanPort = actionPlanPort;
        this.actionPlanCommandPort = actionPlanCommandPort;
        this.characterQueryPort = characterQueryPort;
        this.worldClockService = worldClockService;
        this.worldEventPublishPort = worldEventPublishPort;
        this.projectPort = projectPort.getIfAvailable();
        this.actionExecutionProvider = actionExecutionProvider;
        this.effectApplierProvider = effectApplierProvider;
        this.resolutionPortProvider = resolutionPortProvider;
    }

    /**
     * 落地一条已裁决的行动（唯一出口）。
     *
     * <p><b>三条分支</b>：失败 → 写结论 + 发「未成」事件 + 取消；可执行 → 执行本体 + 落效果 + 写结论；
     * 执行侧缺席 → 只写结论（不假装执行过）。</p>
     *
     * @param plan 计划视图（非空；调用方已确认它存在）
     *
     * @param intent 意图解读（非空；结论回送要用它写「他原本想做什么」）
     *
     * @param verdict 裁决（{@code null} 视为默认成功，与迁移前透传语义一致）
     *
     * @return 结论（角色/项目解析不出来时返回 {@code null}，调用方不需要回送）
     *
     * @throws com.holzyn.actor.domain.world.effect.model.EffectApplyException 效果整批失败（调用方用
     *         {@link #concludeEffectFailure} 收口）
     */
    @Transactional
    public ActionResolved conclude(ActionPlanView plan, ActionIntent intent, ActionVerdict verdict) {
        if (plan == null || plan.planId() == null) {
            return null;
        }
        ActionVerdict effective = verdict == null ? ActionVerdict.success("R-DEFAULT") : verdict;
        CharacterProfileView actor = characterOf(plan);
        if (actor == null || actor.projectId() == null) {
            // 没有项目归属就发不了事件、也回送不了结论；但取消/结论仍要落，否则计划会永远停在 planned
            log.warn("[裁决] 计划缺少项目归属，只写结论: plan={} char={}", plan.planId(), plan.characterId());
            writeVerdict(plan.planId(), effective, effective.verdict(), effective.reasonCode(),
                    EffectReport.empty(), 0, 0);
            return null;
        }
        return effective.executable()
                ? concludeExecutable(plan, intent, effective, actor)
                : concludeFailure(plan, intent, effective, actor);
    }

    /**
     * 效果整批失败的收口（新事务：效果事务已回滚）。
     *
     * <p>不发布可见失败事件——那是「事实层异常」，落成一条叙事会让编年史出现
     * 「他伸手去推，门是锁着的」这种不存在的因果。计划仍要取消并留原因码，
     * 否则下一次扫描会再跑一遍同样的失败。</p>
     *
     * @param plan 计划视图
     *
     * @param intent 意图
     *
     * @param verdict 裁决
     *
     * @param index 失败的效果下标
     *
     * @return 结论（角色/项目解析不出来时返回 {@code null}）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ActionResolved concludeEffectFailure(ActionPlanView plan, ActionIntent intent,
                                                ActionVerdict verdict, int index) {
        if (plan == null || plan.planId() == null) {
            return null;
        }
        String reason = "EFFECT_FAILED:" + index;
        actionPlanCommandPort.markCancelled(plan.planId(), reason);
        CharacterProfileView actor = characterOf(plan);
        if (actor == null || actor.projectId() == null) {
            return null;
        }
        return new ActionResolved(actor.projectId(), plan.planId(), plan.characterId(),
                refOf(plan.characterId()), intent == null ? "OTHER" : intent.intentName(),
                intent == null ? "" : intent.actionText(), intent == null ? "" : intent.targetText(),
                "fail", reason, "他试了，但这一下没能落到实处。", 0,
                verdict == null ? 0 : verdict.effects().size(), null,
                currentGameSecond(actor.projectId()), verdict == null ? "rule" : verdict.adjudicatedBy());
    }

    /**
     * 把结论回送给角色侧（旁路增强；异常只记日志）。
     *
     * @param resolved 结论（可空=跳过）
     */
    public void notifyResolved(ActionResolved resolved) {
        if (resolved == null) {
            return;
        }
        ActionResolutionPort port = resolutionPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            port.onActionResolved(resolved);
        } catch (RuntimeException e) {
            log.warn("[裁决] 结论回送失败（不影响世界）: plan={} : {}", resolved.planId(), e.getMessage());
        }
    }

    // ==================== 三条分支 ====================

    /** 失败：写结论 + 发「未成」事件 + 取消计划（同一事务）。 */
    private ActionResolved concludeFailure(ActionPlanView plan, ActionIntent intent,
                                           ActionVerdict verdict, CharacterProfileView actor) {
        long gameSecond = currentGameSecond(actor.projectId());
        Long eventId = publishFailureEvent(plan, intent, verdict, actor, gameSecond);
        writeVerdict(plan.planId(), verdict, verdict.verdict(), verdict.reasonCode(),
                EffectReport.empty(), 0, 0);
        actionPlanCommandPort.markCancelled(plan.planId(), verdict.reasonCode());
        return actionResolved(plan, intent, verdict, verdict.verdict(), verdict.reasonCode(),
                eventId, 0, 0, actor.projectId(), gameSecond);
    }

    /** 可执行：执行本体 → 落效果 → 写结论（同一事务）。 */
    private ActionResolved concludeExecutable(ActionPlanView plan, ActionIntent intent,
                                              ActionVerdict verdict, CharacterProfileView actor) {
        long gameSecond = currentGameSecond(actor.projectId());
        ActionExecutionPort execution = actionExecutionProvider.getIfAvailable();
        if (execution == null || !execution.available()) {
            // 执行侧缺席：不假装执行过，也不落效果——结论按「部分成功」如实记录
            log.warn("[裁决] 行动执行侧未装配，只写结论: plan={}", plan.planId());
            Verdict recorded = verdict.effects().isEmpty() ? verdict.verdict() : Verdict.PARTIAL;
            String reason = verdict.effects().isEmpty() ? verdict.reasonCode() : "EXECUTOR_UNAVAILABLE";
            writeVerdict(plan.planId(), verdict, recorded, reason, EffectReport.empty(), 0, 0);
            return actionResolved(plan, intent, verdict, recorded, reason, null, 0, 0,
                    actor.projectId(), gameSecond);
        }
        execution.executeById(plan.planId());
        ActionPlanView after = actionPlanPort.actionPlanOf(plan.planId());
        EffectReport report = EffectReport.empty();
        int applied = 0;
        int skipped = 0;
        Verdict recorded = verdict.verdict();
        String reasonCode = verdict.reasonCode();
        if (!verdict.effects().isEmpty()) {
            EffectApplier applier = effectApplierProvider.getIfAvailable();
            boolean done = after != null && "done".equals(after.status());
            if (applier == null) {
                // 效果域缺席：绝不写成 success（旧口径的假成功就是从这里来的）
                recorded = Verdict.PARTIAL;
                reasonCode = "EFFECTS_UNAVAILABLE";
                log.warn("[裁决] 效果域未装配，结论降级为 partial: plan={} ops={}",
                        plan.planId(), verdict.effects().size());
            } else if (done) {
                EffectContext ctx = new EffectContext(actor.projectId(), after.eventId(), null,
                        refOf(plan.characterId()), plan.planId(), actor.location(), gameSecond);
                report = applier.applyWithReport(verdict.effects(), ctx);
                applied = count(report, true);
                skipped = count(report, false);
                if (skipped > 0) {
                    recorded = Verdict.PARTIAL;
                    reasonCode = applied == 0 ? "EFFECTS_SKIPPED" : "EFFECTS_PARTIAL";
                    log.info("[裁决] 效果部分/全部被跳过，结论降级: plan={} applied={} skipped={}",
                            plan.planId(), applied, skipped);
                }
            } else {
                // 行动本体没走到 done（被取消/文本为空）：效果不落，结论降级
                recorded = Verdict.PARTIAL;
                reasonCode = "ACTION_NOT_DONE";
                log.info("[裁决] 行动本体未完成，跳过效果落地: plan={} status={}",
                        plan.planId(), after == null ? "null" : after.status());
            }
        }
        Long eventId = after == null ? null : after.eventId();
        writeVerdict(plan.planId(), verdict, recorded, reasonCode, report, applied, skipped);
        if (recorded != verdict.verdict()) {
            log.info("[裁决] 结论按实际落地降级: plan={} {} → {}", plan.planId(),
                    verdict.verdict().name().toLowerCase(), recorded.name().toLowerCase());
        }
        return actionResolved(plan, intent, verdict, recorded, reasonCode, eventId, applied, skipped,
                actor.projectId(), gameSecond);
    }

    // ==================== 结论写面 ====================

    /**
     * 写结论三列（<b>全仓唯一调用点</b>；{@code ActionBoundaryTest} 源码扫描断言）。
     *
     * @param planId 计划 ID
     *
     * @param verdict 裁决原文（effects 草稿来源 / 原因码来源）
     *
     * @param recorded 实际记录的结论（可能已降级）
     *
     * @param report 效果落地报告（空报告=没有落地，只写 ops 草稿）
     *
     * @param applied 已落地效果数
     *
     * @param skipped 被跳过效果数
     */
    private void writeVerdict(Long planId, ActionVerdict verdict, Verdict recorded, String reasonCode,
                              EffectReport report, int applied, int skipped) {
        actionPlanCommandPort.recordVerdict(planId, recorded.name().toLowerCase(), reasonCode,
                effectsJson(verdict, report, recorded, applied, skipped));
    }

    /**
     * {@code effects_json}：有落地报告时落 {@code {"ops":[…],"results":[…]}}；
     * 没有报告时只落 ops 草稿（保持「这条结论带着什么效果」可审计）。
     */
    private String effectsJson(ActionVerdict verdict, EffectReport report, Verdict recorded,
                               int applied, int skipped) {
        List<EffectOp> ops = verdict.effects();
        if (report != null && report.results() != null && !report.results().isEmpty()) {
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("ops", ops);
            root.put("results", report.results());
            root.put("verdict", recorded.name().toLowerCase());
            root.put("applied", applied);
            root.put("skipped", skipped);
            try {
                return MAPPER.writeValueAsString(root);
            } catch (RuntimeException e) {
                log.warn("[裁决] effects_json 序列化失败（退回 ops 草稿）: plan : {}", e.getMessage());
            }
        }
        try {
            return MAPPER.writeValueAsString(ops);
        } catch (RuntimeException e) {
            return "[]";
        }
    }

    // ==================== 「未成」事件 ====================

    /**
     * 发布「未成」事件（旧口径由角色侧的 {@code publishFailureEvent} 发布，P4 收到世界侧）。
     *
     * <p>标题/正文与迁移前逐字一致（时间线与编年史按同一套文案读过），只是发布者变了：
     * 裁决失败是<b>世界对行为的判定</b>，不是角色自己的陈述。</p>
     *
     * <p><b>正文里不带原因码</b>：{@code TARGET_NOT_FOUND} 这类标识是给排障与规则回归看的，
     * 落进 {@code payload_json.reasonCode} 即可；写进正文会让玩家在编年史里读到一串
     * 系统错误码（实测同一句「他问了一圈，才发现镇上并没有这个去处。原因：TARGET_NOT_FOUND」
     * 在 8 游戏小时里出现 12 次），这是最直接的出戏来源。</p>
     */
    private Long publishFailureEvent(ActionPlanView plan, ActionIntent intent, ActionVerdict verdict,
                                     CharacterProfileView actor, long gameSecond) {
        try {
            Long ownerId = ownerOf(actor.projectId());
            String action = intent == null ? "" : intent.actionText();
            String title = (actor.name() == null ? "角色" : actor.name()) + "："
                    + (action.isBlank() ? "这趟没能成行" : truncate(action, 80)) + "（未成）";
            String content = verdict.observedText().isBlank() ? "这件事没能做成。" : verdict.observedText();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("verdict", "fail");
            payload.put("reasonCode", verdict.reasonCode());
            payload.put("observedText", verdict.observedText());
            payload.put("planId", plan.planId());
            payload.put("adjudicatedBy", verdict.adjudicatedBy());
            payload.put("intentKind", intent == null ? "OTHER" : intent.intentName());
            WorldEventCommand command = new WorldEventCommand("action", "adjudication",
                    VISIBILITY_LOCATION, title, content, 2,
                    gameSecond / 3600L, "plan:" + plan.planId() + ":verdict",
                    plan.characterId(), plan.characterId() == null ? null : List.of(refOf(plan.characterId())),
                    null, null, actor.locationId(), truncate(actor.location(), 100),
                    MAPPER.writeValueAsString(payload), null, null);
            WorldEventView published = worldEventPublishPort.publish(ownerId, actor.projectId(), command);
            return published == null ? null : published.getId();
        } catch (RuntimeException e) {
            log.warn("[裁决] 「未成」事件发布失败（计划仍取消）: plan={} : {}", plan.planId(), e.getMessage());
            return null;
        }
    }

    // ==================== 辅助 ====================

    private ActionResolved actionResolved(ActionPlanView plan, ActionIntent intent, ActionVerdict verdict,
                                          Verdict recorded, String reasonCode, Long eventId,
                                          int applied, int skipped, long projectId, long gameSecond) {
        return new ActionResolved(projectId, plan.planId(), plan.characterId(), refOf(plan.characterId()),
                intent == null ? "OTHER" : intent.intentName(),
                intent == null ? "" : intent.actionText(), intent == null ? "" : intent.targetText(),
                recorded.name().toLowerCase(), reasonCode, verdict.observedText(), applied, skipped,
                eventId, gameSecond, verdict.adjudicatedBy());
    }

    private CharacterProfileView characterOf(ActionPlanView plan) {
        if (plan.characterId() == null) {
            return null;
        }
        try {
            return characterQueryPort.profileOf(plan.characterId());
        } catch (RuntimeException e) {
            log.warn("[裁决] 读取角色档案失败: char={} : {}", plan.characterId(), e.getMessage());
            return null;
        }
    }

    private Long ownerOf(long projectId) {
        if (projectPort == null) {
            return null;
        }
        try {
            ProjectView project = projectPort.projectOf(projectId);
            return project == null ? null : project.userId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private long currentGameSecond(Long projectId) {
        if (worldClockService == null || projectId == null) {
            return 0L;
        }
        try {
            Long gs = worldClockService.currentEngineGameSecond(projectId);
            return gs == null ? 0L : gs;
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    /** 统计落地/跳过的效果条数（{@code applied=true} 数 applied，false 数其余）。 */
    private static int count(EffectReport report, boolean applied) {
        if (report == null || report.results() == null) {
            return 0;
        }
        int n = 0;
        for (EffectResult r : report.results()) {
            boolean ok = EffectResult.APPLIED.equals(r.status());
            if (ok == applied) {
                n++;
            }
        }
        return n;
    }

    private static String refOf(Long characterId) {
        return characterId == null ? null : NpcRefs.of(characterId);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
