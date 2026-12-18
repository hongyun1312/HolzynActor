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

package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.map.SandboxStateView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 个性注入服务。
 * <p>职责：为<b>即时决策（STIMULUS）</b>与<b>打断恢复决策（interrupt_resume）</b>组装
 * 【角色个性】段 ——
 * 零新表复用既有素材源：角色卡 personaJson（actor_character_card）+ L3 核心记忆
 * （actor_core_memory renderCoreSegment）+ 脑力/行为倾向（actor_agent_profile brainProfile）+
 * 关系摘要（actor_character_relation，<b>相关人物优先 + 全量兜底</b>=社交差异化）+ 时间感
 * （当前游戏时刻 + 当前行动 + 已持续游戏时长）。</p>
 * <p>设计依据：LLM 的人格不是稳定本质而是
 * 提示词条件化的「被召唤的配置」（Anthropic PSM 2026-02：post-training 是选择并稳定一个
 * pre-training 学到的角色；「persona is summoned and maintained against entropy」）——
 * 因此<b>每次即时决策/恢复决策都必须全量注入个性段</b>才能维持性格一致性（千人千面）；
 * OCEAN 五维数值直接进提示词（对齐 ETASR OCEAN 驱动 NPC 决策研究）；关系注入支撑社交差异化
 * （MoltNet arXiv 2602.13458：社会互动中意图/态度随关系分化）；RPLA（arXiv 2601.10122）
 * 验收口径=同一刺激不同性格角色给出不同但各自合理的反应（LIFECHOICE）。</p>
 * <p>Cost: plain text assembly with no AI call. Each section has its own length budget and
 * the whole section is capped by personality-max-length, so a rich persona cannot bloat the
 * decision prompt. Every section degrades on its own (missing service or data skips it), and
 * an empty result means no personality section at all.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalityInjectionService {

    /** 角色卡性格标签/价值观/小癖好提取上限（每类 ≤3 条，防撑爆） */
    private static final int MAX_PERSONA_BITS = 3;

    /** 关系摘要单条长度上限（截断防撑爆） */
    private static final int RELATION_LINE_MAX = 80;

    /** 关系摘要总数上限（相关人物优先 ≤3 + 全量兜底 ≤5） */
    private static final int MAX_RELATION_RELATED = 3;
    private static final int MAX_RELATION_TOTAL = 5;

    /** 当前行动已持续时长展示上限（游戏分钟；超出显示「已持续很久」） */
    private static final int DURATION_DISPLAY_MAX = 720;

    /**
 * 角色档案 + 关系读面（原 {@code ActorCharacterRepository} 与
     * {@code ActorCharacterRelationRepository} 两个 npc 依赖合并为一个端口——两段注入读的是
     * 同一批角色的「我是谁」与「我跟谁有什么关系」）。
     */
    private final CharacterQueryPort characterQueryPort;
    private final RealtimeDecisionProperties props;
    private final ObjectMapper objectMapper;

    /**
     * 档案服务。
     * <p>取代历史 {@code ActorCharacterCardRepository}：角色卡表已废弃，11 维档案并入
     * {@code actor_profile.persona_json}，并由本服务按场景渲染分片（信息密度取最优）。</p>
     */
    @Autowired
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;

    /**
     * L3 核心记忆服务（renderCoreSegment）。
     */
    @Autowired
    private MemoryQueryPort coreMemoryService;

    /**
     * 世界时钟（当前游戏时刻/世界历文本）。
     */
    @Autowired
    private WorldClockReadPort worldClockService;

    /**
 * 沙盘状态读口（类型改为 {@code MapQueryPort}（P11），字段名沿用 legacy）。「当前行动开始时刻」= 状态行 {@code game_second}。
     */
    @Autowired
    private com.holzyn.actor.shared.port.map.MapQueryPort sandboxStateRepository;

    /**
     * 世界感知端口（环境上下文/环境段/极值阈值）。
     */
    @Autowired
    private com.holzyn.actor.shared.port.world.WorldPerceptionPort worldPerceptionPort;

    /** NPC 状态服务 */
    @Autowired
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStateService;

    // ==================== 个性段组装（即时决策/恢复决策共用） ====================

    /**
     * 组装【角色个性】段（全量注入，主方案 §4.4）。
     * <p>段落：档案分片（身份/人格/体质/习惯/面具，经渲染器按决策场景组合）→
     * L3 核心块（renderCoreSegment）→ 脑力/行为倾向（brainProfile）→ 关系摘要
     * （relatedNames 相关人物优先 + 全量兜底，社交差异化）→ 时间感（当前游戏时刻 + 当前行动 +
     * 已持续游戏时长）→ 环境（当前环境 / 环境偏好 / 环境约束）。逐段降级：
     * 服务未装配/数据缺失自动跳过该段；全段为空返回空串。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空=世界时钟当前值）
     *
     * @param relatedNames 刺激相关人物名（当事人/靠近者/行动者；可空=无特定关联人物）
     *
     * @return 【角色个性】段文本（无内容返回空串）
     */
    public String buildPersonalitySegment(Long projectId, String characterRef, Long gameSecond,
                                          List<String> relatedNames) {
        if (!props.isPersonalityInjectEnabled() || projectId == null
                || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        Long roleId = specialIdOf(characterRef);
        if (roleId == null) {
            // 位置形态引用（loc:N）没有角色档案：个性段本就无内容，直接返回空串，
            // 不能让 null 流进 profileOf 去拆箱（实测 NPE 443 次）
            return "";
        }
        CharacterProfileView ch = characterQueryPort.profileOf(roleId);
        if (ch == null || ch.projectId() == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        // ====================：档案分片注入取代"角色卡整段注入" ====================
        // 变更要点：
        // ① 身份基线 + 性格(persona) + 言语风格 三段过去各自注入一遍角色卡 JSON 的字段，
        // 现在统一由分片渲染器按"决策场景默认组合 S1 S2 S4 S6 S8"产出（身份锚定/人格与价值观/
        // 身体与生理/习惯与日常/社会面具），信息密度取最优：实测决策场景 1016 字符 ≈630 token，
        // 相对旧角色卡整段（3263 token）降约 80%；
        // ② 分片内容来自 11 维档案 + 各模块投影（身份列/状态模块生理/计划模块日程…），
        // 因此"档案"不再是与模块平行的第二份数据；
        // ③ 未装配 PersonaService（单测场景）时回退到身份基线段，保证零阻断。
        String shards = personaService.renderShardsForScene(ch.characterId(), "action_gen");
        if (!shards.isBlank()) {
            parts.add(shards);
        } else {
            String identity = identityBits(ch);
            if (!identity.isBlank()) {
                parts.add(identity);
            }
        }
        String core = coreSegment(ch, characterRef);
        if (!core.isBlank()) {
            parts.add(core);
        }
        String brain = brainBits(ch, characterRef);
        if (!brain.isBlank()) {
            parts.add(brain);
        }
        String selfEfficacy = selfEfficacySegment(ch);
        if (!selfEfficacy.isBlank()) {
            parts.add(selfEfficacy);
        }
        String relations = relationSegment(ch, relatedNames);
        if (!relations.isBlank()) {
            parts.add(relations);
        }
        String timeSense = timeSenseSegment(ch, gameSecond);
        if (!timeSense.isBlank()) {
            parts.add(timeSense);
        }
        // 时间季节系统：设计 §5.3 决策情境注入 + §5.4 影响强度——
        // ①【Environment】段（时间感段升级为「时间+环境」：环境状态描述+体感）；
        // ② 性格参数加权段（v2 档案 ④人格/⑧习惯/②体质 词条 + ③生理基线派生词条 六类映射：
        // 怕冷/喜雨/夜猫子/体弱/怕热/恋家/好动）；
        // ③ 极值高权重段（暴雪暴雨出行降权 / 深夜+疲劳回家倾向 / 极端低温户外降权——系统级约束）。
        String environment = environmentSegment(ch, gameSecond);
        if (!environment.isBlank()) {
            parts.add(environment);
        }
        String personaEnv = personaEnvironmentSegment(ch, gameSecond);
        if (!personaEnv.isBlank()) {
            parts.add(personaEnv);
        }
        String constraint = environmentConstraintSegment(ch, gameSecond);
        if (!constraint.isBlank()) {
            parts.add(constraint);
        }
        if (parts.isEmpty()) {
            return "";
        }
        // ==================== 收口（世界运行测试抓修） ====================
        // 原实现：String.join 后一刀 substring(0, max)（max 默认 600）。
        // 问题： 之后本段**首段就是 11 维档案分片块**（决策场景 S1 S2 S4 S6 S8，实测
        // 1500-2500 字符，远超 600），于是整段被切在分片中间——排在后面的段落
        // （【核心记忆】/脑力倾向/【关系摘要】/【Time sense】/【Environment】/【环境偏好】/【环境约束】）
        // 全部被**静默丢弃**，且没有任何日志。实测证据：interrupt_probe 的"你的人物信息"段
        // 在 S4「身体与生理」中途断句（"能凭气味" 后即止）， 时间季节系统的
        // 性格加权（夜猫子/怕冷…）与极值约束（暴雪降权/深夜疲劳回家）从未进入过 Prompt。
        // 现改为：**按段边界**装配，放不下的整段省略并 WARN 列出段名（不再是无声截断）。
        int max = Math.max(100, props.getPersonalityMaxLength());
        StringBuilder sb = new StringBuilder();
        List<String> dropped = new ArrayList<>();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (sb.length() == 0 || sb.length() + 1 + part.length() <= max) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(part);
            } else {
                dropped.add(sectionLabel(part));
            }
        }
        if (!dropped.isEmpty()) {
            log.warn("[个性注入] 注入预算 {} 字符不足，已整段省略 {} 段: {}（如需全量可调大 "
                            + "holzyn.actor.realtime.personality-max-length；当前档案分片块本身可能已接近预算）",
                    max, dropped.size(), dropped);
        }
        return sb.toString();
    }

    /**
     * 段落标签（取首行前 12 字符，用于预算不足时的告警列举）。
     *
     * @param part 段落文本
     *
     * @return 标签（如 {@code 【环境偏好】}）
     */
    private static String sectionLabel(String part) {
        String firstLine = part.strip().split("\n", 2)[0];
        return firstLine.length() > 12 ? firstLine.substring(0, 12) + "…" : firstLine;
    }

    /**
     * 拼装「个性化刺激情境」（进 STIMULUS 即时决策的 situation → action_gen 模板 {{situation}}）。
     * <p>组成：【角色个性】段 + 【本次刺激】原文 + 【决策要求】——显式要求 AI 按性格/经历/
     * 价值观决定「是否反应/怎么反应/事后是否回去继续」，并提示考虑与相关人物的关系
     * （社交差异化），允许「不理会继续手头事」作为合理反应（真人感）。个性段为空时
     * 回退纯刺激文本。</p>
     *
     * @param personalitySegment 【角色个性】段（可空）
     *
     * @param stimulusText 本次刺激文本（可空）
     *
     * @return 拼装后的情境文本（恒非空）
     */
    public static String composeStimulusSituation(String personalitySegment, String stimulusText) {
        StringBuilder sb = new StringBuilder();
        if (personalitySegment != null && !personalitySegment.isBlank()) {
            sb.append(PromptSections.CHARACTER_PROFILE).append('\n').append(personalitySegment.trim());
        }
        String stimulus = stimulusText == null || stimulusText.isBlank()
                ? "something has just happened" : stimulusText.trim();
        if (sb.length() > 0) {
            sb.append("\n\n");
        }
        sb.append(PromptSections.STIMULUS).append('\n').append(stimulus);
        sb.append("\n\n").append(PromptSections.DECISION_REQUEST)
                .append(" Faced with this stimulus, decide what is most like you, given your"
                        + " character, your history and your values: whether to react at once and in"
                        + " what manner. If the stimulus involves someone you know, the state of that"
                        + " relationship (closeness, trust, distance, suspicion) shapes your manner and"
                        + " your restraint. You may also judge it unworthy of notice and carry on with"
                        + " what you were doing. Whether you later return to the interrupted task is"
                        + " your own call."
                        + " Watch the hour and your situation: if you are waiting for someone, for"
                        + " something or for a particular time and it is not due yet, you may emit"
                        + " wait_minutes (the game minutes still to wait) and say in action that you"
                        + " wait a while and will go later; you will be asked again once it is due."
                        + " Do not wait needlessly when you could act."
                        + " Never act out of character.");
        return sb.toString();
    }

    // ==================== Section builders (static where the logic is pure) ====================

    /**
     * Identity line: name (title) plus the current activity.
     */
    private static String identityBits(CharacterProfileView ch) {
        StringBuilder sb = new StringBuilder();
        sb.append("I am ").append(ch.name() == null || ch.name().isBlank() ? "?" : ch.name().trim());
        if (ch.title() != null && !ch.title().isBlank()) {
            sb.append(" (").append(ch.title().trim()).append(")");
        }
        if (ch.currentActivity() != null && !ch.currentActivity().isBlank()) {
            sb.append("; right now: ").append(ch.currentActivity().trim());
        }
        return sb.toString();
    }

    private String coreSegment(CharacterProfileView ch, String characterRef) {
        try {
            String core = coreMemoryService.coreSegmentOf(ch.projectId(), characterRef);
            if (core == null || core.isBlank()) {
                return "";
            }
            // The core memory is injected in full: there is no character cap on it.
            return "Core beliefs and experience: " + core;
        } catch (Exception e) {
            log.debug("[个性注入] L3 核心段注入失败（跳过）: ref={} : {}", characterRef, e.getMessage());
            return "";
        }
    }

    /**
     * 脑力/行为倾向段（brainProfile）：脑力档 + 决策频率 + 思考/规划开关 → 角色「想事的深度」倾向。
     */
    private String brainBits(CharacterProfileView ch, String characterRef) {
        if (characterQueryPort == null || ch == null || ch.characterId() == null) {
            return "";
        }
        try {
            com.holzyn.actor.shared.dto.character.CharacterBrainView profile =
                    characterQueryPort.brainOf(ch.characterId());
            if (profile == null) {
                return "";
            }
            List<String> bits = new ArrayList<>();
            if (profile.brainLevel() != null && !profile.brainLevel().isBlank()) {
                bits.add("thinking tier=" + profile.brainLevel().trim());
            }
            if (profile.decisionFrequency() != null && !profile.decisionFrequency().isBlank()) {
                bits.add("decision frequency=" + profile.decisionFrequency().trim());
            }
            if (profile.thinkingEnabled()) {
                bits.add("thinks things through");
            }
            if (profile.planningEnabled()) {
                bits.add("plans ahead");
            }
            return bits.isEmpty() ? "" : "Working style: " + String.join(", ", bits);
        } catch (Exception e) {
            log.debug("[个性注入] 脑力段注入失败（跳过）: ref={} : {}", characterRef, e.getMessage());
            return "";
        }
    }

    /**
     * 能力自评段（P1 ①-2，能力自评卡）：从 persona ⑥ ability.self_efficacy/self_comment
     * 渲染【能力自评】小节——角色「自己怎么看自己各领域本事」（1-5 主观评估，允许与客观
     * skills 有偏差=自信/谦逊），进决策让 AI 的决策/言行带上「自我认知」这一人类决策核心成分。
     * 数据缺失（无自评/档案未装配/解析失败）→ 空串跳过；不参与档案分片渲染（决策场景默认
     * 组合不含 S5），故单独注入。
     */
    private String selfEfficacySegment(CharacterProfileView ch) {
        try {
            com.holzyn.actor.shared.dto.growth.AbilityView ab = personaService.abilityOf(ch.characterId());
            java.util.List<com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView> se =
                    ab == null ? java.util.List.of() : ab.selfEfficacy();
            String comment = ab == null ? null : ab.selfComment();
            if (se.isEmpty() && (comment == null || comment.isBlank())) {
                return "";
            }
            StringBuilder sb = new StringBuilder(PromptSections.SELF_APPRAISAL);
            if (!se.isEmpty()) {
                List<String> bits = new ArrayList<>();
                se.forEach(e -> bits.add(e.domain() + "=" + e.value() + "/5"));
                sb.append(String.join(", ", bits));
            }
            if (comment != null && !comment.isBlank()) {
                sb.append("; overall: ").append(comment.trim());
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[个性注入] 能力自评段注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
            return "";
        }
    }

    /**
     * 关系摘要段：
     * 先注入与刺激相关人物（relatedNames）的关系（≤3 条），再注入其余关系（≤5 条兜底）；
     * 每条含关系类型/好感/信任/关系状态。
     */
    private String relationSegment(CharacterProfileView ch, List<String> relatedNames) {
        List<CharacterRelationView> all = loadRelations(ch);
        if (all.isEmpty()) {
            return "";
        }
        Long id = ch.characterId();
        String ownName = ch.name();
        Set<String> seen = new LinkedHashSet<>();
        List<String> lines = new ArrayList<>();
        // ① 相关人物优先（relatedNames 归一化去重后按序匹配）
        List<String> related = normalizeNames(relatedNames);
        if (!related.isEmpty()) {
            for (String name : related) {
                for (CharacterRelationView r : all) {
                    String other = otherName(r, id, ownName);
                    if (other != null && other.equals(name) && seen.add(other)) {
                        lines.add(relationLine(r, other));
                        if (lines.size() >= MAX_RELATION_RELATED) {
                            return joinRelations(lines);
                        }
                    }
                }
            }
        }
        // ② 全量兜底（其余关系 ≤MAX_RELATION_TOTAL）
        for (CharacterRelationView r : all) {
            String other = otherName(r, id, ownName);
            if (other == null || !seen.add(other)) {
                continue;
            }
            lines.add(relationLine(r, other));
            if (lines.size() >= MAX_RELATION_TOTAL) {
                break;
            }
        }
        return joinRelations(lines);
    }

    /**
     * 关系列表加载（失败返回空列表，降级跳过关系段）。
     */
    private List<CharacterRelationView> loadRelations(CharacterProfileView ch) {
        try {
            List<CharacterRelationView> all = characterQueryPort.relationsOfProject(ch.projectId());
            List<CharacterRelationView> mine = new ArrayList<>();
            Long id = ch.characterId();
            for (CharacterRelationView r : all) {
                if (r == null) {
                    continue;
                }
                boolean involved = (r.fromCharacterId() != null && id.equals(r.fromCharacterId()))
                        || (r.toCharacterId() != null && id.equals(r.toCharacterId()));
                if (involved) {
                    mine.add(r);
                }
            }
            return mine;
        } catch (Exception e) {
            log.debug("[个性注入] 关系加载失败（跳过关系段）: ref={} : {}", ch.characterId(), e.getMessage());
            return List.of();
        }
    }

    /**
     * 关系行文本（另一方 + 关系类型 + 好感/信任/状态 + 描述）。
     */
    static String relationLine(CharacterRelationView r, String other) {
        StringBuilder sb = new StringBuilder("With ")
                .append(other == null || other.isBlank() ? "the other party" : other.trim())
                .append(": ");
        sb.append(r.relationType() == null || r.relationType().isBlank() ? "acquainted" : r.relationType().trim());
        if (r.affinity() != null || r.trust() != null || r.relationState() != null) {
            sb.append(" [liking ").append(r.affinity() == null ? 0 : r.affinity())
                    .append(" / trust ").append(r.trust() == null ? 0 : r.trust())
                    .append(" / ").append(stateLabel(r.relationState())).append(']');
        }
        if (r.description() != null && !r.description().isBlank()) {
            sb.append(" (").append(abbreviate(r.description().trim(), 40)).append(")");
        }
        return abbreviate(sb.toString(), RELATION_LINE_MAX);
    }

    /**
     * Relationship-state label (unknown states fall back to "unknown").
     */
    static String stateLabel(String state) {
        if (state == null || state.isBlank()) {
            return "unknown";
        }
        return switch (state.trim().toLowerCase()) {
            case "trust" -> "trusting";
            case "distrust" -> "suspicious";
            case "neutral" -> "neutral";
            case "friendly" -> "friendly";
            case "hostile" -> "hostile";
            case "estranged" -> "estranged";
            default -> state.trim();
        };
    }

    /**
     * 关系段拼接（前缀【Relations】）。
     */
    private static String joinRelations(List<String> lines) {
        return lines.isEmpty() ? "" : "【Relations】" + String.join("; ", lines);
    }

    /**
     * 时间感段（主方案 §4.4）：当前游戏时刻 + 当前行动 + 已持续游戏时长。
     */
    private String timeSenseSegment(CharacterProfileView ch, Long gameSecond) {
        List<String> bits = new ArrayList<>();
        // 当前游戏时刻（世界历文本；失败跳过）
        try {
            Long gh = gameSecond != null ? gameSecond / 3600L : worldClockService.currentGameHour(ch.projectId());
            if (gh != null) {
                String t = worldClockService.gameTimeTextOf(ch.projectId(), gh);
                if (t != null && !t.isBlank()) {
                    bits.add("it is now " + t.trim());
                }
            }
        } catch (Exception e) {
            log.debug("[个性注入] 时间感-时刻注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
        }
        // 已持续时长（沙盘行 game_second 作为当前行动开始时刻；取不到跳过）
        if (gameSecond != null ) {
            try {
                SandboxStateView st = sandboxStateRepository
                        .sandboxStateOf(ch.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId())).orElse(null);
                if (st != null && st.gameSecond() != null && st.gameSecond() > 0) {
                    long minutes = Math.max(0, (gameSecond - st.gameSecond()) / 60L);
                    if (minutes > DURATION_DISPLAY_MAX) {
                        bits.add("your current task has been going on for a long time");
                    } else {
                        bits.add("your current task has been going on for about " + minutes
                                + " game minutes");
                    }
                }
            } catch (Exception e) {
                log.debug("[个性注入] 时间感-时长注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
            }
        }
        return bits.isEmpty() ? "" : "【Time sense】" + String.join("; ", bits);
    }

    // ==================== 时间季节系统：环境段/性格加权/极值约束 ====================

    /**
     * 【Environment】段（设计 §5.3 决策情境注入）：季节日时段 + 环境状态描述 + 体感气温
     * （统一环境服务确定性计算 + 润色缓存读取，零同步 AI）；开关 inject-decision 关/
     * 服务未装配/异常返回空串（静默降级）。
     */
    private String environmentSegment(CharacterProfileView ch, Long gameSecond) {
        if (!worldPerceptionPort.environmentInjectionEnabled()) {
            return "";
        }
        try {
            String text = worldPerceptionPort.environmentInjectionSegment(ch.projectId(), gameSecond, 140);
            return text == null ? "" : text;
        } catch (Exception e) {
            log.debug("[个性注入] 环境段注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
            return "";
        }
    }

    /**
     * 性格参数加权段（设计 §5.4，六类映射——用户 决策：怕冷/喜雨/夜猫子/体弱 +
     * 怕热/恋家/好动）：匹配 v2 档案的 ④人格/⑧习惯/②体质 词条 + ③ 生理基线派生词条 →
     * 按当前季节/天气/时段生成个性化环境提示段（软倾向显式化、量化，未命中则纯 AI 自然决策）。
     * 纯静态逻辑可单测。
     */
    private String personaEnvironmentSegment(CharacterProfileView ch, Long gameSecond) {
        if (!worldPerceptionPort.environmentInjectionEnabled()) {
            return "";
        }
        try {
            EnvironmentContextVO ctx = worldPerceptionPort.environmentContext(ch.projectId(), gameSecond);
            // ③ 生理基线（怕冷/怕热的量化基线、夜猫子作息相位）权威在状态模块，不在档案里——
            // 经 NpcStateService 取生效系数后转成同一批词条，与档案词条一起参与六类加权。
            // 档案词条改由 PersonaPort 按 v2 路径取（本类不再自己解析 persona_json）
            List<String> personaTags = new ArrayList<>();
            personaTags.addAll(personaService.textsOf(ch.characterId(), "dims", "personality", "traits_summary"));
            personaTags.addAll(personaService.textsOf(ch.characterId(), "dims", "habits", "quirks"));
            personaTags.addAll(personaService.textsOf(ch.characterId(), "dims", "appearance", "constitution_weaknesses"));
            List<String> hints = personaEnvironmentHints(personaTags, ctx, physioEnvTags(ch));
            return hints.isEmpty() ? "" : PromptSections.PLACE_PREFERENCE + String.join("; ", hints);
        } catch (Exception e) {
            log.debug("[个性注入] 性格加权段注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
            return "";
        }
    }

    /**
     * 读取该角色生效的 ③ 生理系数并派生加权词条（零阻断：任何异常都退化为"无生理词条"）。
     * <p>数据来源是<b>状态模块</b>而非档案：③ 生理基线的权威落在 {@code actor_state.physio_json}
     * 与生效系数 {@code physio_coef_json}（用户 决策 13——使用、消费其他模块的数据，
     * 而不是在档案里另立一份）。</p>
     *
     * @param ch 角色主表实体
     *
     * @return 生理派生词条（未装配状态服务/取数失败返回空列表）
     */
    private List<String> physioEnvTags(CharacterProfileView ch) {
        if (ch == null || ch.characterId() == null || ch.projectId() == null) {
            return List.of();
        }
        try {
            return physioEnvTags(npcStateService.physioProfileOf(
                    ch.projectId(), com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId())));
        } catch (Exception e) {
            log.debug("[个性注入] 生理基线读取失败（跳过生理词条）: ref={} : {}", ch.characterId(), e.getMessage());
            return List.of();
        }
    }

    /**
     * 极值高权重约束段（设计 §5.4：软倾向为主 + 极值高权重——系统级约束，非 AI 可选项）：
     * 暴雪/暴雨出行降权（体感 ≤ storm-travel-feelslike 且雨/雪）、深夜+疲劳强制回家倾向
     * （hour ≥ deep-night-hour 且 energy < deep-night-fatigue-energy）、极端低温户外降权
     * （体感 ≤ extreme-cold-c）。纯静态逻辑可单测（energy 由状态服务读取，失败跳过疲劳判定）。
     */
    private String environmentConstraintSegment(CharacterProfileView ch, Long gameSecond) {
        try {
            var thresholds = worldPerceptionPort.environmentThresholds();
            if (thresholds == null) {
                return "";
            }
            EnvironmentContextVO ctx = worldPerceptionPort.environmentContext(ch.projectId(), gameSecond);
            Integer energy = null;
            try {
                com.holzyn.actor.shared.dto.character.NpcInnerStateView st =
                        npcStateService.innerStateOf(ch.projectId(),
                                com.holzyn.actor.shared.util.NpcRefs.of(ch.characterId()));
                if (st != null && st.energy() != null) {
                    energy = st.energy();
                }
            } catch (Exception e) {
                log.debug("[个性注入] 疲劳判定读取失败（跳过疲劳约束）: ref={} : {}", ch.characterId(), e.getMessage());
            }
            List<String> hints = environmentConstraints(ctx, energy, thresholds);
            return hints.isEmpty() ? "" : PromptSections.ENV_CONSTRAINTS + String.join("; ", hints);
        } catch (Exception e) {
            log.debug("[个性注入] 极值约束段注入失败（跳过）: ref={} : {}", ch.characterId(), e.getMessage());
            return "";
        }
    }

    // ==================== 静态纯逻辑（可单测） ====================

    /**
     * 性格→环境影响关键词表（六类，用户 决策；匹配 v2 档案的 ④人格/⑧习惯/②体质 词条
     * + ③生理基线派生词条——见 {@link #personaTags} / {@link #physioEnvTags}）
     */
    static final Map<String, List<String>> ENV_PERSONA_KEYWORDS = Map.of(
            "cold_fearing", List.of("怕冷", "畏寒", "惧寒", "不耐寒", "喜暖", "怕冻", "畏冷"),
            "rain_loving", List.of("喜雨", "爱雨", "喜欢下雨", "盼雨", "赏雨"),
            "night_owl", List.of("夜猫子", "熬夜", "晚睡", "夜游", "越夜越精神"),
            "frail", List.of("体弱", "体虚", "身子弱", "多病", "弱不禁风"),
            "heat_fearing", List.of("怕热", "畏暑", "不耐热", "怕暑", "惧暑"),
            "home_loving", List.of("恋家", "不爱出门", "守家", "喜静", "恋窝"),
            "active", List.of("好动", "闲不住", "爱逛", "爱走动", "坐不住", "喜动"));

    /**
     * 性格加权提示组装（纯静态，两参重载：只用档案词条）。
     *
     * @param persona v2 档案 JSON（可空）
     *
     * @param ctx 环境上下文（可空）
     *
     * @return 提示列表（无命中/无环境返回空列表）
     */
    static List<String> personaEnvironmentHints(List<String> personaTags, EnvironmentContextVO ctx) {
        return personaEnvironmentHints(personaTags, ctx, List.of());
    }

    /**
     * 性格加权提示组装（纯静态）：匹配 档案词条 + 生理派生词条 → 按环境生成个性化提示。
     *
     * @param persona v2 档案 JSON（可空）
     *
     * @param ctx 环境上下文（可空）
     *
     * @param physioTags ③ 生理基线派生词条（可空；由状态模块取数，见 {@link #physioEnvTags}）
     *
     * @return 提示列表（无命中/无环境返回空列表）
     */
    static List<String> personaEnvironmentHints(List<String> personaTags, EnvironmentContextVO ctx,
                                                List<String> physioTags) {
        List<String> out = new ArrayList<>();
        if (ctx == null) {
            return out;
        }
        List<String> tags = personaTags == null ? new ArrayList<>() : new ArrayList<>(personaTags);
        if (physioTags != null) {
            tags.addAll(physioTags);
        }
        if (tags.isEmpty()) {
            return out;
        }
        Set<String> matched = new LinkedHashSet<>();
        ENV_PERSONA_KEYWORDS.forEach((key, keywords) -> {
            for (String t : tags) {
                for (String k : keywords) {
                    if (t.contains(k)) {
                        matched.add(key);
                        break;
                    }
                }
                if (matched.contains(key)) {
                    break;
                }
            }
        });
        String season = ctx.getSeason();
        String condition = ctx.getWeather() == null ? "" : ctx.getWeather();
        String phase = ctx.getPhase();
        Double feels = ctx.getFeelsLikeC();
        boolean winter = "winter".equals(season);
        boolean summer = "summer".equals(season);
        boolean raining = condition.contains("雨");
        boolean snowing = condition.contains("雪");
        boolean night = "night".equals(phase);
        boolean day = "day".equals(phase);
        boolean sunny = "晴".equals(condition) || condition.isBlank();
        if (matched.contains("cold_fearing") && (winter || (feels != null && feels < 5))) {
            out.add("You have always felt the cold; in weather like this you would rather stay somewhere warm and go out less");
        }
        if (matched.contains("heat_fearing") && (summer || (feels != null && feels >= 28))) {
            out.add("The heat wears on you; when it is hot you would rather keep to the shade and stay out of the sun");
        }
        if (matched.contains("rain_loving") && raining) {
            out.add("You have always liked the rain; weather like this lifts your mood and may even draw you outside");
        }
        if (matched.contains("night_owl") && night) {
            out.add("You are a night owl: the later it gets the more awake you are, and you are in no hurry to rest");
        }
        if (matched.contains("frail") && ((feels != null && (feels < -10 || feels > 32)) || snowing || "雷雨".equals(condition))) {
            out.add("Your constitution is weak; weather like this hits you twice as hard, so take care");
        }
        if (matched.contains("home_loving") && (snowing || raining || night)) {
            out.add("You are a homebody; when the weather turns you would rather stay indoors");
        }
        if (matched.contains("active") && day && sunny) {
            out.add("You cannot sit still; weather this fine makes you want to go out and move about");
        }
        return out;
    }

    /**
 * v2 档案的性格/体质/习惯词条集合（已下沉到 {@code PersonaPort.textsOf}）。
     *
     * <p>原实现在本类里按三条 v2 路径解析 {@code persona_json}（④人格特质 / ⑧习惯癖好 /
     * ②体质弱点），与 growth 的 {@code PersonaBits} 是同一套口径的第二份拷贝。
     * 现在由调用方（{@link #personaEnvironmentSegment}）经端口取词后传入，
     * 本类只保留「词条 → 六类环境匹配」这层纯逻辑。</p>
     */
    /**
     * ③ 生理基线派生的加权词条（纯静态，可单测）。
     * <p>为什么这里要"造词条"而不是直接产出提示文案：六类加权的<b>触发条件</b>是环境相关的
     * （怕冷只在冬天/低温、夜猫子只在夜里生效……），让生理信号以同一批词条进入同一张关键词表，
     * 就不会出现"人格说怕冷、生理也怕冷"两套判定逻辑各写一遍、日后各自漂移的问题。</p>
     * <p>阈值口径（对齐 {@link com.holzyn.actor.shared.util.PhysioProfile} 的换算）：
     * {@code coldSens/heatSens = 1 − (耐寒/耐热 − 5) / 10}，故 {@code ≥1.2} 等价于
     * 「0-10 刻度上耐寒（耐热）≤ 3」——即明显偏向怕冷（怕热）。作息相位直接取
     *
     * @param p 生效生理系数（可空=无词条）
     *
     * @return 词条列表（无命中返回空列表）
     */
    static List<String> physioEnvTags(com.holzyn.actor.shared.util.PhysioProfile p) {
        List<String> tags = new ArrayList<>();
        if (p == null) {
            return tags;
        }
        if ("night_owl".equalsIgnoreCase(p.chronotype())) {
            tags.add("夜猫子");
        }
        if (p.coldSens() >= 1.2) {
            tags.add("怕冷");
        }
        if (p.heatSens() >= 1.2) {
            tags.add("怕热");
        }
        return tags;
    }

    /**
     * 极值高权重约束文本组装（纯静态）：暴雪/暴雨出行降权、深夜+疲劳回家倾向、极端低温户外降权。
     *
     * @param ctx 环境上下文（可空）
     *
     * @param energy 当前能量值（null=跳过疲劳判定）
     *
     * @param thresholds 环境极值阈值（暴雪出行 / 深夜休息 / 严寒降权）
     *
     * @return 约束文本列表（无极值返回空列表）
     */
    static List<String> environmentConstraints(EnvironmentContextVO ctx, Integer energy,
                                               com.holzyn.actor.shared.dto.world.EnvironmentThresholds thresholds) {
        List<String> out = new ArrayList<>();
        if (ctx == null || thresholds == null) {
            return out;
        }
        String condition = ctx.getWeather() == null ? "" : ctx.getWeather();
        Double feels = ctx.getFeelsLikeC();
        boolean storm = (condition.contains("雪") || condition.contains("雨"))
                && feels != null && feels <= thresholds.stormTravelFeelslike();
        if (storm) {
            out.add("The weather is foul today (feels like " + Math.round(feels)
                    + "°C), so travelling is hard: no long trips unless necessary, and long-trip plans"
                    + " should be down-weighted or postponed");
        }
        Integer hour = ctx.getHourOfDay();
        if (hour != null && hour >= thresholds.deepNightHour() && energy != null
                && energy < thresholds.deepNightFatigueEnergy()) {
            out.add("It is late (past " + hour + ":00) and you are tired, so you would rather head home"
                    + " and rest than stay out");
        }
        if (feels != null && feels <= thresholds.extremeColdC()) {
            out.add("The cold is biting (feels like " + Math.round(feels)
                    + "°C): outdoor activity should be heavily down-weighted and you would rather stay"
                    + " indoors");
        }
        return out;
    }

    // ==================== 静态纯逻辑辅助（可单测） ====================

    /**
     * 读取该角色的 11 维档案 JSON（：来源由 {@code actor_profile_card.persona_json} 改为
     * {@code actor_profile.persona_json}——角色卡表已废弃；解析失败返回 null）。
     * <p>用途：性格加权环境段（{@link #personaEnvironmentSegment}）按关键词表匹配词条
     * （怕冷/喜雨/夜猫子/体弱/怕热/恋家/好动）。词条取自 v2 档案的三个维度
     * （④人格 {@code traits_summary}、⑧习惯 {@code quirks}、②体质 {@code constitution_weaknesses}）——
     * 不论 NPC 把"怕冷"写进体质弱点还是人格特质都能命中；③ 生理基线不在此处，
     * 由状态模块按生效系数单独供词条（见 {@link #physioEnvTags}）。</p>
     *
     * @param ch 角色主表实体（其 personaJson 为 v2 11 维档案）
     *
     * @return 档案 JSON 树；无档案或不可解析返回 null
     */
    private JsonNode personaJson(CharacterProfileView ch, ObjectMapper mapper) {
        if (ch == null || ch.characterId() == null || mapper == null) {
            return null;
        }
        try {
            String persona = ch.personaJson();
            if (persona == null || persona.isBlank()) {
                return null;
            }
            return mapper.readTree(persona);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 数组字段到片段列表（≤max 条，空白跳过）。
     */
    static void appendBits(List<String> bits, JsonNode node, int max) {
        if (node != null && node.isArray()) {
            node.forEach(n -> {
                String v = n == null ? "" : n.asText("");
                if (!v.isBlank() && bits.size() < max) {
                    bits.add(abbreviate(v.trim(), 80));
                }
            });
        }
    }

    /**
     * 关系的「另一方」名称（按 id 匹配，回退名称匹配）。
     */
    static String otherName(CharacterRelationView r, Long id, String ownName) {
        if (r == null) {
            return null;
        }
        if (id != null) {
            if (id.equals(r.fromCharacterId())) {
                return r.toName() == null || r.toName().isBlank() ? null : r.toName().trim();
            }
            if (id.equals(r.toCharacterId())) {
                return r.fromName() == null || r.fromName().isBlank() ? null : r.fromName().trim();
            }
            return null;
        }
        if (ownName != null && ownName.equals(r.fromName())) {
            return r.toName() == null || r.toName().isBlank() ? null : r.toName().trim();
        }
        if (ownName != null && ownName.equals(r.toName())) {
            return r.fromName() == null || r.fromName().isBlank() ? null : r.fromName().trim();
        }
        return null;
    }

    /**
     * 相关人物名归一化（去空白/去重，保留顺序）。
     */
    static List<String> normalizeNames(List<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String n : names) {
            if (n == null || n.isBlank()) {
                continue;
            }
            String t = n.trim();
            if (seen.add(t)) {
                out.add(t);
            }
        }
        return out;
    }

    /**
     * 从统一角色引用解析角色主表 ID（：统一 {@code npc:{id}} 单前缀；
     * 兼容解析历史 {@code special:} 前缀，见 {@link com.holzyn.actor.shared.util.NpcRefs#parseLenient}）。
     *
     * @param characterRef 角色引用（如 {@code npc:12}）
     *
     * @return actor_profile.id；无法解析返回 null
     */
    static Long specialIdOf(String characterRef) {
        return com.holzyn.actor.shared.util.NpcRefs.parseLenient(characterRef);
    }

    /**
     * 文本摘要（超长截断；null 回退空串）。
     */
    static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max) + "…";
    }
}
