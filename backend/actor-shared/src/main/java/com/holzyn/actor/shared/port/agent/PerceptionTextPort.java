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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 决策用感知文本契约（P152；P2a 世界推进端口化）。
 *
 * <p><b>为什么不复用 {@link PerceptionSnapshotPort}</b>：那条契约明确只暴露无副作用的
 * {@code buildPerception}——调试台、审计等只读场景看一次不能产生任何世界变化。而世界 tick
 * 组装【当前所见】走的是完整感知链，会向沙盘发布「想法气泡」。两者形状相近、语义相反，
 * 合进一个端口等于让只读消费者随时可能写世界。</p>
 *
 * <p><b>为什么世界侧不自己拼一段文本</b>：决策看到的【当前所见】必须与角色真实感知同源；
 * 自己拼会造出第二个感知入口，且空间段/可见性过滤/状态摘要会各算一份。</p>
 *
 * <p><b>异常语义</b>：原样透传——世界引擎当前让感知异常冒到决策 catch，由那里决定
 * 「入队重试还是缺失留痕」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P152；决策用感知文本（会发布沙盘想法气泡），只读调试请用 PerceptionSnapshotPort")
public interface PerceptionTextPort {

    /**
     * 组装角色此刻用于决策的感知文本。
     *
     * <p><b>有副作用</b>：会向沙盘发布想法气泡；调试/审计等只读场景必须用
     * {@link PerceptionSnapshotPort}，不要用本方法。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 感知时刻（游戏秒；可空=当前世界时钟）
     *
     * @return 感知文本（可能为空串，由调用方决定兜底文案）
     */
    String perceptionText(long projectId, String characterRef, Long gameSecond);
}
