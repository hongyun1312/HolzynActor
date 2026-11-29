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

package com.holzyn.actor.domain.memory.common;

import java.time.LocalDateTime;

/**
 * 记忆时效口径（recency 基准 + staleness 判定），纯静态、无状态、可直测。
 *
 * <p><b>为什么从 {@code AgentMemoryService} 挪出来</b>：这两个函数是「记忆时效」这一条口径本身，
 * 而它的调用方有两个——写入/检索侧的 {@code AgentMemoryService} 与注入侧的 {@code MemoryInjectorService}。
 * 挪进记忆构件前那段代码靠 `import legacy 服务的静态方法` 复用，等于让注入侧为了两行算术依赖一个
 * 2,173 行的服务（而那服务正因为依赖对话实体留在 legacy）。口径放公共层后，两个调用方都只依赖它，
 * 也不再出现「同一公式两处实现」的漂移风险。</p>
 *
 * <p><b>{@code basis} 为什么用字符串而不是枚举</b>：它是配置项
 * （{@code holzyn.actor.memory.recency-basis}），Spring 松散绑定给出来的就是字符串；
 * 枚举化会让「配置写错」从「静默回退 event」变成「启动失败」——这里刻意保留 legacy 的宽容口径。</p>
 */
public final class MemoryRecency {

    /** recency 基准=最近检索命中时间（{@code access}）；其余取值一律按事件时间。 */
    private static final String BASIS_ACCESS = "access";

    private MemoryRecency() {
    }

    /**
     * recency 的时间基准（V1.1.4）：{@code event}=事件发生时间（created_at，默认）；
     * {@code access}=最近检索命中时间。
     *
     * <p>{@code last_access_at} 的语义是「上次被检索」，不是「上次发生」——用它做衰减
     * 会把旧事反复刷新成新事。</p>
     *
     * @param basis 基准口径（{@code event} / {@code access}；可空 → 按 event）
     *
     * @param createdAt 创建时间（事件发生时间）
     *
     * @param lastAccessAt 最近检索命中时间（可空）
     *
     * @return 衰减基准时刻
     */
    public static LocalDateTime recencyBase(String basis, LocalDateTime createdAt, LocalDateTime lastAccessAt) {
        if (BASIS_ACCESS.equalsIgnoreCase(basis == null ? "" : basis.trim())) {
            return lastAccessAt != null ? lastAccessAt : createdAt;
        }
        return createdAt;
    }

    /**
     * R3 staleness 纯逻辑：是否超 {@code afterDays} 个游戏日未复核。
     *
     * @param baseGameDay 上次复核所在游戏日编号（floorDiv(gameHour, 24)）
     *
     * @param nowGameDay 当前游戏日编号
     *
     * @param afterDays 超期阈值（游戏日）
     *
     * @return true 表示超期
     */
    public static boolean staleByGameDays(long baseGameDay, long nowGameDay, int afterDays) {
        return nowGameDay - baseGameDay >= afterDays;
    }
}
