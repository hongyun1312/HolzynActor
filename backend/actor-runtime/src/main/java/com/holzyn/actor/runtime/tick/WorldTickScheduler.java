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

package com.holzyn.actor.runtime.tick;

import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.port.WorldActionDispatchPort;
import com.holzyn.actor.shared.port.WorldAdvancePort;
import com.holzyn.actor.shared.port.WorldGatePort;
import com.holzyn.actor.shared.view.ActionDispatchReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 世界 tick 调度器（R4a-A2 建立；P5 收口）——世界推进、到期行动、账本维护的<b>唯一定时入口</b>。
 *
 * <p><b>搬触发，不搬逻辑</b>：本类从 agent 的 {@code EngineScheduler} 迁来，迁的只是
 * 「什么时候跑」。「怎么推进」归 world（经 {@link WorldAdvancePort}），
 * 「到期的行动怎么办」也归 world（经 {@link WorldActionDispatchPort}）——
 * <b>容器决定节拍，插件决定内容</b>。</p>
 *
 * <p><b>P5 为什么把依赖从 9 个砍到 4 个</b>：迁移前这里自己扫 `actor_action_plan`、
 * 自己按角色解析项目、自己读时钟判暂停、自己判实时决策是否激活，再经 `ActionExecutionPort`
 * （owner=agent）或裁决门执行（路线图 B-05）。四个 owner 分属三个引擎，实现却在容器里，
 * 于是一条负向承诺（「暂停/未激活的世界里角色不行动」）的细节散在三个端口的语义里：
 * 谁收窄一次契约都可能改坏它，而改坏的现场看起来完全正常。现在这四件事全部搬进
 * {@code DueActionDispatchService}（world），容器只剩「扫 / 派发 / 维护」三类触发。</p>
 *
 * <p><b>现在的 4 个依赖全是世界引擎或共享内核的契约</b>：{@link WorldGatePort}（世界闸门）、
 * {@link WorldAdvancePort}（推进）、{@link WorldActionDispatchPort}（到期行动）、
 * {@link EventJournal}（账本维护）。容器主源码因此<b>零角色引擎端口 import</b>，
 * 由 {@code SchedulerOwnershipTest} 源码扫描守住。反过来说：如果哪天要在本类里 import
 * 任何角色引擎的端口或 {@code domain.*}，说明契约又漏了，应该去补端口，
 * 而不是让容器认识业务类（施工图 §4.1 边界三原则之二）。</p>
 *
 * <p><b>为什么仍然挂 {@link WorldGatePort}</b>：未挂载世界时默认路由回落到目录库，而
 * {@code actor_action_plan} 这类两库同构表会被当成世界表去扫——那不是「读不到」，是「读到错的还继续执行」。
 * 定时任务是这条规则最容易被绕过的地方（没人会手动调它），所以三个入口都必须经闸门
 * （{@code WorldScheduledGateTest} 逐类扫描 {@code @Scheduled} 源码来守这条）。</p>
 *
 * <p><b>三个 {@code @Scheduled}</b>：世界推进扫描（12.5 真实秒）、到期行动派发（60 秒）、
 * 账本保留维护（每日一次，A3 加入）。三个都同经 {@link WorldGatePort}——「世界未挂载就零动作」
 * 是同一个正确性要求，不该因为任务种类不同而有两套写法。全部落在<b>本类</b>，
 * 所以受闸门的定时任务类数仍是 8（{@code WorldScheduledGateTest} 的口径按类、不按方法）。</p>
 */
@Component
public class WorldTickScheduler {

    private static final Logger log = LoggerFactory.getLogger(WorldTickScheduler.class);

    /** 世界闸门（世界未挂载时三个定时入口必须直接返回） */
    private final WorldGatePort worldGate;

    /** 世界推进契约（批量、按速率、后台） */
    private final WorldAdvancePort worldAdvance;

    /** 到期行动派发契约（P5 / P167：查找/暂停/激活/裁决/执行全在 world） */
    private final WorldActionDispatchPort actionDispatch;

    /**
     * 账本契约（R4a-A3：第三个 {@code @Scheduled} 的入口）。
     *
     * <p><b>为什么保留维护（删超期行）由容器触发</b>：它属于「什么时候干活」，与推进/派发同源。
     * 让 world 自己再开一个 {@code @Scheduled} 会多一个受闸门的定时任务类（8 → 9），
     * 把「全仓定时任务都挂闸门」这条断言的口径搞乱；而 {@link EventJournal}
     * 已经把「维护一次」暴露成契约方法（{@code maintain()}），容器不需要认识账本实体。</p>
     */
    private final EventJournal journal;

    /** 世界推进扫描开关（默认 true） */
    private final boolean worldScanEnabled;

    /** 到期行动派发开关（默认 true） */
    private final boolean actionExecuteEnabled;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * <p>两个开关用构造参数 {@code @Value} 注入而不是字段：字段注入会让「构造出来的实例」
     * 与「Spring 装配的实例」行为不同（字段为 {@code false} 时定时任务永远不跑），
     * 而单测只能靠反射补——那正是 {@code EngineSchedulerTest} 里
     * {@code ReflectionTestUtils.setField(..., "worldScanEnabled", true)} 的由来。</p>
     *
     * @param worldGate 世界闸门
     *
     * @param worldAdvance 世界推进契约
     *
     * @param actionDispatch 到期行动派发契约
     *
     * @param journal 账本契约（保留维护入口）
     *
     * @param worldScanEnabled 世界推进扫描开关
     *
     * @param actionExecuteEnabled 到期行动派发开关
     */
    public WorldTickScheduler(WorldGatePort worldGate,
                              WorldAdvancePort worldAdvance,
                              WorldActionDispatchPort actionDispatch,
                              EventJournal journal,
                              @Value("${holzyn.actor.scheduler.world-scan-enabled:true}") boolean worldScanEnabled,
                              @Value("${holzyn.actor.scheduler.action-execute-enabled:true}") boolean actionExecuteEnabled) {
        this.worldGate = worldGate;
        this.worldAdvance = worldAdvance;
        this.actionDispatch = actionDispatch;
        this.journal = journal;
        this.worldScanEnabled = worldScanEnabled;
        this.actionExecuteEnabled = actionExecuteEnabled;
    }

    /**
     * 经世界闸门执行维护体。
     *
     * <p><b>为什么闸门是必填而这里不做 {@code null} 判断</b>：迁移前 {@code EngineScheduler}
     * 允许 {@code worldGate == null}（单测直接 {@code new} 的遗留形态）。容器里的调度器没有
     * 「没装闸门」这种生产形态——世界闸门是 project 插件的常驻 Bean。把它做成可空，
     * 等于给「绕过闸门」留了一条只在测试里成立的通路。</p>
     *
     * @param name 任务名（日志用，与 {@code @Scheduled} 方法同名）
     *
     * @param body 维护体
     */
    private void gated(String name, Runnable body) {
        worldGate.tryMaintenance(name, body);
    }

    /**
     * 定时扫描并推进「持续运行」的项目（每 12.5 真实秒 = 5 游戏分钟@rate=24，可配
     * {@code holzyn.actor.world.scan-interval-ms}）。暂停的项目由推进实现内部统一跳过。
     *
     * <p><b>为什么默认 12500 而不是 180000</b>：3 真实分钟在 rate=24 下按游戏小时换算恒为 0
     * （引擎永远 idle）。12.5 秒配合引擎「逐 5 游戏分钟步进」实现高频追平——这条默认值与本方法
     * 一起从 {@code EngineScheduler} 原样搬来，<b>一个字都不改</b>（配置键即契约）。</p>
     */
    @Scheduled(fixedDelayString = "${holzyn.actor.world.scan-interval-ms:12500}")
    public void worldScan() {
        if (!worldScanEnabled) {
            return;
        }
        gated("WorldTickScheduler.worldScan", worldAdvance::advanceRunningWorlds);
    }

    /**
     * 定时派发到期行动（每 60 秒）。
     *
     * <p><b>P5 之后本方法只剩三行</b>：开关 → 闸门 → 交世界侧派发。暂停/激活/执行顺序
     * 全部在 {@code DueActionDispatchService}（world），容器不解释计划行。</p>
     */
    @Scheduled(fixedDelay = 60_000L)
    public void runDuePlans() {
        if (!actionExecuteEnabled) {
            return;
        }
        gated("WorldTickScheduler.runDuePlans", this::dispatchDuePlans);
    }

    /**
     * 派发体（经闸门之后才允许扫库）。
     *
     * <p>兜底 try：派发服务已经把「扫库失败」和「单条失败」收在自己内部，这里再包一层只为
     * 「实现层将来漏了一个异常」时不把定时线程打哑——定时线程被打哑是一次性的、不会自愈。</p>
     */
    private void dispatchDuePlans() {
        try {
            ActionDispatchReport report = actionDispatch.dispatchDueRealTimePlans();
            if (report != null && report.acted()) {
                log.info("[调度] 到期行动已派发：dispatched={}/{} paused={} inactive={} failed={}",
                        report.dispatched(), report.due(), report.skippedPaused(),
                        report.skippedInactive(), report.failed());
            }
        } catch (RuntimeException e) {
            log.warn("[调度] 到期行动派发失败（下一轮重试）: {}", e.toString());
        }
    }

    /**
     * 定时执行账本保留维护（R4a-A3；每日一次）。
     *
     * <p><b>为什么是第三个 {@code @Scheduled} 而不是 world 自己的定时任务</b>：施工图 §6.5 要求
     * 「与另两个同经 {@code WorldGatePort.tryMaintenance}；类数不变，{@code WorldScheduledGateTest}
     * 期望仍为 8」。把它放回 world 会让受闸门的定时任务类变成 9 个——不是违规，而是让
     * 「全仓定时任务都挂闸门」这条硬断言失去固定口径（每次加一个任务都要改数字，数字就没人看了）。</p>
     *
     * <p><b>为什么间隔写死 24 小时</b>：保留策略是「按真实时间滚动 30 天」，日粒度足够；而
     * 施工图 §6.7 的配置键总表里没有「账本维护间隔」这一项——为一次每日清理新增一个配置键，
     * 等于把「多久跑一次」变成运维负担，却换不来任何行为差异（多跑几次也只是提前删几行）。</p>
     */
    @Scheduled(fixedDelay = 86_400_000L)
    public void journalRetention() {
        gated("WorldTickScheduler.journalRetention", this::runJournalRetention);
    }

    /**
     * 账本保留维护体（经世界闸门之后才允许动账本表：未挂载时账本表在目录库里根本不存在）。
     */
    private void runJournalRetention() {
        try {
            int deleted = journal.maintain();
            if (deleted > 0) {
                log.info("[journal] 账本保留维护完成：删除 {} 行", deleted);
            }
        } catch (RuntimeException e) {
            // 维护失败不影响世界推进：下一次还会跑
            log.warn("[journal] 账本保留维护失败（隔离继续）：{}", e.toString());
        }
    }
}
