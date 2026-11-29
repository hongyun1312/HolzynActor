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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 工作记忆（L1 短期层）写入契约（P118；）。
 *
 * <p><b>它是什么</b>：把「角色刚刚感知到的一件事」写进短期工作记忆。与
 * {@link MemoryPort#recordObservation} 的区别是层级与生命周期——观察记忆会走巩固管线
 * 沉淀成长期/核心记忆，工作记忆是<b>本场戏</b>的便签（会过期、会按会话巩固）。</p>
 *
 * <p><b>为什么只开一个方法</b>：growth 侧的两个调用点（注意力打分采纳、意外判定采纳）
 * 都只做一件事——把已经算好的一段文本落进感知层。开成「工作记忆服务」那种宽接口，
 * 等于把 draft/task/context/perception 四个条目类型、会话巩固、过期清扫全部变成
 * growth 的公共 API，而这些能力只有 memory 自己的维护任务在用。</p>
 *
 * <p><b>为什么返回 boolean 而不是 void</b>：实现会在「记忆功能关闭 / 项目已归档 /
 * 同一内容刚写过」时静默跳过。调用方需要区分「写了」和「没写」来记指标与日志；
 * 吞掉这个返回值，线上就只剩「以为写了」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "memory", status = FrozenApi.Status.DRAFT,
        note = "P118；B8 替代 growth 直接注入 MemoryWorkingService")
public interface WorkingMemoryPort {

    /**
     * 写一条感知类工作记忆。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code player:{id}}）
     *
     * @param content 记忆正文（调用方已拼好；实现按长度截断）
     *
     * @param importanceHint 重要度提示（可空：实现取默认档）
     *
     * @return 是否真的写入（false=被开关/幂等/参数校验跳过）
     */
    boolean writePerception(Long projectId, String characterRef, String content, Integer importanceHint);

    /**
     * 写一条**任务槽**条目（L1「手上的关注点」； 新增）。
     *
     * <p>与 {@link #writePerception} 分开：感知条目是「看到了什么」，任务条目是「要做什么」，
     * 两者的有界策略与淘汰权重不同。合成一个方法就得让调用方传类型，而类型语义是提供方的事。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文
     *
     * @param importanceHint 重要度提示（1~5；{@code null}=按实现默认）
     *
     * @return true=真的写入了（服务缺省/关闭时为 false）
     */
    boolean writeTask(Long projectId, String characterRef, String content, Integer importanceHint);

    /**
     * 写一条**情境上下文**条目（L1「这场戏的背景知识」； 新增）。
     *
     * <p>与 {@link #writePerception} 分开：感知条目是「此刻看到的」，情境条目是「和此刻有关的
     * 世界知识命中」，两者的过期与淘汰策略不同（知识命中要跟着场景走，不跟着视线走）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文（调用方已拼好；实现按长度截断）
     *
     * @param importanceHint 重要度提示（{@code null}=按实现默认）
     *
     * @return true=真的写入了（服务缺省/关闭时为 false）
     */
    boolean writeContext(Long projectId, String characterRef, String content, Integer importanceHint);

    /**
     * 取该角色当前的**情境热缓冲**注入段（新增）。
     *
     * <p><b>为什么读也在这个契约里</b>：写进去的东西只有能原样读回来才有意义——感知层写
     * {@link #writePerception}、上下文装配读注入段，是同一个槽位的两面。分成两个 port 会让
     * 「谁负责这个槽位」这件事出现两个答案。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 注入段文本（无内容返回空串，永不 {@code null}）
     */
    String injectWorkingSegment(Long projectId, String characterRef);
}
