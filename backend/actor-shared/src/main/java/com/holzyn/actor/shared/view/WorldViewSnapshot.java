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

/**
 * 世界视图快照（P3 / P164 的读模型）：某一游戏秒下「所有人都该看到的那半个世界」。
 *
 * <p><b>它解决什么</b>：P3 之前，角色感知向世界侧发了 4~6 次独立读取——时间、环境段、宏观段、
 * 生计段分别取数，其中宏观/生计两条根本不带时刻。引擎补算（tick 的 {@code gameSecond} 早于
 * 当前引擎位置）时，角色就会看到「未来」的粮价与生计；同一 tick 的 N 个角色还会把环境/宏观
 * 各算 N 次。本快照把这几项<b>一次成型</b>，并带上版本，让「同 tick 同视图」成为制度而不是巧合。</p>
 *
 * <p><b>为什么是 record 而不是 {@code @Data} 类</b>：它是「一次成型」的只读值，没有逐项填充的
 * 构造点（{@link EnvironmentContextVO} 那种 18 字段读模型才需要可变）。不可变正好让同一份快照
 * 可以安全地被同一 tick 的多个角色共享。</p>
 *
 * <p><b>为什么版本是 {@code long} 而不是字符串</b>：版本 = 视图基准游戏秒（见 {@link #version}），
 * 它同时要能比大小（跨 tick 不泄漏）、能写进 trace、能在 SQL 里直接筛。字符串指纹两者都做不到
 * 而不引入第二个口径。</p>
 *
 * <p><b>逐字符变化的内容不在这里</b>：世界动态（可见性过滤）、组织处境（随组织身份）、事实摘要、
 * 记忆、关系、空间坐标都随角色不同，仍由各自端口/服务提供——把随角色的东西塞进「共享视图」，
 * 会让「同一 tick 同视图」这条判据永远无法成立。</p>
 *
 * @param projectId 项目 ID
 *
 * @param version 视图版本（= 基准游戏秒；同 tick 恒定、跨 tick 必变、重启不漂移）
 *
 * @param gameSecond 视图基准游戏秒
 *
 * @param gameHour 视图基准游戏小时（自纪元起）
 *
 * @param gameTimeText 世界历文本（world 的历法口径；CE 不自己换算）
 *
 * @param weather 天气代码（可空；环境门控用）
 *
 * @param environment 环境上下文读模型（可空；需要逐字段判断时用）
 *
 * @param environmentSegment 感知用环境段（世界侧已渲染，120 字上限；失败为空串）
 *
 * @param macroSegment 【宏观环境】段（失败/无数据为空串）
 *
 * @param livelihoodSegment 【生计压力】段（失败/无数据为空串）
 */
public record WorldViewSnapshot(
        long projectId,
        long version,
        long gameSecond,
        long gameHour,
        String gameTimeText,
        String weather,
        EnvironmentContextVO environment,
        String environmentSegment,
        String macroSegment,
        String livelihoodSegment) {

    /**
     * 是否为同一版视图（版本 + 基准秒都相同）。
     *
     * <p>只比版本，不比内容：同一版本下内容由同一个组装过程产出，若内容不同说明有第二个组装入口，
     * 那是守卫要抓的问题（{@code WorldViewEntryTest}），不是调用方该容忍的差异。</p>
     *
     * @param other 另一份快照（可空）
     *
     * @return true=同版
     */
    public boolean sameVersionAs(WorldViewSnapshot other) {
        return other != null && other.version == version && other.gameSecond == gameSecond;
    }
}
