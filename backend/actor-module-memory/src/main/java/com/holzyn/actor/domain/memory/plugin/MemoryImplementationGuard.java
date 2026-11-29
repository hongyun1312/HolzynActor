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

package com.holzyn.actor.domain.memory.plugin;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * 记忆实现选择的启动校验与自述（B2）。
 *
 * <p><b>为什么需要它</b>：{@code @ConditionalOnProperty} 在值拼错时的行为是「两个实现都不装配」——
 * 不报错、不警告，只是 {@link com.holzyn.actor.shared.port.MemoryPort} 这个 Bean 消失了。
 * 如果消费方用的是可选注入（{@code @Autowired(required = false)}，本仓的既有风格），
 * 结果就是<b>记忆写入静默失效</b>；这正是 AGENTS.md §8.5.8 记的那类事故
 * （环境变量写错 → 判定层 fail-closed 静默、AI 零调用且无告警）。</p>
 *
 * <p>所以这里把「配置值合法」变成启动期硬约束，并把最终选中的实现打进启动日志——
 * 排查「记忆怎么不落库了」时，第一眼就能看到当前挂的是哪个实现。</p>
 */
@Component
public class MemoryImplementationGuard {

    private static final Logger log = LoggerFactory.getLogger(MemoryImplementationGuard.class);

    /** 已知取值：legacy（默认/落库）｜ephemeral（进程内演练）｜life（生活记忆实现）。 */
    private static final Set<String> KNOWN = Set.of("legacy", "ephemeral", "life");

    /** 记忆实现选择（默认 legacy = 行为与迁移前一致）。 */
    @Value("${holzyn.actor.plugins.memory.implementation:legacy}")
    private String implementation;

    /**
     * 启动校验：非法取值直接失败；合法取值打印自述（ephemeral 额外 WARN）。
     *
     * <p> 起随 memory 构件下沉，原先与测试同包（{@code void}）的可见性放宽为 {@code public}：
     * 测试仍在 {@code actor-app} 的 {@code transition.memory} 包（B11 才随测试归位搬走），
     * 跨包调用 {@code @PostConstruct} 方法只能开放可见性。</p>
     */
    @PostConstruct
    public void verify() {
        String name = implementation == null ? "legacy" : implementation.trim().toLowerCase(Locale.ROOT);
        if (!KNOWN.contains(name)) {
            throw new IllegalStateException("holzyn.actor.plugins.memory.implementation 取值非法：'"
                    + implementation + "'（可选 " + KNOWN + "）。"
                    + "非法值会让两个 MemoryPort 实现都不装配，记忆写入静默失效——因此这里直接拒绝启动。");
        }
        if ("ephemeral".equals(name)) {
            log.warn("[plugin][memory] MemoryPort 实现 = ephemeral（进程内演练实现：不落库、不调 AI、重启即失）。"
                    + "它只用于验证「契约可替换」，禁止用于真实世界。");
        } else if ("life".equals(name)) {
            log.info("[plugin][memory] MemoryPort 实现 = life（生活记忆：情节/时刻/印象/未完成/日记，"
                    + "写入 mnd.life_* 表；旧记忆表保持只读不写）");
        } else {
            log.info("[plugin][memory] MemoryPort 实现 = legacy（遗留实现桥接：AgentMemoryService 落库，行为与迁移前一致）");
        }
    }
}
