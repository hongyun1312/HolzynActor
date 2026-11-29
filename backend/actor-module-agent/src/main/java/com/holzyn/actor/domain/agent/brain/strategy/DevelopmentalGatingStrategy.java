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

package com.holzyn.actor.domain.agent.brain.strategy;

import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.domain.agent.prompt.PromptSpecRegistry;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.port.GrowthRuntimePort;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.dto.PromptVars;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.WorldClockReadPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * 决策策略链·发育阶段门控（O6 发育演化，priority=90）。
 * <p><b>语义</b>：受限阶段角色（TODDLER/CHILD/ADOLESCENT/ELDER/ANCIENT）的
 * <b>空闲决策</b>由本策略接管——按「阶段 × 时段」从候选池
 * （{@link StageBehaviorTemplates}，dormant LOD 纯程序化语义）产出阶段合理行为：
 * 孩子去做孩子该做的事（玩耍/读书/帮家里打下手），老人去做老人该做的事
 * （遛弯/晒太阳/看顾孙辈），而不是被 AI 写成「思考家国大事」或护栏拦截后
 * continue 发呆。</p>
 * <p><b>刺激让路（Q2 确认）</b>：有外部刺激时（特殊链 {@code situation} 非空 /
 * 普通链 {@code environmentText} 非空）本策略不命中、链继续——孩子被母亲叫
 * 吃饭要响应、被雷雨惊到要跑回家，但平时按习惯活（与真人一致）。
 * 生理危险（priority=100）恒优先：快饿死的孩子同样先去吃饭。</p>
 * <p><b>AI 润色（Q7 确认）</b>：候选池先确定性选出行为骨架，命中概率
 * （特殊 40% / 普通 20%，可配）时经 scene=growth_stage_behavior 把骨架展开为
 * 带个人化细节的行动文本（同一骨架不同的人/不同的时候说出来的不一样）；
 * AI 失败/空白/超长/<b>与硬门控禁止项冲突</b>（space_compliance 同口径）→
 * 回退骨架原文，零阻断。产出仍走调用方后处理（三护栏双保险）。</p>
 * <p><b>双链接入（Q4 确认）</b>：SPECIAL（ReAct 规范 Map）与 COMMON
 * （CrowdAction Map）共用本策略；INFANT 由链外婴儿状态机接管（不适用），
 * 成年阶段（YOUTH~MIDDLE）能力全开放（不适用）。</p>
 * <p><b>架构不变量</b>：依赖全部字段注入 {@code @Autowired(required=false)}+{@code @Lazy}
 * （策略被 Router 注入、Router 被决策服务注入，任何服务依赖都构成潜在 Bean 环，
 * 一律延迟解析；null=未装配[单测]按对应能力缺失降级）。</p>
 */
@Slf4j
@Component
public class DevelopmentalGatingStrategy implements BrainStrategy {

    /** AI 润色场景码（PromptSpecRegistry 登记 + PromptTemplateService 内置模板）。 */
    public static final String SCENE_STAGE_BEHAVIOR = "growth_stage_behavior";

    /** 润色文本长度上限（字符；超限回退骨架——阶段行为是一句话，不是一段话）。 */
    private static final int POLISH_MAX_CHARS = 100;

    /**
     * 确定性随机源（R4b-B2；施工图 §4.6 / P150）。
     *
     * <p><b>为什么是 setter 注入</b>：本类被 7 处测试 {@code new} 出来，构造器注入会打断全部构造点
     * （R03 只拦 {@code @Autowired} 字段，setter 不在判定面内，冻结库不增长）。
     * 未装配时：骨架选择按内容定序、润色概率门控不通过（{@code roll}=1.0）——
     * 仍产出程序化骨架（「依赖缺失零阻断」不变量），不做「回落成真随机」。</p>
     */
    private com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 注入确定性随机源（R4b-B2）。
     *
     * @param deterministicRandom 随机源
     */
    @Autowired(required = false)
    public void setDeterministicRandom(com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.deterministicRandom = deterministicRandom;
    }

    /** 生命周期运行期开关（阶段门控开关/润色概率；null=未装配跳过）。：改走 GrowthRuntimePort */
    @Autowired(required = false)
    @Lazy
    private com.holzyn.actor.shared.port.GrowthRuntimePort growthProperties;

    /**
     * 成长合规（硬门控禁止项 + 阶段信息；：取代对 {@code GrowthGateService} 与
     * {@code GrowthStage} 枚举的直接依赖）
     */
    @Autowired(required = false)
    @Lazy
    private com.holzyn.actor.shared.port.GrowthCompliancePort compliancePort;

    /** 世界时钟（特殊链 gameSecond 兜底：ctx.gameSecond() 为 null 时读引擎位置）。 */
    @Autowired(required = false)
    @Lazy
    private WorldClockReadPort worldClockService;

    /** Prompt 渲染（AI 润色）。 */
    @Autowired(required = false)
    @Lazy
    private PromptCatalog promptTemplateService;

    /** AI 网关（AI 润色；真实网关/测试 mock）。 */
    @Autowired(required = false)
    @Lazy
    private AiGateway aiChatGateway;

    /** 用量记账（AI 润色）。 */
    @Autowired(required = false)
    @Lazy
    private UsageMeter usageLogService;

    /** 当前用户（AI 润色记账归属）。 */
    @Autowired(required = false)
    @Lazy
    private IdentityPort currentUserProvider;

    /**
     * 统一 AI 上下文注入器（阶段行为润色属「角色视角」生成——AI 以该角色视角把行为骨架
     * 展开为个人化行动，前置世界观简报 + 角色核心卡；null=未装配跳过注入，不影响原调用）
     */
    @Autowired(required = false)
    @Lazy
    private com.holzyn.actor.domain.agent.context.AiContextInjector aiContextInjector;

    /**
     * 世界事实“待处理”信号：角色知道一条 6 游戏小时内到期的契约/约定时，
     * 阶段门控必须让路给 AI 深思，否则「老人按习惯打盹」会吞掉还银币约定。
     * null=未装配（单测）/异常=false，保持原行为。
     */
    @Autowired(required = false)
    @Lazy
    private com.holzyn.actor.shared.port.WorldFactPort worldFactDecisionSignal;

    /**
     * 近期已说过的骨架台账（D26：同角色 24 游戏时内不复读）。
     *
     * <p><b>为什么是实例字段而不是 Spring Bean</b>：它只服务本策略的候选池去重，
     * 没有任何第二个消费方；做成 Bean 就要处理「换实现/多实例共享」这些问题，
     * 而这里需要的是「每个策略实例自己的一张记忆」（单例 Bean 即全局一份）。
     * 单测 {@code new} 出来的实例各有一份台账，测试之间不会互相污染。</p>
     */
    private final StageBehaviorRepeatHistory repeatHistory = new StageBehaviorRepeatHistory();

    @Override
    public String name() {
        return "stage_gating";
    }

    @Override
    public int priority() {
        return 90;
    }

    /**
     * 发育阶段门控的确定性随机入口（R4b-B2）。
     *
     * <p>setter 注入：本类被 4 处测试 {@code new} 出来（R03 只拦 {@code @Autowired} 字段），
     * 构造器注入会打断那 4 个构造点，而它们守的是策略链行为而非随机源。</p>
     *
     * @param purpose 用途（{@code agent.stage} / {@code agent.gating}）
     *
     * @param ctx 决策上下文
     *
     * @return 随机流；未装配时返回 {@code null}，由调用方决定降级口径
     */
    private Random rng(DecisionContext ctx, String purpose) {
        if (deterministicRandom == null || ctx == null) {
            return null;
        }
        Long characterId = ctx.character() == null ? null : ctx.character().characterId();
        return deterministicRandom.randomOf("agent",
                "project:" + ctx.projectId() + ":npc:" + characterId,
                ctx.gameSecond() == null ? 0L : ctx.gameSecond(), purpose);
    }

    /**
     * 概率门控抽样（R4b-B2）：未装配随机源时返回 1.0（门控不通过 = 能力关闭）。
     *
     * @param purpose 用途
     *
     * @param ctx 决策上下文
     *
     * @return [0,1)
     */
    private double roll(DecisionContext ctx, String purpose) {
        Random r = rng(ctx, purpose);
        return r == null ? 1.0 : r.nextDouble();
    }

    @Override
    public boolean applies(DecisionContext ctx) {
        if (ctx == null || ctx.character() == null || ctx.projectId() == null) {
            return false;
        }
        if (growthProperties != null && !growthProperties.growthEnabled()) {
            return false;
        }
        return StageBehaviorTemplates.isRestricted(ctx.character().stage());
    }

    @Override
    public Optional<Map<String, Object>> decide(DecisionContext ctx) {
        try {
            CharacterProfileView ch = ctx.character();
            String stageCode = ch.stage();
            if (stageCode == null || stageCode.isBlank()
                    || !StageBehaviorTemplates.isRestricted(stageCode)) {
                return Optional.empty();
            }
            com.holzyn.actor.shared.dto.StageInfoView stageInfo = compliancePort == null
                    ? null : compliancePort.stageInfo(stageCode);
            String stageLabel = stageInfo == null || stageInfo.label() == null ? stageCode : stageInfo.label();
            String stageSummary = stageInfo == null ? stageCode : stageInfo.summary();
            // ① 刺激让路：有外部刺激 → 链继续。刺激判定走触发源语义——
            // 特殊链：ctx.hasStimulus()=true（STIMULUS 即时通道；引擎主决策即使带感知情境
            // 文本也传 false——感知不是刺激，孩子看到世界≠被刺激）；
            // 普通链：environmentText 非空（环境刺激变体）。
            if (NpcKind.SPECIAL == ctx.kind() && Boolean.TRUE.equals(ctx.hasStimulus())) {
                return Optional.empty();
            }
            if (NpcKind.COMMON == ctx.kind() && ctx.environmentText() != null
                    && !ctx.environmentText().isBlank()) {
                return Optional.empty();
            }
            // 世界事实让路：角色知道一条 6 游戏小时内到期的契约/约定时，
            // 「老人按习惯打盹」不能吞掉「一个时辰后还银币」这类世界事实；
            // 交给 AI 深思读取【我所知道的事】并决定行动。无事实/服务未装配 → 原行为。
            if (worldFactDecisionSignal != null
                    && worldFactDecisionSignal.hasActionableFact(ctx.projectId(),
                    ctx.npcRef(), ctx.gameSecond())) {
                AgentCallContext.recordStep(ctx.projectId(), "agent_decision", "brain_strategy",
                        "stage_gating 让路：存在待处理世界事实（6 游戏小时内到期），交给 AI 深思", 0);
                log.info("[BrainStrategy] stage_gating 让路：待处理世界事实 ref={}", ctx.npcRef());
                return Optional.empty();
            }
            // ② 时段 + 候选池骨架（0 AI）
            int hour = hourOfDay(ctx);
            // R4b-B2：随机流可能为 null（未装配随机源/单测裁剪装配）——pick 会按内容定序，
            // 策略照常产出骨架（「依赖缺失零阻断」是本策略的既有不变量，不能因为随机源缺失变成不产出）
            Random stageRng = rng(ctx, "agent.stage");
            // 避开该角色近期（24 游戏小时）说过的行动（D26：同一个角色一天里复读同一句，
            // 读的人立刻能看出是模板；只避上一条时 A→B→A→B 的环形复读是必然结果）
            java.util.List<String> recent = repeatHistory.recentTexts(
                    ctx.projectId(), ctx.npcRef(), ctx.gameSecond());
            String avoid = ch.currentActivity();
            java.util.List<String> avoidTexts = new java.util.ArrayList<>(recent.size() + 1);
            if (avoid != null && !avoid.isBlank()) {
                avoidTexts.add(avoid.trim()); // 首项=最近一条，供池子耗尽时的降级
            }
            avoidTexts.addAll(recent);
            StageBehaviorTemplates.BehaviorOption base =
                    StageBehaviorTemplates.pick(stageCode, stageLabel, hour, stageRng, avoidTexts);
            if (base == null) {
                return Optional.empty();
            }
            String text = base.text();
            boolean polished = false;
            // ③ AI 润色（概率命中；失败/越界回退骨架，零阻断）
            double rate = polishRate(ctx.kind());
            if (rate > 0 && roll(ctx, "agent.gating") < rate) {
                String polishedText = polish(ctx, stageLabel, stageSummary, hour, base);
                if (polishedText != null) {
                    text = polishedText;
                    polished = true;
                }
            }
            String reason = base.reason() + (polished ? "，AI 润色细节" : "，程序化骨架（0 AI）");
            // ④ 记账（D26）：记**骨架原文**而不是润色后的文本——润色是同一句话的变体，
            // 下次要避的是「同一个骨架」；只记润色文本会让润色句绕过整个去重窗口。
            repeatHistory.record(ctx.projectId(), ctx.npcRef(), ctx.gameSecond(), base.text());
            // ④ 产出（双链契约；trace 记策略命中来源与骨架/润色形态）
            AgentCallContext.recordStep(ctx.projectId(), "agent_decision", "brain_strategy",
                    "发育阶段行为（" + stageLabel + "×" + StageBehaviorTemplates.periodLabel(
                            StageBehaviorTemplates.periodOf(hour)) + "）「"
                            + abbreviate(text, 40) + "」" + (polished ? "（AI 润色）" : "（程序化骨架）"),
                    0);
            log.info("[BrainStrategy] stage_gating 命中: ref={} stage={} 时段={} 润色={} 行动={}",
                    ctx.npcRef(), stageCode, StageBehaviorTemplates.periodOf(hour), polished, text);
            if (NpcKind.COMMON == ctx.kind()) {
                return Optional.of(CrowdActionCodec.toMap(new com.holzyn.actor.shared.dto.CrowdActionView(
                        text, base.actionType(), base.target(), reason)));
            }
            return Optional.of(specialDecisionMap(text, reason));
        } catch (Exception e) {
            log.warn("[BrainStrategy] stage_gating 失败（链继续）: ref={} : {}",
                    ctx == null || ctx.character() == null ? "?" : ctx.npcRef(), e.getMessage());
            return Optional.empty();
        }
    }

    /** 特殊链 ReAct 规范决策 Map（对齐 {@code DecisionReActParse.parse} 键集）。 */
    private Map<String, Object> specialDecisionMap(String text, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionType", "start_action");
        m.put("actionDetail", text);
        m.put("reasoning", reason);
        m.put("priority", 2);
        m.put("expectedDurationMinutes", 30);
        m.put("target", "");
        // —— 映射旧键（下游执行链兼容；type 推断对齐 DecisionReActParse.legacyType） ——
        m.put("type", legacyTypeOf(text));
        m.put("action", text);
        m.put("reason", reason);
        m.put("urgency", 2);
        m.put("duration", 30);
        m.put("params", Map.of());
        // D28 根因：这条决策是「阶段骨架 + 概率润色」，不是 AI 想出来的。过去不打标
        // 就走 AgentActionService 的「未标记者按既有约定落 AI」，于是 129 条骨架行动
        // 在 action_log 里被记成 decision_source=AI，把「AI 到底决定了什么」这个口径
        // 彻底搅浑（D37 的 8 倍差也因此对不上）。这里显式落 FALLBACK_PROGRAMMATIC。
        m.put(com.holzyn.actor.domain.agent.runtime.DecisionSources.KEY,
                com.holzyn.actor.domain.agent.runtime.DecisionSource.FALLBACK_PROGRAMMATIC.name());
        return m;
    }

    /** action_detail → 旧 type 枚举推断（与 {@code DecisionReActParse.legacyType} 同口径）。 */
    private static String legacyTypeOf(String detail) {
        String d = detail == null ? "" : detail;
        if (d.contains("前往") || d.contains("去") || d.contains("到") || d.contains("赴")
                || d.contains("回到") || d.contains("赶往")) {
            return "move";
        }
        if (d.contains("找") || d.contains("见") || d.contains("聊") || d.contains("问")
                || d.contains("商量")) {
            return "speak";
        }
        if (d.contains("吃") || d.contains("喝") || d.contains("用膳") || d.contains("进食")) {
            return "rest";
        }
        return "custom";
    }

    /** 时段判定用小时（ctx.gameSecond 优先；null → 引擎时钟兜底；再失败 → 白昼宽松）。 */
    private int hourOfDay(DecisionContext ctx) {
        Long gs = ctx.gameSecond();
        if (gs == null && worldClockService != null) {
            try {
                gs = worldClockService.currentEngineGameSecond(ctx.projectId());
            } catch (Exception e) {
                log.debug("[BrainStrategy] stage_gating 引擎时刻读取失败（按白天宽松）: {}", e.getMessage());
            }
        }
        if (gs == null) {
            return 12;
        }
        return (int) ((gs / 3600L) % 24L);
    }

    /** AI 润色概率（特殊 40% / 普通 20%；配置可调）。 */
    private double polishRate(NpcKind kind) {
        if (growthProperties == null) {
            return 0;
        }
        if (NpcKind.COMMON == kind) {
            return growthProperties.stagePolishRateCommon();
        }
        return growthProperties.stagePolishRateSpecial();
    }

    /**
     * AI 润色（scene=growth_stage_behavior）：把行为骨架展开为带个人化细节的
     * 一句话行动。失败/空白/超长/与硬门控禁止项冲突 → null（调用方回退骨架）。
     */
    private String polish(DecisionContext ctx, String stageLabel, String stageSummary, int hour,
                          StageBehaviorTemplates.BehaviorOption base) {
        if (promptTemplateService == null || aiChatGateway == null || usageLogService == null) {
            return null;
        }
        try {
            Long uid = currentUserProvider != null ? currentUserProvider.currentUserId() : 1L;
            CharacterProfileView ch = ctx.character();
            String location = ch.location() == null || ch.location().isBlank() ? "家中" : ch.location();
            Map<String, Object> ph = new LinkedHashMap<>();
            ph.put("name", ch.name() == null || ch.name().isBlank() ? "这个孩子" : ch.name());
            ph.put("age", ch.age() == null ? "?" : ch.age());
            ph.put("stage_label", stageLabel);
            ph.put("stage_summary", stageSummary);
            ph.put("period", StageBehaviorTemplates.periodLabel(StageBehaviorTemplates.periodOf(hour)));
            ph.put("location", location);
            ph.put("base_action", base.text());
            String prompt = promptTemplateService.render(uid, ctx.projectId(), SCENE_STAGE_BEHAVIOR,
                PromptVars.fromMap(ph));
            // 上下文注入（2026-10-07）：阶段行为润色属「角色视角」生成——AI 以该角色视角
            // 把行为骨架展开为个人化行动，前置世界观简报 + 角色核心卡（未装配/失败零阻断）
            // 批5 世界与叙事（2026-10-10）：升级为 V2.0 段1A+1C+2D+2E（memoryChainContext：
            // compose + decisionStatePrefix）——润色者知道此刻时节天气与该角色当下状态，
            // 行为更贴合真人处境
            String injected = aiContextInjector == null ? ""
                    : aiContextInjector.memoryChainContext(ctx.projectId(), ctx.npcRef(), ctx.gameSecond());
            String finalPrompt = injected.isBlank() ? prompt : injected + "\n\n" + prompt;
            String system = promptTemplateService.systemMessage(uid, ctx.projectId(), SCENE_STAGE_BEHAVIOR, null);
            if (system == null || system.isBlank()) {
                system = "你只输出一句话行动描述，不输出任何其他文字。";
            }
            AiChatRequest req = new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system", system),
                    new AiChatRequest.ChatMessage("user", finalPrompt)),
                    PromptSpecRegistry.temperatureOf(SCENE_STAGE_BEHAVIOR),
                    PromptSpecRegistry.maxOutputTokensOf(SCENE_STAGE_BEHAVIOR),
                    true);
            AiChatResult result = AgentCallContext.run(SCENE_STAGE_BEHAVIOR, ch.characterId(), 1,
                    () -> aiChatGateway.chatCompletion(uid, ctx.projectId(), null, req));
            try {
                usageLogService.record(new AiUsageRecord(uid, ctx.projectId(), ch.characterId(),
                        result.providerId(), result.model(), SCENE_STAGE_BEHAVIOR,
                        result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(), 0));
            } catch (Exception e) {
                log.debug("[BrainStrategy] stage_gating 润色用量入账失败（忽略）: {}", e.getMessage());
            }
            String text = result.content() == null ? null : result.content().trim();
            if (text == null || text.isBlank() || text.length() > POLISH_MAX_CHARS) {
                return null;
            }
            // 越界预检（与护栏 space_compliance 同口径：与硬门控禁止项分段包含冲突 → 回退）
            if (compliancePort != null && conflictsWithForbidden(
                    compliancePort.forbiddenItems(ctx.projectId(), ctx.npcRef()), text)) {
                log.info("[BrainStrategy] stage_gating 润色越界回退骨架: ref={} 文本={}", ctx.npcRef(), text);
                return null;
            }
            return text;
        } catch (Exception e) {
            log.warn("[BrainStrategy] stage_gating 润色失败（回退骨架）: ref={} : {}",
                    ctx == null || ctx.character() == null ? "?" : ctx.npcRef(), e.getMessage());
            return null;
        }
    }

    /**
     * 与硬门控禁止项冲突判定（策略内 AI 润色预检）。
     * <p>比护栏 space_compliance 更强：除原文分段包含匹配外，还剥离禁止项前导否定词
     * （不能/不得/禁止…）后匹配核心短语——AI 润色文本是行动描述，不会带「不能」前缀，
     * 原文匹配对「不能独自远行」这类约束几乎必然漏检。两通道任一命中即冲突。</p>
     */
    private static boolean conflictsWithForbidden(List<String> forbidden, String action) {
        if (forbidden == null || forbidden.isEmpty() || action == null) {
            return false;
        }
        for (String what : forbidden) {
            if (what == null || what.isBlank()) {
                continue;
            }
            for (String seg : what.split("[、，,;；。]")) {
                String s = seg.trim();
                if (s.length() < 2) {
                    continue;
                }
                if (action.contains(s)) {
                    return true;
                }
                String core = stripProhibition(s);
                if (core != null && core.length() >= 2 && action.contains(core)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 剥离前导否定词（「不能独自远行」→「独自远行」；非否定开头返回 null）。 */
    private static String stripProhibition(String s) {
        for (String p : PROHIBITION_PREFIXES) {
            if (s.startsWith(p)) {
                return s.substring(p.length()).trim();
            }
        }
        return null;
    }

    /** 禁止项前导否定词表（约束表原文口径）。 */
    private static final String[] PROHIBITION_PREFIXES = {
            "不能", "不得", "禁止", "不可", "不许", "不要", "不应", "勿"
    };

    /** 字符串截断（摘要展示用）。 */
    private static String abbreviate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }
}
