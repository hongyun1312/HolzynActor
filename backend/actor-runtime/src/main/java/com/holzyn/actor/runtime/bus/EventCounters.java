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

import com.holzyn.actor.shared.kernel.DomainEventListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 域事件投递计数（R4a；施工图 §5.1 {@code bus/EventCounters}、§7.1 A4「订阅计数」）。
 *
 * <p><b>为什么计数要单独成类而不是塞进总线</b>：计数是「观测」而不是「投递」。混在一起后，
 * 任何一次排障都得分清「总线逻辑错了」还是「计数逻辑把状态带歪了」；分开之后计数只增不减、
 * 无副作用，可以放心在测试里断言。</p>
 *
 * <p><b>为什么按「订阅方类名」而不是 Bean 名记</b>：总线拿到的是实现实例，拿 Bean 名要么再查一次
 * 上下文、要么在构造期建立映射（还是得查）。类名足够回答「谁收了什么」，而模块归属由
 * 端点层按包名换算——包名与类名是同一套事实，不必再存第二份。</p>
 */
@Component
public class EventCounters {

    private final AtomicLong published = new AtomicLong();
    private final AtomicLong delivered = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();

    private final ConcurrentMap<String, AtomicLong> publishedByType = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Set<String>> typesByListener = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, AtomicLong> failuresByListener = new ConcurrentHashMap<>();

    /**
     * 记录一次发布。
     *
     * @param eventType 事件类型名（非空）
     */
    public void recordPublish(String eventType) {
        published.incrementAndGet();
        publishedByType.computeIfAbsent(eventType, key -> new AtomicLong()).incrementAndGet();
    }

    /**
     * 记录一次成功投递。
     *
     * @param listener 订阅方实例（非空）
     * @param eventType 事件类型名（非空）
     */
    public void recordDelivery(DomainEventListener listener, String eventType) {
        delivered.incrementAndGet();
        String listenerName = listener.getClass().getName();
        typesByListener.computeIfAbsent(listenerName, key -> ConcurrentHashMap.newKeySet()).add(eventType);
    }

    /**
     * 记录一次投递失败（订阅方抛异常，已被总线隔离）。
     *
     * @param listener 订阅方实例（非空）
     * @param eventType 事件类型名（非空）
     */
    public void recordFailure(DomainEventListener listener, String eventType) {
        failed.incrementAndGet();
        String listenerName = listener.getClass().getName();
        typesByListener.computeIfAbsent(listenerName, key -> ConcurrentHashMap.newKeySet()).add(eventType);
        failuresByListener.computeIfAbsent(listenerName, key -> new AtomicLong()).incrementAndGet();
    }

    /**
     * 已发布事件总数。
     *
     * @return 计数
     */
    public long published() {
        return published.get();
    }

    /**
     * 成功投递次数（一个事件投给 N 个订阅方记 N 次）。
     *
     * @return 计数
     */
    public long delivered() {
        return delivered.get();
    }

    /**
     * 失败投递次数。
     *
     * @return 计数
     */
    public long failed() {
        return failed.get();
    }

    /**
     * 按事件类型的发布次数（按类型名排序，便于日志与断言稳定）。
     *
     * @return 类型名 → 次数
     */
    public Map<String, Long> publishedByType() {
        Map<String, Long> snapshot = new TreeMap<>();
        publishedByType.forEach((type, count) -> snapshot.put(type, count.get()));
        return snapshot;
    }

    /**
     * 订阅方类名 → 收到过的事件类型集合（排序后返回，便于断言稳定）。
     *
     * @return 订阅方 → 事件类型
     */
    public Map<String, Set<String>> typesByListener() {
        Map<String, Set<String>> snapshot = new TreeMap<>();
        typesByListener.forEach((listener, types) -> snapshot.put(listener, Set.copyOf(types)));
        return snapshot;
    }

    /**
     * 订阅方类名 → 失败次数（只含失败过的订阅方）。
     *
     * @return 订阅方 → 失败次数
     */
    public Map<String, Long> failuresByListener() {
        Map<String, Long> snapshot = new TreeMap<>();
        failuresByListener.forEach((listener, count) -> snapshot.put(listener, count.get()));
        return snapshot;
    }

    /**
     * 汇总视图（日志与端点用；一次拷贝，不做实时视图）。
     *
     * @return 汇总
     */
    public EventStats stats() {
        return new EventStats(published(), delivered(), failed(), publishedByType(), typesByListener());
    }

    /**
     * 事件计数汇总。
     *
     * @param published 发布总数
     * @param delivered 成功投递次数
     * @param failed 失败投递次数
     * @param byType 类型 → 发布次数
     * @param byListener 订阅方 → 收到过的事件类型
     */
    public record EventStats(
            long published,
            long delivered,
            long failed,
            Map<String, Long> byType,
            Map<String, Set<String>> byListener) {

        /** 便捷构造：空计数（测试与端点占位用）。 */
        public EventStats() {
            this(0L, 0L, 0L, new LinkedHashMap<>(), new LinkedHashMap<>());
        }
    }
}
