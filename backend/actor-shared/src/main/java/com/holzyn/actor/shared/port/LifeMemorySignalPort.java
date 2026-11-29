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
import com.holzyn.actor.shared.dto.LifeImpressionView;
import com.holzyn.actor.shared.dto.LifeMemorySignal;
import com.holzyn.actor.shared.dto.LifeOpenLoopView;

import java.util.List;

/**
 * 生活记忆信号面：把"这次回忆留下了什么"暴露给非记忆模块。
 *
 * <p><b>为什么单开一个端口</b>：{@link MemoryQueryPort} 返回的是"可直接拼进提示词的文本"，
 * 消费方拿不到结构；而语气、决策、主动行为需要的是"有多激动/还欠几件/谁最该在意"。
 * 把这两类需求混进一个端口，会让"换记忆实现"时必须连渲染策略一起换。</p>
 *
 * <p><b>谁实现</b>：只有 {@code life-memory} 实现；旧 {@code legacy} 不实现。因此消费方必须
 * 按可选端口注入（{@code @Autowired(required = false)}），端口缺席时行为与今天一致。</p>
 *
 * <p><b>口径</b>：{@code situation} 是当前情境文本（最近一句用户消息/当前行动），可空；
 * 实现不得因为"没有情境"就返回伪造信号——空情境返回零信号。</p>
 */
@FrozenApi(since = "1.5.0", owner = "memory", status = FrozenApi.Status.DRAFT,
        note = "生活记忆信号面：由 life-memory 构件提供；旧 legacy 实现不实现，消费方按可选端口注入")
public interface LifeMemorySignalPort {

    /**
     * 当前情境下的一次回忆信号。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param situation 情境文本（可空）
     *
     * @return 信号（永不为 {@code null}；无记忆时返回 {@link LifeMemorySignal#empty()}）
     */
    LifeMemorySignal signals(long projectId, String characterRef, String situation);

    /**
     * 该角色当前仍挂着的未完成事项（只返回 {@code status=open}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 未完成事项（无则空列表，永不为 {@code null}）
     */
    List<LifeOpenLoopView> openLoops(long projectId, String characterRef);

    /**
     * 有向印象：{@code subjectRef} 对 {@code targetRef} 的印象。
     *
     * @param projectId 项目 ID
     *
     * @param subjectRef 记忆持有者
     *
     * @param targetRef 被记住的人
     *
     * @return 印象；没有记录返回 {@code null}
     */
    LifeImpressionView impressionOf(long projectId, String subjectRef, String targetRef);
}
