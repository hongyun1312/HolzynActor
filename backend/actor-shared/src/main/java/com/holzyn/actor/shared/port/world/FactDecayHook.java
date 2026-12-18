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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.contract.MultiProvider;


/**
 * 事实小时巡检的扩展钩子（剩余次批；原属世界域，因「由物品域实现」而下沉）。
 *
 * <p><b>方向说明</b>：这是<b>反向</b>契约——实现方是消费模块（item 的腐坏、craft 的作业扫描），
 * 调用方是 world 的 {@code FactSweepService}。放进 {@code shared.port} 的原因与
 * {@link WorldEventListener} 相同：它必须能被 world 注入、被 item 实现，两边只见这一个类型。</p>
 *
 * <p><b>为什么保留「每个钩子单独 try/catch」的实现责任</b>：钩子是各域自己的副作用，
 * 一个坏钩子不能阻断事实到期。这条隔离在 world 侧完成（见 {@code FactSweepService}），
 * 实现方只需保证自己的幂等。</p>
 *
 * <p><b> 补标 {@link MultiProvider}</b>：它天生一对多（item 的腐坏 + craft 的作业扫描，未来还会加）。
 * 不标的话容器会把「正常的钩子广播」判成端口冲突并拒绝启动——这不是理论风险，
 * A1 首次全量自检当场就报了这个冲突（2 个实现，无 {@code @Primary}）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P09 的扩展点：world 每游戏小时回调，item/craft 实现；不得反向调用 world 内部服务")
@MultiProvider("事实小时巡检钩子：item 的腐坏与 craft 的作业扫描各自实现，N 个是常态")
public interface FactDecayHook {

    /**
     * 每游戏小时调用一次（零 AI）。
     *
     * @param projectId 项目/世界 ID
     *
     * @param gameSecond 当前游戏秒（整点）
     */
    void onHour(Long projectId, long gameSecond);
}
