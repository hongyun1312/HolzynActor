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

package com.holzyn.actor.runtime.journal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 账本旁路的健康位（R4a-A3）。
 *
 * <p><b>为什么容器需要自己的一份</b>：账本实现（world 的 {@code EventJournalService}）知道自己
 * 落库失败；而<b>容器这一侧</b>的失败发生在更早一步——序列化域事件、判定世界是否挂载。
 * 这些失败根本到不了实现里，却同样意味着「这一行没落账」。不单独记一份，
 * {@code /actuator/modules} 的 {@code journalStatus} 就会在旁路全挂的时候仍然报 OK——
 * 那是比没有状态更坏的误导。</p>
 *
 * <p><b>为什么只降不升</b>：进程内一旦写失败过，本次运行期的数据就<b>不是完整账本</b>。
 * 让状态自己回到 OK 会掩盖「中间缺了一小时」这件事；运维需要的是「重启后重新计数」，
 * 那正是本类的作用域（{@code @Component} 单例）。</p>
 */
@Component
public class JournalHealth {

    /** 降级（先于账本实现报出问题）。 */
    public static final String DEGRADED = "DEGRADED";

    /** 健康。 */
    public static final String OK = "OK";

    private static final Logger log = LoggerFactory.getLogger(JournalHealth.class);

    private final AtomicLong failures = new AtomicLong();

    private volatile LocalDateTime lastFailureAt;

    private volatile String lastFailure = "";

    /**
     * 记一次旁路失败（不抛异常：调用方已经在异常处理路径上）。
     *
     * @param eventType 事件类型（用于定位是哪类事件写不进去）
     *
     * @param cause 失败原因
     */
    public void degrade(String eventType, Throwable cause) {
        failures.incrementAndGet();
        lastFailureAt = LocalDateTime.now();
        lastFailure = eventType + ": " + (cause == null ? "unknown" : cause.toString());
        log.error("[journal] 账本旁路写入失败（已隔离，不影响业务）：type={} : {}", eventType, String.valueOf(cause));
    }

    /**
     * 是否已降级。
     *
     * @return true=本进程内至少失败过一次
     */
    public boolean degraded() {
        return failures.get() > 0;
    }

    /**
     * 状态字面量（端点直接序列化）。
     *
     * @return {@link #OK} 或 {@link #DEGRADED}
     */
    public String status() {
        return degraded() ? DEGRADED : OK;
    }

    /**
     * 失败次数。
     *
     * @return 次数
     */
    public long failures() {
        return failures.get();
    }

    /**
     * 最近一次失败的真实时刻。
     *
     * @return 时刻；未失败过为 {@code null}
     */
    public LocalDateTime lastFailureAt() {
        return lastFailureAt;
    }

    /**
     * 最近一次失败的简述（诊断用）。
     *
     * @return 简述；未失败过为空串
     */
    public String lastFailure() {
        return lastFailure;
    }
}
