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
 * 域事件发布契约（R4a；设计文档 §5.2、施工图 §4.3）。
 *
 * <p><b>为什么不用 Spring 的 {@code ApplicationEventPublisher}</b>：事件类型会被 Spring 泛型擦成
 * {@code Object}，发布/订阅计数、投递顺序、异常隔离都得自己再包一层；更关键的是让插件直接依赖
 * Spring 事件设施，等于把「模块之间怎么说话」这件事交给框架——{@code shared} 是纯契约，
 * 不允许出现 Spring 类型（{@code ContractGuardTest} 的依赖纯净性会直接红）。</p>
 *
 * <p><b>投递语义（R4a 定死，R7 才可能重议）</b>：同步、在发布方线程与事务内。异步会引入
 * 「事件已经发了但事务回滚」的窗口，而 R4 的验收是「可回放」而不是「高吞吐」。订阅方要写库，
 * 自己开事务（{@code app} 层），不在总线里开。</p>
 *
 * <p><b>异常隔离</b>：某个订阅方抛异常不得让发布方失败（否则一个观测旁路就能拖垮世界推进）。
 * 实现负责逐订阅方 try/catch + ERROR 日志 + 计数，本契约只承诺「调用返回即已尽力投递」。</p>
 *
 * @see DomainEventListener
 * @see DomainEvent
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4a 新增：只 publish；路由/过滤/事务语义由 runtime 的 InProcessEventBus 承担")
public interface DomainEventBus {

    /**
     * 发布一个域事件。
     *
     * <p>本方法不声明受检异常（契约约束）：投递失败一律降级为日志与计数，
     * 不把「账本/观测旁路」的故障升级成业务故障。</p>
     *
     * @param event 事件（非空；容器级事件的 {@code projectId} 为
     *              {@link DomainEvent#CONTAINER_SCOPE}）
     */
    void publish(DomainEvent event);
}
