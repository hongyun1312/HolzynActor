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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.port.WorldContextPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 个人层调度器：按真实时间给每个在读角色推一次节拍。
 *
 * <p><b>为什么不用 {@code @Scheduled}</b>：仓库的治理规则要求每个 {@code @Scheduled} 后台任务都经
 * 世界闸门（世界未挂载时零写入、零 AI）。陪伴的个人层恰恰要在"没有世界"时照常运行——陪伴空间不需要
 * 任何项目。用它自己的单线程调度器，语义就对了：世界在不在都与她这一天无关。</p>
 *
 * <p><b>为什么是单线程</b>：一次节拍里可能发生模型调用（主动消息、日记）。并发跑多个角色会同时打满
 * AI 预算，也会让日志与"谁先说了话"难以解释。单线程 + 每个角色幂等键，已经足够。</p>
 *
 * <p><b>为什么失败不影响下一轮</b>：循环体里每个角色各自捕获异常。一次数据库抖动不该让调度器线程死掉
 * ——线程死掉之后不会有任何告警，用户只会发现"她好几天没动静了"。</p>
 *
 * <p><b>为什么整轮节拍要显式进目录库上下文</b>：陪伴角色的表（{@code cmp.*}）只存在于目录库，而默认路由是
 * "当前挂载世界"——HTTP 侧靠 {@code /api/companions/**} 的路径规则兜住了，后台线程没有这层兜底。
 * 挂了世界之后，本线程的每一条陪伴查询都会被路由到世界库，症状是每分钟一条
 * 「Schema "cmp" not found」并且她永远不推进。个人层的语义本来就是"世界在不在都与她无关"，
 * 所以这里显式声明为目录库上下文，而不是去猜"现在挂了哪个世界"。</p>
 *
 * <p>所属模块：domain/companion（陪伴角色的个人层）</p>
 */
public class CompanionLifeScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(CompanionLifeScheduler.class);

    /** 启动后第一次节拍的延迟：让应用先把 Web 层与迁移跑完。 */
    private static final long INITIAL_DELAY_MS = 20_000L;

    private final CompanionProfileService profiles;
    private final CompanionLifeTicker ticker;
    private final CompanionLifeSettings settings;
    private final boolean enabled;

    /** 目录库上下文切换（陪伴数据住在目录库；未装配时按当前线程原有上下文执行） */
    private final WorldContextPort worldContext;

    private final AtomicBoolean running = new AtomicBoolean(false);

    private ScheduledExecutorService executor;

    /**
     * 构造调度器。
     *
     * @param profiles 角色主档服务（取全部在读角色）
     *
     * @param ticker 节拍编排
     *
     * @param settings 节拍参数
     *
     * @param enabled 是否随插件启用（插件关闭时不启动）
     *
     * @param worldContext 目录库上下文切换（个人层与是否挂载世界无关）
     */
    public CompanionLifeScheduler(CompanionProfileService profiles, CompanionLifeTicker ticker,
                                  CompanionLifeSettings settings, boolean enabled,
                                  WorldContextPort worldContext) {
        this.profiles = profiles;
        this.ticker = ticker;
        this.settings = settings;
        this.enabled = enabled;
        this.worldContext = worldContext;
    }

    @Override
    public void start() {
        if (!enabled || running.getAndSet(true)) {
            return;
        }
        // 模块唯一的生命周期入口：启动即跑一次人设模板升级。模板加维之后，老角色不该永远停在旧版设定上；
        // 失败只记一行 WARN——升级不成功最多是人设旧一点，不能让整个个人层不跑。
        // 升级读的是 cmp.companion：启动线程同样没有路径规则兜底，必须显式进目录库上下文。
        try {
            if (worldContext == null) {
                profiles.upgradeTemplatePersonas();
            } else {
                worldContext.runAsGlobal(profiles::upgradeTemplatePersonas);
            }
        } catch (RuntimeException e) {
            log.warn("[companion] 人设模板升级失败（不影响后续节拍）：{}", e.getMessage());
        }
        // 守护线程：进程退出时不该被一个"每分钟醒来一次"的任务拖住。
        executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "companion-life");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(this::tickAll, INITIAL_DELAY_MS,
                settings.tickIntervalMs(), TimeUnit.MILLISECONDS);
        log.info("[companion] 个人层调度器已启动（间隔 {} ms）", settings.tickIntervalMs());
    }

    @Override
    public void stop() {
        if (!running.getAndSet(false)) {
            return;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        log.info("[companion] 个人层调度器已停止");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    /**
     * 全部在读角色各推进一次（供测试直接调用）。
     *
     * @param nowEpochMs 本次节拍的时刻（Unix 毫秒）
     */
    public void tickAll(long nowEpochMs) {
        if (worldContext == null) {
            tickEach(nowEpochMs);
            return;
        }
        worldContext.runAsGlobal(() -> tickEach(nowEpochMs));
    }

    /**
     * 逐个角色推进（调用方负责上下文与异常兜底）。
     *
     * @param nowEpochMs 本次节拍的时刻（Unix 毫秒）
     */
    private void tickEach(long nowEpochMs) {
        List<CompanionProfile> all;
        try {
            all = profiles.listActive();
        } catch (RuntimeException e) {
            log.warn("[companion] 读取在读角色失败（跳过本轮）：{}", e.getMessage());
            return;
        }
        for (CompanionProfile profile : all) {
            try {
                ticker.tick(profile.getId(), nowEpochMs);
            } catch (RuntimeException e) {
                log.warn("[companion] 节拍异常：companion={} : {}", profile.getId(), e.getMessage());
            }
        }
    }

    private void tickAll() {
        try {
            tickAll(System.currentTimeMillis());
        } catch (RuntimeException e) {
            // 循环体自己已兜异常；这一层兜的是"取时间/取角色列表"这类意外。
            log.warn("[companion] 本轮节拍异常：{}", e.getMessage());
        }
    }
}
