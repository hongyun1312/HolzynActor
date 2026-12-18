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

package com.holzyn.actor.domain.growth.space;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.dto.memory.MemoryEntryView;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lod.BrainTierService;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.domain.growth.stage.HardGateResult;
import com.holzyn.actor.shared.dto.map.MapPlaceView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.platform.PromptMetricsPort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.util.WorldTimeText;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 此刻可发生空间服务。
 * <p><b>职责</b>：</p>
 * <ul>
 * <li><b>决策时 ensure</b>（{@link #ensureSpace}）：决策前若空间缺失/TTL 过期 → AI 生成（或按 LOD
 * dormant 档程序化生成）——决策在空间内选（软引导 + forbidden 硬禁）；</li>
 * <li><b>感知只读段</b>（{@link #spaceSegment}）：注入 Prompt 用；
 * 有效空间直接渲染，缺失/过期返回程序化块（零 AI、不落库），绝不因注入触发 AI；</li>
 * <li><b>事件驱动重算</b>（{@link #triggerRegenerate}）：阶段跨越/生理越界/情绪漂移/重大事件/
 * 在场者变化/计划失效/关系跨档/环境剧变/LOD 升档/定期兜底——带同码去重窗口防风暴；</li>
 * <li><b>space_compliance</b>（{@link #pruneConflicts}）：AI 产出的候选与硬门控冲突 →
 * 程序化剔除 + 记告警（对齐设计 §5.2「不重试、不阻断，真实度不受损」）；</li>
 * <li><b>空间内行动率统计</b>（{@link #recordDecisionInSpace}）：决策落点是否在 possible_actions 内
 * （只统计不强制—— 「软引导」；硬约束开关 {@code space.hard-constraint} 开启时
 * 由决策侧强制采样兜底）。</li>
 * </ul>
 * <p><b>AI 生成输入</b>（对齐设计 §5.2 与 Prompt 规范 §5.8 分片组合）：档案分片 S1S2S4S5S8 +
 * 硬门控（{@code GrowthGateService.renderStageBlock}）+ 当前状态 + 相关记忆 ≤3 + 骨架/时刻。</p>
 * <p><b>架构不变量</b>：本类公开方法<b>不含</b>{@code @Transactional}（含 AI 调用，落库走仓库短事务）。</p>
 * <p><b>零阻断</b>：AI 失败/解析失败 → 程序化兜底空间（{@link ProgrammaticSpaceFactory}），世界照常跑。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GrowthSpaceService {

    /** 空间生成场景码（PromptSpecRegistry 登记 + PromptTemplateService 内置模板 + AiCallTrace scene）。 */
    public static final String SCENE_SPACE_GENERATE = "growth_space_generate";

    /** 同码去重窗口（游戏秒，默认 30 游戏分钟：同触发码在窗口内不重复重算，防事件风暴）。 */
    private static final long DEDUPE_WINDOW_SECONDS = 30 * 60L;

    /** 单次重算的原始 AI 输出日志截断长度。 */
    private static final int RAW_LOG_LIMIT = 500;

    private final GrowthSpaceRepository spaceRepository;
    private final GrowthSpaceLogRepository spaceLogRepository;
    /** 角色档案只读面（`actor_profile` 的逐列投影，替代 ActorCharacterRepository 直连） */
    private final NpcDiagnosticsPort npcDiagnosticsPort;
    /** 状态读写面（状态段渲染 + 状态行投影；`actor_npc_state` 的唯一入口） */
    private final NpcStatePort npcStatePort;
    private final GrowthProperties growthProperties;
    private final GrowthGateService growthGateService;
    private final BrainTierService brainTierService;
    private final GrowthMetricsService growthMetrics;
    private final PersonaService personaService;
    private final MemoryQueryPort memoryQueryPort;
    private final PromptCatalog promptTemplateService;
    private final AiGateway aiChatGateway;
    private final IdentityPort currentUserProvider;
    private final UsageMeter usageLogService;
    private final PromptMetricsPort promptMetrics;

    /**
 * AI 调用埋点（原 AiCallContext）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private TraceContextPort traceContextPort;

    /**
     * 认知注意力档位提供器：空间生成记忆条数按注意力档位配额
     * （focus 3/ambient 2/dormant 1——最大输入场景的配额收窄，直接降输入 token）。
     * 字段注入 + @Lazy 破 bean 环；null=未装配按既有 ≤3 条行为。
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.growth.attention.AttentionLevelProvider attentionLevelProvider;

    /**
     * 统一 AI 上下文注入器（角色视角调用注入世界观简报）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.agent.AgentContextPort agentContext;

    /**
     * 角色当前地点读口（权威坐标 → 要素 → 归属住户）。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.SpatialQueryPort npcPlaceView;

    //
    // 消费入口
    //

    /**
     * 决策时确保空间存在（决策前调用）：有效（TTL 未过）直接复用；缺失/过期 → 按 LOD 档位生成
     * （focus/ambient=AI 生成 + 程序化兜底；dormant=纯程序化零 AI）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 统一角色引用 npc:{id}
     *
     * @param gameSecond 当前世界时刻
     *
     * @return 当前空间（恒非 null；任意失败走程序化兜底）
     */
    public GrowthSpace ensureSpace(Long projectId, String npcRef, Long gameSecond) {
        if (!growthProperties.isEnabled() || !growthProperties.getSpace().isEnabled()) {
            return programmaticSpace(projectId, npcRef, gameSecond, GrowthSpaceTrigger.PERIODIC, false);
        }
        GrowthSpace existing = spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (isValid(existing, gameSecond)) {
            // 位置变化：空间是「上一个地点」里生成的 → 按新地点零 AI 重算，候选集跟着身体走。
            // 只在已到达（arrived）之后重算：还在路上时他既不在旧地也不在新地，
            // 每走一步就重算既无意义也浪费（步行途中每几秒就换一次坐标）。
            if (npcPlaceView.arrivedAfter(projectId, npcRef, existing.getGameSecond())) {
                GrowthSpace moved = programmaticSpace(projectId, npcRef, gameSecond,
                        GrowthSpaceTrigger.LOCATION_CHANGED, true);
                if (moved != null) {
                    log.info("[可发生空间] 位置变化，按新地点重算（零 AI）：{} 空间生成于 {} → 现在 {}",
                            npcRef, existing.getGameSecond(), gameSecond);
                    return moved;
                }
            }
            return existing;
        }
        return generate(projectId, npcRef, gameSecond, GrowthSpaceTrigger.PERIODIC);
    }

    /**
     * 感知只读空间段（注入 Prompt）：有效空间直接渲染；缺失/过期 → 程序化块（零 AI、不落库）。
     * <b>绝不因注入触发 AI 生成</b>（感知是高频热路径，AI 只由 ensure/trigger 触发）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 统一角色引用
     *
     * @param gameSecond 当前世界时刻
     *
     * @return 注入文本（含硬约束 + 空间块；无内容返回空串，零阻断）
     */
    public String spaceSegment(Long projectId, String npcRef, Long gameSecond) {
        try {
            StringBuilder sb = new StringBuilder();
            // 硬约束（发育阶段 + 禁止/受限）
            String hard = growthGateService.renderStageBlock(projectId, npcRef);
            if (hard != null && !hard.isBlank()) {
                sb.append("【Growth stage】\n").append(hard);
            }
            // 空间块
            GrowthSpace space = spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
            String block;
            // 库里那行可能是「上一个地点」的空间（位置刚变、还没到下一次决策）。
            // 感知是决策的输入，滞后一个 tick 就会让模型拿旧地点的选项做判断——这里读时按
            // 当前位置现算（只读，不写库），库里的重算仍由 ensureSpace 负责。
            if (space != null
                    && npcPlaceView.arrivedAfter(projectId, npcRef, space.getGameSecond())) {
                block = livePlaceBlock(npcPlaceView.placeAt(projectId, npcRef));
                if (block == null || block.isBlank()) {
                    block = renderBlock(space);
                }
            } else if (isValid(space, gameSecond)) {
                block = renderBlock(space);
            } else {
                GrowthSpace programmatic = programmaticSpace(projectId, npcRef, gameSecond,
                        GrowthSpaceTrigger.PERIODIC, false);
                block = renderBlock(programmatic);
            }
            if (block != null && !block.isBlank()) {
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append(block);
            }
            return sb.toString();
        } catch (Exception e) {
            log.warn("[可发生空间] 感知段渲染失败（返回空，零阻断）: {} 原因={}", npcRef, e.getMessage());
            return "";
        }
    }

    /**
     * 事件驱动重算（带同码去重窗口）：阶段跨越/生理越界/情绪漂移/重大事件/在场者变化/计划失效/
     * 关系跨档/环境剧变/LOD 升档/手动。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 统一角色引用
     *
     * @param trigger 触发码
     *
     * @param gameSecond 当前世界时刻
     *
     * @return 重算后的空间（去重命中返回现有空间）
     */
    public GrowthSpace triggerRegenerate(Long projectId, String npcRef, GrowthSpaceTrigger trigger,
                                         Long gameSecond) {
        if (!growthProperties.isEnabled() || !growthProperties.getSpace().isEnabled()) {
            return null;
        }
        GrowthSpace existing = spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        // 同码去重：同一触发码在窗口内不重复重算（阶段跨越等天然低频，情绪漂移等可能高频）
        if (existing != null && trigger != GrowthSpaceTrigger.MANUAL
                && trigger.code().equals(existing.getTriggerCode())
                && existing.getGameSecond() != null && gameSecond != null
                && gameSecond - existing.getGameSecond() < DEDUPE_WINDOW_SECONDS) {
            return existing;
        }
        return generate(projectId, npcRef, gameSecond, trigger);
    }

    /**
     * 全项目空间定期兜底（WorldEngine 挂载：focus 每 6 游戏小时 / ambient 每 12 游戏小时，
     * 由 1/6 游戏小时放宽——成本理由见 {@code GrowthProperties.Space} 同名字段注释）。
     * 按 LOD 档位各自周期重算；dormant 跳过（零 AI）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前世界时刻
     */
    public void periodicRecompute(Long projectId, Long gameSecond) {
        if (!growthProperties.isEnabled() || !growthProperties.getSpace().isEnabled()) {
            return;
        }
        int focusPeriod = growthProperties.getSpace().getPeriodicRecomputeGameMinutes();
        int ambientPeriod = growthProperties.getSpace().getAmbientPeriodicGameMinutes();
        long hourSeconds = 3600L;
        for (NpcDiagnosticView ch : npcDiagnosticsPort.charactersOfProject(projectId)) {
            try {
                if (GrowthStage.DECEASED.name().equalsIgnoreCase(ch.stage())) {
                    continue;
                }
                String ref = NpcRefs.of(ch.characterId());
                String tier = brainTierService.tierOf(projectId, ref);
                if (BrainTierService.TIER_DORMANT.equals(tier)) {
                    continue;
                }
                int periodMinutes = BrainTierService.TIER_FOCUS.equals(tier) ? focusPeriod : ambientPeriod;
                if (periodMinutes <= 0) {
                    continue;
                }
                long lastSecond = spaceRepository.findByProjectIdAndNpcRef(projectId, ref)
                        .map(GrowthSpace::getGameSecond).orElse(0L);
                if (gameSecond - lastSecond < (long) periodMinutes * 60L) {
                    continue;
                }
                triggerRegenerate(projectId, ref, GrowthSpaceTrigger.PERIODIC, gameSecond);
            } catch (Exception e) {
                log.warn("[可发生空间] 定期兜底失败（跳过）: profileId={} 原因={}", ch.characterId(), e.getMessage());
            }
        }
    }

    //
    // 生成
    //

    /** 生成空间（AI 优先 + 程序化兜底；按 LOD 档位：dormant 纯程序化）。 */
    private GrowthSpace generate(Long projectId, String npcRef, Long gameSecond, GrowthSpaceTrigger trigger) {
        try {
            // dormant 档：纯程序化（零 AI）
            if (BrainTierService.TIER_DORMANT.equals(brainTierService.tierOf(projectId, npcRef))) {
                return programmaticSpace(projectId, npcRef, gameSecond, trigger, true);
            }
            // AI 生成（失败 → 程序化兜底）
            GrowthSpace ai = aiGenerate(projectId, npcRef, gameSecond, trigger);
            if (ai != null) {
                return ai;
            }
            return programmaticSpace(projectId, npcRef, gameSecond, trigger, true);
        } catch (Exception e) {
            log.warn("[可发生空间] 生成异常（程序化兜底）: {} 原因={}", npcRef, e.getMessage());
            return programmaticSpace(projectId, npcRef, gameSecond, trigger, true);
        }
    }

    /** AI 生成空间（完整链路：骨架 + 分片 + 硬门控 + 状态 + 记忆 → 调用 → 解析 → space_compliance → 落库）。 */
    private GrowthSpace aiGenerate(Long projectId, String npcRef, Long gameSecond, GrowthSpaceTrigger trigger) {
        NpcDiagnosticView ch = npcDiagnosticsPort.characterOf(NpcRefs.idOf(npcRef));
        if (ch == null) {
            return null;
        }
        Long uid = currentUserProvider.currentUserId();
        String prompt = renderGeneratePrompt(uid, projectId, ch, npcRef, gameSecond);
        String system = promptTemplateService.systemMessage(uid, projectId, SCENE_SPACE_GENERATE, null);
        if (system.isBlank()) {
            system = PromptPhrases.JSON_ONLY;
        }
        try {
            AiChatRequest req = new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system", system),
                    new AiChatRequest.ChatMessage("user", prompt)),
                    promptTemplateService.temperatureOf(SCENE_SPACE_GENERATE),
                    promptTemplateService.maxOutputTokensOf(SCENE_SPACE_GENERATE),
                    true);
            AiChatResult result = traceContextPort.traceAiCall(SCENE_SPACE_GENERATE, ch.characterId(), 1,
                            () -> aiChatGateway.chatCompletion(uid, projectId, null, req));
            try {
                usageLogService.record(new AiUsageRecord(uid, projectId, ch.characterId(), result.providerId(),
                        result.model(), SCENE_SPACE_GENERATE, result.promptTokens(), result.completionTokens(),
                        result.cacheHitTokens(), result.cacheMissTokens(), 0));
            } catch (Exception usageError) {
                log.warn("[可发生空间] 用量入账失败（已忽略，不影响空间生成）: {}", usageError.getMessage());
            }
            GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(extractJson(result.content()));
            if (doc == null || !doc.hasContent()) {
                growthMetrics.recordSpaceJsonFail();
                growthMetrics.recordSpaceAiFail();
                recordJsonFail();
                log.warn("[可发生空间] AI 输出无法解析/无内容（程序化兜底）: {} 原文={}", npcRef,
                        truncate(result.content(), RAW_LOG_LIMIT));
                return null;
            }
            growthMetrics.recordSpaceJsonOk();
            growthMetrics.recordSpaceAiOk();
            recordJsonOk();
            // space_compliance：候选与硬门控冲突 → 程序化剔除 + 记告警
            HardGateResult gate = growthGateService.gate(projectId, npcRef);
            GrowthSpaceParse.GrowthSpaceDoc pruned = pruneConflicts(gate, doc, npcRef);
            GrowthSpace space = new GrowthSpace();
            space.setProjectId(projectId);
            space.setNpcRef(npcRef);
            space.setGameSecond(gameSecond == null ? 0L : gameSecond);
            space.setTriggerCode(trigger.code());
            space.setStage(ch.stage());
            space.setPadSnapshot(padSnapshotOf(projectId, npcRef));
            space.setHardGateJson(hardGateJsonOf(gate));
            space.setSpaceJson(pruned.toJson());
            space.setSource(GrowthSpace.SOURCE_AI);
            space.setTtlGameSecond(ttlOf(gameSecond, tierOfSafe(projectId, npcRef)));
            GrowthSpace saved = upsertSpace(projectId, npcRef, space);
            appendLog(saved);
            growthMetrics.recordTrigger(GrowthMetricsService.GrowthSpaceTriggerCode.of(trigger.code()));
            log.info("[可发生空间] AI 生成成功：{}（{} 阶段，{} 候选 {} 禁止，触发={}）", npcRef,
                    ch.stage(), pruned.possibleActions().size(), pruned.forbidden().size(), trigger.code());
            return saved;
        } catch (Exception e) {
            growthMetrics.recordSpaceAiFail();
            log.warn("[可发生空间] AI 生成异常（程序化兜底）: {} 原因={}", npcRef, e.getMessage());
            return null;
        }
    }

    /** 程序化空间（dormant 档 / 失败兜底；persist=true 落库 + 记日志，false 仅返回渲染用）。 */
    private GrowthSpace programmaticSpace(Long projectId, String npcRef, Long gameSecond,
                                          GrowthSpaceTrigger trigger, boolean persist) {
        NpcDiagnosticView ch = npcDiagnosticsPort.characterOf(NpcRefs.idOf(npcRef));
        HardGateResult gate = growthGateService.gate(projectId, npcRef);
        NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(projectId, npcRef);
        // 地点快照（未知地点 → buildAt 退回阶段池，与既有行为一致）
        MapPlaceView place = npcPlaceView.placeAt(projectId, npcRef);
        SpaceNeedSnapshot needs = SpaceNeedSnapshot.of(state);
        GrowthSpaceParse.GrowthSpaceDoc doc = ProgrammaticSpaceFactory.buildAt(
                place, ch == null ? null : ch.name(), ch == null ? null : GrowthStage.of(ch.stage()),
                gate, needs, ch == null ? null : ch.currentActivity());
        if (place != null && place.known()) {
            log.info("[可发生空间] 程序化空间按地点生成：{} 在 {}（{}，{}）候选 {} 项",
                    npcRef, place.name(), place.category() == null || place.category().isBlank()
                            ? "未分类" : place.category(),
                    place.atOwnHome() ? "自家" : (place.atOthersHome() ? "别人家" : "公共场所/经营场所"),
                    doc.possibleActions() == null ? 0 : doc.possibleActions().size());
        }
        GrowthSpace space = new GrowthSpace();
        space.setProjectId(projectId);
        space.setNpcRef(npcRef);
        space.setGameSecond(gameSecond == null ? 0L : gameSecond);
        space.setTriggerCode(trigger.code());
        space.setStage(ch == null ? null : ch.stage());
        space.setHardGateJson(hardGateJsonOf(gate));
        space.setSpaceJson(doc.toJson());
        space.setSource(GrowthSpace.SOURCE_PROGRAMMATIC);
        space.setTtlGameSecond(ttlOf(gameSecond, tierOfSafe(projectId, npcRef)));
        if (persist) {
            GrowthSpace saved = upsertSpace(projectId, npcRef, space);
            appendLog(saved);
            growthMetrics.recordSpaceProgrammatic();
            growthMetrics.recordTrigger(GrowthMetricsService.GrowthSpaceTriggerCode.of(trigger.code()));
            return saved;
        }
        growthMetrics.recordSpaceProgrammatic();
        return space;
    }

    /**
     * 空间落库（<b>upsert 语义</b>：表含 (project_id, npc_ref) 唯一索引，一行一 NPC——
     * 已有行复用主键走 JPA 更新（保留 createdAt），无则插入）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 统一角色引用
     *
     * @param draft 新空间（未带 id）
     *
     * @return 落库后的空间（已带 id）
     */
    private GrowthSpace upsertSpace(Long projectId, String npcRef, GrowthSpace draft) {
        GrowthSpace existing = spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        copyMergeIdentity(draft, existing);
        return spaceRepository.save(draft);
    }

    /**
     * 复用既有行时把「主键 + 当前版本号」一起抄到新草稿上（upsert 的合并契约）。
     *
     * <p><b>为什么版本号也要抄</b>：{@code GrowthSpace.rowVersion} 是 {@code @Version} 乐观锁列。
     * draft 是 {@code new} 出来的对象（rowVersion=0），只抄 id 就去 {@code save}（JPA merge），
     * Hibernate 会拿 0 与库里的真实版本比对 → {@code StaleObjectStateException: Row was already
 * updated or deleted by another transaction}。 P6 七日验收实测：空间候选挑选整片
     * 失败（每人每小时一条 WARN），决策全部退回 {@code programmatic_fallback}，窗口内 AI 决策为 0。
     * 抄版本后 merge 才会正常更新。</p>
     *
     * @param draft    新草稿（未带 id/版本）
     *
     * @param existing 库里已有行（可空=首次插入，不改草稿）
     */
    static void copyMergeIdentity(GrowthSpace draft, GrowthSpace existing) {
        if (draft == null || existing == null) {
            return;
        }
        draft.setId(existing.getId());
        draft.setRowVersion(existing.getRowVersion());
    }

    /** 渲染空间生成 Prompt（对齐 Prompt 规范：分片 + 硬门控 + 状态 + 记忆，信息密度取最优）。 */
    private String renderGeneratePrompt(Long uid, Long projectId, NpcDiagnosticView ch, String npcRef,
                                        Long gameSecond) {
        Map<String, Object> ph = new LinkedHashMap<>();
        // Skeleton: name, age, stage, place, current activity.
        StringBuilder skeleton = new StringBuilder();
        skeleton.append("name: ").append(nullTo(ch.name(), "unnamed"));
        if (ch.age() != null) {
            skeleton.append(" | age: ").append(ch.age());
        }
        if (ch.stage() != null) {
            GrowthStage st = GrowthStage.of(ch.stage());
            skeleton.append(" | stage: ").append(st == null ? ch.stage() : st.label());
        }
        // The authoritative position wins: ch.location() is a semantic position and may be stale
        // narration such as "on the way to somewhere". Candidates must follow the body, not the story.
        MapPlaceView place = npcPlaceView.placeAt(projectId, npcRef);
        if (place != null && place.known()) {
            skeleton.append(" | at: ").append(place.name());
            StringBuilder tags = new StringBuilder();
            if (place.category() != null && !place.category().isBlank()) {
                tags.append(place.category());
            }
            if (place.atOwnHome()) {
                tags.append(tags.length() > 0 ? " - " : "").append("own home");
            } else if (place.atOthersHome()) {
                tags.append(tags.length() > 0 ? " - " : "").append("someone else's home");
            }
            if (tags.length() > 0) {
                skeleton.append(" (").append(tags).append(")");
            }
        } else if (ch.location() != null && !ch.location().isBlank()) {
            skeleton.append(" | position: ").append(ch.location());
        }
        if (ch.currentActivity() != null && !ch.currentActivity().isBlank()) {
            skeleton.append(" | doing: ").append(ch.currentActivity());
        }
        ph.put("character_skeleton", skeleton.toString());
        // World brief: the shared contract and the world setting already open every rendered prompt
        // (PromptTemplateService.withProjectContext), so filling this placeholder as well sends the same
        // setting twice per call - measured at about 8.4k characters inside a 29.7k-character
        // growth_space_generate prompt, and the second copy sits past the first divergence point, so it
        // is paid at full price and can never be cached. compose(projectId, null) hands back the inline
        // copy only when the stable block is unavailable, which is exactly when the template needs it.
        String sharedWorld = "";
        try {
            sharedWorld = agentContext.compose(projectId, null);
        } catch (Exception e) {
            log.debug("[可发生空间] 世界观段装配失败（模板占位留空）: {}", e.getMessage());
        }
        ph.put("world_brief", sharedWorld == null ? "" : sharedWorld);
        // 档案分片 S1S2S4S5S8（对齐设计 §5.8 空间生成默认组合； 决策：不设字数硬边界）
        String shards = personaService.renderShardsForScene(ch.characterId(), SCENE_SPACE_GENERATE);
        ph.put("persona_shards", shards == null || shards.isBlank() ? "(profile shards missing)" : shards);
        // Hard gate: developmental-stage constraints.
        String hard = growthGateService.renderStageBlock(projectId, npcRef);
        ph.put("hard_gate", hard == null || hard.isBlank() ? "(no hard constraint)" : hard);
        // 当前状态
        String state = "";
        if (npcStatePort != null) {
            try {
                state = npcStatePort.stateSegment(projectId, npcRef, gameSecond);
            } catch (Exception e) {
                log.debug("[可发生空间] 状态段组装失败（跳过）: {}", e.getMessage());
            }
        }
        // The state segment carries the character's semantic position, which goes stale as soon as the
        // body is moved. Prefixing the authoritative place, and saying it wins, keeps one prompt from
        // describing two locations and the model from picking the wrong one.
        if (place != null && place.known()) {
            StringBuilder anchor = new StringBuilder("【Location】").append(place.name());
            if (place.category() != null && !place.category().isBlank()) {
                anchor.append(" (").append(place.category());
                if (place.atOwnHome()) {
                    anchor.append(", own home");
                } else if (place.atOthersHome()) {
                    anchor.append(", someone else's home");
                }
                anchor.append(")");
            }
            anchor.append(" - you are here right now, and this wins; if older narration or memory names"
                    + " another place, this line is the one to trust.\n");
            state = anchor + (state == null ? "" : state);
        }
        ph.put("current_state", state == null || state.isBlank() ? "(state unknown)" : state);
        String memories = renderMemories(projectId, npcRef);
        ph.put("memories", memories);
        // Game time
        String time = gameSecond == null ? "(time unknown)"
                : WorldTimeText.formatGameTime(gameSecond / 3600L);
        ph.put("game_time", time);
        String rendered = promptTemplateService.render(uid, projectId, SCENE_SPACE_GENERATE,
                PromptVars.fromMap(ph));
        // 批5 世界与叙事：空间生成前置 V2.0 段1A+1C+2D+2E——
        // compose（世界观+角色核心卡）+ decisionStatePrefix（当前世界动态+当前状态），
        // AI 生成「此刻可发生空间」时知道世界与自身处境（未装配/无数据空串零阻断）
        String prefix = agentContext.memoryChainContext(projectId, npcRef, gameSecond);
        prefix = prefix == null ? "" : prefix;
        return prefix.isBlank() ? rendered : prefix + "\n\n" + rendered;
    }

    /**
     * 相关记忆（默认 ≤3 条，Smallville 评分检索； 按注意力档位配额 focus 3/ambient 2/dormant 1，
     * 失败零阻断）。
     */
    private String renderMemories(Long projectId, String npcRef) {
        if (memoryQueryPort == null) {
            return "(no relevant memories)";
        }
        try {
            int topK = spaceMemoryTopK(projectId, npcRef);
            if (topK <= 0) {
                return "(no recent relevant memories)";
            }
            List<MemoryEntryView> mems = memoryQueryPort.retrieve(projectId, npcRef, null, topK);
            if (mems == null || mems.isEmpty()) {
                return "(no recent relevant memories)";
            }
            StringBuilder sb = new StringBuilder();
            for (MemoryEntryView m : mems) {
                if (m == null || m.content() == null || m.content().isBlank()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                sb.append("- ").append(truncate(m.content(), 120));
            }
            return sb.length() == 0 ? "(no recent relevant memories)" : sb.toString();
        } catch (Exception e) {
            log.debug("[可发生空间] 记忆检索失败（跳过）: {}", e.getMessage());
            return "(no relevant memories)";
        }
    }

    /**
     * 空间生成记忆条数配额：按注意力档位取 topK（focus 3/ambient 2/dormant 1，
     * 配置见 {@code holzyn.actor.growth.attention.space-memory-top-k-by-tier}）；无信号/开关关
     * 回退既有默认 3。零 AI、零事务。
     */
    private int spaceMemoryTopK(Long projectId, String npcRef) {
        try {
            if (attentionLevelProvider == null || growthProperties == null
                    || !growthProperties.isEnabled()
                    || !growthProperties.getAttention().isMemoryWeightEnabled()) {
                return 3;
            }
            String tier = attentionLevelProvider.tierOf(projectId, npcRef);
            if (tier == null) {
                return 3;
            }
            Integer v = growthProperties.getAttention().getSpaceMemoryTopKByTier().get(tier);
            return v == null || v <= 0 ? 3 : v;
        } catch (Exception e) {
            log.debug("[可发生空间] 注意力档位读取失败（回退 3 条）: ref={} : {}", npcRef, e.getMessage());
            return 3;
        }
    }

    //
    // space_compliance（候选与硬门控冲突剔除）
    //

    /**
     * space_compliance 校验：AI 产出的候选与硬门控 forbidden 冲突 → 程序化剔除 + 记告警
     * （不重试、不阻断——对齐设计 §5.2）。同时把硬门控禁止项并入空间 forbidden
     * （消费侧一眼可见硬边界）。
     *
     * @param gate 硬门控结果
     *
     * @param doc AI 产出的空间文档（不原地改，返回新对象）
     *
     * @param npcRef 角色引用（日志）
     *
     * @return 剔除冲突后的空间文档
     */
    public GrowthSpaceParse.GrowthSpaceDoc pruneConflicts(HardGateResult gate,
                                                          GrowthSpaceParse.GrowthSpaceDoc doc, String npcRef) {
        List<GrowthSpaceParse.ActionItem> keptActions = new ArrayList<>();
        for (GrowthSpaceParse.ActionItem a : doc.possibleActions()) {
            if (a == null || a.action() == null || a.action().isBlank()) {
                continue;
            }
            if (conflictsWithGate(gate, a.action())) {
                growthMetrics.recordSpaceComplianceIntercept();
                log.warn("[可发生空间] 候选与硬门控冲突，已剔除：{} 候选=「{}」", npcRef, a.action());
                continue;
            }
            keptActions.add(a);
        }
        // 硬门控禁止项并入 forbidden（去重：what 相同的保留一条）
        List<GrowthSpaceParse.ForbiddenItem> merged = new ArrayList<>(doc.forbidden());
        if (gate != null && gate.forbidden() != null) {
            for (HardGateResult.ForbiddenItem f : gate.forbidden()) {
                if (f.what() == null || f.what().isBlank()) {
                    continue;
                }
                boolean dup = false;
                for (GrowthSpaceParse.ForbiddenItem ex : merged) {
                    if (ex.what() != null && ex.what().equals(f.what())) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) {
                    merged.add(new GrowthSpaceParse.ForbiddenItem(f.what(), f.reason()));
                }
            }
        }
        return new GrowthSpaceParse.GrowthSpaceDoc(doc.inner(), doc.possibleStates(), keptActions, merged);
    }

    /** 候选行动是否与硬门控禁止项冲突（分段包含匹配：禁止项按顿号/逗号切段，任一段命中即冲突）。 */
    private boolean conflictsWithGate(HardGateResult gate, String action) {
        if (gate == null || gate.forbidden() == null || action == null) {
            return false;
        }
        for (HardGateResult.ForbiddenItem f : gate.forbidden()) {
            if (f.what() == null || f.what().isBlank()) {
                continue;
            }
            for (String seg : f.what().split("[、，,;；。]")) {
                String s = seg.trim();
                if (s.length() >= 2 && action.contains(s)) {
                    return true;
                }
            }
        }
        return false;
    }

    //
    // 空间内行动率统计（软引导：只统计不强制；硬约束开关由决策侧强制）
    //

    /**
     * 决策落点记录：action_detail 是否命中当前空间 possible_actions（含匹配，非精确）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 统一角色引用
     *
     * @param actionDetail 决策行动描述
     *
     * @return true=在空间内
     */
    public boolean recordDecisionInSpace(Long projectId, String npcRef, String actionDetail) {
        boolean in = isActionInSpace(projectId, npcRef, actionDetail);
        if (in) {
            growthMetrics.recordDecisionInSpace();
        } else {
            growthMetrics.recordDecisionOutside();
        }
        return in;
    }

    /** 判定行动描述是否在空间候选内（含匹配：候选文本是行动文本的子串，或相反）。 */
    public boolean isActionInSpace(Long projectId, String npcRef, String actionDetail) {
        if (actionDetail == null || actionDetail.isBlank()) {
            return false;
        }
        GrowthSpace space = spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (space == null || space.getSpaceJson() == null) {
            return false;
        }
        GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(space.getSpaceJson());
        if (doc == null || doc.possibleActions() == null || doc.possibleActions().isEmpty()) {
            return false;
        }
        String a = actionDetail.trim();
        for (GrowthSpaceParse.ActionItem item : doc.possibleActions()) {
            if (item.action() == null || item.action().isBlank()) {
                continue;
            }
            String cand = item.action().trim();
            if (cand.contains(a) || a.contains(cand)) {
                return true;
            }
        }
        return false;
    }

    //
    // 渲染 / 工具
    //

    /** 渲染空间注入块（Prompt 消费；上限 {@code space.inject-max-chars} 截断）。 */
    /**
 * 按当前位置现算的「此刻可发生空间」块（只读，不写库）。
     *
     * <p>用于「库里的空间属于上一个地点」这一刻：感知是决策输入，宁可现算一份地点池，
     * 也不让模型拿旧地点的选项做判断。地点未知时返回空串，由调用方回退旧块。</p>
     */
    private String livePlaceBlock(com.holzyn.actor.shared.dto.map.MapPlaceView place) {
        if (place == null || !place.known()) {
            return "";
        }
        List<String> pool = ProgrammaticSpaceFactory.poolAt(place);
        if (pool.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(PromptSections.CAN_HAPPEN_NOW)
                .append(" (worked out from where you are now: ")
                .append(place.name() == null ? "here" : place.name()).append(")");
        sb.append("\nWhat you could do right now:");
        int n = 0;
        for (String a : pool) {
            if (n >= 6) {
                break;
            }
            sb.append("\n").append(++n).append(". ").append(a);
        }
        List<GrowthSpaceParse.ForbiddenItem> forbid = ProgrammaticSpaceFactory.forbiddenAt(place);
        if (forbid != null && !forbid.isEmpty()) {
            sb.append("\nOut of place here:");
            int m = 0;
            for (GrowthSpaceParse.ForbiddenItem f : forbid) {
                if (m >= 3) {
                    break;
                }
                sb.append(m == 0 ? "" : "; ").append(f.what());
                m++;
            }
        }
        return sb.toString();
    }

    /** Render a generated space as an injectable block. */
    public String renderBlock(GrowthSpace space) {
        if (space == null || space.getSpaceJson() == null) {
            return "";
        }
        GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(space.getSpaceJson());
        if (doc == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(PromptSections.CAN_HAPPEN_NOW);
        if (doc.inner() != null) {
            if (doc.inner().dominantThought() != null && !doc.inner().dominantThought().isBlank()) {
                sb.append("\nThought on your mind: ").append(doc.inner().dominantThought());
            }
            if (doc.inner().bodyFeel() != null && !doc.inner().bodyFeel().isBlank()) {
                sb.append("\nHow your body feels: ").append(doc.inner().bodyFeel());
            }
        }
        if (doc.possibleStates() != null && !doc.possibleStates().isEmpty()) {
            sb.append("\nStates you could be in right now:");
            for (int i = 0; i < doc.possibleStates().size(); i++) {
                GrowthSpaceParse.StateItem s = doc.possibleStates().get(i);
                sb.append("\n").append(i + 1).append(". ").append(s.state());
                if (s.weight() != null) {
                    sb.append(" (leaning ").append(Math.round(s.weight() * 100)).append("%)");
                }
                if (s.precondition() != null && !s.precondition().isBlank()) {
                    sb.append("【if ").append(s.precondition()).append("】");
                }
            }
        }
        if (doc.possibleActions() != null && !doc.possibleActions().isEmpty()) {
            sb.append("\nWhat you could do right now:");
            for (int i = 0; i < doc.possibleActions().size(); i++) {
                GrowthSpaceParse.ActionItem a = doc.possibleActions().get(i);
                sb.append("\n").append(i + 1).append(". ").append(a.action());
                if (a.target() != null && !a.target().isBlank()) {
                    sb.append(" (aimed at ").append(a.target()).append(")");
                }
                if (a.precondition() != null && !a.precondition().isBlank()) {
                    sb.append("【if ").append(a.precondition()).append("】");
                }
            }
            sb.append("\nNote: prefer one of the actions above, but odd turns are allowed (real people do"
                    + " unexpected things); only the impossible actions and the growth stage may never be"
                    + " violated.");
        }
        if (doc.forbidden() != null && !doc.forbidden().isEmpty()) {
            sb.append("\nWhat cannot happen right now:");
            for (int i = 0; i < doc.forbidden().size(); i++) {
                GrowthSpaceParse.ForbiddenItem f = doc.forbidden().get(i);
                sb.append("\n").append(i + 1).append(". ").append(f.what());
                if (f.reason() != null && !f.reason().isBlank()) {
                    sb.append(" (").append(f.reason()).append(")");
                }
            }
        }
        int max = growthProperties.getSpace().getInjectMaxChars();
        String text = sb.toString();
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** 当前空间（调试接口）。 */
    public GrowthSpace currentSpace(Long projectId, String npcRef) {
        return spaceRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
    }

    /** 空间历史（调试接口）。 */
    public List<GrowthSpaceLog> historyOf(Long projectId, String npcRef) {
        return spaceLogRepository.findByProjectIdAndNpcRefOrderByIdDesc(projectId, npcRef);
    }

    /** 空间是否有效（存在且 TTL 未过）。 */
    private boolean isValid(GrowthSpace space, Long gameSecond) {
        if (space == null || space.getSpaceJson() == null || space.getSpaceJson().isBlank()) {
            return false;
        }
        if (space.getTtlGameSecond() == null || gameSecond == null) {
            return true; // 无 TTL/无基准 → 视为有效（零阻断）
        }
        return gameSecond < space.getTtlGameSecond();
    }

    /** TTL 计算（游戏秒；focus/ambient 共用 TTL 配置）。 */
    private Long ttlOf(Long gameSecond, String tier) {
        if (gameSecond == null) {
            return null;
        }
        return gameSecond + (long) growthProperties.getSpace().getTtlGameMinutes() * 60L;
    }

    /** LOD 档位（安全读取；dormant/ambient/focus）。 */
    private String tierOfSafe(Long projectId, String npcRef) {
        try {
            return brainTierService.tierOf(projectId, npcRef);
        } catch (Exception e) {
            return BrainTierService.TIER_AMBIENT;
        }
    }

    /** PAD 快照 JSON（情绪三值；审计）。 */
    private String padSnapshotOf(Long projectId, String npcRef) {
        try {
            NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(projectId, npcRef);
            if (state == null) {
                return null;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pleasure", state.emotionPleasure());
            m.put("arousal", state.emotionArousal());
            m.put("dominance", state.emotionDominance());
            return PersonaServiceJson.write(m);
        } catch (Exception e) {
            return null;
        }
    }

    /** 硬门控 JSON（审计/回放）。 */
    private String hardGateJsonOf(HardGateResult gate) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("stage", gate.stage());
            m.put("age", gate.age());
            m.put("capacity", Math.round(gate.capacity() * 100.0) / 100.0);
            m.put("allowedAbilities", gate.allowedAbilities());
            List<Map<String, String>> forbidden = new ArrayList<>();
            if (gate.forbidden() != null) {
                for (HardGateResult.ForbiddenItem f : gate.forbidden()) {
                    Map<String, String> fm = new LinkedHashMap<>();
                    fm.put("what", f.what());
                    fm.put("reason", f.reason());
                    forbidden.add(fm);
                }
            }
            m.put("forbidden", forbidden);
            return PersonaServiceJson.write(m);
        } catch (Exception e) {
            return null;
        }
    }

    /** 空间历史日志（失败只告警，绝不阻断空间生成）。 */
    private void appendLog(GrowthSpace space) {
        try {
            GrowthSpaceLog l = new GrowthSpaceLog();
            l.setProjectId(space.getProjectId());
            l.setNpcRef(space.getNpcRef());
            l.setGameSecond(space.getGameSecond());
            l.setTriggerCode(space.getTriggerCode());
            l.setSource(space.getSource());
            l.setStage(space.getStage());
            l.setSpaceJson(space.getSpaceJson());
            l.setHardGateJson(space.getHardGateJson());
            spaceLogRepository.save(l);
        } catch (Exception e) {
            log.warn("[可发生空间] 历史日志写入失败（跳过）: {} 原因={}", space.getNpcRef(), e.getMessage());
        }
    }

    /** 从 AI 输出提取 JSON（剥 Markdown 代码块 + 取首个花括号对）。 */
    private String extractJson(String content) {
        if (content == null) {
            return null;
        }
        String text = content.trim();
        if (text.startsWith("```")) {
            int nl = text.indexOf('\n');
            if (nl > 0) {
                text = text.substring(nl + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
            text = text.trim();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }

    private static String nullTo(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** Prompt 指标：空间生成格式合规（对齐 Prompt 工程规范 §5）。 */
    private void recordJsonOk() {
        if (promptMetrics != null) {
            try {
                promptMetrics.recordJsonOk(SCENE_SPACE_GENERATE);
            } catch (Exception ignored) {
                // 指标失败绝不影响业务
            }
        }
    }

    /** Prompt 指标：空间生成格式不合规。 */
    private void recordJsonFail() {
        if (promptMetrics != null) {
            try {
                promptMetrics.recordJsonFail(SCENE_SPACE_GENERATE, "空间 JSON 解析失败/无内容");
            } catch (Exception ignored) {
                // 指标失败绝不影响业务
            }
        }
    }

    /** 轻量 JSON 写入（避免与 persona 序列化口径耦合；失败返回 null）。 */
    private static final class PersonaServiceJson {
        static String write(Object o) {
            try {
                return com.holzyn.actor.domain.growth.persona.PersonaJson.mapper().writeValueAsString(o);
            } catch (Exception e) {
                return null;
            }
        }
    }
}
