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

package com.holzyn.actor.shared.kernel;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.event.DomainEvent;


/**
 * 域事件订阅契约（R4a；施工图 §4.3/§5.5）。
 *
 * <p><b>为什么是「接口 + supports」而不是注解驱动的回调</b>：注解（{@code @OnDomainEvent}）需要
 * 容器反射扫描，模块就必然要依赖一个「容器认识注解」的机制，而注解本身又得住进 {@code shared}
 * ——等于把容器的调度细节写进契约。接口更笨但更稳：实现即注册（Spring 组件扫描），
 * {@link #supports(DomainEvent)} 决定收不收，容器对所有订阅方一视同仁。</p>
 *
 * <p><b>为什么 {@code supports} 不能只按类型判</b>：同一类型的事件可能只关心某些世界
 * （{@code projectId}）或某些 {@code reason}；把过滤权交给订阅方，比在容器里维护一张
 * 「谁关心什么」的表要诚实——那张表一旦与实际代码不一致，就会变成第二个事实来源。</p>
 *
 * <p><b>并发约定</b>：{@code onEvent} 由发布方线程同步调用（见 {@link DomainEventBus}），
 * 实现必须自行保证线程安全，且<b>不得阻塞</b>（世界 tick 与 AI 调用都在等这一跳）。</p>
 *
 * @see DomainEventBus
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4a 新增：supports + onEvent；实现即注册（Bean），不收异常（容器隔离并计数）")
public interface DomainEventListener {

    /**
     * 是否接收该事件。
     *
     * <p>抛异常视为「不接收」（容器记 WARN 并跳过该订阅方），因为「判断失败」与「不关心」
     * 对发布方的后果相同，都不该中断投递链。</p>
     *
     * @param event 待投递事件（非空）
     * @return true 表示接收
     */
    boolean supports(DomainEvent event);

    /**
     * 处理事件。
     *
     * <p>不得抛受检异常（契约禁则）；运行时异常由容器逐订阅方隔离并计数，
     * <b>不影响</b>其它订阅方，也不影响发布方事务（这是 R4a 的失败策略，见施工图 §4.4）。</p>
     *
     * @param event 事件（非空）
     */
    void onEvent(DomainEvent event);
}
