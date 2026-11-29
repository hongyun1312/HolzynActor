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

package com.holzyn.actor.shared.port;


import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 外部感知刺激契约。
 *
 * <p><b>要解决什么</b>：Unity 客户端上报「某个 NPC 该注意到什么」，服务端要把它变成一次真实的
 * 即时决策触发。触发链路（激活闸门 / 冷却 / 预算 / 时间钳制 / 异步）全在 agent 的
 * {@code RealTimeDecisionService.onStimulus} 里，Unity 通道只该负责「校验 + 逐目标转交」。</p>
 *
 * <p><b>为什么方法名叫 {@code onPerception} 而不是带 {@code StimulusType} 参数</b>：刺激类型是
 * 提供方的枚举（{@code UNITY_PERCEPTION} / {@code ENVIRONMENT} / {@code EVENT}…），暴露它会让
 * 每个调用方都开始挑类型；而本端口只有一类真实调用方——Unity 感知通道。等第二个调用方出现
 * （B13 agent 收口时）再加第二个方法，而不是现在就先造一个通用入口（S4：新 port 必须有真实调用方）。</p>
 *
 * <p><b>为什么 {@code gameSecond} 可空</b>：Unity 的感知上报可能不带时间戳，此时由引擎钳制到
 * 当前位置。这个「可空 → 钳制」的语义由实现保留，调用方不必自己算。</p>
 *
 * <p><b>为什么不返回结果</b>：{@code onStimulus} 本身就是异步投递（内部入队），同步返回值只能
 * 表示「有没有入队」。调用方现在的处理是「逐个 try/catch + 计数」，异常即失败信号——
 * 有返回值反而会让调用方开始分辨「入队了但没执行」这类它无法处置的状态。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B3；Unity 感知上报 → 即时决策触发（onStimulus）")
public interface StimulusPort {

    /**
     * 对单个角色投递一次外部感知刺激。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param text 刺激文本（已由调用方兜底为可读句子）
     *
     * @param gameSecond 游戏秒（可空=由引擎钳制到当前位置）
     */
    void onPerception(long projectId, String characterRef, String text, Long gameSecond);

    /**
     * 环境帧天气变化 → 向所有「感知得到该区域」的角色投递环境刺激。
     *
     * <p><b>为什么第二个方法现在才加</b>：本端口的 Javadoc 原先写着「等第二个调用方出现再加」。
     * 现在出现的不是第二个调用方，而是<b>第二类刺激</b>（外部环境上报导致的天气 diff），
     * 它由不同的服务承担（{@code EnvironmentStimulusService.onFrameChanged}：帧指纹幂等 +
     * 逐区域 diff + 人群/特殊角色分流）。用一个 {@code type} 参数把两类塞进同一方法，
     * 会让调用方猜「哪些参数对哪类有效」；拆成两个具名方法，语义各自完整。</p>
     *
     * <p><b>为什么传 JSON 而不是帧对象</b>：帧结构（{@code WorldFrameParse.FrameJson}）是 world 的
     * 领域模型，且字段还在长（天气/宏观事件/信息包/持续事件）。调用方（unity）手里本来就是
     * {@code weather_json} 原文，让它先解析成领域模型再交回来，等于把 world 的解析规则复制一份。</p>
     *
     * @param projectId 项目 ID
     *
     * @param oldWeatherJson 变化前的天气 JSON（可空=此前无天气）
     *
     * @param newWeatherJson 变化后的天气 JSON
     *
     * @param gameSecond 当前游戏秒（可空=由引擎钳制）
     */
    void onEnvironmentChanged(long projectId, String oldWeatherJson, String newWeatherJson, Long gameSecond);

    /**
     * 事实变更 → 对一批见证角色投递感知刺激（世界侧「事实感知」通道，）。
     *
     * <p><b>与本接口另两个方法的区别</b>：{@link #onPerception} 是 Unity 上报的单角色外部感知，
     * {@link #onEnvironmentChanged} 是天气帧变化按区域扩散；本方法是<b>世界内部的事实写入</b>
     * 触发的批量投递——事实感知订阅者已经算好了「谁该被告知」，端口只负责把这一批目标交给
     * 判定层，不再重复筛选。</p>
     *
     * <p><b>为什么收 {@code List} 而不是逐角色调用</b>：判定层对这个入口做的是「一次事实变更
     * 对应一次分层投递」（同一事实的多个见证者共享去重与预算记账）。拆成 N 次单角色调用会让
     * 同一事实被记账 N 次，预算判定从「一条事实一次」退化成「一个角色一次」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRefs 见证角色 ref 列表（{@code npc:{id}}；空列表=不投递）
     *
     * @param text 刺激文本（调用方已组装成可读句子）
     *
     * @param gameSecond 当前游戏秒（可空=由引擎钳制）
     */
    void onFactPerception(long projectId, List<String> characterRefs, String text, Long gameSecond);

    /**
     * 世界事件落在某个角色身上 → 向该角色投递一次即时决策打断。
     *
     * <p><b>为什么又是具名方法而不是 {@code type} 参数</b>：投递语义在判定层是不同的排队策略
     * （世界事件走「同一事件一次分层投递 + 预算记账」，内心冲动走「高频微决策 + 去重窗口」）。
     * 把 {@code StimulusType} 交给调用方，等于把这套策略表复制到每个调用点——而这正是
     * {@code StimulusType} 至今没有进契约的原因。</p>
     *
     * <p><b>投递内容是「已经发生的事实」</b>：{@code text} 是给角色看的一句话（如「遭遇小意外」），
     * 不是动作指令；判定层自己决定角色怎么反应。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param text 刺激文本（调用方已兜底为可读句子）
     *
     * @param gameSecond 游戏秒（可空=由引擎钳制）
     */
    void onWorldEvent(long projectId, String characterRef, String text, Long gameSecond);

    /**
     * 内心冒出的念头 → 向该角色投递一次高频微决策打断。
     *
     * <p><b>与 {@link #onWorldEvent} 分开</b>：同一个 {@code onStimulus} 入口，但语义相反——
     * 世界事件是「外面发生了什么」，内心冲动是「我自己想干什么」，判定层的去重窗口与预算
     * 记账口径不同（前者按事件、后者按角色）。合成一个方法就得让调用方标记自己是哪一种。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param text 念头文本（调用方已组装成第一人称句子）
     *
     * @param gameSecond 游戏秒（可空=由引擎钳制）
     */
    void onMentalUrge(long projectId, String characterRef, String text, Long gameSecond);
}
