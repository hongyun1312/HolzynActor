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

package com.holzyn.actor.domain.ops.journal.api;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.kernel.JournalStats;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 账本回放只读端点（R4a-A3；施工图 §6.4）。
 *
 * <p><b>为什么这两个端点在 ops 而不在 world</b>：账本的<b>写</b>属于 world（它是表的所有者），
 * 而回放与水位是<b>运维视角的读</b>——「改了记忆策略后角色是否更真实」是评估问题，不是世界问题。
 * 放在 ops 之后，world 不必为了「给运维看」而暴露控制器，ops 也不必依赖 world 的实现类：
 * 两侧都只认 {@code shared.kernel.EventJournal}。</p>
 *
 * <p><b>为什么返回 {@link JournalEntry} 而不是实体</b>：实体带着 JPA 的托管状态与全部列
 * （含未被回放消费的字段），直接序列化出去等于把库结构变成对外契约。契约记录只有 9 个字段，
 * 且不含主键与写入时刻——外部拿不到「伪造账本时间」的入口。</p>
 *
 * <p><b>为什么不在控制器上加 {@code @Transactional}</b>：事务边界属于服务（{@code replay} 自带
 * {@code readOnly}）。控制器上再加一层会让事务跨越 Jackson 序列化，把一次读拖成「读 + 写响应」
 * 的长事务——曾经有过「控制器事务包住 SSE 流」的事故，同样的坑不踩第二次。</p>
 *
 * <p><b>为什么 {@code limit} 在控制器不封顶</b>：封顶只有一处（{@code EventJournalService}
 * 按 {@code holzyn.actor.journal.replay-max-rows} 钳制）。在两层各写一个上限，改配置时必然漏一处，
 * 于是「配了 5000 却能拿 100000」这种问题只会在压测时暴露。</p>
 */
@RestController
@RequestMapping("/api/ops/journal")
@RequiredArgsConstructor
public class JournalReplayController {

    /** 回放默认条数（不传 {@code limit} 时）。 */
    private static final int DEFAULT_REPLAY_LIMIT = 1_000;

    /** 账本契约（world 提供）。 */
    private final EventJournal eventJournal;

    /**
     * 按时间窗回放账本（升序）。
     *
     * <p>{@code toGameSecond} 不传表示「到最新一行」：回放工具最常见的用法是「从某一刻往后看」，
     * 逼调用方自己填一个「足够大的数」只会让人填 {@code 999999999} 然后忘记它已经过期。</p>
     *
     * @param projectId 项目 ID（必填）
     *
     * @param fromGameSecond 起始游戏秒（含；默认 0 = 从有账本开始）
     *
     * @param toGameSecond 结束游戏秒（含；可空 = 不限）
     *
     * @param limit 最多返回条数（默认 1000；服务按配置钳制）
     *
     * @return 账本行（按 {@code (game_second, id)} 升序）
     */
    @GetMapping("/replay")
    public R<List<JournalEntry>> replay(@RequestParam long projectId,
                                        @RequestParam(defaultValue = "0") long fromGameSecond,
                                        @RequestParam(required = false) Long toGameSecond,
                                        @RequestParam(defaultValue = "" + DEFAULT_REPLAY_LIMIT) int limit) {
        long to = toGameSecond == null ? Long.MAX_VALUE : toGameSecond;
        List<JournalEntry> entries = new ArrayList<>();
        eventJournal.replay(projectId, fromGameSecond, to, limit, entries::add);
        return R.ok(entries);
    }

    /**
     * 某世界的账本水位与健康。
     *
     * <p>降级位（{@code degraded}）与失败次数是<b>进程级</b>的，与 {@code projectId} 无关——
     * 它们回答「账本现在在报错吗」，而 {@code totalRows}/{@code minGameSecond}/{@code maxGameSecond}
     * 回答「这个世界记到哪儿了」。</p>
     *
     * @param projectId 项目 ID（必填）
     *
     * @return 水位与健康
     */
    @GetMapping("/stats")
    public R<JournalStats> stats(@RequestParam long projectId) {
        return R.ok(eventJournal.stats(projectId));
    }
}
