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

import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.contract.MultiProvider;

/**
 * 世界事件订阅者契约（{@link WorldEventPublishPort#subscribe} 的入参）。
 *
 * <p><b>谁提供</b>：订阅方模块（world 内的事实感知 / 演绎触发 / 世界帧紧急更新 / 项目记忆即时提炼，
 * 后续 growth 与 memory 的被动学习）。<b>谁消费</b>：事件总线实现（发布后逐个回调）。</p>
 *
 * <p><b>为什么回调参数是视图而不是事件 ID</b>：订阅方拿到 ID 必然回查一次实体——总线刚刚写过这条记录，
 * 回调里再查一遍是纯浪费，而且回查会引入「同事务未提交读不到」的时序陷阱。视图就是总线自己刚写的
 * 那份快照，直接传过去最准。</p>
 *
 * <p><b>异常语义</b>：回调抛异常由总线捕获并记录日志，<b>不阻断</b>后续订阅方与主广播——订阅方是旁路消费，
 * 一个订阅方坏掉不该让事件流断掉。因此订阅方<b>不得</b>依赖「抛异常能让发布失败」。</p>
 *
 * <p><b> 补标 {@link MultiProvider}</b>：这是全仓实现数最多的契约（A1 实测 14 个 Bean）。
 * 容器默认按「一个契约一个提供方」自检，不标就会把它判成冲突——而它根本不是端口，
 * 是<b>广播订阅面</b>。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P43；P42 的订阅侧，回调参数为只读快照")
@MultiProvider("世界事件广播：14 个订阅方各自实现，N 个是常态（总线逐个回调并隔离异常）")
@FunctionalInterface
public interface WorldEventListener {

    /**
     * 收到一条已落库的世界事件。
     *
     * @param event 事件快照（非空）
     */
    void onEvent(WorldEventView event);
}
