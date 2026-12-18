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

package com.holzyn.actor.domain.npc.physio;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.dto.agent.SpaceCandidateView;
import com.holzyn.actor.shared.kernel.SimClock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 生理需求→行动决策耦合服务。
 * <p><b>定位</b>：把 {@code actor_state} 需求衰减转化为<b>实际行动</b>——这是 P1/P2 两轮
 * 长跑共证的头号真实性缺陷（核心角色 3 游戏小时无进食/如厕/清洗，行动全为氛围轻行动）的根治。
 * 普通 NPC 程序化路径（{@code NpcStateService.probabilisticAction}）已有需求满足机制且实测健康，
 * 本服务把<b>同一套生理约束</b>接入核心角色 AI 决策路径与普通 NPC 空间候选路径：</p>
 * <ul>
 * <li><b>低值区</b>（hunger&lt;45 / thirst&lt;45 / bladder&lt;35 / hygiene&lt;50）→ 生理行动
 * <b>候选注入</b>决策候选池（{@link SpaceDecisionCandidates.SpaceCandidate}，带「（倾向 x%）」
 * 情境权重，x=需求缺口比例），由既有空间候选选择链路（决策模型 space_decision choice）选择；
 * 进食候选仅<b>三餐窗口</b>内注入（饮水/如厕/清洗不受窗口限制）；</li>
 * <li><b>危险区</b>（hunger&lt;20 / thirst&lt;20 / bladder&lt;15 / hygiene&lt;25）→ <b>程序化强制</b>
 * （0 AI）：任何决策触发源（周期/打断/兜底）都在 AI 之前命中本检查，直接产出生理行动；
 * 核心角色另经 {@code StimulusType.PHYSIOLOGICAL_URGE} 实时打断通道「放下手头事」；</li>
 * <li><b>配比分层</b>：生理候选命中时，候选池通用「歇一歇/找人说说话」轻行动被抑制
 * （「继续当前」恒在）——饿了的人不会先放空（次对接文档 §6.1 轻/实质行动配比控制）。</li>
 * </ul>
 * <p><b>设计依据（联网调研）</b>：马斯洛需求层次作为 LLM 智能体动机驱动
 * （AgentSociety, arXiv 2502.08691）／驱力行为模型：需求衰减→驱力→适应性决策
 * （Drive-Based Behavior Modeling, SBGames）／Sims 动机系统（需求衰减 + 自主满足，
 * 动机层次「先处理低层需求」）／NEEDSIM（需求优先于日程调度——本服务危险区强制即此语义）。
 * 行动文本与 {@code NpcStateService.onNpcAction} 关键词恢复表对齐（用餐/饮水/如厕/洗漱），
 * 满足需求后状态自然回升、离开低值/危险区，形成「衰减→行动→恢复」闭环。</p>
 * <p><b>架构纪律</b>：纯程序化 0 AI（无 决策模型/chat 调用）→ 无 {@code @Transactional} 约束；
 * 不持有领域权威（需求值权威=actor_state，配置权威=NpcStateProperties.Physio）；读状态经
 * {@code NpcStateService.stateFor} 门面、地点经 {@code NpcStateService.locationNames}（同一
 * 匹配口径）；静态纯函数可单测。</p>
 */
@Slf4j
@Service
@lombok.RequiredArgsConstructor
public class PhysioNeedService {

    /**
     * 生活物资读面（{@code ItemCarryText.bestFoodOf/bestDrinkOf} 与
     * {@code ProvisionKit.isMarketLike} 收成一条契约）。
     *
     * <p><b>为什么是构造器注入而不是字段注入</b>：本类的字段注入是历史包袱（AGENTS §8.1.2 允许
     * 「改构造器会打断存量测试」的场景），但 R03 冻结库只减不增——新增一个 {@code @Autowired} 字段
     * 会凭空多一条违规。本类构造点只有 1 处（单测），所以按 §8.1.2 的判定顺序选「改构造器」。</p>
     */
    private final com.holzyn.actor.shared.port.project.ProvisionQueryPort provisionQueryPort;

    /**
 * 确定性随机源（施工图 §4.6 / P150）。
     *
     * <p>构造器注入：本类构造点只有 1 处（单测），与 {@link #provisionQueryPort} 同口径——
     * 加 {@code @Autowired} 字段会多一条 R03 违规，而冻结库只减不增。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /** 确定性随机的模块标识。 */
    private static final String RANDOM_MODULE = "npc";

    /** 需求键→行动类型（与 onNpcAction 恢复关键词映射对齐：eat/drink/toilet/wash）。 */
    private static final String[] NEEDS = {"饥饿", "口渴", "膀胱", "清洁"};

    /** 状态模块配置（physio 块参数真源；null=未装配[单测]跳过） */
    @Autowired(required = false)
    private NpcStateProperties stateProperties;

    /** 状态门面（需求值读取；null=未装配跳过） */
    @Autowired(required = false)
    private NpcStateService npcStateService;

    /**
     * 世界时钟（游戏时刻/小时读取；null=未装配跳过）。
     *
     * <p><b>：类型改为 {@code SimClock}（P07）</b>——{@code npc -> world} 归零。
     * 唯一的读点 {@link #hourOfDay} 本来就包在 {@code try/catch} 里按「未知」降级，
     * 因此「读不到返回 null」与「读不到抛异常」在这条链路上等价。字段名沿用 legacy（R03 记账口径）。</p>
     */
    @Autowired(required = false)
    private SimClock worldClockService;

    /**
     * 物品端口（M×I 对接：饿了先看背包里有没有吃的）。
     *
     * <p>字段注入保持既有构造器不变（AGENTS §8.1.2）；{@code item.enabled=false} 时端口
     * 不装配 → 文本与 I 线之前完全一致（「前往某处用餐」）。</p>
     */
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.item.InventoryPort inventoryPort;

    /**
 * 本类唯一的随机源入口：按 {@code (聚合, 游戏秒, 用途)} 派生确定性随机流。
     *
     * <p>游戏秒取不到时回落 0（纪元起点）而不是真实时间：让「时钟读不到」暴露成「每次都同一格」，
     * 而不是伪装成正常的多变。</p>
     *
     * @param purpose 用途（{@code npc.physio.danger} / {@code npc.physio.low}）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 随机流
     */
    private Random randomStream(String purpose, Long projectId, Long characterId) {
        return deterministicRandom.randomOf(RANDOM_MODULE,
                "project:" + projectId + ":npc:" + characterId, gameSecondOf(projectId), purpose);
    }

    /**
     * 当前游戏秒（秒级；读不到按 0）。
     *
     * <p>与 {@link #hourOfDay} 同一条降级口径（读不到不阻断），但返回秒而不是小时：
     * 随机派生需要「同一小时内的不同时刻得到不同抽样」的粒度，只给小时会让整点内的所有
     * 目标地点选择退化成同一个。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 游戏秒（≥ 0；时钟未装配/读取失败返回 0）
     */
    private long gameSecondOf(Long projectId) {
        if (worldClockService == null || projectId == null) {
            return 0L;
        }
        try {
            return worldClockService.gameSecond(projectId);
        } catch (RuntimeException e) {
            log.debug("[生理需求] 游戏秒读取失败（按 0）: {}", e.getMessage());
            return 0L;
        }
    }

    /**
     * 危险需求（最紧急者）。
     *
     * @param need 需求键（饥饿/口渴/膀胱/清洁）
     *
     * @param actionType 行动类型（eat/drink/toilet/wash）
     *
     * @param value 当前需求值
     */
    public record DangerNeed(String need, String actionType, int value) {
    }

    /**
     * 危险需求判定（纯静态）：任一需求低于危险阈值 → 返回<b>值最低</b>的危险需求；
     * 无危险返回 null。
     *
     * @param st 状态行（只读取值）
     *
     * @param p physio 配置块（null/未启用 → 恒 null）
     *
     * @return 最紧急危险需求（null=无）
     */
    public static DangerNeed dangerNeedOf(ActorNpcState st, NpcStateProperties.Physio p) {
        if (st == null || p == null || !p.isEnabled()) {
            return null;
        }
        DangerNeed best = null;
        for (String need : NEEDS) {
            int v = valueOf(st, need);
            if (v < dangerThreshold(p, need) && (best == null || v < best.value())) {
                best = new DangerNeed(need, actionTypeOf(need), v);
            }
        }
        return best;
    }

    /**
     * 低值区生理候选组装（纯静态）：需求低于低值阈值 → 生理行动候选
     * （带 target 地点 + 「（倾向 x%）」权重，x=需求缺口/阈值比例）。
     * <p>进食候选仅三餐窗口内注入（hourOfDay=null 时间未知时宽松放行，零阻断）；
     * 饮水/如厕/清洗不受窗口限制。</p>
     *
     * @param st 状态行（只读取值）
     *
     * @param p physio 配置块（null/未启用 → 空表）
     *
     * @param hourOfDay 当天小时（0-23；null=时间未知宽松放行）
     *
     * @param locations 世界观地点名列表（可空=无地点匹配，候选无 target）
     *
     * @param rng 随机源（地点选取；可测）
     *
     * @return 生理候选表（键 physio0…；可空）
     */
    public static List<SpaceCandidateView> lowCandidates(
            ActorNpcState st, NpcStateProperties.Physio p, Integer hourOfDay,
            List<String> locations, Random rng) {
        return lowCandidates(st, p, hourOfDay, locations, rng, null, null);
    }

    /**
     * 低值区生理候选（带「就地吃/喝背包里那件」的文本覆盖）。
     *
     * <p><b>为什么需要覆盖文本</b>：默认文本是「前往某处用餐」——它只表达「去吃饭」，
     * 世界并不知道他吃的是什么，于是背包里的面包永远不会少（{@code NpcStateService}
     * 看见「用餐」两字就把饥饿补回去）。传进来「吃随身的干粮充饥」之后，
     * 裁决层的 {@code R-REST-01} 才能把行动文本里点名的那件东西真的扣掉。</p>
     *
     * @param foodText  饥饿候选的行动文本覆盖（null=用默认「前往…用餐」）
     *
     * @param drinkText 口渴候选的行动文本覆盖（null=用默认「前往…饮水」）
     *
     * @return 生理候选表（键 physio0…；可空）
     */
    public static List<SpaceCandidateView> lowCandidates(
            ActorNpcState st, NpcStateProperties.Physio p, Integer hourOfDay,
            List<String> locations, Random rng, String foodText, String drinkText) {
        if (st == null || p == null || !p.isEnabled()) {
            return List.of();
        }
        List<SpaceCandidateView> out = new ArrayList<>();
        int idx = 0;
        if (valueOf(st, "饥饿") < p.getLowHunger() && isMealHour(hourOfDay, p)) {
            out.add(buildCandidate("physio" + idx++, "饥饿", p.getLowHunger(), st, locations, rng, foodText));
        }
        if (valueOf(st, "口渴") < p.getLowThirst()) {
            out.add(buildCandidate("physio" + idx++, "口渴", p.getLowThirst(), st, locations, rng, drinkText));
        }
        if (valueOf(st, "膀胱") < p.getLowBladder()) {
            out.add(buildCandidate("physio" + idx++, "膀胱", p.getLowBladder(), st, locations, rng, null));
        }
        if (valueOf(st, "清洁") < p.getLowHygiene()) {
            out.add(buildCandidate("physio" + idx++, "清洁", p.getLowHygiene(), st, locations, rng, null));
        }
        return out;
    }

    /**
     * 是否有低值区需求（纯静态）：配比分层用——生理候选命中则抑制通用轻行动。
     *
     * @param st 状态行（只读取值）
     *
     * @param p physio 配置块
     *
     * @param hourOfDay 当天小时（null=宽松按窗口内）
     *
     * @return true=存在任一低值需求（含窗口门控后的进食）
     */
    public static boolean hasLowNeed(ActorNpcState st, NpcStateProperties.Physio p, Integer hourOfDay) {
        if (st == null || p == null || !p.isEnabled()) {
            return false;
        }
        return (valueOf(st, "饥饿") < p.getLowHunger() && isMealHour(hourOfDay, p))
                || valueOf(st, "口渴") < p.getLowThirst()
                || valueOf(st, "膀胱") < p.getLowBladder()
                || valueOf(st, "清洁") < p.getLowHygiene();
    }

    /**
     * 是否三餐窗口内（纯静态）：仅约束进食；hourOfDay=null 时间未知时宽松放行（零阻断）。
     *
     * @param hourOfDay 当天小时（0-23；null=宽松放行）
     *
     * @param p physio 配置块（null=宽松放行）
     *
     * @return true=窗口内（或无窗口配置/时间未知）
     */
    public static boolean isMealHour(Integer hourOfDay, NpcStateProperties.Physio p) {
        if (hourOfDay == null || p == null || p.getMealWindows() == null || p.getMealWindows().isEmpty()) {
            return true;
        }
        for (NpcStateProperties.Physio.MealWindow w : p.getMealWindows()) {
            if (w != null && w.contains(hourOfDay)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 危险区强制候选（核心角色）：任一需求低于危险阈值 → 产出一个「必须马上处理」的候选。
     *
     * <p><b>为什么返回候选而不是决策 Map</b>：决策 Map 是<b>决策层（agent）</b>的内部规范形状
     * （新键+旧键双写、与 ReAct 解析同构）。npc 侧只该回答「他现在非做不可的是什么事、去哪里」，
     * 把它翻成决策 Map 是选择方的职责—— 之前这里直接调 growth 的
     * {@code SpaceChoiceMapper}，代价是一条 {@code npc -> growth} 边。</p>
     *
     * <p><b>0 AI</b>：纯计算，任何决策触发源（周期/打断/程序化兜底）都先于 AI 检查——
     * 快饿死的人不会因决策系统失效而继续发呆。</p>
     *
     * @param projectId 项目 ID
     *
     * @param ch 角色实体
     *
     * @return 危险候选（0 或 1 项；空=无危险需求）
     */
    public List<SpaceCandidateView> dangerCandidates(Long projectId, ActorCharacter ch) {
        if (ch == null || projectId == null) {
            return List.of();
        }
        try {
            ActorNpcState st = stateOf(projectId, ch);
            // 健康告急：与「快饿死」同级，且优先级更高（保命先于吃饭）。
            // 旧实现只在程序化兜底里给了一句 treat 倾向，AI 决策链完全不看健康——
            // 实跑里健康 0~28 的角色照样巡渠、跑外勤，「急需就医」在面板上只是一行文案。
            Integer health = st == null ? null : st.getHealth();
            double alert = stateProperties == null ? 25.0
                    : stateProperties.getUrgency().getHealthAlert();
            if (health != null && health < alert) {
                List<String> locations = npcStateService == null ? List.of()
                        : npcStateService.locationNames(projectId);
                String treatTarget = NpcStateService.pickTarget(locations, "treat",
                        randomStream("npc.physio.danger", projectId, ch.getId()));
                String text = treatTarget == null ? "身子撑不住了，先躺下歇着"
                        : "去" + treatTarget + "诊治";
                return List.of(new SpaceCandidateView("physio_danger", text, text,
                        treatTarget, null, 1.0, false));
            }
            DangerNeed d = dangerNeedOf(st, physio());
            if (d == null) {
                return List.of();
            }
            List<String> locations = npcStateService == null ? List.of()
                    : npcStateService.locationNames(projectId);
            String target = NpcStateService.pickTarget(locations, d.actionType(),
                    randomStream("npc.physio.danger", projectId, ch.getId()));
            String actionText = actionTextOf(d.need(), target);
            // M×I 对接：危险区就地吃背包里那件（有的话），不写「前往…用餐」——
            // 饿到危险线的人不会先走半个镇子，而且「就地吃」才能让那件东西真的少掉。
            String bag = bagTextOf(projectId, ch, d.need());
            if (bag != null) {
                actionText = bag;
                target = null;
            }
            return List.of(new SpaceCandidateView("physio_danger", actionText, actionText,
                    target, null, 1.0, false));
        } catch (Exception e) {
            log.warn("[生理需求] 危险区强制候选组装失败（回退原决策链）: char={} : {}", ch.getId(), e.getMessage());
            return List.of();
        }
    }

    /**
     * 危险区是否需要强制干预（0/1 候选的便捷判定）。
     *
     * @param projectId 项目 ID
     *
     * @param ch 角色实体
     *
     * @return true=存在危险需求
     */
    public boolean hasDangerNeed(Long projectId, ActorCharacter ch) {
        return !dangerCandidates(projectId, ch).isEmpty();
    }

    /**
     * 低值区生理候选（实例）：取状态行/时刻/地点后委托静态 {@link #lowCandidates}。
     * 供核心角色与普通 NPC 的空间候选路径注入（{@code SpaceDecisionCandidates.candidatesFrom}
     * 3 参重载 extra 列表）。
     *
     * @param projectId 项目 ID
     *
     * @param ch 角色实体
     *
     * @return 生理候选表（可空=无低值需求/未装配）
     */
    public List<SpaceCandidateView> injectableCandidates(Long projectId, ActorCharacter ch) {
        if (ch == null || projectId == null) {
            return List.of();
        }
        try {
            ActorNpcState st = stateOf(projectId, ch);
            List<String> locations = npcStateService == null ? List.of()
                    : npcStateService.locationNames(projectId);
            return lowCandidates(st, physio(), hourOfDay(projectId), locations,
                    randomStream("npc.physio.low", projectId, ch.getId()),
                    bagTextOf(projectId, ch, "饥饿"), bagTextOf(projectId, ch, "口渴"));
        } catch (Exception e) {
            log.warn("[生理需求] 低值候选组装失败（跳过注入）: char={} : {}", ch.getId(), e.getMessage());
            return List.of();
        }
    }

    /**
     * 轻行动抑制判定（实例）：低值区需求存在且 {@code light-action-suppress-enabled} 开 →
     * 候选池通用「歇一歇/找人说说话」不再注入（配比分层）。
     *
     * @param projectId 项目 ID
     *
     * @param ch 角色实体
     *
     * @return true=抑制通用轻行动
     */
    public boolean suppressLight(Long projectId, ActorCharacter ch) {
        NpcStateProperties.Physio p = physio();
        if (ch == null || projectId == null || p == null || !p.isLightActionSuppressEnabled()) {
            return false;
        }
        try {
            return hasLowNeed(stateOf(projectId, ch), p, hourOfDay(projectId));
        } catch (Exception e) {
            log.warn("[生理需求] 轻行动抑制判定失败（不抑制）: char={} : {}", ch.getId(), e.getMessage());
            return false;
        }
    }

    /**
     * 危险区打断刺激文本（实例）：感知 tick 检测到危险需求 → 供
     * {@code RealTimeDecisionService.onStimulus(PHYSIOLOGICAL_URGE)} 使用；
     * 无危险返回 null（不触发）。
     *
     * @param st 状态行
     *
     * @return 刺激文本（null=无危险）
     */
    public String dangerStimulusText(ActorNpcState st) {
        DangerNeed d = dangerNeedOf(st, physio());
        return dangerStimulusTextOf(d);
    }

    /**
     * 危险需求 → 打断刺激文本（纯静态；null=无危险）。
     *
     * @param d 危险需求（null → null）
     *
     * @return 刺激文本（null=无危险）
     */
    public static String dangerStimulusTextOf(DangerNeed d) {
        if (d == null) {
            return null;
        }
        return switch (d.need()) {
            case "饥饿" -> "饿得发慌了，必须马上找东西吃";
            case "口渴" -> "渴得嗓子冒烟，必须马上找水喝";
            case "膀胱" -> "尿意涨到极限，必须马上找地方如厕";
            case "清洁" -> "浑身难受，必须马上找地方清洗";
            default -> "身体不适到了极限，必须马上处理";
        };
    }

    // ==================== 私有辅助（纯函数） ====================

    /**
     * 「就地吃/喝背包里那件」的行动文本（M×I 对接）。
     *
     * <p>挑法与 {@code InventoryService} 扣减口径一致：先吃快坏的（成色最差）。
     * 文本里必须出现那件东西的名字——裁决层 {@code R-REST-01} 正是靠「文本点名」来决定
     * 扣哪一件，文本和实物对不上就会出现「说了吃面包、扣了麦子」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param ch        角色
     *
     * @param need      需求键（饥饿/口渴）
     *
     * @return 行动文本；没有可吃/可喝的、或物品域未装配返回 null（走默认文本）
     */
    private String bagTextOf(Long projectId, ActorCharacter ch, String need) {
        if (!com.holzyn.actor.shared.util.ItemAvailability.inventoryPresent(inventoryPort)
                || projectId == null || ch == null || ch.getId() == null) {
            return null;
        }
        if (!"饥饿".equals(need) && !"口渴".equals(need)) {
            return null;
        }
        try {
            List<com.holzyn.actor.shared.dto.item.ItemView> items =
                    inventoryPort.list(projectId, NpcRefs.of(ch.getId()));
            if ("饥饿".equals(need)) {
                com.holzyn.actor.shared.dto.item.ItemView food = provisionQueryPort.bestFoodOf(items);
                return food == null ? null : "吃随身的" + food.name() + "充饥";
            }
            com.holzyn.actor.shared.dto.item.ItemView drink = provisionQueryPort.bestDrinkOf(items);
            return drink == null ? null : "喝随身的" + drink.name() + "解渴";
        } catch (RuntimeException e) {
            log.debug("[生理需求] 读取背包失败（按无食物处理）: char={} : {}", ch.getId(), e.getMessage());
            return null;
        }
    }

    /** 状态行读取（经状态模块门面；null=未装配返回 null）。 */
    private ActorNpcState stateOf(Long projectId, ActorCharacter ch) {        if (npcStateService == null || ch == null) {
            return null;
        }
        return npcStateService.stateFor(projectId, NpcRefs.of(ch.getId()));
    }

    /** physio 配置块（null=未装配/未启用时各静态函数自行处理）。 */
    private NpcStateProperties.Physio physio() {
        return stateProperties == null ? null : stateProperties.getPhysio();
    }

    /** 引擎推进位置的当天小时（null=不可读）。 */
    private Integer hourOfDay(Long projectId) {
        if (worldClockService == null || projectId == null) {
            return null;
        }
        try {
            Long h = worldClockService.gameHour(projectId);
            return h == null ? null : (int) (h % 24L);
        } catch (Exception e) {
            log.debug("[生理需求] 游戏时刻读取失败（按未知）: {}", e.getMessage());
            return null;
        }
    }

    /** 需求值读取（null 回退默认值；与 NpcStateService.val 同口径）。 */
    private static int valueOf(ActorNpcState st, String need) {
        Integer v = switch (need) {
            case "饥饿" -> st.getHunger();
            case "口渴" -> st.getThirst();
            case "膀胱" -> st.getBladder();
            case "清洁" -> st.getHygiene();
            default -> null;
        };
        int dflt = switch (need) {
            case "膀胱" -> 50;
            case "清洁" -> 90;
            default -> 70;
        };
        return v == null ? dflt : v;
    }

    /** 危险阈值（按需求键）。 */
    private static double dangerThreshold(NpcStateProperties.Physio p, String need) {
        return switch (need) {
            case "饥饿" -> p.getDangerHunger();
            case "口渴" -> p.getDangerThirst();
            case "膀胱" -> p.getDangerBladder();
            case "清洁" -> p.getDangerHygiene();
            default -> 0;
        };
    }

    /**
     * 需求键 → 行动类型（公开：与 onNpcAction 恢复关键词映射对齐，供测试与消费方复用）。
     */
    public static String actionTypeOf(String need) {
        return switch (need) {
            case "饥饿" -> "eat";
            case "口渴" -> "drink";
            case "膀胱" -> "toilet";
            case "清洁" -> "wash";
            default -> "custom";
        };
    }

    /**
     * 需求键 + 目标地点 → 行动文本（公开：普通 NPC 概率化路径复用同一文本口径；
     * 含 onNpcAction 恢复关键词：用餐/饮水/如厕/洗漱/充饥）。
     */
    public static String actionTextOf(String need, String target) {
        // 目标若是「有买卖的地方」（店铺或聚落），说法要落在「买」上：集市上没有现成的饭，
        // 只有柜台上的货。文本里没有「买」字，裁决器就不会走 TRADE，人到了集市也只是站着。
        //：地名词汇改读 shared.util.PlaceKinds（与 item 的铺货判定同一份实现）
        boolean shop = target != null
                && com.holzyn.actor.shared.util.PlaceKinds.isMarketLike(target);
        return switch (need) {
            case "饥饿" -> target == null ? "觅食充饥"
                    : (shop ? "前往" + target + "买些吃食" : "前往" + target + "用餐");
            case "口渴" -> target == null ? "寻水饮用"
                    : (shop ? "前往" + target + "买水喝" : "前往" + target + "饮水");
            case "膀胱" -> target == null ? "寻找如厕之处" : "前往" + target + "如厕";
            case "清洁" -> target == null ? "寻水洗漱" : "前往" + target + "洗漱";
            default -> "忙于日常事务";
        };
    }

    /** 单个生理候选组装（权重=需求缺口/阈值比例，钳制 0~1，作「（倾向 x%）」情境信息）。 */
    private static SpaceCandidateView buildCandidate(
            String key, String need, double threshold, ActorNpcState st,
            List<String> locations, Random rng, String overrideText) {
        int value = valueOf(st, need);
        String target = NpcStateService.pickTarget(locations, actionTypeOf(need), rng);
        boolean fromBag = overrideText != null && !overrideText.isBlank();
        String actionText = fromBag ? overrideText : actionTextOf(need, target);
        if (fromBag) {
            // 就地吃/喝：不用挪窝，目标地点留空（否则决策会把「吃背包里的干粮」当成一次出行）
            target = null;
        }
        double gap = threshold <= 0 ? 0 : Math.max(0, Math.min(1, (threshold - value) / threshold));
        long pct = Math.round(gap * 100);
        String question = actionText + "（倾向 " + pct + "%）";
        return new SpaceCandidateView(key, actionText, question, target, null, gap, false);
    }
}
