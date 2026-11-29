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

package com.holzyn.actor.domain.agent.brain.service;

import com.holzyn.actor.shared.dto.AgentProfileView;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.port.AgentProfilePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 脑力配置服务（阶段 C BrainProfile，domain/agent/brain/service）。
 * <p>职责：把「每个智能体的脑力配置」做成<b>幂等可查的权威数据源</b>——
 * 供启动补行（存量角色/普通 NPC 默认建行）、新建接入（角色/普通 NPC 创建后自动建行）、
 * 以及六组件统一入口（resolveByRef：{@code npc:{actor_profile.id}} 字符串 → 脑力配置行）复用。</p>
 * <p>核心语义：</p>
 * <ul>
 * <li><b>幂等</b>：ensureProfile 已有行直接返回、缺失按默认值补行（unique 键 agent_type+agent_ref_id
 * 兜底并发）；不建行不阻断业务（失败仅告警）。</li>
 * <li><b>默认值</b>：特殊→full/auto(premium)/realtime
 * （planning/reflection 开）；普通→light/auto(standard)/per_interval（关）；
 * thinking 恒 1；memory_budget / ai_budget_per_tick 默认 null（继承全局/项目）。</li>
 * <li><b>语义分离</b>：getProfile 缺失返回 null 不自动建（只读查询）；ensureProfile/resolveByRef 自动建。</li>
 * </ul>
 * <p>默认值解析抽静态纯逻辑 {@link #defaultsFor(String)}（可单测）；行遍历 {@link #backfillExisting()}
 * 沿用 OldCrowdTableCleaner 思路——逐条 try 隔离，失败不阻断启动。</p>
 *
 * <p><b>为什么把仓储换成端口</b>：{@code actor_profile_brain} 属 npc 插件
 * （{@code table-owners.yaml}）。本服务保留「缺省档位是什么」这条策略（它才是
 * 脑力档位的产品定义），而「行怎么落、唯一键怎么兜」交给提供方。于是 R3 的
 * {@code agent -> npc} 入边被摘掉，档位策略仍住在这里。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BrainProfileService {

    /** 特殊型智能体类型值 */
    public static final String TYPE_SPECIAL = "special";
    /** 普通型智能体类型值（=actor_profile.id） */
    public static final String TYPE_ORDINARY = "ordinary";

    /** 脑力配置端口（提供方：npc 插件） */
    private final AgentProfilePort agentProfilePort;

    /**
     * 角色读取端口（启动补行要遍历存量角色）。
     *
     * <p>字段注入保持构造器单参不变（存量单测直接 {@code new BrainProfileService(port)} 零改动）；
     * 未装配时 {@link #backfillExisting()} 退化为「无可补行」返回 0。</p>
     */
    @Autowired(required = false)
    private CharacterQueryPort characterQueryPort;

    /**
     * 默认脑力配置（defaultsFor 返回值，纯数据载体）。
     *
     * @param brainLevel 脑力档位（full/light/programmatic）
     *
     * @param modelTier 模型档位（premium/standard/auto）
     *
     * @param decisionFrequency 决策频率（realtime/per_day/per_interval）
     *
     * @param thinkingEnabled 思考开关（0/1）
     *
     * @param planningEnabled 规划开关（0/1）
     *
     * @param reflectionEnabled 反思开关（0/1）
     */
    public record DefaultBrain(String brainLevel, String modelTier, String decisionFrequency,
                               int thinkingEnabled, int planningEnabled, int reflectionEnabled) {
    }

    /**
     * 静态默认值解析（可单测）：按智能体类型返回默认脑力配置。
     * <p>权威默认值：</p>
     * <ul>
     * <li>special → full / auto（解析默认 premium）/ realtime，planning/reflection 开（1）；</li>
     * <li>ordinary → light / auto（解析默认 standard）/ per_interval，planning/reflection 关（0）；</li>
     * <li>非法/未知类型 → programmatic（纯程序化，AI 0 成本）——未知类型不花 AI 预算的最安全回退。</li>
     * </ul>
     *
     * @param agentType 智能体类型（special/ordinary；其余视为非法回退）
     *
     * @return 默认脑力配置
     */
    static DefaultBrain defaultsFor(String agentType) {
        if (TYPE_SPECIAL.equals(agentType)) {
            return new DefaultBrain("full", "auto", "realtime", 1, 1, 1);
        }
        if (TYPE_ORDINARY.equals(agentType)) {
            return new DefaultBrain("light", "auto", "per_interval", 1, 0, 0);
        }
        // 非法/未知类型：programmatic 纯程序化回退（0 AI 成本）
        return new DefaultBrain("programmatic", "auto", "per_interval", 0, 0, 0);
    }

    /**
     * 幂等建行（供启动补行与新建角色共用）：已有返回、缺失按默认值补行。
     * <p>不建行不阻断业务：入参非法返回 null；保存失败由调用方按需处理（新建接入处仅告警）。</p>
     *
     * @param agentType 智能体类型（special/ordinary）
     *
     * @param refId 智能体引用 ID（特殊=角色 id / 普通=普通 NPC id）
     *
     * @return 脑力配置行（新建或已有；入参非法返回 null）
     */
    public AgentProfileView ensureProfile(String agentType, Long refId) {
        return ensureProfileInternal(agentType, refId);
    }

    /**
     * 查询脑力配置；缺失返回 null（不自动建，语义分离）。
     *
     * @param agentType 智能体类型（special/ordinary）
     *
     * @param refId 智能体引用 ID
     *
     * @return 脑力配置行（可空）
     */
    public AgentProfileView getProfile(String agentType, Long refId) {
        if (agentType == null || agentType.isBlank() || refId == null) {
            return null;
        }
        return agentProfilePort.profileOf(agentType, refId);
    }

    /**
     * 统一角色引用解析（六组件统一入口）：{@code npc:{actor_profile.id}} → 查 actor_profile.type 得
     * special/ordinary，解析后 ensureProfile 并返回（引用非法返回 null）。
     *
     * @param characterRef 统一角色引用（{@code npc:{actor_profile.id}}）
     *
     * @return 脑力配置行（可空）
     */
    public AgentProfileView resolveByRef(String characterRef) {
        ParsedRef ref = parseRef(characterRef);
        if (ref == null) {
            return null;
        }
        return ensureProfileInternal(ref.type(), ref.id());
    }

    /**
     * 启动补行：遍历未删除特殊型角色 → ensureProfile("special", id)；遍历普通型 NPC →
     * ensureProfile("ordinary", id)。只增不删；逐条 try 隔离，失败不阻断启动（对齐
     * OldCrowdTableCleaner 思路）。
     * <p>npc:{id} 不再编码类型，且 special/common 已合并进同一张 actor_profile 表——
     * 两个循环必须按行自带的 type 列过滤（意图 B），否则同一行会被补出 special/ordinary 两套档位。</p>
     *
     * @return 已确保补行的智能体数量（含已有行）
     */
    public int backfillExisting() {
        if (characterQueryPort == null) {
            log.debug("[脑力配置] 角色读取端口未装配，跳过存量补行");
            return 0;
        }
        List<CharacterProfileView> all;
        try {
            // 一行一档：未删除角色在全表里只出现一次，按行自带 type 列分流（不再分别遍历两张表）
            all = characterQueryPort.profilesNotDeleted();
        } catch (Exception e) {
            log.warn("[脑力配置] 存量补行读取角色失败（跳过，不影响启动）: {}", e.getMessage());
            return 0;
        }
        int ensured = 0;
        for (CharacterProfileView ch : all) {
            if (ch == null || ch.characterId() == null) {
                continue;
            }
            // ：类型不再由前缀编码——按行自带 type 列过滤（isCommonType 内部 normalizeType 归一：
            // 历史 crowd → common，空值回退 special），取代原「两张表各自遍历」隐含的类型划分
            String agentType = NpcRefs.isCommonType(ch.type()) ? TYPE_ORDINARY : TYPE_SPECIAL;
            try {
                ensureProfileInternal(agentType, ch.characterId());
                ensured++;
            } catch (Exception e) {
                // 单条补行失败不阻断后续（幂等，下次启动重试）
                log.warn("[脑力配置] 补行失败（跳过，不影响启动）: type={} id={} : {}",
                        agentType, ch.characterId(), e.getMessage());
            }
        }
        log.info("[脑力配置] 存量补行完成：{} 个智能体已确保 actor_profile_brain 行（特殊→full/普通→light）",
                ensured);
        return ensured;
    }

    // ==================== 内部实现 ====================

    /**
     * 解析结果（agentType + refId 对）。
     *
     * @param type 智能体类型（special/ordinary）
     *
     * @param id 引用 ID
     */
    record ParsedRef(String type, Long id) {
    }

    /**
     * 解析统一角色引用：{@code npc:{actor_profile.id}} → special / ordinary（类型查 actor_profile.type）；
     * 非法返回 null。实例方法。
     *
     * @param characterRef 统一角色引用（{@code npc:{actor_profile.id}}）
     *
     * @return 解析结果（可空）
     */
    ParsedRef parseRef(String characterRef) {
        // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
        // （保持原有非法/空 → null 的处理）
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return null;
        }
        // ：special/ordinary 是「类型」不是前缀，此处按意图 B 处理——查 actor_profile.type
        // （本方法上游无 projectId，走不做项目校验的宽松解析；解析器未装配时按特殊型回退）
        String type = characterQueryPort == null ? null : characterQueryPort.typeOfLenient(characterRef);
        boolean special = type == null || !NpcRefs.TYPE_COMMON.equals(type);
        return new ParsedRef(special ? TYPE_SPECIAL : TYPE_ORDINARY, id);
    }

    /**
     * 幂等建行内部实现（无事务注解：backfillExisting 逐条 try 隔离时各端口调用各自成事务，
     * 避免共享事务被单条失败标记 rollback-only 拖累整批）。
     *
     * @param agentType 智能体类型（special/ordinary）
     *
     * @param refId 智能体引用 ID
     *
     * @return 脑力配置行（已有或新建；入参非法返回 null）
     */
    private AgentProfileView ensureProfileInternal(String agentType, Long refId) {
        if (agentType == null || agentType.isBlank() || refId == null) {
            return null;
        }
        DefaultBrain d = defaultsFor(agentType);
        return agentProfilePort.ensureProfile(agentType, refId, d.brainLevel(), d.modelTier(),
                d.decisionFrequency(), d.thinkingEnabled(), d.planningEnabled(), d.reflectionEnabled());
    }
}
