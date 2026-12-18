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

import com.holzyn.actor.domain.world.adjudicate.service.ActionAdjudicationService;
import com.holzyn.actor.shared.port.agent.ActionAdjudicationPort;

/**
 * {@link ActionAdjudicationPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么裁决服务缺席时静默返回</b>：裁决是<b>可选的把关层</b>（{@code adjudication.enabled}
 * 关闭时 {@code executeGated} 直接执行）。服务整个不在装配里时，「把关」这一步本来就不存在——
 * 让调用方因为「没有裁决器」而无法执行行动，会把一个可选增强变成硬依赖。</p>
 *
 * <p><b>为什么不吞异常</b>：裁决内部已经保证「裁决失败 → 按原计划执行」；能抛到这一层的异常是
 * 真正的执行失败（计划不存在/状态非法），调用方需要看见它（迁移前 5 个调用点也没有 catch）。</p>
 */
public class ActionAdjudicationPortAdapter implements ActionAdjudicationPort {

    /** 行动裁决服务（可空） */
    private final ActionAdjudicationService adjudicationService;

    /**
     * 构造。
     *
     * @param adjudicationService 行动裁决服务（可空）
     */
    public ActionAdjudicationPortAdapter(ActionAdjudicationService adjudicationService) {
        this.adjudicationService = adjudicationService;
    }

    @Override
    public void executeGated(long planId) {
        if (adjudicationService == null) {
            return;
        }
        adjudicationService.executeGated(planId);
    }
}
