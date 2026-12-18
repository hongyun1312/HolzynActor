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

import java.sql.Connection;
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
 * Reads the current game second for {@link WorldTimeFiller}, with a one-second cache and a
 * never-fail contract.
 *
 * <p>Why not {@code SimClock}: the filler runs inside a flush, and a JPA query there triggers an
 * auto-flush, which is a flush inside a flush. {@link Session#doReturningWork} runs one read-only
 * statement on the connection the flush is already holding, without HQL and without a second
 * connection.</p>
 *
 * <p>Why every cache is keyed by the JDBC catalog: one SessionFactory serves both the catalog
 * database and the mounted world database through {@link WorldRoutingDataSource}. A single
 * "does this database have a world schema" flag therefore answered for the wrong database — a
 * catalog-side insert flipped it to false for the next minute, and any world-side insert in that
 * window silently wrote {@code game_second = 0}. The key names the database the statement will
 * actually hit, so one side can no longer poison the other.</p>
 *
 * <p>Why unreadable means zero plus one warning: {@code game_second} is a
 * {@code not null default 0} column, and a world write must never fail because the clock is not
 * ready yet. Zero and "unknown" are the same value on disk; the warning (once per target) is the
 * only signal.</p>
 */
@Component
public class WorldSecondReader {

    /** World clock table, the single authority for the column. */
    static final String QUERY = "select last_game_second from wld.world_clock where project_id = ?";

    /**
     * Fallback query for tables without an owner column: one mounted world means one clock row.
     *
     * <p>{@code act.action_log}, {@code soc.dialogue_message} and {@code soc.talk_message} have no
     * project column, so the entity cannot answer "which project am I". Without this query they
     * all wrote 0 while every other table in the same database was accurate.</p>
     */
    static final String ACTIVE_QUERY = "select last_game_second from wld.world_clock limit 1";

    /** Cache key suffix for the owner-less lookup (project ids start at 1, so no collision). */
    private static final long ACTIVE_KEY = 0L;

    private static final long TTL_MILLIS = 1_000L;

    /** How long a "this database has no world schema" answer stays valid. */
    private static final long SCHEMA_TTL_MILLIS = 60_000L;

    /** Probe for the {@code wld} schema; H2 exposes it through information_schema. */
    private static final String SCHEMA_QUERY =
            "select count(*) from information_schema.schemata where lower(schema_name) = 'wld'";

    /** Used when the catalog cannot be read; keeps behaviour deterministic instead of guessing. */
    private static final String UNKNOWN_CATALOG = "?";

    private static final Logger log = LoggerFactory.getLogger(WorldSecondReader.class);

    /** "<catalog>#<projectId>" → last sample. */
    private final Map<String, Sample> cache = new ConcurrentHashMap<>();

    /** catalog → whether it carries a world schema, and when that was decided. */
    private final Map<String, Presence> presence = new ConcurrentHashMap<>();

    /** Targets already warned about, so a broken database does not flood the log. */
    private final Map<String, Boolean> warned = new ConcurrentHashMap<>();

    /**
     * Reads the game second of one project.
     *
     * @param session   current Hibernate session (reuses its JDBC connection)
     * @param projectId project id
     *
     * @return the game second, or 0 when it cannot be read
     */
    public long resolve(SharedSessionContractImplementor session, long projectId) {
        Session hibernateSession = asSession(session, "resolve(projectId=" + projectId + ")");
        if (hibernateSession == null) {
            return 0L;
        }
        String catalog = catalogOf(hibernateSession);
        if (!worldStorePresent(hibernateSession, catalog)) {
            return 0L;
        }
        String key = catalog + "#" + projectId;
        Sample cached = fresh(key);
        if (cached != null) {
            return cached.second();
        }
        long second = queryProject(hibernateSession, projectId, key);
        remember(key, second);
        return second;
    }

    /**
     * Reads the game second of the mounted world, for entities that carry no project id.
     *
     * <p>Only the first {@code wld.world_clock} row is used: one mounted world per database means
     * the entity does not have to answer "which project".</p>
     *
     * @param session current Hibernate session (reuses its JDBC connection)
     *
     * @return the game second, or 0 when it cannot be read
     */
    public long resolveActive(SharedSessionContractImplementor session) {
        Session hibernateSession = asSession(session, "resolveActive");
        if (hibernateSession == null) {
            return 0L;
        }
        String catalog = catalogOf(hibernateSession);
        if (!worldStorePresent(hibernateSession, catalog)) {
            return 0L;
        }
        String key = catalog + "#" + ACTIVE_KEY;
        Sample cached = fresh(key);
        if (cached != null) {
            return cached.second();
        }
        long second = queryActive(hibernateSession, key);
        remember(key, second);
        return second;
    }

    /**
     * Drops every cached answer (tests, and a world switch: the same catalog name serves every
     * world file, so a stale second must not survive the swap).
     */
    public void clear() {
        cache.clear();
        presence.clear();
    }

    private Session asSession(SharedSessionContractImplementor session, String target) {
        if (session instanceof Session hibernateSession) {
            return hibernateSession;
        }
        warnOnce(target, "[R5] 会话不支持 JDBC 直读（" + (session == null ? "null" : session.getClass().getName())
                + "），game_second 回退为 0");
        return null;
    }

    /**
     * Names the database this session's statements will hit.
     *
     * <p>The catalog is read from the very connection the flush holds, so routing is already
     * resolved and the answer cannot disagree with where the INSERT goes.</p>
     *
     * @param session current session
     *
     * @return catalog name, or {@code "?"} when it cannot be read
     */
    private String catalogOf(Session session) {
        try {
            String catalog = session.doReturningWork(Connection::getCatalog);
            return catalog == null || catalog.isBlank() ? UNKNOWN_CATALOG : catalog;
        } catch (RuntimeException e) {
            return UNKNOWN_CATALOG;
        }
    }

    private Sample fresh(String key) {
        Sample cached = cache.get(key);
        if (cached == null || System.currentTimeMillis() - cached.atMillis() >= TTL_MILLIS) {
            return null;
        }
        return cached;
    }

    private void remember(String key, long second) {
        if (second > 0) {
            cache.put(key, new Sample(second, System.currentTimeMillis()));
        }
    }

    private long queryActive(Session session, String key) {
        try {
            Long value = session.doReturningWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(ACTIVE_QUERY);
                     ResultSet result = statement.executeQuery()) {
                    return result.next() ? result.getLong(1) : null;
                }
            });
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            warnOnce(key, "[R5] 读取活动世界秒失败，game_second 回退为 0：" + e);
            return 0L;
        }
    }

    private long queryProject(Session session, long projectId, String key) {
        try {
            Long value = session.doReturningWork(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(QUERY)) {
                    statement.setLong(1, projectId);
                    try (ResultSet result = statement.executeQuery()) {
                        return result.next() ? result.getLong(1) : null;
                    }
                }
            });
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            warnOnce(key, "[R5] 读取世界秒失败（projectId=" + projectId + "），game_second 回退为 0：" + e);
            return 0L;
        }
    }

    /**
     * Whether the given database has a world schema.
     *
     * <p>The probe exists because the world second filler also sees registry-side inserts, and
     * querying {@code wld.world_clock} there makes Hibernate log a schema-not-found warning per
     * flush. Probing first keeps that noise out of the log without losing the write.</p>
     *
     * @param session current session
     * @param catalog the database name this session is routed to
     *
     * @return true when {@code wld} exists and the clock can be queried
     */
    private boolean worldStorePresent(Session session, String catalog) {
        Presence cached = presence.get(catalog);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.atMillis() < SCHEMA_TTL_MILLIS) {
            return cached.present();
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
            // A failed probe must not black out every world: assume present and let the real
            // query take its own degradation path.
            return true;
        }
        presence.put(catalog, new Presence(present, now));
        if (!present) {
            warnOnce(catalog, "[R5] 数据库 " + catalog + " 没有世界库（无 wld schema）：无归属列的 game_second 记 0");
        }
        return present;
    }

    private void warnOnce(String key, String message) {
        if (warned.putIfAbsent(key, Boolean.TRUE) == null) {
            log.warn(message);
        }
    }

    /** One cached sample. */
    private record Sample(long second, long atMillis) {
    }

    /** One cached schema answer. */
    private record Presence(boolean present, long atMillis) {
    }
}
