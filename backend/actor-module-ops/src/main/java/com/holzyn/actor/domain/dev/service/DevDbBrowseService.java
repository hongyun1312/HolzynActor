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

package com.holzyn.actor.domain.dev.service;

import com.holzyn.actor.domain.debug.service.DebugDbService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.project.WorldStoreAccessPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开发者数据页 · 分库只读浏览服务（{@code /api/dev/db/**}）。
 *
 * <p><b>为什么不能继续复用 {@code /api/debug/db/*}</b>：那套接口走 {@code JdbcTemplate}
 * 的<b>路由数据源</b>——查哪个库取决于「此刻有没有挂载世界」，于是同一个「数据」页
 * 在挂载态展示世界库、在未挂载态展示目录库，表清单与行数会随挂载状态跳变。
 * 开发者排查问题时最怕的正是这种「看到的库不可控」。</p>
 *
 * <p>本服务把存储形态显式分成两类，并允许指定目标：</p>
 * <ul>
 *   <li><b>系统库</b>（目录库）：应用/账户/设置/供应商/Prompt/用量/AI 调用日志与世界索引；</li>
 *   <li><b>存档库</b>：每个存档一套独立的 H2 文件，未挂载的存档以<b>只读连接</b>打开，
 *       绝不触发建库或 Flyway 迁移。</li>
 * </ul>
 *
 * <p>表名与敏感列仍由 {@link DebugDbService} 的白名单/黑名单把关（同一份规则，不复制）。</p>
 *
 * <p><b> 归属收口</b>：本类原先直接持有 {@code WorldPaths} / {@code WorldDataSourceFactory} /
 * {@code WorldRegistryService} / {@code RegistryTables} 与目录库 {@code DataSource}
 * ——那是「库在哪、怎么连」的存储知识。现在它只经 {@link WorldStoreAccessPort}（P146）
 * 借一个只读连接，自己的职责收窄成两件：<b>暴露策略</b>（白名单/分页/脱敏）与
 * <b>范围清单的透出</b>。范围与目录树由 project 侧算好以 JSON 交出（形状归存储方拥有）。</p>
 *
 * <p>所属模块：domain/dev（开发者模式控制台）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DevDbBrowseService {

    /** 系统库范围标识 */
    public static final String SCOPE_SYSTEM = "system";

    /** 存档库范围标识 */
    public static final String SCOPE_WORLD = "world";

    private final WorldStoreAccessPort worldStoreAccessPort;

    private final DebugDbService debugDbService;

    private final ObjectMapper objectMapper;

    // ==================== 范围清单 ====================

    /**
     * 数据页可选的「库范围」：系统库一项 + 每个存档一项。
     *
     * @return {system:{...}, archives:[...]}
     */
    public Map<String, Object> scopes() {
        return readMap(worldStoreAccessPort.scopesJson());
    }

    // ==================== 表清单 / 浏览 ====================

    /**
     * 指定范围内的表清单（含行数与列数）。
     *
     * @param scope 范围（system / world）
     *
     * @param worldId 存档 ID（scope=world 时必填）
     *
     * @return 表信息列表
     */
    public List<Map<String, Object>> tables(String scope, Long worldId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (SCOPE_SYSTEM.equals(normalizeScope(scope))) {
            worldStoreAccessPort.withRegistryDb(conn -> out.addAll(debugDbService.tables(jdbc(conn),
                    new java.util.LinkedHashSet<>(worldStoreAccessPort.systemTables()))));
            return out;
        }
        worldStoreAccessPort.withWorldDb(requireWorldId(worldId), conn ->
                out.addAll(debugDbService.tables(jdbc(conn), DebugDbService.whitelistTables())));
        return out;
    }

    /**
     * 指定范围内只读分页浏览一张表。
     *
     * @param scope 范围
     *
     * @param worldId 存档 ID
     *
     * @param table 表名
     *
     * @param page 页码
     *
     * @param size 每页条数
     *
     * @param keyword 关键字
     *
     * @return 分页结果
     */
    public Map<String, Object> browse(String scope, Long worldId, String table, int page, int size, String keyword) {
        List<Map<String, Object>> holder = new ArrayList<>(1);
        if (SCOPE_SYSTEM.equals(normalizeScope(scope))) {
            worldStoreAccessPort.withRegistryDb(conn -> holder.add(
                    debugDbService.browse(jdbc(conn), DebugDbService.whitelistTables(), table, page, size, keyword)));
        } else {
            worldStoreAccessPort.withWorldDb(requireWorldId(worldId), conn -> holder.add(
                    debugDbService.browse(jdbc(conn), DebugDbService.whitelistTables(), table, page, size, keyword)));
        }
        return holder.isEmpty() ? new LinkedHashMap<>() : holder.get(0);
    }

    /**
     * 某存档的目录结构（存档形态：世界库文件 + 清单 + 资源目录）。
     *
     * @param worldId 存档 ID
     *
     * @return {worldId,worldUid,name,dirPath,dbPath,sizeBytes,entries:[...]}
     */
    public Map<String, Object> files(Long worldId) {
        return readMap(worldStoreAccessPort.archiveFilesJson(requireWorldId(worldId)));
    }

    // ==================== 工具 ====================

    /**
     * 借出的连接包装成一次性 JdbcTemplate。
     *
     * <p><b>为什么每次新建</b>：连接的生命周期由端口钉在回调期间（返回即关），
     * 复用一个 JdbcTemplate 会让它持有已关闭的连接——第二次调用就报连接已关闭。
     * 调试页的调用频率下，这点对象开销可以忽略。</p>
     *
     * @param conn 端口借出的只读连接
     *
     * @return JdbcTemplate
     */
    private JdbcTemplate jdbc(Connection conn) {
        return new JdbcTemplate(new SingleConnectionDataSource(conn, true));
    }

    /**
     * 规范化范围参数（默认存档库：数据页最常看的是世界业务数据）。
     *
     * @param scope 原始范围
     *
     * @return system / world
     */
    public static String normalizeScope(String scope) {
        return SCOPE_SYSTEM.equalsIgnoreCase(scope == null ? "" : scope.trim()) ? SCOPE_SYSTEM : SCOPE_WORLD;
    }

    /**
     * 存档 ID 必填校验。
     *
     * @param worldId 存档 ID
     *
     * @return 存档 ID
     */
    private Long requireWorldId(Long worldId) {
        if (worldId == null) {
            throw new BizException(400, "浏览存档库必须指定 worldId");
        }
        return worldId;
    }

    /**
     * JSON 对象 → Map（解析失败返回空 Map）。
     *
     * @param json JSON 对象文本
     *
     * @return Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("[dev-db] 范围 JSON 解析失败：{}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }
}
