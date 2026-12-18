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

import com.holzyn.actor.domain.world.mode.OperatingModeService;
import com.holzyn.actor.shared.dto.world.ModeView;
import com.holzyn.actor.shared.port.world.OperatingModePort;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link OperatingModePort} 的落地实现（world 插件）。
 *
 * <p><b>为什么是纯转发</b>：事务边界归 {@link OperatingModeService}——切换模式要同时写模式表、
 * 时钟表与引擎表，那是「一次业务操作」的事务，不是适配器的事。适配器一旦自己开事务，
 * 调用方（例如将来的对话模块）就没法把自己的写入与切换放进同一个原子操作里（§8.1.9 T2）。</p>
 *
 * <p><b>为什么不在服务上直接实现接口</b>：服务是构件内部的领域服务，它要能被执行器、闸门、
 * 控制器各自直接注入；而契约的消费方在别的构件。两者混在一个类上，等于让「谁可以调我」
 * 从编译期就失去了边界。</p>
 */
@Component
@RequiredArgsConstructor
public class OperatingModePortAdapter implements OperatingModePort {

    /** 模式领域服务（唯一写入口） */
    private final OperatingModeService operatingModeService;

    @Override
    public OperatingMode modeOf(long projectId) {
        return operatingModeService.modeOf(projectId);
    }

    @Override
    public ModeView viewOf(long projectId) {
        return operatingModeService.viewOf(projectId);
    }

    @Override
    public ModeView switchMode(long projectId, OperatingMode target, String source, boolean confirmThaw) {
        return operatingModeService.switchMode(projectId, target, source, confirmThaw);
    }

    @Override
    public ModeView refreshCustomized(long projectId) {
        return operatingModeService.refreshCustomized(projectId);
    }

    @Override
    public ModeCapabilityState capabilityOf(long projectId, String capability) {
        return operatingModeService.capabilityOf(projectId, capability);
    }
}
