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

package com.holzyn.actor.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 定时任务线程池（P6 验收遗留项：维护型 AI 不该堵住世界推进）。
 *
 * <p><b>问题现场</b>：Spring Boot 默认给 {@code @Scheduled} 的是<b>单线程</b>调度器
 * （{@code scheduling-1}）。本项目有 17 个维护任务（记忆蒸馏 / 分层迁移 / 知识生命周期 /
 * 日志保留……），其中记忆蒸馏会同步调一次 AI。P6 七日跑里实测：两次 {@code scene=memory_distill}
 * 分别占住 {@code [scheduling-1]} 3.3s 与 5.3s，期间世界推进扫描（同一线程池）只能排队。</p>
 *
 * <p><b>为什么不是把 AI 调用改成异步</b>：这些任务本身就需要「跑完再写下一次水位」，
 * 改成异步会把「跑没跑完」变成不可观测；而世界推进与维护任务之间本来就没有顺序依赖，
 * 只要它们不共用一条线程即可。给调度器一个池，问题从根上消失，单测与证据口径都不变。</p>
 *
 * <p>池大小走配置（{@code holzyn.actor.scheduling.pool-size}）：单活动世界模型下 4 条足够
 * （世界推进 1 条 + 维护任务并发 3 条），线程名前缀保留 {@code scheduling-}，
 * 既有日志检索口径（按线程名过滤）不受影响。</p>
 *
 * <p><b>命名必须叫 taskScheduler</b>：{@code @Scheduled} 与 Spring Boot 的自动配置都按这个
 * bean 名取调度器；换个名字会同时出现两个调度器，任务落到哪个池取决于装配顺序。</p>
 */
@Configuration
public class SchedulerPoolConfig {

    /** 调度线程池大小（下界 2：至少要能「世界推进 + 维护任务」并行）。 */
    private final int poolSize;

    /**
     * 构造配置。
     *
     * @param poolSize 线程池大小（{@code holzyn.actor.scheduling.pool-size}，默认 4）
     */
    public SchedulerPoolConfig(@Value("${holzyn.actor.scheduling.pool-size:4}") int poolSize) {
        this.poolSize = Math.max(2, poolSize);
    }

    /**
     * 调度器（覆盖 Spring Boot 默认的单线程实现）。
     *
     * @return 线程池调度器
     */
    @Bean(name = "taskScheduler", destroyMethod = "shutdown")
    public TaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(poolSize);
        scheduler.setThreadNamePrefix("scheduling-");
        scheduler.setRemoveOnCancelPolicy(true);
        // 关应用时等正在跑的维护任务收尾：中断在 AI 调用中间会留下半条记忆/半份报告
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(15);
        scheduler.initialize();
        return scheduler;
    }
}
