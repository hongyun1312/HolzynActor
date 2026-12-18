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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.error.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DB 只读浏览器服务（调试前端 DB 浏览页）。
 * <p>职责：对<b>白名单表</b>提供只读分页查询 + 关键字过滤 + 行数统计。安全策略：<ul>
 * <li>表名必须命中白名单（{@link #WHITELIST_TABLES}），杜绝任意表名注入；</li>
 * <li>列名经 JDBC {@code DatabaseMetaData} 实际取列，并与「敏感列黑名单」
 * （api_key/api_key_cipher/cipher/secret/password/embedding 等）求差集——敏感列永不展示；</li>
 * <li>关键字过滤对可展示文本列做 {@code LOWER(CAST(col AS VARCHAR)) LIKE ?}（仅本表安全列）。</li>
 * </ul></p>
 * <p>实现不依赖具体表结构（列名动态获取），表结构变更后仍可用。</p>
 */
@Slf4j
@Service
public class DebugDbService {

    /** 允许浏览的表（白名单） */
    private static final Set<String> WHITELIST_TABLES = Set.of(
            "actor_project",
            // 九模块规范化重构 表名按九模块后缀规范化（actor_character→actor_profile 等）
            "actor_profile",
            "actor_relation",
            "actor_memory",
            "actor_event",
            "actor_dialogue_message",
            "actor_dialogue",
            "actor_dialogue_member",
            "actor_dialogue_config",
            "actor_field_dict",
            "actor_crowd_runtime",
            "actor_plan",
            "actor_action_log",
            "actor_knowledge_doc",
            "actor_usage_log",
            "actor_world_clock",
            "actor_world_location",
            "actor_world_setting",
            "actor_scene",
            "actor_prompt_template",
            "actor_model_provider",
            "actor_ai_call_log",
            "actor_evolution",
            "actor_evolution_turn",
            "actor_evolution_participant",
            // 补 遗留缺表 actor_world_engine + 档案模块脑力配置表（原 actor_agent_profile）
            "actor_world_engine",
            "actor_profile_brain",
            // ： 目标系统表（原 actor_character_goal，调试浏览器可见）
            "actor_goal",
            // （工作流世界观生成）：引擎骨架三表（工作流定义/任务/节点尝试，调试浏览器可见）
            "actor_worldgen_workflow",
            "actor_worldgen_task",
            "actor_worldgen_node_attempt",
            // （记忆系统分层重构，）：L1 工作记忆/L3 核心记忆/归档 三表（调试浏览器可见）
            "actor_memory_working",
            "actor_memory_core",
            "actor_memory_archive",
            // P1-7：事件冷存储表（热表滚动淘汰前归档；调试浏览器可见，取证用）
            "actor_event_archive",
            // S1（世界沙盘，）：沙盘场景/资产/状态 三表 + S3 摆放表（调试浏览器可见）
            "actor_sandbox_scene",
            "actor_sandbox_asset",
            "actor_sandbox_state",
            "actor_sandbox_placement",
            // 状态
            "actor_state",
            // 状态
            "actor_emotion_anchor",
            // 状态 + 全局调参覆盖表（调试浏览器可见）
            "actor_state_history",
            "actor_setting",
            // 实时行为决策系统：被打断任务记录表（打断与恢复载体，调试浏览器可见）
            "actor_interrupt_record",
            // 世界演化与游戏时间系统：每日世界帧体系三表（帧/信息包/扩散状态，调试浏览器可见）
            "actor_world_frame",
            "actor_info_packet",
            "actor_info_diffusion",
            // 记忆系统重构 /：项目记忆三表（编年史/实体状态/编年史归档，调试浏览器可见）
            "actor_world_chronicle",
            "actor_world_entity",
            "actor_world_chronicle_archive",
            // 宏观社会演化系统 /：宏观三表（快照/事件/入账流水，调试浏览器可见）
            "actor_world_macro_snapshot",
            "actor_world_macro_event",
            "actor_world_macro_delta",
            // 项目级 AI 助手（~）：会话/消息/干预留痕三表（调试浏览器可见）
            "actor_assistant_session",
            "actor_assistant_message",
            "actor_assistant_intervention",
            // 对谈模式（对谈地基）：会话/消息/玩家档案/玩家-角色关系四表（调试浏览器可见）
            // 表名 actor_talk_*（设计偏差 设计稿拟 actor_dialogue_*，但既有
            // 「对话」模块已占用 actor_dialogue / actor_dialogue_message 等表，故改用 talk 前缀区分）
            "actor_talk_session",
            "actor_talk_message",
            "actor_talk_player_profile",
            "actor_talk_player_relation",
            // 对谈模式（记忆/世界书等价物）：会话级世界书条目表（调试浏览器可见）
            "actor_talk_worldbook",
            // 对谈模式（群聊）：群聊成员表（场景化成员：在场 present + 拉人 manual，调试浏览器可见）
            "actor_talk_group_member",
            // 决策台账（：AI/兜底/缺失可追溯；此前只能在聚合接口看 bySource，无法核对单条）
            "actor_decision_log",
            // 时间性审计（V1.1.4）：探针结果表（调试浏览器可见，便于逐条复核否定状态/因果断言）
            "actor_temporal_probe",
            // V1.2 M×I 对接：事实层三表（世界事实 / 谁知道 / 变更流水）。
            // 缺了它们，物品与市场写出的 stock:* 事实在数据页完全不可见——
            // 「谁把货买空了、旁人什么时候知道」只能靠翻 AI 日志反推。
            "actor_world_fact",
            "actor_world_fact_knowledge",
            "actor_world_fact_log",
            // V1.2 I 阶段四表：物品定义/持有栈/装备槽/流水账 + 配方、制作作业、市场报价与成交。
            // 这七张表是「世界里的东西」的唯一落点，整世界长跑取证必须能直接看。
            "actor_item_def",
            "actor_item_stack",
            "actor_item_equipment",
            "actor_item_ledger",
            "actor_item_recipe",
            "actor_craft_job",
            "actor_market_quote",
            "actor_market_trade"
    );

    /** 敏感列黑名单（永不展示；名称不区分大小写） */
    private static final Set<String> SENSITIVE_COLUMNS = Set.of(
            "api_key", "api_key_cipher", "cipher", "secret", "password",
            "api_key_secret", "embedding"
    );

    /** 默认每页条数 */
    private static final int DEFAULT_SIZE = 50;

    /** 最大每页条数（防拉爆） */
    private static final int MAX_SIZE = 200;

    private final JdbcTemplate jdbcTemplate;

    public DebugDbService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 白名单表（只读快照）。
     *
     * <p>开发者数据页要按「系统库 / 存档库」分别列自己的表，但浏览权限仍必须走同一份
     * 白名单——否则等于给调试面开了第二个入口，两处规则迟早漂移。</p>
     *
     * @return 白名单表名集合
     */
    public static Set<String> whitelistTables() {
        return WHITELIST_TABLES;
    }

    /**
     * 白名单表清单（含行数与列数，供左侧表清单展示）。
     *
     * @return 表信息列表 [{table,rows,columns}]
     */
    public List<Map<String, Object>> tables() {
        return tables(jdbcTemplate, WHITELIST_TABLES);
    }

    /**
     * 用指定连接源 + 指定白名单列表（开发者数据页按范围浏览时使用）。
     *
     * @param jdbc 连接源（目录库 / 某存档的世界库）
     *
     * @param whitelist 该范围允许浏览的表
     *
     * @return 表信息列表 [{table,rows,columns}]；表不存在时 rows/columns = -1
     */
    public List<Map<String, Object>> tables(JdbcTemplate jdbc, Set<String> whitelist) {
        List<Map<String, Object>> list = new ArrayList<>();
        List<String> sorted = new ArrayList<>(whitelist);
        sorted.sort(String::compareTo);
        for (String table : sorted) {
            try {
                Map<String, Object> m = new LinkedHashMap<>();
                // 行数/列数同样要带 schema：世界库的业务表在 act/wld/eco... 下，
                // 裸表名在默认 schema（PUBLIC）里查不到，清单会整片显示 rows=-1。
                String fromTable = qualified(jdbc, table);
                m.put("table", table);
                m.put("rows", count(jdbc, fromTable));
                m.put("columns", safeColumns(jdbc, fromTable).size());
                list.add(m);
            } catch (Exception e) {
                // 表不存在（旧库缺表）时跳过
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("table", table);
                m.put("rows", -1);
                m.put("columns", -1);
                m.put("error", e.getMessage());
                list.add(m);
            }
        }
        return list;
    }

    /**
     * 只读分页浏览一张白名单表。
     *
     * @param table 表名（白名单）
     *
     * @param page 页码（从 1 起）
     *
     * @param size 每页条数（默认 50，上限 200）
     *
     * @param keyword 关键字（可空；对安全文本列做不区分大小写包含匹配）
     */
    public Map<String, Object> browse(String table, int page, int size, String keyword) {
        return browse(jdbcTemplate, WHITELIST_TABLES, table, page, size, keyword);
    }

    /**
     * 用指定连接源 + 白名单只读分页浏览一张表。
     *
     * @param jdbc 连接源（目录库 / 某存档的世界库）
     *
     * @param whitelist 该范围允许浏览的表
     *
     * @param table 表名（白名单）
     *
     * @param page 页码（从 1 起）
     *
     * @param size 每页条数（默认 50，上限 200）
     *
     * @param keyword 关键字（可空；对安全文本列做不区分大小写包含匹配）
     *
     * @return 分页结果 {table,page,size,total,columns,items}
     */
    public Map<String, Object> browse(JdbcTemplate jdbc, Set<String> whitelist, String table,
                                      int page, int size, String keyword) {
        String safeTable = requireWhitelist(whitelist, table);
        // 表名必须带上真实 schema：Flyway 把业务表建在 act/wld/sys 里，裸表名在默认 schema
        // （PUBLIC）下解析不到，SELECT COUNT(*) 直接 "bad SQL grammar"—— P6 实测
        // 整个调试数据页（/api/debug/db/*）因此在 schema 化之后 500。
        String fromTable = qualified(jdbc, safeTable);
        // 列信息必须按物理表名取：世界库的物理表是短名（action_log），按逻辑名（actor_action_log）
        // 去问元数据会拿到空列清单，后续 SELECT 又变 bad SQL grammar。
        List<String> cols = safeColumns(jdbc, fromTable);
        if (cols.isEmpty()) {
            // 白名单里有、这个库里没有（旧库残留 / 白名单与所连库不同步）：到此为止。
            // 继续往下走会拼出 `SELECT  FROM ...`——报的是 SQL 语法错，用户看到 500，
            // 真正的结论（这张表不存在）反而被埋掉。实测开发者数据页两个 500 就是这么来的。
            throw new BizException(400, "表不存在或不可浏览：" + safeTable);
        }
        int pageNo = Math.max(1, page);
        int pageSize = Math.min(Math.max(1, size), MAX_SIZE);
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim();

        long total = count(jdbc, fromTable);
        int from = (pageNo - 1) * pageSize;

        StringBuilder sql = new StringBuilder("SELECT ")
                .append(String.join(", ", cols))
                .append(" FROM ").append(fromTable);
        List<Object> params = new ArrayList<>();
        if (kw != null && !kw.isEmpty() && !cols.isEmpty()) {
            List<String> conds = new ArrayList<>();
            for (String c : cols) {
                conds.add("LOWER(CAST(" + c + " AS VARCHAR(1000))) LIKE ?");
                params.add("%" + kw.toLowerCase(Locale.ROOT) + "%");
            }
            sql.append(" WHERE ").append(String.join(" OR ", conds));
        }
        // 有主键列则按 id 倒序（最新在前），否则按全列排序兜底
        if (cols.contains("id")) {
            sql.append(" ORDER BY id DESC");
        }
        sql.append(" LIMIT ? OFFSET ?");
        params.add(pageSize);
        params.add(from);

        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), params.toArray());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("table", safeTable);
        out.put("page", pageNo);
        out.put("size", pageSize);
        out.put("total", total);
        out.put("columns", cols);
        out.put("items", rows);
        return out;
    }

    /**
     * 表行数。
     *
     * @param jdbc 连接源
     *
     * @param table 表名（已白名单校验 + 已带 schema）
     *
     * @return 行数
     */
    private long count(JdbcTemplate jdbc, String table) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return n == null ? 0 : n;
    }

    /**
     * 表名补全真实 schema（H2 / MySQL 通用的 information_schema 查询）。
     *
     * <p><b>为什么要补</b>：本项目 Flyway 把业务表建在 {@code act} / {@code wld} / {@code sys} 三个 schema 下，
     * 而 JdbcTemplate 连接的默认 schema 是 {@code PUBLIC}。裸表名只靠「表存在」是查不动的——
 * P6 验收时 {@code /api/debug/db/actor_event} 直接 500（{@code SELECT COUNT(*) FROM actor_event}
     * → bad SQL grammar），整个调试数据页在 schema 化之后失效。表在哪个 schema 由库自己回答，
     * 不在代码里写死（目录库/世界库/镜像库的表分布不同）。</p>
     *
     * @param jdbc 连接源
     *
     * @param table 表名（小写、已白名单）
     *
     * @return 全限定表名（如 {@code act.actor_event}）；解析不到时返回原表名（让 SQL 照常报错）
     */
    String qualified(JdbcTemplate jdbc, String table) {
        if (table == null || table.isBlank()) {
            return table;
        }
        String bare = table.contains(".") ? table.substring(table.indexOf('.') + 1).trim() : table.trim();
        String schema = resolveSchema(jdbc, bare);
        if (schema != null && !schema.isBlank()) {
            return schema + "." + bare;
        }
        // 世界库自 起为 act/wld/soc... 多 schema，物理表名是去前缀的短名
        // （逻辑名 actor_action_log ↔ 物理名 act.action_log）：按原表名解析不到时再试短名。
        if (bare.startsWith("actor_")) {
            String shortName = bare.substring("actor_".length());
            String shortSchema = resolveSchema(jdbc, shortName);
            if (shortSchema != null && !shortSchema.isBlank()) {
                log.debug("[调试库] 逻辑表名解析到物理表：{} → {}.{}", bare, shortSchema, shortName);
                return shortSchema + "." + shortName;
            }
        }
        return table;
    }

    /**
     * 查询表所在 schema（找不到返回 null）。
     *
     * @param jdbc 连接源
     *
     * @param table 表名（小写）
     *
     * @return schema 名（如 act/wld/sys）
     */
    private String resolveSchema(JdbcTemplate jdbc, String table) {
        if (table == null || table.isBlank()) {
            return null;
        }
        // 入参可能是全限定名：只拿裸表名去问库（否则 act.actor_event 与 table_name 永远对不上）
        String bare = table.contains(".") ? table.substring(table.indexOf('.') + 1).trim() : table.trim();
        if (bare.isEmpty()) {
            return null;
        }
        try {
            List<String> schemas = jdbc.queryForList(
                    "SELECT table_schema FROM information_schema.tables WHERE LOWER(table_name) = ?"
                            + " ORDER BY table_schema",
                    String.class, bare.toLowerCase(Locale.ROOT));
            if (!schemas.isEmpty()) {
                return schemas.get(0);
            }
        } catch (Exception e) {
            // 解析失败不阻断：继续走 JDBC 元数据兜底，最后才退回裸表名让原有错误语义暴露
            log.debug("[调试库] information_schema 解析 schema 失败，改走 JDBC 元数据：{} : {}",
                    bare, e.getMessage());
        }
        // 兜底：世界库连接上实测 information_schema 查不到业务表（同一文件用文件基名打开时
        // 是另一个 catalog，见 P6-F2 遗留），JDBC 元数据不依赖 catalog 视图，按表名精确问连接本身。
        return schemaFromMetadata(jdbc, bare);
    }

    /**
     * 用 JDBC 元数据查表所在 schema（{@link #resolveSchema} 的兜底档）。
     *
     * <p>为什么不用 {@code information_schema}：世界库的「当前 catalog」取决于连接串写法，
     * 用文件基名与用 {@code file.mv.db} 打开会被 H2 当成两个库；一旦连到空目录，
     * {@code information_schema.tables} 只剩它自己那 35 行。JDBC 元数据是连接级的，
     * 不受这个坑影响。</p>
     *
     * @param jdbc 连接源
     *
     * @param bare 裸表名
     *
     * @return schema 名（找不到返回 null）
     */
    private String schemaFromMetadata(JdbcTemplate jdbc, String bare) {
        try {
            String[] holder = new String[1];
            jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) conn -> {
                DatabaseMetaData meta = conn.getMetaData();
                try (ResultSet rs = meta.getTables(conn.getCatalog(), null, bare,
                        new String[]{"TABLE"})) {
                    while (rs.next()) {
                        String name = rs.getString("TABLE_NAME");
                        if (name != null && name.equalsIgnoreCase(bare)) {
                            holder[0] = rs.getString("TABLE_SCHEM");
                            break;
                        }
                    }
                }
                return null;
            });
            return holder[0];
        } catch (Exception e) {
            log.debug("[调试库] JDBC 元数据解析 schema 也失败：{} : {}", bare, e.getMessage());
            return null;
        }
    }

    /**
     * 表名白名单校验（未命中抛 400）。
     *
     * @param whitelist 白名单
     *
     * @param table 表名
     *
     * @return 规范化后的表名（小写）
     */
    private String requireWhitelist(Set<String> whitelist, String table) {
        if (table == null) {
            throw new BizException(400, "表名不能为空");
        }
        String lower = table.trim().toLowerCase(Locale.ROOT);
        if (!whitelist.contains(lower)) {
            throw new BizException(400, "表不在白名单：仅允许调试只读浏览指定表");
        }
        return lower;
    }

    /**
     * 取表的可展示安全列（JDBC 元数据取全列 − 敏感列黑名单）。
     *
     * @param jdbc 连接源
     *
     * @param table 表名（已白名单校验）
     *
     * @return 安全列名列表（升序，与库一致）
     */
    private List<String> safeColumns(JdbcTemplate jdbc, String table) {
        // 入参可能是全限定名（act.actor_event）：元数据要按 schema + 裸表名分别查，
        // 否则 getColumns(catalog, null, "act.actor_event", null) 匹配不到任何列，
        // 后续 SELECT 列清单为空 → 又变成 bad SQL grammar。
        String plainTable = table;
        String schema = null;
        int dot = table.indexOf('.');
        if (dot > 0) {
            schema = table.substring(0, dot);
            plainTable = table.substring(dot + 1);
        } else {
            schema = resolveSchema(jdbc, table);
        }
        try (Connection conn = jdbc.getDataSource().getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            Set<String> cols = new LinkedHashSet<>();
            try (ResultSet rs = meta.getColumns(conn.getCatalog(), schema, plainTable, null)) {
                while (rs.next()) {
                    String col = rs.getString("COLUMN_NAME");
                    if (col != null) {
                        cols.add(col);
                    }
                }
            }
            return new ArrayList<>(filterSensitiveColumns(cols));
        } catch (SQLException e) {
            throw new BizException(500, "读取表列信息失败：" + e.getMessage());
        }
    }

    /**
     * 敏感列过滤（静态可测）：剔除 api_key/api_key_cipher/embedding 等敏感或超大连字段。
     *
     * @param columns 原始列名集合
     *
     * @return 过滤后的安全列集合（保持原顺序）
     */
    static Set<String> filterSensitiveColumns(Set<String> columns) {
        Set<String> out = new LinkedHashSet<>();
        for (String c : columns) {
            if (c == null) {
                continue;
            }
            String lower = c.toLowerCase(Locale.ROOT);
            if (SENSITIVE_COLUMNS.contains(lower)) {
                continue;
            }
            out.add(c);
        }
        return out;
    }
}
