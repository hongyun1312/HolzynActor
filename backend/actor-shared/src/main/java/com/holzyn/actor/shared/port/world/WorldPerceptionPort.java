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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.world.EnvironmentThresholds;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界感知与环境只读端口（P48）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code InfoPerceptionService} 的信息包渲染 +
 * {@code EnvironmentContextService} 的环境上下文计算）。<b>谁消费</b>：npc（状态驱动的情境段：
 * 【世界动态】注入与天气门控）。</p>
 *
 * <p><b>为什么这两个能力合成一个端口</b>：它们同属「角色此刻能感知到的世界状态」，在调用方那里
 * 就是同一个情境块的两行（世界动态 + 天气），且生命周期一致（同一 gameSecond 基准）。
 * 拆成两个端口，消费方要注入两个、传两次 gameSecond，还要自己保证两者算的是同一时刻。</p>
 *
 * <p><b>为什么返回 {@code String} 而不是环境 VO</b>：跨模块消费方只读 {@code weather} 一个字段
 * （天气门控：下雨不串门）。把 20 个字段的 VO 搬进契约，等于承诺「任何字段变更都是契约变更」，
 * 而其中 19 个字段没有任何跨模块读者。需要整份环境上下文的读接口（GET /environment/context）
 * 本来就在 world 自己的 controller 里，不出模块。</p>
 *
 * <p><b>为什么 {@code gameSecond} 允许 {@code null}</b>：状态驱动在一部分路径上没有引擎推进位置
 * （手动触发/回补），此时由实现按世界时钟取当前时刻——「null 取当前」是 world 的既有口径，
 * 不让调用方各自补时钟（那会造出第二时间源，§8.1.10）。</p>
 *
 * <p><b>失败语义</b>：两条都是增强注入，实现内部失败按空串/{@code null} 降级（不阻断状态驱动主流程）；
 * 端口不声明受检异常。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P48；角色感知（世界动态段）与环境（天气）的只读投影")
public interface WorldPerceptionPort {

    /**
     * 角色视角的【世界动态】段（三层过滤 + 失真文本，已渲染为可注入文本）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code char:{id}} 口径）
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 可注入文本；无可注入内容时为空串（不为 {@code null}）
     */
    String worldDynamicsSegment(long projectId, String characterRef, Long gameSecond);

    /**
     * 当前天气（active 帧主区域 condition）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 天气代码；无生效帧/无区域时 {@code null}
     */
    String weatherOf(long projectId, Long gameSecond);

    /**
     * 完整环境上下文（季节/时刻/天气/体感/文案/感官标签）。
     *
     * <p><b>为什么整份返回</b>：agent 的决策情境要把「零下九度」翻译成「先添衣/避寒」、
     * 把「天色全黑」翻译成「不串门」——这类翻译依赖<b>逐字段</b>判断，只给渲染文本就翻译不了。
     * 返回的是 {@code shared.view} 里的读模型（不是契约 dto），字段名与语义稳定、不做不可变承诺。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 环境上下文；计算失败时返回 {@code null}（调用方省略该段）
     */
    EnvironmentContextVO environmentContext(long projectId, Long gameSecond);

    /**
     * 注入用环境段文本（「【当前环境】冬日的傍晚，天已经全黑了…」+【时间律】）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @param maxChars 总长上限（{@code <=0}=不截断）
     *
     * @return 可注入文本；失败时为空串（不为 {@code null}）
     */
    String environmentInjectionSegment(long projectId, Long gameSecond, int maxChars);

    /**
     * 宏观社会快照摘要（粮价/库存/民怨/议题/势力）。
     *
     * @param projectId 项目 ID
     *
     * @param scope 快照口径（{@code daily} / {@code hourly}；{@code null}=实现缺省）
     *
     * @return 摘要文本；未初始化/失败时 {@code null}
     */
    String macroSummary(long projectId, String scope);

    /**
     * 【未来一天世界走向】段（程序化趋势 + AI 预测）。
     *
     * @param projectId 项目 ID
     *
     * @return 可注入文本；无数据/失败时 {@code null}
     */
    String outlookSegment(long projectId);

    /**
     * 世界走向趋势摘要（程序化趋势，不含 AI 预测段）。
     *
     * @param projectId 项目 ID
     *
     * @return 趋势摘要；无数据/失败时 {@code null}
     */
    String outlookTrendSummary(long projectId);

    /**
     * 环境段是否允许注入决策情境（{@code holzyn.actor.environment.inject-decision}）。
     *
     * <p>开关属于世界配置，但「要不要往决策情境里写环境段」是世界配置对 agent 的唯一影响面；
     * 把这个布尔值暴露成契约方法，agent 就不必认识 {@code EnvironmentProperties} 这个
     * {@code @ConfigurationProperties} 类（那会把 Spring 配置类拖成跨模块依赖）。</p>
     *
     * @return true=允许注入
     */
    boolean environmentInjectionEnabled();

    /**
     * 环境极值阈值（暴雪出行 / 深夜休息 / 严寒降权的判据）。
     *
     * @return 阈值（实现缺席时返回 {@code null}，调用方跳过约束段）
     */
    EnvironmentThresholds environmentThresholds();

    /**
     * 【状态涟漪】段（同一情境下不同角色的行为差异提示）。
     *
     * <p><b>为什么在感知端口</b>：涟漪是「这个角色此刻的世界状态与别人有何不同」的投影，
     * 与【世界动态】段同属「角色能感知到什么」；它进的是决策情境，不进世界账本。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code char:{id}} 口径）
     *
     * @param gameSecond 基准游戏秒（{@code null}=由实现按世界时钟取）
     *
     * @return 可注入文本；无差异/失败时为空串（不为 {@code null}）
     */
    String behaviorRipple(long projectId, String characterRef, Long gameSecond);

    /**
     * 【宏观环境】段（粮价/局势/舆论的只读摘要）。
     *
     * <p><b>为什么与 {@link #macroSummary} 分开</b>：{@code macroSummary} 是<b>给 AI 判定层</b>的
     * 事实摘要（结构化口径，按 scope 裁剪）；本方法是<b>给角色 prompt</b> 的一段排版文本
     * （「近来米价涨了三成」这类叙述）。两者数据源相近但排版规则完全不同，
     * 合并会逼调用方二选一。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 段文本；无数据返回空串（永不 {@code null}）
     */
    String macroDynamicsSegment(long projectId);

    /**
     * 【生计压力】段（粮价 → 生计处境 / 民怨 / 收成）。
     *
     * @param projectId 项目 ID
     *
     * @return 段文本；无数据返回空串（永不 {@code null}）
     */
    String livelihoodSegment(long projectId);

    /**
     * 【组织处境】段（该角色所属组织的近期指令——同一宏观事件，不同组织成员读到不同处境）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameSecond 游戏时刻（秒；可空）
     *
     * @return 段文本；无有效指令返回空串（永不 {@code null}）
     */
    String mesoPerceptionSegment(long projectId, String characterRef, Long gameSecond);
}
