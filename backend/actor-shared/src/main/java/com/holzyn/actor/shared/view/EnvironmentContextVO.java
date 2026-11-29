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

package com.holzyn.actor.shared.view;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一环境上下文视图（剩余次批：从 {@code world.vo} 上收到契约层的 {@code view} 包）。
 *
 * <p><b>为什么在 {@code view} 而不是 {@code dto}</b>：{@code dto} 是<b>契约</b>（命令/查询/事件载荷），
 * 由 {@code ContractGuardTest} 强制为 record——record 的不可变与全参构造适合「一次成型」的契约值。
 * 本类是<b>读模型</b>：18 个字段由确定性计算逐项填出（季节/时刻/天气/体感/文案/感官标签），
 * 用 18 参构造器表达会让每个调用点都在赌参数顺序。{@code view} 包只承诺「字段名与语义稳定」，
 * 不承诺不可变——这正是读模型与契约的分界。</p>
 *
 * <p><b>为什么它必须跨模块</b>：agent 的决策情境要把「季节/天气/体感/感官标签」翻译成行为约束
 * （例如「零下九度」→「先添衣/避寒」），这套翻译是提示词知识、属于 agent；而计算环境状态是
 * 世界知识、属于 world。两者之间唯一的共享物就是这份读模型——不共享它，agent 只能拿到一段
 * 已渲染文本，再也无法按字段做判断（历史上「天气门控」「体感约束」都依赖按字段读）。</p>
 *
 * <p><b>为什么保留 {@code @Data} 而不是改 record</b>：{@code equals/hashCode/toString} 语义与迁移前
 * 完全一致，构造点（{@code EnvironmentContextService.computeContext} 的逐项填充、
 * 测试里的 {@code new EnvironmentContextVO()} + setter）零改动。搬包只改变可见性，不改变行为。</p>
 */
@Data
public class EnvironmentContextVO {

    /** 项目 ID */
    private Long projectId;

    /** 计算基准游戏秒（调用方传入或引擎推进位置） */
    private Long gameSecond;

    /** 游戏月（1-12） */
    private Integer month;

    /** 季节 code（spring/summer/autumn/winter） */
    private String season;

    /** 季节中文名（春/夏/秋/冬） */
    private String seasonName;

    /** 当日小时（0-23） */
    private Integer hourOfDay;

    /** 时刻阶段（night/dawn/day/dusk） */
    private String phase;

    /** 时刻阶段中文名（夜/晨/昼/昏） */
    private String phaseName;

    /** 当日日出（HH:MM，季节查表+每日波动） */
    private String sunrise;

    /** 当日日落（HH:MM，季节查表+每日波动） */
    private String sunset;

    /** 当前天气（active 帧主区域 condition；无帧/无区域=null） */
    private String weather;

    /** 风向风力（active 帧主区域 wind；可空） */
    private String wind;

    /** 气温（℃：帧温度优先，缺失=季基准+天气修正） */
    private Double tempC;

    /** 体感气温（℃：气温 + 时段修正） */
    private Double feelsLikeC;

    /** 环境状态文本（AI 润色缓存 or 确定性模板组合） */
    private String desc;

    /** 感官标签（寒冷刺骨/天色全黑/有风/下着雪…） */
    private List<String> sensory = new ArrayList<>();

    /** 描述来源：template（确定性模板）/ ai-cached（AI 润色缓存命中） */
    private String source;

    /** 季节色调（骨架 colorTone） */
    private String colorTone;
}
