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

package com.holzyn.actor.domain.worldstore;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.hibernate.Session;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 世界秒读取器：给 {@link WorldTimeFiller} 提供「当前游戏秒」，带 1 秒缓存与全链路降级。
 *
 * <p><b>为什么不注入 {@code SimClock}</b>：{@code SimClock} 的实现走 JPA 查询，而填充器运行在
 * <b>flush 内部</b>——在 flush 里发起一次 ORM 查询会触发自动 flush，等于在刷新过程中再次刷新。
 * 这里用 {@link Session#doReturningWork} 在同一条 JDBC 连接上做一次只读查询：不经过 HQL/JPQL，
 * 不触发自动 flush，也不额外占用一条连接。</p>
 *
 * <p><b>为什么缓存 1 秒</b>：一次 tick 会写几十到上千行，逐行查库会把一次 flush 变成上千次往返。
 * 世界时钟是单调推进的秒级量，1 秒的滞后对「这一行属于哪个游戏秒」这类审计语义没有影响。</p>
 *
 * <p><b>为什么读不到就写 0 并告警</b>：{@code game_second} 是 {@code not null default 0} 的标准列，
 * 0 的语义是「世界刚开服/无时钟」，与「读不到」在数据上都是「未知时间」，但绝不能让一次世界写入
 * 因为时钟没准备好而失败。告警只打一次（每项目），不刷屏。</p>
 */
@Component
public class WorldSecondReader {

    /** 世界时钟表（唯一权威列的所在地）。 */
    static final String QUERY = "select last_game_second from wld.world_clock where project_id = ?";

    /**
     * 无归属列的表用的兜底查询：单活动世界模型下 {@code world_clock} 只有一行。
     *
     * <p>为什么需要它：{@code act.action_log}、{@code soc.dialogue_message}、
     * {@code soc.talk_message} 这三张表都<b>没有 project_id 列</b>，实体上也拿不到项目归属，
     * 于是填充器算不出该查哪个项目 → 一律写 0。症状是「行为与对白的世界时间恒为 0」，
     * 时间线只能靠真实时钟近似，而同一个世界里的其它表却都是准的。</p>
     */
    static final String ACTIVE_QUERY = "select last_game_second from wld.world_clock limit 1";

    /** 活动世界兜底采样的缓存键（与真实项目 ID 不会撞：项目 ID 从 1 起）。 */
    private static final long ACTIVE_KEY = 0L;

    private static final long TTL_MILLIS = 1_000L;

    /** 世界库存在性的探测结果缓存时长：库挂上/卸下都以分钟级为准，不值得每次写入都探一遍。 */
    private static final long SCHEMA_TTL_MILLIS = 60_000L;

    /** 探测语句：H2 的 information_schema 里看有没有 wld 这个 schema。 */
    private static final String SCHEMA_QUERY =
            "select count(*) from information_schema.schemata where lower(schema_name) = 'wld'";

    private static final Logger log = LoggerFactory.getLogger(WorldSecondReader.class);

    /** projectId → 最近一次采样（值 + 时间戳）。 */
    private final Map<Long, Sample> cache = new ConcurrentHashMap<>();

    /** 已经告警过的项目。 */
    private final Map<Long, Boolean> warned = new ConcurrentHashMap<>();

    /** 世界库是否存在（缓存 60 秒；null 表示还没探过）。 */
    private volatile Boolean worldSchemaPresent;

    /** 上次探测时刻。 */
    private volatile long worldSchemaCheckedAt;

    /** 是否已经提示过"没有世界库"（只提示一次，不刷屏）。 */
    private volatile boolean worldSchemaMissingReported;

    /**
     * 读取指定世界的当前游戏秒。
     *
     * @param session   当前 Hibernate 会话（复用其 JDBC 连接；新增与更新监听器给的是同一族会话对象）
     * @param projectId 项目 ID
     *
     * @return 游戏秒；读不到时为 0（并告警一次）
     */
    public long resolve(SharedSessionContractImplementor session, long projectId) {
        Sample cached = cache.get(projectId);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.atMillis() < TTL_MILLIS) {
            return cached.second();
        }
        long second = query(session, projectId);
        cache.put(projectId, new Sample(second, now));
        return second;
    }

    /**
     * 读取当前活动世界的游戏秒（实体没有 {@code projectId} 时的兜底）。
     *
     * <p>只认 {@code wld.world_clock} 的第一行：单活动世界模型下一个世界库只有一条时钟行，
     * 所以「哪个项目」这个问题不需要实体回答。读不到（目录库没有该表、世界未挂载）时返回 0，
     * 与 {@link #resolve} 的降级口径一致。</p>
     *
     * @param session 当前 Hibernate 会话
     *
     * @return 游戏秒；读不到时为 0
     */
    public long resolveActive(SharedSessionContractImplementor session) {
        Sample cached = cache.get(ACTIVE_KEY);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.atMillis() < TTL_MILLIS) {
            return cached.second();
        }
        long second = queryWithoutArg(session);
        cache.put(ACTIVE_KEY, new Sample(second, now));
        return second;
    }

    /**
     * 清空缓存（测试与「切换世界」时用：不同世界同一个 projectId 不会出现，但缓存不该跨库泄漏）。
     */
    public void clear() {
        cache.clear();
        worldSchemaPresent = null;
    }

    private long queryWithoutArg(SharedSessionContractImplementor session) {
        if (!(session instanceof Session hibernateSession)) {
            if (warned.putIfAbsent(ACTIVE_KEY, Boolean.TRUE) == null) {
                log.warn("[R5] 会话不支持 JDBC 直读（{}），无归属表的 game_second 回退为 0",
                        session.getClass().getName());
            }
            return 0L;
        }
        if (!worldStorePresent(hibernateSession)) {
            return 0L;
        }
        try {
            Long value = hibernateSession.doReturningWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(ACTIVE_QUERY);
                     ResultSet result = statement.executeQuery()) {
                    return result.next() ? result.getLong(1) : null;
                }
            });
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            if (warned.putIfAbsent(ACTIVE_KEY, Boolean.TRUE) == null) {
                log.warn("[R5] 读取活动世界秒失败（无归属列的表），game_second 回退为 0：{}", e.toString());
            }
            return 0L;
        }
    }

    private long query(SharedSessionContractImplementor session, long projectId) {
        if (!(session instanceof Session hibernateSession)) {
            if (warned.putIfAbsent(projectId, Boolean.TRUE) == null) {
                log.warn("[R5] 会话不支持 JDBC 直读（{}），game_second 回退为 0", session.getClass().getName());
            }
            return 0L;
        }
        if (!worldStorePresent(hibernateSession)) {
            return 0L;
        }
        try {
            Long value = hibernateSession.doReturningWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(QUERY)) {
                    statement.setLong(1, projectId);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getLong(1) : null;
                    }
                }
            });
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            if (warned.putIfAbsent(projectId, Boolean.TRUE) == null) {
                log.warn("[R5] 读取世界秒失败（projectId={}），game_second 回退为 0：{}", projectId, e.toString());
            }
            return 0L;
        }
    }

    /** 一次采样。 */
    private record Sample(long second, long atMillis) {
    }

    /**
     * 世界库（{@code wld} schema）在不在。
     *
     * <p><b>为什么要先探一次</b>：陪伴域这类"没有项目"的写入同样会经过世界秒填充器，而目录库里根本
     * 没有 {@code wld} schema。直接查 {@code wld.world_clock} 会让 Hibernate 每轮打两条
     * {@code Schema "wld" not found} 的 WARN（实测 48 轮 218 行），把真正的告警淹掉；本类的
     * "只告警一次"管不到 Hibernate 自己那一层，所以只能在发起查询前先判断库在不在。
     * 探测结果缓存 60 秒：世界挂载/卸载是分钟级动作，不需要每次写入都探。</p>
     *
     * <p>探测本身失败时按"存在"处理，让后面的真实查询走原来的降级与告警路径——不能因为探不到
     * 就把所有世界的 {@code game_second} 都写成 0。</p>
     *
     * @param session 当前 Hibernate 会话
     *
     * @return true=可以查世界时钟；false=没有世界库（已提示过一次）
     */
    private boolean worldStorePresent(Session session) {
        long now = System.currentTimeMillis();
        Boolean cached = worldSchemaPresent;
        if (cached != null && now - worldSchemaCheckedAt < SCHEMA_TTL_MILLIS) {
            return cached;
        }
        boolean present;
        try {
            Integer count = session.doReturningWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(SCHEMA_QUERY);
                     ResultSet result = statement.executeQuery()) {
                    return result.next() ? result.getInt(1) : 0;
                }
            });
            present = count != null && count > 0;
        } catch (RuntimeException e) {
            return true;
        }
        worldSchemaPresent = present;
        worldSchemaCheckedAt = now;
        if (!present && !worldSchemaMissingReported) {
            worldSchemaMissingReported = true;
            log.info("[R5] 当前库没有世界库（无 wld schema）：无归属表的 game_second 记 0，不再逐次告警");
        }
        return present;
    }
}
