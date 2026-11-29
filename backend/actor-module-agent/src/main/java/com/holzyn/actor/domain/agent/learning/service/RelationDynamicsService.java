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

package com.holzyn.actor.domain.agent.learning.service;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.dto.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.CharacterRefView;
import com.holzyn.actor.shared.dto.CharacterRelationView;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.holzyn.actor.domain.agent.learning.LearningRelationEventSubscriber;
import com.holzyn.actor.domain.agent.learning.LearningService;

/**
 * 动态关系/好感演化服务（阶段 D，domain/agent/learning）——学习组件「关系演化」真实实现。
 * <p>职责：互动（对话/行动/事件）经本服务增减
 * 状态机（{@link #stateOf}）重算 relation_state，并发布 kind=relation 世界事件；同时为角色关系
 * 手动 CRUD 提供端点解析复用（{@link #resolveEndpoint}，修）。</p>
 * <p>事件发布按「叙述价值」收口：跨档、冲突/重大、或累计变化够大才落一条，
 * 日常小往来只更新数值不进时间线（见 {@link #recordRelationShift}）。</p>
 * <p>启发式规则：</p>
 * <ul>
 * <li><b>对话</b>（群聊轮内 NPC 两两互动）：每轮每对 +{@code dialog-delta}（默认 1）双向；
 * 单聊一方为玩家（非角色）不建模，不增减；</li>
 * <li><b>行动</b>（特殊角色决策 target 命中项目内角色）：按行动 type 增减
 * （help/interact/trade 正向、fight/flee 负向、move/schedule/custom 中性 0）；</li>
 * <li><b>事件</b>（世界事件带 ≥2 参与角色，排除 action/evolution/relation 防双算/自触发）：
 * 每对 +{@code event-delta}（默认 1）双向；</li>
 * <li><b>AI 精修</b>：手动端点触发（code=relation_refine 模板，见 CharacterRelationService.aiRefine），
 * 把「当前状态+数值+角色档案」交 AI 综合判断后落库。</li>
 * </ul>
 * <p>开关：{@code holzyn.actor.learning.relations.enabled}（默认 true）。</p>
 * <p>；依赖 character 域仓库与 agent/event 总线，R1 单向）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationDynamicsService {

    /** 关系状态机阈值常量（集中可调）：好感 ≤ 该值=敌对 */
    static final int HOSTILE_MAX = -60;
    /** 好感 ≤ 该值=对手（-60 ~ -30） */
    static final int RIVAL_MAX = -30;
    /** 好感 ≥ 该值=相识（15 起） */
    static final int STRANGER_MIN = 15;
    /** 好感 > 该值且信任达标=朋友 */
    static final int FRIEND_MIN = 45;
    /** 朋友所需最低信任 */
    static final int FRIEND_TRUST = 40;
    /** 好感 > 该值且信任达标=亲密 */
    static final int INTIMATE_MIN = 70;
    /** 亲密所需最低信任 */
    static final int INTIMATE_TRUST = 60;

    private final CharacterQueryPort characterQueryPort;
    private final CharacterEdgePort characterEdgePort;
    private final WorldEventBus worldEventBus;
    private final IdentityPort currentUserProvider;

    /**
     * 空间重算触发判定（关系跨档检测点——状态机重算后状态码变化 →
     * 决策模型 boolean 确认触发空间重算 RELATION_JUMP；异步提交零阻断；字段注入保持构造器不变）
     *
     * <p>：类型改为契约 {@code SpaceDecisionPort}（实现仍在 growth）。</p>
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.shared.port.SpaceDecisionPort spaceDecisionPort;

    /** 动态关系总开关（默认 true；false=互动不增减好感/信任，手动 CRUD 仍可用） */
    @Value("${holzyn.actor.learning.relations.enabled:true}")
    private boolean relationsEnabled;

    /**
     * 关系事件合并阈值（默认 8）：同一对关系的小幅往来先累计，累计好感或信任变化达到该值
     * 才落一条「交情渐变」事件。
     *
     * <p><b>为什么需要合并</b>：关系行是「每次互动 ±1」的一阶计数器，而事件流是给人读的时间线。
     * 二日实跑里 {@code kind=relation} 占到全部事件的 {@code 83.4%}（418 对平均各 10 条、最多 31 条），
     * 时间线于是变成一张记账表——用户看不到「谁做了什么」，只看到同一对名字反复出现。
     * 关系数值照旧逐次精确更新（那是角色内部状态），但「对外叙述」按累计幅度成篇：
     * 一次寒暄不必上报，交情深了一截才值得说一句。</p>
     */
    @Value("${holzyn.actor.learning.relations.event-min-delta:8}")
    private int eventMinDelta = 8;

    /**
     * 关系变化的「要事」重要度门槛（默认 4）：达到即绕过合并立即发布。
     *
     * <p>冲突/失信（重要度 4）与重大冲击（5）是关系里真正的转折点，把它们和小幅日常往来
     * 混在一个合并窗口里会让「翻脸」被几条寒暄淹没；跨档（相识→朋友）同理。</p>
     */
    private static final int MILESTONE_IMPORTANCE = 4;

    /**
     * 好感软顶的底座（信任为 0 时好感能到的最高点）。
     *
     * <p>信任每涨 1%，天花板抬 0.4（见 {@link #affinityCeiling(int)}）：把「喜欢」与
     * 「信不信得过」绑在一根轴上——第一眼的喜欢可以先到 60，想再往上就得靠日子攒出来的信任。</p>
     */
    private static final int AFFINITY_CAP_BASE = 60;

    /** 好感软顶随信任抬升的幅度（百分点）：信任满 → 天花板 100。 */
    private static final int AFFINITY_CAP_PER_TRUST_PCT = 40;

    /**
     * 受好感软顶约束的增量上限（3）：与此前「大增量原样放行」的门槛同口径。
     *
     * <p>日常往来（±1~±3）是无数次的累积，必须受天花板约束；而 -8 的翻脸、+8 的救命、
     * 效果层给出的显式量级是一次真事件，被软顶吃掉就等于「大事发生了但关系没动」。</p>
     */
    private static final int SOFT_CAP_DELTA_MAX = 3;

    /**
     * 关系事件合并缓冲（键=世界 ID + 关系行 ID）。
     *
     * <p>有界：条目数上限就是「关系行数」（每对两个方向各一条），世界跑多久都不会涨；
     * 每个世界各占自己的键，互不干扰。条目被冲掉即从表里移除，不会长期驻留。</p>
     */
    private final Map<String, PendingRelationShift> pendingRelationShifts = new java.util.concurrent.ConcurrentHashMap<>();

    /** 冲突/失信类触发词（负向通道：命中即把增量改为负向，见 {@link #shapeShift}） */
    private static final List<String> CONFLICT_WORDS = List.of(
            "冲突", "争吵", "争执", "斥责", "责骂", "翻脸", "闹翻", "断交", "绝交", "失信", "背信",
            "赖账", "欺骗", "撒谎", "偷", "抢", "殴打", "打架", "动手", "羞辱", "冷落", "记恨",
            "结怨", "闹到", "不欢而散", "撕破脸", "挨骂", "被拒");

    /** 互助/照拂类触发词（显著加权：±1 的小增量升级为 ±2） */
    private static final List<String> CARE_WORDS = List.of(
            "帮助", "帮衬", "搭把手", "照看", "照顾", "探望", "安慰", "劝", "送", "赠", "借给",
            "分给", "教", "护", "救", "接济", "替", "陪同", "守", "让路", "相让");

    /** 重大冲击类触发词（一次性大位移，允许 -8） */
    private static final List<String> MAJOR_WORDS = List.of(
            "绝交", "断交", "丧", "死", "病危", "救命", "成婚", "拜堂", "认亲", "弃", "卖身", "逐出");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 关系增量整形结果（P0-2）。
     *
     * @param affinity 整形后的好感增量
     *
     * @param trust 整形后的信任增量
     *
     * @param importance 本次关系事件重要度（1-5；写入 kind=relation 事件，供记忆沉淀与熵统计）
     *
     * @param salience 整形依据（中文短语，写进事件 payload 便于复核）
     */
    public record RelationShift(int affinity, int trust, int importance, String salience) {
    }

    /**
     * 关系增量整形（P0-2，纯静态可单测）：把「一阶计数器」式的小增量改成有显著性差异的演化。
     *
     * <p><b>为什么必须整形</b>：澄江镇二日实跑的关系审计是三维一致地失败——
     * 3134 次变化里 <b>91.1% 正好 +1</b>、<b>95.3% 正向</b>、118 对中 <b>32 对打满好感 100 后仍在继续 +1</b>，
     * 且 {@code kind=relation} 事件的 importance 恒为 3（方差为零）。这意味着「关系」不是关系，
     * 是一个只会上升的计数器：既无法表达冲突（负向通道缺失），也无法表达「已经很熟了」
     * （饱和后继续加），更谈不上显著性（Δ 全都一样大）。</p>
     *
     * <p><b>三条规则</b>（只作用于小增量区间，大增量视为调用方已给出量级，原样放行）：</p>
     * <ol>
     * <li><b>饱和转维</b>：好感已到 ±100 时，正向/负向增量不再堆在好感上，转成信任的增减
     * （{@code 好感 100 之后还能更熟，但那是"信不信得过"，不是"喜不喜欢"}）；</li>
     * <li><b>负向通道</b>：触发源命中冲突/失信词 → 增量<b>强制取负</b>，幅度按重要度取
     * 3/5/8（重大词 → 一次性 -8），让一次翻脸真的抵得上几十次寒暄；</li>
     * <li><b>显著加权</b>：±1 的小增量若来自互助/照拂 → 升为 ±2；来自重大冲击 → 升为 ±6。
     * 其余原样保留（避免把所有日常互动都放大成戏剧）。</li>
     * </ol>
     *
     * <p><b>为什么不改调用方</b>：{@code RelationDynamicsService.updateRelation} 是关系表的
     * 单一写入口（设计纪律：每张表只有一个领域服务写入）。整形放在这里一次收口，
     * 对话/行动/事件/效果层四条来源自动同口径，不需要四处改 delta 常量。</p>
     *
     * @param oldAffinity 当前好感（-100~100）
     *
     * @param affinity 调用方给的好感增量
     *
     * @param trust 调用方给的信任增量
     *
     * @param reason 变更原因（对话/行动/事件摘要）
     *
     * @return 整形结果（永不返回 null）
     */
    public static RelationShift shapeShift(int oldAffinity, int affinity, int trust, String reason) {
        String text = reason == null ? "" : reason;
        boolean major = containsAny(text, MAJOR_WORDS);
        boolean conflict = major || containsAny(text, CONFLICT_WORDS);
        boolean care = !conflict && containsAny(text, CARE_WORDS);
        int importance = major ? 5 : conflict ? 4 : care ? 3 : 2;
        // ① 饱和转维：好感打满后，增量转成信任（真的还有东西可以变，而不是空转）
        if (oldAffinity >= 100 && affinity > 0) {
            int spill = Math.min(2, Math.max(1, affinity));
            return new RelationShift(0, trust + spill, 2, "好感打满→转信任");
        }
        if (oldAffinity <= -100 && affinity < 0) {
            int spill = Math.min(2, Math.max(1, -affinity));
            return new RelationShift(0, trust - spill, 4, "好感见底→转信任");
        }
        // ② 大增量：调用方已按情境给出量级（效果层/显式惩罚），原样放行
        if (Math.abs(affinity) > 3) {
            return new RelationShift(affinity, trust, importance, "显式量级");
        }
        int sign = Integer.signum(affinity);
        if (sign == 0) {
            return new RelationShift(0, trust, importance, "中性互动");
        }
        // ③ 负向通道：冲突/失信一律取负（哪怕调用方给的是正向小增量）
        if (conflict) {
            int mag = major ? 8 : importance >= 4 ? 5 : 3;
            return new RelationShift(-Math.max(Math.abs(affinity), mag), trust, importance,
                    major ? "重大冲突（-8）" : "冲突/失信（取负）");
        }
        // ④ 显著加权：只放大 ±1 的小增量（±2/±3 多来自有明确动作的调用方，保持原样）
        if (Math.abs(affinity) == 1) {
            if (care) {
                return new RelationShift(sign * 2, trust, importance, "互助/照拂（+1→±2）");
            }
            if (major) {
                return new RelationShift(sign * 6, trust, importance, "重大冲击（±6）");
            }
        }
        return new RelationShift(affinity, trust, importance, "常规");
    }

    /** 文本是否命中任一触发词（空文本/空词表返回 false）。 */
    private static boolean containsAny(String text, List<String> words) {
        if (text == null || text.isBlank() || words == null || words.isEmpty()) {
            return false;
        }
        for (String w : words) {
            if (w != null && !w.isEmpty() && text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 好感软顶：当前信任允许的好感上限（信任 0 → 60，信任 100 → 100，线性抬升）。
     *
     * <p><b>为什么需要软顶</b>：二日实跑的 572 对关系里 208 对打满好感 100、253 对停在
     * 90~99，均值 92.2，而平均信任只有 35.6——全村两天就成了知己。问题不在上限太高，
     * 而在「喜欢可以脱离信任无限上涨」：一次寒暄 +1、一次照拂 +2，同一对人多见几面就顶到 100，
     * 于是谁都看不出亲疏，关系网也就失去了信息量。</p>
     *
     * <p><b>为什么耦合信任而不是直接压低上限</b>：压到 70 会让「过命的交情」再也表达不出来。
     * 耦合之后「极亲」仍然可达，但必须先用长期往来把信任攒起来——与「日久见人心」同向；
     * 而且到顶之后的喜欢不会凭空消失，而是转成信任的积累（见 {@link #updateRelation}）。</p>
     *
     * @param trust 当前信任（越界按边界算）
     *
     * @return 好感上限（60~100）
     */
    public static int affinityCeiling(int trust) {
        return AFFINITY_CAP_BASE + clamp(trust, 0, 100) * AFFINITY_CAP_PER_TRUST_PCT / 100;
    }

    /**
     * 好感/信任更新（LearningService.updateRelation 真实实现）：
     * 解析端点 → 查找或创建关系行 → 增减（越界钳制）→ 状态机重算 → 发布 relation 事件。
     *
     * @param projectId 项目 ID
     *
     * @param fromRef 发起方统一角色引用（special:{id}/crowd:{id}/名称）
     *
     * @param toRef 目标方统一角色引用
     *
     * @param delta 好感增量（-100~100；0=仅刷新互动时间，不新建行）
     *
     * @param reason 变更原因（对话/行动/事件摘要）
     */
    @Transactional
    public void updateRelation(Long projectId, String fromRef, String toRef, int delta, String reason) {
        // 既有语义：信任随好感同向变化，幅度为好感一半（防信任过快饱和/崩塌）。
        updateRelation(projectId, fromRef, toRef, delta, delta / 2, reason);
    }

    /**
     * 好感/信任精确更新（V1.2 M3 效果层）：两个增量分别钳制，仍走同一套
     * 建行/镜像基线/状态机/事件逻辑，保持单一写入口。
     *
     * @param projectId     项目 ID
     * @param fromRef       发起方统一角色引用
     * @param toRef         目标方统一角色引用
     * @param affinityDelta 好感增量（-100~100）
     * @param trustDelta    信任增量（-100~100；与好感分开钳制）
     * @param reason        变更原因
     */
    @Transactional
    public void updateRelation(Long projectId, String fromRef, String toRef,
                               int affinityDelta, int trustDelta, String reason) {
        if (!relationsEnabled || projectId == null) {
            return;
        }
        String from = trimRef(fromRef);
        String to = trimRef(toRef);
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        Endpoint fromEp = resolveEndpoint(projectId, from);
        Endpoint toEp = resolveEndpoint(projectId, to);
        if (fromEp == null || toEp == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        CharacterRelationView rel = findRelation(projectId, fromEp, toEp);
        if (affinityDelta == 0 && trustDelta == 0) {
            // 中性互动：仅刷新最近互动时间（不新建行、不发布事件，避免噪声）
            if (rel != null) {
                characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                        fromEp.id(), toEp.id(), null, null, null, null, null, now));
            }
            return;
        }
        int oldAffinity = rel == null ? 0 : nz(rel.affinity());
        int oldTrust = rel == null ? 0 : nz(rel.trust());
        String oldState = rel == null ? null : rel.relationState();
        String baseType = null;
        if (rel == null) {
            // V1.1 修 P0-3（单向塌陷）：该方向的行首次建立时，若反向行已存在，则以反向行的
            // 好感/信任/关系类型为基线。否则同一对关系会从 0 起算——既造成「一边 55、一边 0」
            // 的单边塌陷（v1.0 实测李小婉→钱串子 55→4），也让「新建行涨幅巨大」污染关系惯性口径。
            CharacterRelationView mirror = findRelation(projectId, toEp, fromEp);
            if (mirror != null) {
                oldAffinity = nz(mirror.affinity());
                oldTrust = nz(mirror.trust());
                oldState = stateOf(oldAffinity, oldTrust);
                if (mirror.relationType() != null && !mirror.relationType().isBlank()) {
                    baseType = mirror.relationType();
                }
            }
        }
        // P0-2 关系显著性整形（单一写入口收口）：饱和转信任 / 负向通道 / 小增量显著加权。
        // 调用方（对话/行动/事件/效果层）仍按原口径给 delta，整形口径只在这里生效。
        RelationShift shift = shapeShift(oldAffinity, affinityDelta, trustDelta, reason);
        affinityDelta = shift.affinity();
        trustDelta = shift.trust();
        // 好感软顶（见 affinityCeiling）：好感涨到「当前信任撑得起的高度」就不再堆，
        // 多出来的喜欢转成信任。显式大增量（翻脸/救命/效果层）是真事件，不受软顶吸收。
        if (affinityDelta > 0 && affinityDelta <= SOFT_CAP_DELTA_MAX) {
            int headroom = affinityCeiling(oldTrust) - oldAffinity;
            if (headroom <= 0) {
                trustDelta += Math.min(2, Math.max(1, affinityDelta));
                affinityDelta = 0;
            } else {
                affinityDelta = Math.min(affinityDelta, headroom);
            }
        }
        int newAffinity = clamp(oldAffinity + affinityDelta, -100, 100);
        // 信任独立钳制（既有 5 参入口传 delta/2，保持旧语义）
        int newTrust = clamp(oldTrust + trustDelta, 0, 100);
        String newState = stateOf(newAffinity, newTrust);
        if (baseType == null || baseType.isBlank()) {
            // 新关系没有既有类型可继承时，给一个可读的起点——「未知关系」既不像人话，
            // 也让关系网/记忆摘要读不出「他们到底算认识还是不认识」。具体身份（邻里/师徒/
            // 雇佣）由后续 AI 精修覆盖，这里只保证起点不是空标签。
            baseType = defaultTypeFor(reason);
        }
        Long relationId = characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                fromEp.id(), toEp.id(), baseType, newState, null, newAffinity, newTrust, now));
        // D11：数值贴顶时「有 delta 但结果没变」（好感已 100 再加 2 → 100→100）过去照样发关系事件，
        // 动态流于是刷满「好感 100→100（Δ0）」——用户读到的是一次没有任何变化的变化。
        // 判据只看「最终结果是否与原来完全一致」，不看入参 delta：钳制、整形、双向基线都可能把 delta 吃掉。
        boolean noActualChange = rel != null && newAffinity == oldAffinity && newTrust == oldTrust
                && java.util.Objects.equals(oldState, newState);
        if (noActualChange) {
            log.debug("[Learning] 关系无实际变化（不发布事件）: project={} {}→{} 停在 affinity={} trust={} state={}",
                    projectId, from, to, newAffinity, newTrust, newState);
        }
        // 事件驱动重算触发：关系跨档检测点——状态机重算后状态码变化 →
        // 异步提交判定（本方法在事务内，AI 判定在虚拟线程执行，不占本事务连接；
        // 决策模型 boolean 确认 + 程序化兜底 → 空间重算 RELATION_JUMP；零阻断）
        if (spaceDecisionPort != null && oldState != null && !oldState.equals(newState)) {
            try {
                spaceDecisionPort.onRelationJump(projectId, from, oldState, newState,
                        from + " 与 " + to + " 的关系从「" + oldState + "」变为「" + newState
                                + "」（好感 " + oldAffinity + "→" + newAffinity + "）", null);
            } catch (Exception e) {
                log.debug("[Learning] 关系跨档触发判定提交失败（跳过）: project={} : {}", projectId, e.getMessage());
            }
        }
        AgentCallContext.recordStep(projectId, "agent_learning", "learning",
                "关系好感更新：" + from + "→" + to + " delta=" + affinityDelta + "/" + trustDelta
                        + "（affinity " + oldAffinity + "→" + newAffinity
                        + " trust " + oldTrust + "→" + newTrust + " 状态=" + newState
                        + " 整形=" + shift.salience() + "）", 0);
        log.info("[Learning] 关系好感更新：project={} {}→{} delta={}/{}（affinity {}→{} 状态={} 整形={}）",
                projectId, from, to, affinityDelta, trustDelta, oldAffinity, newAffinity,
                newState, shift.salience());
        if (!noActualChange) {
            recordRelationShift(projectId, relationId, fromEp, toEp, oldState, oldAffinity, oldTrust,
                    newAffinity, newTrust, newState, affinityDelta, trustDelta, reason, shift.importance());
        }
    }

    /**
     * 群聊轮互动：一对角色双向增减好感。
     *
     * @param projectId 项目 ID
     *
     * @param refA 参与方 A ref
     *
     * @param refB 参与方 B ref
     *
     * @param delta 好感增量
     *
     * @param reason 变更原因
     */
    public void applyDialogPairDelta(Long projectId, String refA, String refB, int delta, String reason) {
        if (refA == null || refB == null || refA.equals(refB)) {
            return;
        }
        // 先按镜像基线把两个方向的行都建好（0 增量），再统一叠加 delta。
        // 否则第二次 updateRelation 会把「同一次互动」既算进镜像基线、又再加一次 delta
        // （正向 1 → 反向先继承 1 再 +1 = 2），一次群聊轮被记成两次互动。
        seedDirection(projectId, refA, refB, reason);
        seedDirection(projectId, refB, refA, reason);
        updateRelation(projectId, refA, refB, delta, reason);
        updateRelation(projectId, refB, refA, delta, reason);
    }

    /**
     * 确保某方向的关系行存在（不加减好感）：缺行时以反向行为基线建行。
     * <p>群聊双向互动的「先建两边、再加 delta」步骤；与 {@link #updateRelation} 的镜像基线
     * 语义一致，但不会把本次 delta 重复计入基线。</p>
     *
     * @param projectId 项目 ID
     *
     * @param fromRef   来源 ref
     *
     * @param toRef     目标 ref
     *
     * @param reason    本次互动的起因（新行据此给出可读的初始关系类型）
     */
    private void seedDirection(Long projectId, String fromRef, String toRef, String reason) {
        if (!relationsEnabled || projectId == null) {
            return;
        }
        String from = trimRef(fromRef);
        String to = trimRef(toRef);
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        Endpoint fromEp = resolveEndpoint(projectId, from);
        Endpoint toEp = resolveEndpoint(projectId, to);
        if (fromEp == null || toEp == null) {
            return;
        }
        if (findRelation(projectId, fromEp, toEp) != null) {
            return;
        }
        CharacterRelationView mirror = findRelation(projectId, toEp, fromEp);
        if (mirror == null) {
            // 反向行也不存在：建一行空的基线（与原口径一致——不刷新互动时间，它此刻还没互动过）。
            // 类型不能留空：留空会被端口回退成「未知关系」，而这条行正是「刚认识」的那一刻，
            // 关系网与 NPC 上下文读到的应是可读起点（后续 AI 精修会覆盖成具体身份）。
            characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                    fromEp.id(), toEp.id(), defaultTypeFor(reason), null, null, null, null, null));
            return;
        }
        int baseAffinity = nz(mirror.affinity());
        int baseTrust = nz(mirror.trust());
        String type = mirror.relationType() == null || mirror.relationType().isBlank()
                ? null : mirror.relationType();
        characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                fromEp.id(), toEp.id(), type, stateOf(baseAffinity, baseTrust), null,
                baseAffinity, baseTrust, null));
    }

    /**
     * 行动挂钩：把「行动目标名称」解析为项目内角色 ref（特殊/普通 NPC；幽灵不建模返回 null），
     * 命中且非自身时应用单向好感增量（行动方 → 目标方）。
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 行动方 ref
     *
     * @param targetName 决策 target 字段（角色名/地点名，仅角色名命中才建模）
     *
     * @param delta 按行动 type 映射的好感增量
     *
     * @param reason 变更原因
     */
    public void applyActionDelta(Long projectId, String actorRef, String targetName, int delta, String reason) {
        String targetRef = resolveTargetRef(projectId, targetName);
        if (targetRef == null || targetRef.equals(actorRef)) {
            return;
        }
        updateRelation(projectId, actorRef, targetRef, delta, reason);
    }

    /**
     * 把行动目标名称解析为项目内角色 ref（特殊/普通 NPC 名称匹配；不命中返回 null）。
     */
    public String resolveTargetRef(Long projectId, String targetName) {
        Endpoint ep = resolveEndpoint(projectId, targetName);
        return ep == null || ep.ref() == null ? null : ep.ref();
    }

    /**
     * 关系状态机（静态纯逻辑，可单测）：affinity+trust 双维度定状态。
     * <p>映射：</p>
     * <ul>
     * <li>hostile 敌对（affinity ≤ -60）；</li>
     * <li>stranger 陌生（affinity &lt; 15）；</li>
     * <li>acquaintance 相识（15 ≤ affinity ≤ 45，或高好感但信任不足）；</li>
     * <li>friend 朋友（affinity &gt; 45 且 trust ≥ 40）；</li>
     * <li>intimate 亲密（affinity &gt; 70 且 trust ≥ 60）。</li>
     * </ul>
     *
     * @param affinity 好感（-100~100）
     *
     * @param trust 信任（0~100）
     *
     * @return 关系状态键
     */
    public static String stateOf(int affinity, int trust) {
        if (affinity <= HOSTILE_MAX) {
            return "hostile";
        }
        if (affinity <= RIVAL_MAX) {
            return "rival";
        }
        if (affinity < STRANGER_MIN) {
            return "stranger";
        }
        if (affinity > INTIMATE_MIN && trust >= INTIMATE_TRUST) {
            return "intimate";
        }
        if (affinity > FRIEND_MIN && trust >= FRIEND_TRUST) {
            return "friend";
        }
        return "acquaintance";
    }

    /**
     * 新关系的起点类型（AI 精修前的可读占位）。
     *
     * <p><b>为什么不能留空</b>：{@code 未知关系} 会让关系网、记忆摘要与 NPC 上下文里出现
     * 「他和某人是未知关系」——读的人分不清是数据缺失还是关系本身如此。相遇/闲谈产生的关系，
     * 起点是「相识」，途中擦肩是「点头之交」；真正的亲属/师徒/雇佣身份由后续 AI 精修改写。</p>
     *
     * @param reason 本次变化的原因（对话/行动/事件摘要，可空）
     *
     * @return 关系类型（恒非空）
     */
    static String defaultTypeFor(String reason) {
        String r = reason == null ? "" : reason;
        if (r.contains("途中") || r.contains("偶遇") || r.contains("擦肩") || r.contains("相遇")) {
            return "点头之交";
        }
        return "相识";
    }

    /**
     * 关系状态中文标签（展示用；未知回退「未知」）。
     * <p><b>：映射表已搬进 {@code shared.util.RelationStates}</b>——npc 的关系拓扑也要这份文案，
     * 而一份七行 switch 不该撑起一条模块边。这里保留方法签名（调用点零改动），实现委托给共有词汇。</p>
     */
    public static String stateLabel(String state) {
        return com.holzyn.actor.shared.util.RelationStates.label(state);
    }

    // ==================== 私有辅助 ====================

    /** 端点解析（名称优先正式 ref，修）；：npc:{id} 不再编码类型，此处按意图 A 处理（单表仓库） */
    private Endpoint resolveEndpoint(Long projectId, String refOrName) {
        String raw = trimRef(refOrName);
        if (raw == null) {
            return null;
        }
        // ：npc:{id} 不再编码类型，此处按意图 A 处理（能否解析成 actor_profile 行）
        Long id = NpcRefs.idOf(raw);
        if (id != null) {
            CharacterProfileView profile = characterQueryPort.profileOf(id);
            // 已软删除角色不再参与动态关系：否则关系行/关系事件会把"不存在的人"继续带回世界。
            if (profile != null && profile.deleted()) {
                return null;
            }
            // 与原口径一致：引用合法但库里查不到时仍返回端点（名称为空）——历史数据里存在
            // 「关系行指向一个已被彻底删除的角色」的老行，这里保持宽容，不在入口处替它判死。
            return new Endpoint(NpcRefs.of(id), id, profile == null ? null : profile.name());
        }
        // 纯名称：按项目内角色名匹配（去空格 + 忽略大小写，与原 RelationRefs 口径一致）。
        // 未命中即「幽灵端点」——名字不是任何真实角色，不参与动态关系建模，直接返回 null。
        if (projectId == null) {
            return null;
        }
        for (CharacterRefView ref : characterQueryPort.refsOfProject(projectId)) {
            if (ref != null && ref.id() != null
                    && raw.equalsIgnoreCase(ref.name() == null ? "" : ref.name().trim())) {
                return new Endpoint(NpcRefs.of(ref.id()), ref.id(), ref.name());
            }
        }
        return null;
    }

    /** 查找项目内匹配 from→to 方向的当前关系行（由 npc 侧的 {@code CharacterQueryPort} 统一匹配口径） */
    private CharacterRelationView findRelation(Long projectId, Endpoint from, Endpoint to) {
        return characterQueryPort.relationBetween(projectId, from.id(), from.ref(), to.id(), to.ref());
    }

    /**
     * 发布「关系被人工改动」事件（kind=relation，源=manual）。
     *
     * <p><b>为什么补这一条</b>：关系拓扑工作台的实时刷新订阅的是世界事件流
     * （{@code /api/worlds/{id}/world-events/stream}，按 {@code kind=relation} 过滤），
     * 而此前只有 AI 互动引起的动态变化会发事件——手动新增/编辑/删除关系时，
     * 另一个标签页（或另一位协作者）的画布不会更新，"实时"看起来是坏的。
     * 这里把手动路径也接上同一条总线：<b>纯新增</b>，不改任何既有字段语义，
     * 且下游 {@code LearningRelationEventSubscriber}／{@code CognitiveAttentionService} 本就
     * 显式跳过 kind=relation，不会产生自触发回路。</p>
     *
     * @param projectId 项目 ID
     *
     * @param rel 关系行快照（删除路径要传「删之前」的那一份——删完再按 id 查已经没有了）
     *
     * @param action 动作：create / update / delete
     */
    public void publishManualRelationEvent(Long projectId, CharacterRelationView rel, String action) {
        if (rel == null) {
            return;
        }
        try {
            List<String> refs = new ArrayList<>();
            if (rel.fromRef() != null && !rel.fromRef().isBlank()) {
                refs.add(rel.fromRef());
            }
            if (rel.toRef() != null && !rel.toRef().isBlank()) {
                refs.add(rel.toRef());
            }
            String fromName = rel.fromName() == null || rel.fromName().isBlank() ? "未知" : rel.fromName();
            String toName = rel.toName() == null || rel.toName().isBlank() ? "未知" : rel.toName();
            String act = action == null || action.isBlank() ? "update" : action;
            String verb = switch (act) {
                case "create" -> "新增";
                case "delete" -> "删除";
                default -> "更新";
            };
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("relationId", rel.relationId());
            payload.put("action", act);
            payload.put("fromRef", rel.fromRef() == null ? fromName : rel.fromRef());
            payload.put("toRef", rel.toRef() == null ? toName : rel.toRef());
            payload.put("fromName", fromName);
            payload.put("toName", toName);
            payload.put("relationType", rel.relationType());
            payload.put("affinity", rel.affinity());
            payload.put("trust", rel.trust());
            payload.put("relationState", rel.relationState());
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId, EventSpec.builder()
                    .kind("relation")
                    .source("manual")
                    .characterRefs(refs)
                    .visibility("global")
                    .title("关系" + verb + "：" + fromName + (act.equals("create") ? " → " : " ↔ ") + toName)
                    .content("类型=" + (rel.relationType() == null ? "未填" : rel.relationType())
                            + "，好感=" + rel.affinity() + "，信任=" + rel.trust()
                            + "，状态=" + stateLabel(rel.relationState()))
                    .payloadJson(toJson(payload))
                    .sourceKey("manual:rel:" + rel.relationId() + ":" + act + ":" + System.nanoTime())
                    .build());
        } catch (Exception e) {
            log.warn("[关系CRUD] 手动关系事件发布失败: relation={} : {}", rel.relationId(), e.getMessage());
        }
    }

    /**
     * 关系变化的「对外叙述」入口：决定这一笔是立刻讲出来，还是并入同一对的合并窗口。
     *
     * <p><b>三条放行条件</b>（任一命中即落一条事件）：</p>
     * <ol>
     * <li><b>跨档</b>：关系状态码变了（陌生→相识→朋友→亲密，或反向）——这是角色自己会记住的转折；</li>
     * <li><b>要事</b>：重要度 ≥ {@link #MILESTONE_IMPORTANCE}（冲突/失信/重大冲击），不能被日常淹没；</li>
     * <li><b>攒够了</b>：同一对累计好感或信任变化达到 {@code event-min-delta}。</li>
     * </ol>
     *
     * <p>其余小幅往来只更新数值、不进时间线；合并在下一次跨档/要事/攒够时一并冲掉，
     * 所以「冲掉」时叙述的是「从哪儿到哪儿」，而不是最后一次的 ±1。</p>
     *
     * <p><b>为什么缓冲放在本服务而不是事件总线</b>：合并键是「关系行」，只有关系写入口知道
     * 这一笔属于哪一对；放在总线侧就得让总线反推业务键，那等于把领域语义塞进基础设施。</p>
     */
    private void recordRelationShift(Long projectId, Long relationId, Endpoint from, Endpoint to,
                                     String oldState, int oldAffinity, int oldTrust,
                                     int newAffinity, int newTrust, String newState,
                                     int affinityDelta, int trustDelta, String reason, int importance) {
        if (projectId == null || relationId == null) {
            return; // 无关系行=没有可合并的键（幽灵端点/建行失败），不发事件
        }
        PendingRelationShift fresh = new PendingRelationShift(relationId, from, to, oldState,
                oldAffinity, oldTrust, newAffinity, newTrust, newState,
                affinityDelta, trustDelta, importance, 1, reason);
        boolean milestone = oldState == null || !oldState.equals(newState)
                || importance >= MILESTONE_IMPORTANCE;
        java.util.concurrent.atomic.AtomicReference<PendingRelationShift> flushed =
                new java.util.concurrent.atomic.AtomicReference<>();
        // compute 保证「同一键」的读改写原子性；published 在锁外发布，避免事件总线 IO 占住桶锁
        pendingRelationShifts.compute(projectId + ":" + relationId, (key, prev) -> {
            PendingRelationShift merged = prev == null ? fresh : prev.mergedWith(fresh);
            if (milestone || Math.abs(merged.affinityDelta()) >= eventMinDelta
                    || Math.abs(merged.trustDelta()) >= eventMinDelta) {
                flushed.set(merged);
                return null;
            }
            return merged;
        });
        PendingRelationShift out = flushed.get();
        if (out != null) {
            publishRelationEvent(projectId, out);
        }
    }

    /**
     * 合并中的关系变化：首次之前与最近之后的数值 + 期间累计增量 + 往来次数 + 最近起因。
     *
     * <p>{@code affinityDelta} 是<b>累计</b>增量（不是最后一次那一笔），所以叙述读起来是
     * 「从 60 到 74（累计 +14，6 次往来）」——这正是时间线该有的一句话。</p>
     */
    private record PendingRelationShift(long relationId, Endpoint from, Endpoint to, String oldState,
                                        int oldAffinity, int oldTrust, int newAffinity, int newTrust,
                                        String newState, int affinityDelta, int trustDelta,
                                        int importance, int count, String reason) {

        /** 并入后一笔：起点保持最早、终点取最新、增量相乘累加、次数加一。 */
        PendingRelationShift mergedWith(PendingRelationShift next) {
            return new PendingRelationShift(relationId, from, to, oldState,
                    oldAffinity, oldTrust, next.newAffinity, next.newTrust, next.newState,
                    affinityDelta + next.affinityDelta, trustDelta + next.trustDelta,
                    Math.max(importance, next.importance), count + 1, next.reason);
        }

        /** 事件标题：按「这一笔是什么性质的转折」写成一句人话。 */
        String title() {
            String a = displayName(from);
            String b = displayName(to);
            if (oldState == null) {
                return a + " 结识了 " + b;
            }
            if (!oldState.equals(newState)) {
                return a + " 与 " + b + " 由" + stateLabel(oldState) + "转为" + stateLabel(newState);
            }
            if (importance >= MILESTONE_IMPORTANCE) {
                return affinityDelta < 0 ? a + " 与 " + b + " 起了龃龉" : a + " 与 " + b + " 交情更近了一层";
            }
            if (affinityDelta < 0) {
                return a + " 与 " + b + " 日渐生分";
            }
            return affinityDelta > 0 ? a + " 与 " + b + " 往来渐密" : a + " 与 " + b + " 越发信得过彼此";
        }

        /** 事件正文：数值从哪儿到哪儿 + 累计幅度 + 往来次数 + 最近起因。 */
        String content() {
            StringBuilder sb = new StringBuilder();
            if (oldState != null && !oldState.equals(newState)) {
                sb.append("关系由「").append(stateLabel(oldState)).append("」变为「")
                        .append(stateLabel(newState)).append("」；");
            }
            sb.append("好感 ").append(oldAffinity).append("→").append(newAffinity)
                    .append("（累计 Δ").append(affinityDelta);
            if (count > 1) {
                sb.append("，").append(count).append(" 次往来");
            }
            sb.append("），信任 ").append(oldTrust).append("→").append(newTrust)
                    .append("，状态=").append(stateLabel(newState));
            if (reason != null && !reason.isBlank()) {
                sb.append("；起因：").append(reason.trim());
            }
            return sb.toString();
        }
    }

    /**
     * 发布关系变迁事件（kind=relation，源=learning；source_key 唯一防幂等折叠）。
     *
     * <p><b>为什么把写入后的数值当参数传进来</b>：关系行现在由 npc 侧端口写入，返回的是主键；
     * 本方法要写事件正文（好感/信任/状态的「变后值」），这些值正是调用方刚算出来的。
     * 再按 id 回读一次既是多余的往返，也会把「事件正文」与「库里的当前值」绑成两件事
     * （并发下可能读到别人刚写的值）。</p>
     */
    private void publishRelationEvent(Long projectId, PendingRelationShift shift) {
        try {
            List<String> refs = new ArrayList<>();
            if (shift.from().ref() != null) {
                refs.add(shift.from().ref());
            }
            if (shift.to().ref() != null) {
                refs.add(shift.to().ref());
            }
            if (refs.isEmpty()) {
                return; // 两端均为幽灵（无正式角色），不发布参与事件
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("relationId", shift.relationId());
            payload.put("fromRef", shift.from().ref() == null ? shift.from().name() : shift.from().ref());
            payload.put("toRef", shift.to().ref() == null ? shift.to().name() : shift.to().ref());
            payload.put("fromName", shift.from().name());
            payload.put("toName", shift.to().name());
            payload.put("delta", shift.affinityDelta());
            payload.put("affinity", shift.newAffinity());
            payload.put("trust", shift.newTrust());
            payload.put("relationState", shift.newState());
            payload.put("fromState", shift.oldState());
            payload.put("count", shift.count());
            payload.put("reason", shift.reason() == null ? "" : shift.reason());
            // 重要度随触发源分化（P0-2）：此前恒为 3 → kind=relation 事件 importance 方差为零，
            // 记忆沉淀与叙事熵统计都拿不到「哪次关系变化才要紧」的信号。
            payload.put("importance", shift.importance());
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId, EventSpec.builder()
                    .kind("relation")
                    .source("learning")
                    .characterRefs(refs)
                    .visibility("global")
                    .importance(shift.importance())
                    .title(shift.title())
                    .content(shift.content())
                    .payloadJson(toJson(payload))
                    .sourceKey("learning:rel:" + shift.relationId() + ":" + System.nanoTime())
                    .build());
        } catch (Exception e) {
            log.warn("[Learning] 关系变迁事件发布失败: relation={} : {}", shift.relationId(), e.getMessage());
        }
    }

    /** 端点显示名（名称快照优先，null 回退「未知」） */
    private static String displayName(Endpoint e) {
        return e.name() == null || e.name().isBlank() ? "未知" : e.name();
    }

    /** 引用去空白（null/空白返回 null） */
    private static String trimRef(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    /** 数值钳制到 [min, max] */
    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** 可空数值取非空（{@code null} → 0；关系行的两列在存量数据里确实可能是空） */
    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    /** payload → JSON（失败返回空对象串，不阻断） */
    private static String toJson(Map<String, Object> payload) {
        try {
            return MAPPER.writeValueAsString(payload);
        } catch (Exception e) {
            return "{}";
        }
    }

    /**
     * 端点轻量封装（本服务内部用）。
     *
     * <p><b>为什么 id 是原始类型</b>：解析阶段就已经把「幽灵端点」（名称不是任何真实角色）
     * 判掉并返回 {@code null}，所以能走到这里的端点一定有 id——用原始类型把这条不变量写进类型里。</p>
     */
    private record Endpoint(String ref, long id, String name) {
    }
}
