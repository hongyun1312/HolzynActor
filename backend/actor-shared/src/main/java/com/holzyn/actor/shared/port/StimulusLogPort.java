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

import com.holzyn.actor.shared.dto.StimulusLogView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 感知刺激日志读取契约（P141，）。
 *
 * <p><b>用途</b>：调试台「NPC 全息详情」的刺激块——把某个角色最近收到的刺激与护栏判定结果
 * 摆出来，回答「为什么这次没触发 AI」。这份日志住在 agent 的进程内环形缓冲里（<b>不落库</b>），
 * 重启即空，因此它不是世界状态，而是<b>运行时诊断窗口</b>。</p>
 *
 * <p><b>为什么只有这一个读法</b>：环形缓冲的语义就是「最近 N 条」。开 {@code byNpcRef} 会让
 * 实现为了调试台而维护第二份索引；开 {@code since} 会让调用方以为它能当审计用——
 * 它不能（重启就没了）。过滤交给调用方，它只需要一次 {@code recent} 的小结果集。</p>
 *
 * <p><b>为什么不暴露写</b>：写入口是 agent 自己的感知链路（{@code log}），
 * 每个刺激事件恰好记一次；开成契约写口等于允许任何模块伪造「某角色收到过什么」。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P141；ops 全息详情的刺激块（进程内诊断窗口，只读）")
public interface StimulusLogPort {

    /**
     * 该项目最近的刺激记录（时间线倒序由实现保证，{@code limit} 截断）。
     *
     * @param projectId 项目 ID
     *
     * @param limit     条数上限（{@code <=0} 由实现取缺省值）
     *
     * @return 记录列表（可能为空，永不 {@code null}）
     */
    List<StimulusLogView> recent(long projectId, int limit);
}
