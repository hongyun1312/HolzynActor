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

package com.holzyn.actor.domain.world.repository;

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 世界时钟仓库（actor_world_clock）。
 * <p>职责：提供按项目查询/懒创建世界时钟行的能力（每项目唯一时钟）。</p>
 */
public interface ActorWorldClockRepository extends JpaRepository<ActorWorldClock, Long> {

    /**
     * 查询某项目的世界时钟（每项目唯一）。
     *
     * <p>唯一性由 {@code uk_world_clock_project} 保证（见 {@code V2015__wld_world_clock_unique_project.sql}）。
     * 该索引补齐之前的存量世界仍可能残留多行，调用方需要按
     * {@link #findFirstByProjectIdOrderByLastGameSecondDescIdDesc(Long)} 兜底而不是直接失败。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 时钟（可能为空，首次访问时懒创建）
     */
    Optional<ActorWorldClock> findByProjectId(Long projectId);

    /**
     * 取某项目「最权威」的一行（重复行兜底读）。
     *
     * <p><b>为什么按已消费位置排序而不是按主键</b>：多行并存时它们各自可能被某一方推进过，
     * 世界时间只能取最靠前的那个位置——按主键取最新行会让世界时间倒退（玩家可见的钟往回走）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 位置最靠前的一行（同位置取最新行）
     */
    Optional<ActorWorldClock> findFirstByProjectIdOrderByLastGameSecondDescIdDesc(Long projectId);

    /**
     * 立建一行世界时钟（幂等：项目已有行时插 0 行，不抛异常）。
     *
     * <p><b>为什么必须是独立事务（{@code REQUIRES_NEW}）</b>：懒创建的唯一入口在调用方事务里
     * 「先查后插」，若插入跟着调用方事务一起提交，临界区释放时行还没落库——后进来的线程仍然读不到，
     * 于是又插一行，重复行照旧产生。独立事务让行在方法返回前就提交，配合调用方的项目级互斥，
     * 「查不到 → 插一行」在同进程内只会成功一次。</p>
     *
     * <p><b>为什么用原生 SQL 而不是 {@code save}</b>：JPA 插入要经过实体生命周期与脏检查，
     * 无法在方法返回前保证已提交；这里只需要一行确定的事实，交给数据库一次写完。
     * 列值口径与 {@code ActorWorldClock.prePersist()} 保持一致（新行默认持续运行、位置 0）。</p>
     *
     * <p><b>为什么带 {@code where not exists}</b>：多进程/多实例同时首读时，先到者已提交、后到者
     * 的插入语句会自己变成 0 行——不需要靠唯一索引抛异常来纠正，调用方按「插入 0 行」回读即可。</p>
     *
     * @param projectId 项目 ID
     *
     * @param rate      速率（每真实小时推进的游戏小时数）
     *
     * @param startAt   真实时刻锚点（项目创建时刻；项目缺失时传当前时刻）
     *
     * @param now       创建/更新时间
     *
     * @return 插入行数（1=已插入；0=已有并发写入，调用方应回读）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying(flushAutomatically = true)
    @Query(value = "insert into wld.world_clock"
            + " (project_id, rate, paused, world_running, world_start_at, world_start_game_hour,"
            + " last_game_hour, last_game_second, game_second, dropped_game_seconds, origin_game_second,"
            + " last_engine_run_at, time_anchored, created_at, updated_at)"
            + " select :projectId, :rate, false, true, :startAt, 0, 0, 0, 0, 0, 0, :now, false, :now, :now"
            + " where not exists (select 1 from wld.world_clock where project_id = :projectId)",
            nativeQuery = true)
    int insertRow(@Param("projectId") Long projectId,
                  @Param("rate") int rate,
                  @Param("startAt") LocalDateTime startAt,
                  @Param("now") LocalDateTime now);

    /**
     * 只读窄列：当前引擎推进位置（游戏秒）。
     * <p>用途： 长跑<b>测试专用</b>用量明细（{@code actor_test_usage_log}）给每次 AI 调用
     * 打「游戏秒」时间戳，供按游戏日聚合 token 消耗（见 {@code TestUsageLogService}）。</p>
     * <p>口径说明：这是<b>只读标量</b>查询——不加载实体、不进持久化上下文，因此与上面
     * 的「窄列写入」纪律互不干扰（既不写任何列，也不会被 {@code clearAutomatically} 影响）。
     * 调用方在 AI 调用之后的异步写回线程里执行，不在 AI 热路径上；H2 单行标量读为微秒级，
     * 与引擎的 {@code updateEnginePosition} 写不冲突（MVStore 读不阻塞写）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 引擎游戏秒；无该行时返回 null
     */
    @Query("select c.lastGameSecond from ActorWorldClock c where c.projectId = :projectId")
    Long findGameSecondByProjectId(@Param("projectId") Long projectId);

    /**
     * 只读标量：世界时间锚点是否已建立（历法起点确定后才允许推进）。
     *
     * <p>标量查询不进持久化上下文，不会被引擎每 tick 的位置写回覆盖，也不与窄列更新抢同一实体。
     * 返回 {@code null} 表示该项目还没有时钟行（调用方按「未锚定」处理）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return true=已锚定；false/null=未锚定或无时钟行
     */
    @Query("select c.timeAnchored from ActorWorldClock c where c.projectId = :projectId")
    Boolean findTimeAnchoredByProjectId(@Param("projectId") Long projectId);

    /**
     * 标记世界时间锚点已建立（窄列更新，只写 time_anchored）。
     *
     * <p>由世界时间校准（{@link com.holzyn.actor.domain.world.service.WorldClockService#alignWorldTimeSeconds}）
     * 与设置页手工校准锚点时调用：这两条路径都把历法起点落成了确定事实，此后世界才允许推进。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.timeAnchored = true where c.projectId = :projectId")
    int markTimeAnchored(@Param("projectId") Long projectId);

    /**
     * 平移运行天数基线（窄列更新，只写 {@code origin_game_second}）。
     *
     * <p>由四条显式拨钟路径调用（初始化锚定、设置页校准、测试快进、会话时间成本），参数是
     * 「本次位置变化量 {@code target - before}」：位置涨多少、基线就涨多少，位置差（已运行时长）
     * 因此不变。引擎推进路径不调用本方法，天数才会随真实推进自然增长。</p>
     *
     * <p>列在迁移后是 NOT NULL（默认 0），且四条调用路径都先经过 {@code requireClock} 的惰性初始化，
     * 所以这里直接做算术，不用 coalesce 兜底。</p>
     *
     * @param projectId 项目 ID
     *
     * @param delta 位置变化量（游戏秒，可为负：校准往回拨时基线同量回退）
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.originGameSecond = c.originGameSecond + :delta"
            + " where c.projectId = :projectId")
    int shiftOrigin(@Param("projectId") Long projectId, @Param("delta") long delta);

    //
    // 窄列更新
    // ----------------------------------------------------------------------------------
    // 缺陷现场：引擎每 tick 走 `findByProjectId` 载入完整实体 → simulate（秒级~分钟级）→
    // `save(clock)` 全字段回写；而配置侧（WorldClockController PUT）同样整实体回写。两者持有
    // 各自的事务前快照，**后写者的旧值会覆盖前写者的新值**——实测两次：暂停态把 rate 设成 8，
    // 重开世界后被打回 6；设成 6 又被打回 8；日历投影随错误 rate 跑偏（偏移 −196s → +1207s）。
    // 根治口径：**两侧只写各自的列集合，永不整实体覆盖**——
    // 引擎侧 = last_game_second / last_game_hour / last_engine_run_at / last_sim_time / last_summary；
    // 配置侧 = rate / paused / paused_at / world_running / world_start_at / world_start_game_hour
    // （+ 武装用的 last_engine_run_at）。
    // 两集合只共享 last_engine_run_at 一列，且都写「当前真实时刻」，语义一致、无覆盖风险。
    //
    // ⚠️ 冒烟回归（必读）：这些 @Modifying 方法**必须自带 @Transactional**——
    // 引擎侧 WorldEngine.advanceProject 是**无事务编排**（架构不变量：AI 调用不得持事务），
    // 而 Spring Data 的 @Modifying 查询方法不会自开事务；缺注解时 Hibernate 直接抛
    // 「No EntityManager with actual transaction available for current thread - cannot reliably
    // process 'flush' call」→ tick 收尾提交失败、last_game_second 永不前进、每轮扫描重做整轮 AI
    // 。
    // 旧实现 clockRepository.save(clock) 因 SimpleJpaRepository 自带事务而没暴露这一点。
    //

    /**
     * 引擎推进位置窄更新（只写引擎列，绝不触碰 rate/paused/锚点等配置列）。
     * <p>P0-01 根治：随位置一并原子写入 tick 队列两列（授权前沿 + 显式丢弃累计）——
     * 已消费位置、授权前沿、丢弃量必须同事务提交，否则 torn state 会让下一轮重复消费
     * 同一段游戏时间（double-simulate）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 推进后的游戏秒（权威位置=已消费）
     *
     * @param gameHour 兼容派生游戏小时（gameSecond / 3600）
     *
     * @param baseAt 生产者锚点（last_engine_run_at / last_sim_time 同写当前真实时刻）
     *
     * @param frontierSecond 授权前沿（游戏秒；队列尾=墙钟/Unity 已授权、尚未消费）
     *
     * @param droppedGameSeconds 显式丢弃累计（队列溢出部分，非 0 即 WARN）
     *
     * @param summary 本 tick 摘要
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.lastGameSecond = :gameSecond, c.lastGameHour = :gameHour,"
            + " c.gameSecond = :gameSecond,"
            + " c.lastEngineRunAt = :baseAt, c.lastSimTime = :baseAt, c.lastSummary = :summary,"
            + " c.authorizedTargetSecond = :frontierSecond, c.droppedGameSeconds = :droppedGameSeconds"
            + " where c.projectId = :projectId")
    int updateEnginePosition(@Param("projectId") Long projectId,
                             @Param("gameSecond") long gameSecond,
                             @Param("gameHour") long gameHour,
                             @Param("baseAt") LocalDateTime baseAt,
                             @Param("frontierSecond") long frontierSecond,
                             @Param("droppedGameSeconds") long droppedGameSeconds,
                             @Param("summary") String summary);

    /**
     * 仅推进 tick 队列前沿（P0-01 根治「不足一个 tick」累计路径用）。
     * <p>亚 tick 余量（&lt; tick-game-minutes×60 游戏秒）不再藏在 {@code last_engine_run_at} 与
     * {@code now} 的差值里——显式写入授权前沿并刷新生产者锚点，重启不丢、任意 rate 都能自洽累计。
     * 只写 {@code authorizedTargetSecond / lastEngineRunAt / lastSimTime}，不触碰位置/配置列。</p>
     *
     * @param projectId 项目 ID
     *
     * @param frontierSecond 新授权前沿（游戏秒）
     *
     * @param baseAt 新生产者锚点（当前真实时刻）
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.authorizedTargetSecond = :frontierSecond,"
            + " c.lastEngineRunAt = :baseAt, c.lastSimTime = :baseAt where c.projectId = :projectId")
    int updateEngineFrontier(@Param("projectId") Long projectId,
                             @Param("frontierSecond") long frontierSecond,
                             @Param("baseAt") LocalDateTime baseAt);

    /**
     * 仅刷新引擎回补基准（「无流逝」「不足一个 tick」两条不推进路径用）。
     * <p>只写 {@code last_engine_run_at}，不会覆盖同期落地的 rate/暂停等配置。</p>
     *
     * @param projectId 项目 ID
     *
     * @param baseAt 新基准（当前真实时刻）
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.lastEngineRunAt = :baseAt where c.projectId = :projectId")
    int updateEngineBase(@Param("projectId") Long projectId, @Param("baseAt") LocalDateTime baseAt);

    /**
     * 配置窄更新（只写配置列；引擎位置列由 {@link #updateEnginePosition} 独占）。
     * <p>{@code lastEngineRunAt} 传入 null 时保持不变（JPQL 的 {@code case when} 兜底，
     * 避免「只想改速率」把武装基准清空）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param rate 速率（1~8760）
     *
     * @param paused 暂停标志（0/1）
     *
     * @param pausedAt 暂停时刻（可空）
     *
     * @param worldRunning 持续运行开关（0/1）
     *
     * @param startAt 日历锚点（可空=不变）
     *
     * @param startGameHour 锚点游戏小时（可空=不变）
     *
     * @param lastEngineRunAt 武装基准（可空=不变）
     *
     * @return 更新行数
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ActorWorldClock c set c.rate = :rate, c.paused = :paused, c.pausedAt = :pausedAt,"
            + " c.worldRunning = :worldRunning,"
            + " c.worldStartAt = case when :startAt is null then c.worldStartAt else :startAt end,"
            + " c.worldStartGameHour = case when :startGameHour is null then c.worldStartGameHour"
            + "   else :startGameHour end,"
            + " c.lastEngineRunAt = case when :lastEngineRunAt is null then c.lastEngineRunAt"
            + "   else :lastEngineRunAt end"
            + " where c.projectId = :projectId")
    int updateConfig(@Param("projectId") Long projectId,
                     @Param("rate") Integer rate,
                     @Param("paused") Integer paused,
                     @Param("pausedAt") LocalDateTime pausedAt,
                     @Param("worldRunning") Integer worldRunning,
                     @Param("startAt") LocalDateTime startAt,
                     @Param("startGameHour") Long startGameHour,
                     @Param("lastEngineRunAt") LocalDateTime lastEngineRunAt);
}
