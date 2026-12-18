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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.service.MacroLedgerService;
import com.holzyn.actor.shared.port.world.WorldMacroLedgerPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldMacroLedgerPort} 的过渡实现。
 *
 * <p><b>为什么住在 world 的 plugin 包</b>：被适配的 {@code MacroLedgerService} 已经随 迁入
 * world 模块，胶水与实现同模块，不再需要过渡期的 {@code transition} 位置。</p>
 *
 * <p><b>行为等价性</b>：{@link #recordCrowdAction} 与 {@link #recordAction} 都直调同名方法，
 * 不加工、不补默认值。</p>
 *
 * <p><b>为什么异常在这里吞掉</b>：legacy 的两个调用点各自 try/catch 记 warn（「旁路增强失败仅告警」），
 * 契约层因此不声明异常。把兜底放进适配器后，任何新消费方都自动获得同样的「不影响调度主流程」语义，
 * 不会因为漏写 try/catch 让宏观入账故障升级成调度故障。</p>
 *
 * <p><b>为什么服务可空</b>：宏观演化有独立开关（{@code props.isEnabled()}），关闭时 Bean 仍存在但
 * 内部 no-op；纯人口调度单测里则可能完全缺席。缺席时静默跳过，与迁移前 {@code if (macroLedgerService != null)}
 * 一致。</p>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2），写入落在调用方事务里。</p>
 */
public class WorldMacroLedgerPortAdapter implements WorldMacroLedgerPort {

    private static final Logger log = LoggerFactory.getLogger(WorldMacroLedgerPortAdapter.class);

    /** 宏观入账服务（可空） */
    private final MacroLedgerService macroLedgerService;

    /**
     * 构造适配器。
     *
     * @param macroLedgerService 宏观入账服务（可空）
     */
    public WorldMacroLedgerPortAdapter(MacroLedgerService macroLedgerService) {
        this.macroLedgerService = macroLedgerService;
    }

    @Override
    public void recordCrowdAction(Long projectId, String npcRef, String npcName, String actionText,
                                  String actionType, Long gameSecond) {
        if (macroLedgerService == null) {
            return;
        }
        try {
            macroLedgerService.recordCrowdAction(projectId, npcRef, npcName, actionText, actionType, gameSecond);
        } catch (Exception e) {
            log.warn("[世界宏观] 人群行动入账失败（隔离继续）: project={} ref={} : {}",
                    projectId, npcRef, e.getMessage());
        }
    }

    @Override
    public void recordAction(Long projectId, String npcRef, String npcName, String actionText,
                             String actionType, String target, int urgency, Long gameSecond) {
        if (macroLedgerService == null) {
            return;
        }
        try {
            macroLedgerService.recordAction(projectId, npcRef, npcName, actionText, actionType,
                    target, urgency, gameSecond);
        } catch (Exception e) {
            log.warn("[世界宏观] 角色行动入账失败（隔离继续）: project={} ref={} : {}",
                    projectId, npcRef, e.getMessage());
        }
    }
}
