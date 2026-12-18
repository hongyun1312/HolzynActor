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

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 世界库摘要读取器（V1.1.2-beta.1）。
 *
 * <p>两处调用：关闭世界<b>之前</b>（关库后世界库不可访问），以及打开世界<b>之后</b>
 * （旧世界升级后打开一次即可回填画廊快照，不必等到关闭）。顺序固定：先取摘要 → 再关库 →
 * 最后回写索引。</p>
 *
 * <p>为什么直连世界池而不是走路由数据源：这一读是"针对某个具体世界"的显式动作；
 * 走路由会把正确性寄托在"当前线程没被标成 GLOBAL"上，一旦调用点被
 * {@code @GlobalContext} 包住就会静默读到目录库的 {@code actor_world_clock}（空表）——
 * 摘要变成 0，用户看到"世界时间归零"。直连池没有这个隐患。</p>
 *
 * <p>失败策略：读不到就返回 {@code null} 字段（索引回写用 {@code coalesce} 保留上次的值），
 * 绝不让"摘要读失败"阻止世界关闭或打开。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
@Slf4j
@Component
public class WorldSummaryReader {

    /**
     * 世界摘要快照。
     *
     * <p>{@code gameSecond} 是<b>内部历法</b>的绝对位置（可能落在第 37 万天），
     * {@code elapsedGameSecond} 是<b>实际运行时长</b>：前者给悬浮提示，后者给「第 N 天」。</p>
     *
     * @param gameSecond        世界时间（{@code actor_world_clock.last_game_second}）
     * @param characterCount    未删除角色数（{@code actor_profile}）
     * @param elapsedGameSecond 已运行游戏秒（未锚定为 null，画廊据此显示「未开始」）
     * @param calendarName      世界历名（如「青岩镇历」；世界观未命名时为 null）
     */
    public record Snapshot(Long gameSecond, Long characterCount, Long elapsedGameSecond,
                           String calendarName) {
    }

    /**
 * 跨世界用量摘要（世界关闭时回写到目录库 {@code actor_project} 的三个摘要列）。
     *
     * <p>为什么要在关闭时算：{@code actor_usage_log} 是世界表，目录库没有它；而首页用量 Tab
     * 必须在"不打开任何世界库"时给出总量——唯一办法就是世界关闭时把总量抄一份进目录库。</p>
     *
     * @param tokenIn  输入 token 合计（{@code actor_usage_log.token_in}）
     * @param tokenOut 输出 token 合计（{@code actor_usage_log.token_out}）
     * @param aiCalls  调用次数（行数）
     */
    public record Usage(Long tokenIn, Long tokenOut, Long aiCalls) {
    }

    /**
     * 读取一个世界的摘要（数据源版本；内部按顺序开连接）。
     *
     * @param world 世界库数据源（不能为空）
     * @param projectId 该世界的 {@code actor_project.id}
     *
     * @return 快照（字段可为 null）
     */
    public Snapshot read(DataSource world, long projectId) {
        if (world == null) {
            return new Snapshot(null, null, null, null);
        }
        try (Connection c = world.getConnection()) {
            return read(c, projectId);
        } catch (SQLException e) {
            log.warn("[world-store] 打开世界库读取摘要失败 projectId={}（保留上次快照）：{}", projectId, e.toString());
            return new Snapshot(null, null, null, null);
        }
    }

    /**
     * 读取一个世界的摘要（已持有连接版本，供导入流程复用同一个连接）。
     *
     * @param c 世界库连接（不能为空）
     * @param projectId 该世界的 {@code actor_project.id}
     *
     * @return 快照（字段可为 null）
     */
    public Snapshot read(Connection c, long projectId) {
        if (c == null) {
            return new Snapshot(null, null, null, null);
        }
        Long gameSecond = null;
        Long elapsed = null;
        try (PreparedStatement ps = c.prepareStatement(
                "select last_game_second, origin_game_second, time_anchored from wld.world_clock"
                        + " where project_id = ?")) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long last = rs.getLong(1);
                    gameSecond = rs.wasNull() ? null : last;
                    long origin = rs.getLong(2);
                    if (rs.wasNull()) {
                        origin = 0L;
                    }
                    // 未锚定 = 历法起点还没确定：此时位置是占位值，天数必须显示「未开始」
                    boolean anchored = rs.getBoolean(3);
                    elapsed = anchored && gameSecond != null ? Math.max(0L, gameSecond - origin) : null;
                }
            }
        } catch (SQLException e) {
            log.warn("[world-store] 读取世界时间失败 projectId={}（保留上次快照）：{}", projectId, e.toString());
        }
        return new Snapshot(gameSecond, readCharacterCount(c, projectId), elapsed,
                readCalendarName(c, projectId));
    }

    /**
     * 读取一个世界的跨世界用量摘要（世界库仍可访问时必须调用，即关闭<b>之前</b>）。
     *
     * @param world 世界库数据源（不能为空）
     * @param projectId 该世界的 {@code actor_project.id}
     *
     * @return 用量摘要（读失败时字段为 null，回写用 {@code coalesce} 保留旧值）
     */
    public Usage readUsage(DataSource world, long projectId) {
        if (world == null) {
            return new Usage(null, null, null);
        }
        String sql = "select coalesce(sum(token_in), 0), coalesce(sum(token_out), 0), count(*) "
                + "from sys.usage_log where project_id = ?";
        try (Connection c = world.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Usage(rs.getLong(1), rs.getLong(2), rs.getLong(3));
                }
            }
        } catch (SQLException e) {
            log.warn("[world-store] 读取世界用量摘要失败 projectId={}（保留上次快照）：{}", projectId, e.toString());
        }
        return new Usage(null, null, null);
    }

    /**
     * 世界历名：最新版本世界观名 + 「历」，与 {@code WorldClockService.calendarNameOf} 同源。
     *
     * <p>为什么要抄一份进目录库：画廊不打开世界库，悬浮提示里的「青岩镇历 1050年03月12日」
     * 必须在不挂载世界时也能拼出来。</p>
     *
     * <p>The suffix follows the world's own {@code content_language}: an English world must not carry
     * a Chinese suffix into a hover card rendered in English.</p>
     */
    private String readCalendarName(Connection c, long projectId) {
        String sql = "select name, content_language from wld.world_setting where project_id = ? "
                + "order by version desc limit 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String name = rs.getString(1);
                    if (name != null && !name.isBlank()) {
                        boolean english = "en-US".equalsIgnoreCase(rs.getString(2));
                        return name.trim() + (english ? " calendar" : "历");
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("[world-store] 读取世界历名失败 projectId={}（保留上次快照）：{}", projectId, e.toString());
        }
        return null;
    }

    /** 角色数：act.profile 里未删除的行 */
    private Long readCharacterCount(Connection c, long projectId) {
        String sql = "select count(*) from act.profile where project_id = ? and (deleted is null or deleted = 0)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        } catch (SQLException e) {
            log.warn("[world-store] 读取角色数失败 projectId={}（保留上次快照）：{}", projectId, e.toString());
        }
        return null;
    }
}
