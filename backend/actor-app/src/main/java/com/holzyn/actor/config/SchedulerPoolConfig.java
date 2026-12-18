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
 * Thread pool for scheduled tasks, which came out of the P6 acceptance work because maintenance AI must not block world
 * advancement.
 *
 * Spring Boot gives @Scheduled a single-threaded scheduler by default, named scheduling-1. This project has seventeen
 * maintenance tasks covering memory distillation, tier migration, knowledge lifecycle, and log retention, and memory
 * distillation calls AI synchronously. During the seven-day P6 run, two scene=memory_distill calls held the scheduling-1
 * thread for 3.3 and 5.3 seconds, and the world advancement scan, which shares that pool, could only queue behind them.
 *
 * Making the AI calls asynchronous would not help, because these tasks need to finish before the next watermark is
 * written and asynchronous execution would make completion unobservable. World advancement and maintenance tasks have no
 * ordering dependency at all, so it is enough that they stop sharing one thread. Giving the scheduler a pool removes the
 * problem at its root without changing unit tests or the evidence format.
 *
 * The pool size comes from holzyn.actor.scheduling.pool-size, and four threads suffice for the single-active-world model,
 * with one for world advancement and three for concurrent maintenance. The thread name prefix stays scheduling-, so
 * existing log searches that filter by thread name keep working.
 *
 * The bean must be named taskScheduler because @Scheduled and the Spring Boot auto-configuration both look the scheduler
 * up by that name. Any other name results in two schedulers, and which pool a task lands in then depends on assembly
 * order.
 */
@Configuration
public class SchedulerPoolConfig {

    /** Scheduling pool size, with a lower bound of two so that world advancement and maintenance can run in parallel. */
    private final int poolSize;

    /**
     * Creates the configuration with the requested pool size from holzyn.actor.scheduling.pool-size, which defaults to
     * four and is raised to the lower bound of two when smaller.
     */
    public SchedulerPoolConfig(@Value("${holzyn.actor.scheduling.pool-size:4}") int poolSize) {
        this.poolSize = Math.max(2, poolSize);
    }

    /**
     * Scheduler that replaces the single-threaded default of Spring Boot.
     */
    @Bean(name = "taskScheduler", destroyMethod = "shutdown")
    public TaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(poolSize);
        scheduler.setThreadNamePrefix("scheduling-");
        scheduler.setRemoveOnCancelPolicy(true);
        // Let running maintenance tasks finish when the application shuts down: interrupting an AI call leaves half a
        // memory entry or half a report behind.
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(15);
        scheduler.initialize();
        return scheduler;
    }
}
