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

import com.holzyn.actor.domain.world.dispatch.service.DueActionDispatchService;
import com.holzyn.actor.shared.port.world.WorldActionDispatchPort;
import com.holzyn.actor.shared.view.ActionDispatchReport;
import lombok.extern.slf4j.Slf4j;

/**
 * {@link WorldActionDispatchPort} 的世界侧实现（P5：容器只认这一个入口）。
 *
 * <p><b>为什么这么薄</b>：端口实现只做「转调 + 缺席降级」，业务（扫到期/暂停/激活/裁决/执行）
 * 全在 {@link DueActionDispatchService}。这是全仓端口实现的同一口径：
 * 实现类不许长出自己的判定，否则「同一件事两个入口」会从端口包重新长回来。</p>
 *
 * <p><b>为什么服务缺席时返回空报告而不是抛异常</b>：本端口由容器每 60 秒调一次，抛异常会被
 * 容器日志刷成噪声；而「服务不存在」是裁剪装配（单测/无计划域部署）的常态，不是故障。
 * 返回 {@link ActionDispatchReport#EMPTY} 让调用方照常走完这一轮。</p>
 *
 * <p><b>为什么不在本类包 try/catch 兜底</b>：领域服务已经把「单条失败隔离」和「扫库失败」
 * 收在自己内部（并且不向上抛），再包一层只会掩盖真正的缺陷。</p>
 */
@Slf4j
public class WorldActionDispatchPortAdapter implements WorldActionDispatchPort {

    /** 派发领域服务（可空=裁剪装配）。 */
    private final DueActionDispatchService dispatchService;

    /**
     * 构造。
     *
     * @param dispatchService 派发领域服务（可空）
     */
    public WorldActionDispatchPortAdapter(DueActionDispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @Override
    public ActionDispatchReport dispatchDueRealTimePlans() {
        if (dispatchService == null) {
            log.debug("[调度] 派发服务未装配，本轮零动作");
            return ActionDispatchReport.EMPTY;
        }
        return dispatchService.dispatchDueRealTimePlans();
    }
}
