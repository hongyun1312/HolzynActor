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

package com.holzyn.actor.runtime.bus;

import com.holzyn.actor.shared.kernel.DomainEventBus;
import com.holzyn.actor.shared.kernel.DomainEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Objects;
import com.holzyn.actor.shared.event.DomainEvent;

/**
 * 进程内域事件总线（R4a；施工图 §4.3）。
 *
 * <p><b>投递顺序</b>：按订阅方的 Spring {@code @Order}（缺省即声明顺序）依次同步调用。
 * 不并行——并行会让「同一事件的两个订阅方谁先写库」变成掷骰子，而账本与回放要求可复现。</p>
 *
 * <p><b>异常隔离</b>：每个订阅方单独 try/catch。为什么不把异常抛给发布方：域事件的主要订阅方是
 * 观测/账本这类<b>旁路</b>，它们出问题不该让世界推进失败（施工图 §4.4 的 fail-open 同口径）；
 * 代价是异常只能靠日志 + 计数发现，所以这里 ERROR 日志带齐 {@code type / listener / projectId}。</p>
 *
 * <p><b>为什么用 {@link ObjectProvider} 而不是 {@code List<DomainEventListener>}</b>：
 * 构造函数注入 {@code List<T>} 在没有候选 Bean 时会失败（启动即炸，而「暂时没有订阅方」是完全
 * 合法的状态）；{@code ObjectProvider} 既允许零候选，也允许运行期后注册，且每次发布现取
 * ——订阅方是一张很短的表，这点开销远小于「缓存了旧列表导致新订阅方收不到事件」的风险。</p>
 *
 * <p><b>不做什么</b>：不做异步、不做重试、不做事务后置、不落库。事务提交后投递（{@code @TransactionalEventListener}
 * 那种语义）属于 R7 的议题；R4a 的验收是「可回放」，同事务同步投递才可能让账本与业务同生共死。</p>
 */
@Component
public class InProcessEventBus implements DomainEventBus {

    private static final Logger log = LoggerFactory.getLogger(InProcessEventBus.class);

    private final ObjectProvider<DomainEventListener> listeners;

    private final EventCounters counters;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param listeners 订阅方（允许为空）
     * @param counters 投递计数
     */
    public InProcessEventBus(ObjectProvider<DomainEventListener> listeners, EventCounters counters) {
        this.listeners = listeners;
        this.counters = counters;
    }

    @Override
    public void publish(DomainEvent event) {
        Objects.requireNonNull(event, "event 不得为空（发布 null 事件说明调用方逻辑有洞）");
        String type = event.type();
        counters.recordPublish(type);
        // R4a-A3：账本旁路依赖「与业务同事务」。域事件若在无事务上下文发布，账本行会单独提交，
        // 与业务非强一致（业务回滚了账还在）。不是错误——有些纯读场景本来就该发事件——但值得留痕，
        // 否则「账本多了一行」会被当成账本 bug 去查。容器事件（启动期）天然无事务，排除。
        if (event.projectId() != DomainEvent.CONTAINER_SCOPE
                && !TransactionSynchronizationManager.isActualTransactionActive()) {
            log.warn("[bus] 域事件在无事务上下文中发布（账本将单独提交）：type={} projectId={}",
                    type, event.projectId());
        }
        List<DomainEventListener> targets = listeners.orderedStream().toList();
        if (targets.isEmpty()) {
            log.debug("[bus] 事件无订阅方：type={} projectId={}", type, event.projectId());
            return;
        }
        for (DomainEventListener listener : targets) {
            if (!supports(listener, event, type)) {
                continue;
            }
            try {
                listener.onEvent(event);
                counters.recordDelivery(listener, type);
            } catch (RuntimeException ex) {
                counters.recordFailure(listener, type);
                log.error("[bus] 订阅方处理失败（已隔离，不影响发布方）：type={} listener={} projectId={}",
                        type, listener.getClass().getName(), event.projectId(), ex);
            }
        }
    }

    /**
     * 当前注册的订阅方数量（诊断用）。
     *
     * @return 订阅方数量
     */
    public int listenerCount() {
        return listeners.orderedStream().toList().size();
    }

    private boolean supports(DomainEventListener listener, DomainEvent event, String type) {
        try {
            return listener.supports(event);
        } catch (RuntimeException ex) {
            counters.recordFailure(listener, type);
            log.warn("[bus] 订阅方 supports 判定失败（按不接收处理）：type={} listener={}",
                    type, listener.getClass().getName(), ex);
            return false;
        }
    }
}
