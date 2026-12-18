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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.initiative.service.NpcInitiativeService;
import com.holzyn.actor.domain.agent.runtime.RealTimeDecisionService;
import com.holzyn.actor.shared.port.map.NpcArrivalPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link NpcArrivalPort} 的过渡实现：沙盘到达事件 → agent 侧两条旁路。
 *
 * <p><b>为什么两个服务都走 {@link ObjectProvider}</b>：{@code RealTimeDecisionService} 与
 * {@code NpcInitiativeService} 都在决策链路里（策略链 → 状态刷新 → 沙盘查询），而沙盘状态服务
 * 又被这条链路读。构造注入会把「沙盘 → 到达通知 → 决策 → 沙盘查询」接成启动期 Bean 环
 * （§8.1.5 已实测同类环）；provider 把解析推迟到调用时，环在运行期不存在。</p>
 *
 * <p><b>为什么异常要吞掉</b>：这是旁路通知——沙盘位置已经落库，通知失败不该让「人已经站在那儿」
 * 变成一次回滚。既有实现（沙盘状态服务）也是逐条 try/catch 记日志，这里保持同一语义。</p>
 */
public class NpcArrivalPortAdapter implements NpcArrivalPort {

    private final ObjectProvider<RealTimeDecisionService> realtimeDecisionProvider;

    private final ObjectProvider<NpcInitiativeService> initiativeProvider;

    /**
     * 构造。
     *
     * @param realtimeDecisionProvider 实时决策服务（可能不存在）
     *
     * @param initiativeProvider 主动性 NPC 服务（可能不存在）
     */
    public NpcArrivalPortAdapter(ObjectProvider<RealTimeDecisionService> realtimeDecisionProvider,
                                 ObjectProvider<NpcInitiativeService> initiativeProvider) {
        this.realtimeDecisionProvider = realtimeDecisionProvider;
        this.initiativeProvider = initiativeProvider;
    }

    @Override
    public void notifyApproach(long projectId, String npcRef, String locationName, Long gameSecond) {
        RealTimeDecisionService service = realtimeDecisionProvider.getIfAvailable();
        if (service == null || npcRef == null || npcRef.isBlank()) {
            return;
        }
        service.onNpcApproach(projectId, npcRef, locationName, gameSecond);
    }

    @Override
    public void notifyArrived(long projectId, String npcRef, String locationName, Long gameSecond) {
        NpcInitiativeService service = initiativeProvider.getIfAvailable();
        if (service == null || npcRef == null || npcRef.isBlank()) {
            return;
        }
        service.onNpcArrived(projectId, npcRef, locationName, gameSecond);
    }
}
