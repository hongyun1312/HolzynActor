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
 * 感知快照契约（P140，）。
 *
 * <p><b>它的内容</b>：把「这个角色此刻感知到的世界」原样给出来——时间、地点名、自身状态、
 * 可见事件、关系摘要、目标摘要、计划摘要、知识提示。调试台的「NPC 全息详情」用它回答
 * 「他到底看到了什么」，这是判断「决策不合理」还是「感知就错了」的第一分叉点。</p>
 *
 * <p><b>为什么整份返回 JSON 而不是逐字段 record</b>：感知视图是<b>喂给模型的提示词原料</b>
 * （{@code PerceptionVO} → {@code PerceptionText.render}），它的字段会随提示词设计演进，
 * 而且里面嵌套着事件列表与关系列表（各有自己的 VO）。逐字段搬进契约等于把两个 VO
 * 也搬进来，R7 之后还要再搬一次。这里只约定「给我一份能直接展示的感知快照」，
 * 形状由提供方拥有——与 {@link SandboxQueryPort} 同一条裁定（port-catalog §10 裁定 2）。</p>
 *
 * <p><b>为什么它只读</b>：感知在 agent 侧有副作用（沙盘想法气泡）。本端口刻意只暴露
 * <b>不带副作用</b>的 {@code buildPerception}，不带 {@code publishThought}——
 * 调试台看一次不该在世界里冒出气泡。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P140；ops 全息详情的感知块（只读、无沙盘副作用）")
public interface PerceptionSnapshotPort {

    /**
     * 角色此刻的感知快照（JSON 对象）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond   游戏秒（{@code null}=按当前世界时钟）
     *
     * @return 感知视图 JSON；项目/角色引用非法返回 {@code null}
     */
    String perceptionJson(long projectId, String characterRef, Long gameSecond);
}
