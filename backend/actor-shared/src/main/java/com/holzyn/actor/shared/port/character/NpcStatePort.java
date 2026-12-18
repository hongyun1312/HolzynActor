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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateView;
import com.holzyn.actor.shared.dto.character.PhysioDimsView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 角色状态契约（P02）。
 *
 * <p><b>为什么读和写放同一个端口</b>：四条方法全部落在同一张表 {@code actor_npc_state}，
 * 且都要求「单一写入口」（§8.1.4）。把写拆成 {@code NpcStateCommandPort} 只是让 world 多注入一个
 * bean、让 npc 多一个适配器类，而「谁可以改这行」这个问题并不会因此变清楚——表的所有权是按表划分的，
 * 不是按读写划分的。</p>
 *
 * <p><b>为什么方法名不带 {@code Npc}</b>：端口已经叫 {@code NpcStatePort}，
 * 里面的方法再带一次 {@code npc} 就是「NpcStatePort.npcStateOf」，读起来像两份真值。</p>
 *
 * <p><b>为什么紧急度是「增量」而不是「设值」</b>：调用方是世界侧的效果结算（挨了一下 → 惊动），
 * 它只知道「这次加多少」，不知道也不该知道当前绝对值。设值语义会让两个并发效果互相覆盖。</p>
 *
 * <p><b>为什么宏观生计不叫 {@code applyMacroLivelihoodAdjust}</b>：
 * {@code macro} 是世界侧的心智模型（宏观轮），对 npc 而言这件事只是「一批人的生计被物价冲了一下」。
 * 名字按提供方的语义取，调用方在自己的注释里说清「这是宏观轮触发的」即可。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；world 对 actor_npc_state 的读写收口面")
public interface NpcStatePort {

    /**
     * 角色当前生理/情绪状态。
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 角色引用（{@code npc:{id}}）
     *
     * @return 状态摘要；无状态行（或参数非法）返回 {@code null}
     */
    NpcStateView stateOf(long projectId, String actorRef);

    /**
     * 紧急度增量（0~100 截断）。
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 角色引用
     *
     * @param delta 增量（可为负）
     *
     * @param reason 触发原因（写进状态行的 {@code urgency_text}）
     *
     * @return 实际生效的增量（被上下限截断后；无状态行返回 0）
     */
    int applyUrgencyDelta(long projectId, String actorRef, int delta, String reason);

    /**
     * 生计冲击：按物价系数批量调整项目内普通 NPC 的紧急度。
     *
     * <p>作用于「普通型 NPC」全集，不是单点——这是宏观轮与微观状态之间唯一的批量通道。</p>
     *
     * @param projectId 项目 ID
     *
     * @param priceFactor 物价系数（{@code <=0} 视为无冲击，直接返回）
     */
    void applyLivelihoodShock(long projectId, double priceFactor);

    /**
     * 只刷「最近行动」文本，不动 {@code activity_state}。
     *
     * <p><b>为什么不复用 {@link #applyUrgencyDelta}</b>：那个会改紧急度并写原因，
     * 这里只是给状态机留一句「他刚做了什么」给人看（世界日志/角色卡），
     * 两者对同一行的写入意图完全不同，合并会让「看一眼为什么被记了一笔」失去区分度。</p>
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 角色引用
     *
     * @param lastAction 最近行动文本
     */
    void markLastAction(long projectId, String actorRef, String lastAction);

    /**
 * 世界事件触发的 AI 情绪评估（入边批次补；{@code dialogue} 的会话事件挂钩）。
     *
     * <p><b>为什么「重要度够不够」的门控在提供方而不是调用方</b>：调用方只知道「这条事件对世界
     * 有多重要」（{@code importance} 是它的事实），而「值不值得为它花一次 AI 调用」是状态模块的
     * 策略（阈值 {@code emotion.eval-event-importance}）。把阈值读到对话侧，配置一改就要改两个模块；
     * 放进来则与既有的冷却门控、人群场景人数门控待在同一个地方——
     * {@code NpcStateService#evaluateEmotion} 内部本来就已经是「门控 → 调用 → 写回」的三段式。</p>
     *
     * <p><b>为什么返回 void 且是异步</b>：实现内部把工作丢给虚拟线程（§8.1.1 禁 {@code @Transactional}
     * 跨 AI 时长），调用方不该也不能等待结果。评估失败只记日志，不向调用方抛异常——
     * 世界事件的主链路（落库 + 回应）不能因为一次情绪评估而回滚。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param npcType 角色类型（{@code special}/{@code common}）
     *
     * @param contextKind 情境类型（如「世界事件」「近期对话」「行动执行」）
     *
     * @param contextText 情境文本（可空）
     *
     * @param gameSecond 游戏时刻（秒；{@code null}=回退世界时钟当前值）
     *
     * @param importance 事件重要度（1~5；低于阈值直接跳过，不产生 AI 调用）
     */
    void evaluateEmotion(long projectId, String npcRef, String npcType, String contextKind,
                         String contextText, Long gameSecond, int importance);

    /**
 * 角色内部状态全量投影（补；沙盘需求条/情绪气泡的数据源）。
     *
     * <p><b>为什么不复用 {@link #stateOf}</b>：那个只投影 world 判断用到的四列（见 {@link NpcStateView}
     * 的裁定）。沙盘要把整行推给前端渲染，缺列就是缺一个条。两个读者、两个裁剪，
     * 合成一个「大视图」会让 world 顺手读到 13 列，判断口径在别的模块里长出第二份。</p>
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 角色引用（{@code npc:{id}}）
     *
     * @return 内部状态投影；无状态行（或参数非法）返回 {@code null}
     */
    NpcInnerStateView innerStateOf(long projectId, String actorRef);

    /**
 * 【Current state】注入段文本（入边批次补；growth 的空间生成 Prompt 用）。
     *
     * <p><b>为什么给整段文本而不是让调用方自己拼</b>：这段的取值顺序里带着状态模块的
     * 「先 syncState 再注入」哲学——先按游戏时刻惰性补偿衰减，再渲染，否则注入的数值是旧的。
     * 把数值交出去让 growth 自己排版，等于让每个消费者各自实现一遍「注入前先追平」，
     * 而追平会写库（{@code game_second} + 需求列），那是状态模块的写面。</p>
     *
     * <p><b>为什么返回空串而不是 {@code null}</b>：调用方把它直接塞进 Prompt 占位符，
     * 空串与缺失在模板层是同一件事；给 {@code null} 只会让每个调用点多一行判空。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 游戏时刻（秒；{@code null}=回退世界时钟当前值）
     *
     * @return 段文本（含段头）；开关关闭/参数非法/无内容返回空串
     */
    String stateSegment(long projectId, String npcRef, Long gameSecond);

    //
    // growth 写面（入边批次）：阶段机 / 婴儿照护 / 妊娠 / 面具四条路径
    //

    /**
     * 确保状态行存在（无则按默认值建行），返回当前行。
     *
     * <p><b>为什么要暴露「建行」</b>：growth 的新生儿初始化与人格投影都要先有一行状态，
     * 而在此之前它们只能 {@code new ActorNpcState()} 自己造——那等于在 growth 里重建了一份
     * {@code ensureState} 的默认值。默认值（心情派生、时间钳制）属于状态模块的判定，
     * 调用方不该复制。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcType 角色类型（{@code special}/{@code common}；可空=按 {@code special} 归一化）
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 建行时刻（秒；{@code null}=回退世界时钟当前值）
     *
     * @return 状态行投影；参数非法返回 {@code null}
     */
    NpcStateDiagnosticView ensure(long projectId, String npcType, String npcRef, Long gameSecond);

    /**
     * 写需求/健康族若干列（未给出的列不动）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param needs 本次要写的列（可空字段=不动；无状态行时静默跳过）
     */
    void applyNeeds(long projectId, String npcRef, NpcNeedDraft needs);

    /**
     * 写生理基线 JSON（{@code physio_json}；新生儿一次写全、后续由阶段机刷新）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param physioJson 生理基线 JSON 原文（{@code null}=清空）
     */
    void applyPhysioJson(long projectId, String npcRef, String physioJson);

    /**
     * 写生理系数 JSON（{@code physio_coef_json}；阶段机随年龄重算后落库）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param physioCoefJson 生理系数 JSON 原文（{@code null}=清空）
     */
    void applyPhysioCoef(long projectId, String npcRef, String physioCoefJson);

    /**
     * 生理基线落库（{@code physio_json} + {@code physio_coef_json} + {@code physio_version} 三列）。
     *
     * <p><b>为什么是一次写三列</b>：{@code physio_json} 是档案 ③ 维的原文，{@code physio_coef_json}
     * 是由它换算出的生效系数，{@code physio_version} 记录这次换算对应的档案版本。三者分开写，
     * 会让某一 tick 用「新基线配旧系数」跑衰减——而那条曲线正是玩家能直接看出来的东西。</p>
     *
     * <p><b>为什么换算在提供方</b>：{@code PhysioProfile.from(dims).withEndurance(...)} 属于状态模块的
     * 判定（阈值、钳制、默认档位都在那边）；调用方只提供档案原文与三份事实
     * （基线 JSON、维度视图、版本号、体质耐力）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param physioJson 档案 ③ 维 JSON 原文
     *
     * @param physioDims 档案 ③ 维的结构化视图
     *
     * @param personaVersion 对应档案版本号（可空=0）
     *
     * @param endurance 体质耐力 0~10（可空=按默认档）
     */
    void applyPhysioBaseline(long projectId, String npcRef, String physioJson, PhysioDimsView physioDims,
                             Integer personaVersion, Integer endurance);

    /**
     * 记录「阶段机已在此阶段评估过」（{@code stage_at_last_tick}）。
     *
     * <p>这是阶段跨越的<b>去重依据</b>：不写它，同一个角色会在每次 tick 被重复判成刚跨阶，
     * 于是重复发事件、重复重算人格。写 {@code DECEASED} 表示「已按死亡结案」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param stage 阶段码（{@code INFANT}/{@code TODDLER}/{@code CHILD}/{@code ADOLESCENT}/
     *              {@code ADULT}/{@code ELDER}/{@code DECEASED}）
     */
    void markStage(long projectId, String npcRef, String stage);

    /**
     * 写表达 PAD 三列 + 面具快照（面具引擎每次重算后一次性落库）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param pleasure 表达愉悦 −1~1
     *
     * @param arousal 表达唤醒 −1~1
     *
     * @param dominance 表达支配 −1~1
     *
     * @param maskSnapshotJson 面具快照 JSON 原文（可空）
     */
    void applyExpressed(long projectId, String npcRef, double pleasure, double arousal,
                        double dominance, String maskSnapshotJson);

    /**
     * 受孕：写妊娠三列（来源方 + 受孕时刻 + 预产时刻）。
     *
     * <p><b>为什么是一次写三列</b>：三列缺一不可——只有来源没有预产时刻的行，
     * 孕期推进扫不到；预产时刻没有来源，孩子生出来没有父方。分三次写就会出现这种半截行。</p>
     *
     * @param projectId 项目 ID
     *
     * @param motherRef 母方角色引用
     *
     * @param fatherRef 父方角色引用（可空=来源不明）
     *
     * @param startGameSecond 受孕时刻（秒）
     *
     * @param dueGameSecond 预产时刻（秒）
     */
    void beginPregnancy(long projectId, String motherRef, String fatherRef,
                        long startGameSecond, long dueGameSecond);

    /**
     * 结束妊娠：清空妊娠三列并记下分娩时刻（{@code last_birth_game_second}）。
     *
     * @param projectId 项目 ID
     *
     * @param motherRef 母方角色引用
     *
     * @param gameSecond 分娩时刻（秒；写进 {@code last_birth_game_second} 的冷却基准）
     */
    void endPregnancy(long projectId, String motherRef, long gameSecond);

    /**
     * 全项目运行态推进到指定时刻（需求衰减 + 情绪衰减 + 派生重算）。
     *
     * <p><b>为什么由端口来做「整批推进」</b>：衰减是同一套规则（{@code applyDecay} +
     * {@code applyEmotionDecay}）作用于同一张表的所有行。让世界引擎逐行取视图再逐行写回，
     * 等于把规则搬出来一份——那正是「两处各算一份就分裂」的老问题。</p>
     *
     * @param projectId 项目 ID
     *
     * @param toSecond 目标时刻（游戏秒）
     */
    void advance(long projectId, long toSecond);

    /**
     * 行动挂钩：按行动文本/类型恢复需求、刷新情绪与紧迫度。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param npcType 角色类型（{@code special}/{@code common}；可空=按档案）
     *
     * @param actionText 行动描述（可空）
     *
     * @param actionType 行动类型（决策 type；可空）
     *
     * @param gameSecond 游戏时刻（可空=回退引擎位置）
     */
    void onNpcAction(long projectId, String npcRef, String npcType, String actionText,
                     String actionType, Long gameSecond);

    /**
     * 角色的生理基线（档案 ③ 维 + 派生系数）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @return 生理基线（无档案/无基线返回 {@code null}）
     */
    com.holzyn.actor.shared.util.PhysioProfile physioProfileOf(long projectId, String npcRef);
}
