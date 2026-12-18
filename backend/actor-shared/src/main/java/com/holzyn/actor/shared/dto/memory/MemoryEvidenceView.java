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

package com.holzyn.actor.shared.dto.memory;

import com.holzyn.actor.shared.dto.decision.DecisionLogView;
import java.time.LocalDateTime;

/**
 * 记忆**证据行**的只读快照（新增；{@code MemoryQueryPort#memoriesOf} 的返回元素）。
 *
 * <p><b>与 {@link MemoryEntryView} 的分工</b>：那条是「注入/召回」用的窄视图（6 列）；
 * 这条是「反思与规划取证」用的证据视图——反思要把一行记忆当作论据，需要知道它<b>什么时候写的、
 * 上次什么时候被想起、出自哪条决策路径</b>，否则「三天前的旧反思」与「刚写完的反思」长得一样，
 * 证据链就断了。两条视图刻意不合并：合并后注入路径也会被迫携带三个它不用的列。</p>
 *
 * <p><b>为什么没有 {@code stale}</b>：过期与否依赖世界时钟（游戏日），是调用方按当前时钟算出来的
 * 判断，不是记忆行的固有属性。把布尔值放进快照会让「同一行在不同时刻读出来不一样」变成数据问题。</p>
 *
 * @param memoryId 记忆行主键
 *
 * @param type 记忆类型（semantic / episodic / reflection / plan …）
 *
 * @param content 正文
 *
 * @param importance 重要度（1~5，历史数据可能为空）
 *
 * @param createdAt 创建时刻
 *
 * @param lastAccessAt 上次被回想时刻（可空＝从未回想）
 *
 * @param decisionSource 产出这条记忆的决策来源（可空＝旧路径视为 AI 产出）
 */
public record MemoryEvidenceView(
        Long memoryId,
        String type,
        String content,
        Integer importance,
        LocalDateTime createdAt,
        LocalDateTime lastAccessAt,
        String decisionSource) {

    // ==================== 过渡期 bean 别名（收口时删） ====================

    /*
     * 与 DecisionLogView 同一条处置：时间性审计原先直接拿记忆实体算「真实年龄 vs 有效年龄」，
     * 调用点写的是 getCreatedAt()/getLastAccessAt()/getContent()/getType()。
     * 别名只做转发、不引入状态，把「ops 不再 import memory 实体」这件事与
 * 「逐个重写访问器」解耦； 改成 record 访问器后删除。
     */

    /** 创建时刻（{@link #createdAt()} 的 bean 别名）。 */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** 上次被回想时刻（{@link #lastAccessAt()} 的 bean 别名）。 */
    public LocalDateTime getLastAccessAt() {
        return lastAccessAt;
    }

    /** 正文（{@link #content()} 的 bean 别名）。 */
    public String getContent() {
        return content;
    }

    /** 记忆类型（{@link #type()} 的 bean 别名）。 */
    public String getType() {
        return type;
    }
}
