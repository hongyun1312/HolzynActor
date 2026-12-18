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

package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.worldstore.RegistryTables;
import com.holzyn.actor.domain.worldstore.WorldDataSourceFactory;
import com.holzyn.actor.domain.worldstore.WorldPaths;
import com.holzyn.actor.domain.worldstore.WorldRegistryService;
import com.holzyn.actor.domain.worldstore.WorldSummaryVO;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.project.WorldStoreAccessPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * {@link WorldStoreAccessPort}（P146）的过渡实现：分库的「在哪、怎么连」归 project。
 *
 * <p><b>为什么这段逻辑必须离开 ops</b>：{@code WorldPaths} / {@code WorldDataSourceFactory} /
 * {@code WorldRegistryService} / {@code RegistryTables} 全是存储布局知识——
 * 数据目录怎么分、存档库叫什么、未挂载时怎样只读打开、目录库有哪些表。
 * 调试台只需要「给我能浏览的范围」与「借我一个只读连接」，不该知道这些。</p>
 *
 * <p><b>为什么未挂载存档用 {@code DriverManager} 而不是工厂</b>：
 * {@link WorldDataSourceFactory#worldDataSource(String)} 会「建库 + 跑世界库迁移」——
 * 只是看一眼表清单，不该有创建/升级数据库的副作用。这里对<b>已打开的池</b>直接复用
 * （同一 JVM 内对同一 H2 文件无法开第二个不同参数的连接），对<b>未挂载</b>的存档
 * 用 {@code ACCESS_MODE_DATA=r} 只读打开，读完即关，不落任何写。</p>
 */
@Slf4j
@Component
public class WorldStoreAccessAdapter implements WorldStoreAccessPort {

    /** 存档目录结构最多返回的条目数（防一次拉爆响应） */
    private static final int MAX_FILES = 400;

    /** 目录遍历最大深度（worlds/&lt;uid&gt;/a/b 足够看清结构） */
    private static final int MAX_DEPTH = 3;

    /** 系统库范围标识 */
    private static final String SCOPE_SYSTEM = "system";

    /** 存档库范围标识 */
    private static final String SCOPE_WORLD = "world";

    private final WorldPaths paths;
    private final WorldRegistryService registryService;
    private final WorldDataSourceFactory dataSourceFactory;
    private final DataSource registryDataSource;
    private final ObjectMapper objectMapper;
    private final String dbUser;
    private final String dbPassword;

    /**
     * 构造器。
     *
     * @param paths               数据目录与存档路径解析
     *
     * @param registryService     存档索引（目录库里的世界行）
     *
     * @param dataSourceFactory   存档库连接池（已挂载的存档复用）
     *
     * @param registryDataSource  目录库数据源（显式指名，不靠「当前上下文恰好是全局」）
     *
     * @param objectMapper        JSON 映射器
     *
     * @param dbUser              H2 用户（与世界库连接池同源，避免只读连接被拒）
     *
     * @param dbPassword          H2 口令
     */
    public WorldStoreAccessAdapter(WorldPaths paths,
                                   WorldRegistryService registryService,
                                   WorldDataSourceFactory dataSourceFactory,
                                   @Qualifier("registryDataSource") DataSource registryDataSource,
                                   ObjectMapper objectMapper,
                                   @Value("${spring.datasource.username:sa}") String dbUser,
                                   @Value("${spring.datasource.password:}") String dbPassword) {
        this.paths = paths;
        this.registryService = registryService;
        this.dataSourceFactory = dataSourceFactory;
        this.registryDataSource = registryDataSource;
        this.objectMapper = objectMapper;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
    }

    @Override
    public String scopesJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("system", systemScope());
        List<Map<String, Object>> archives = new ArrayList<>();
        for (WorldSummaryVO w : registryService.list()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("scope", SCOPE_WORLD);
            m.put("worldId", w.id());
            m.put("worldUid", w.worldUid());
            m.put("name", w.name());
            m.put("mounted", w.mounted());
            m.put("status", w.worldStatus());
            m.put("statusLabel", w.worldStatusLabel());
            m.put("dirPresent", w.dirPresent());
            m.put("dbPresent", w.dbPresent());
            m.put("lockPresent", w.lockPresent());
            m.put("sizeBytes", w.sizeBytes());
            m.put("gameSecond", w.gameSecond());
            m.put("characterCount", w.characterCount());
            m.put("dbPath", w.worldUid() == null ? null : relative(paths.worldDbFile(w.worldUid())));
            m.put("dirPath", w.worldUid() == null ? null : relative(paths.worldDir(w.worldUid())));
            m.put("updatedAt", w.updatedAt());
            archives.add(m);
        }
        archives.sort(Comparator.comparing(m -> String.valueOf(m.get("name"))));
        out.put("archives", archives);
        return objectMapper.writeValueAsString(out);
    }

    @Override
    public String archiveFilesJson(long worldId) {
        WorldSummaryVO w = registryService.findById(worldId)
                .orElseThrow(() -> new BizException(404, "存档不存在：" + worldId));
        Path dir = paths.worldDir(w.worldUid());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("worldId", w.id());
        out.put("worldUid", w.worldUid());
        out.put("name", w.name());
        out.put("mounted", w.mounted());
        out.put("dirPath", relative(dir));
        out.put("dbPath", relative(paths.worldDbFile(w.worldUid())));
        out.put("sizeBytes", w.sizeBytes());
        out.put("dirPresent", w.dirPresent());

        List<Map<String, Object>> entries = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> stream = Files.walk(dir, MAX_DEPTH)) {
                stream.filter(p -> !p.equals(dir))
                        .sorted(Comparator.comparing(Path::toString))
                        .limit(MAX_FILES)
                        .forEach(p -> {
                            Map<String, Object> e = new LinkedHashMap<>();
                            boolean isDir = Files.isDirectory(p);
                            e.put("path", dir.relativize(p).toString().replace('\\', '/'));
                            e.put("dir", isDir);
                            e.put("depth", p.getNameCount() - dir.getNameCount());
                            e.put("sizeBytes", isDir ? null : fileSize(p));
                            entries.add(e);
                        });
            } catch (IOException e) {
                log.warn("[world-store] 读取存档目录失败 uid={}: {}", w.worldUid(), e.getMessage());
                out.put("error", e.getMessage());
            }
        }
        out.put("entries", entries);
        return objectMapper.writeValueAsString(out);
    }

    @Override
    public List<String> systemTables() {
        return RegistryTables.ALL;
    }

    @Override
    public void withRegistryDb(Consumer<Connection> action) {
        try (Connection conn = registryDataSource.getConnection()) {
            action.accept(conn);
        } catch (SQLException e) {
            throw new BizException(500, "打开系统库失败：" + e.getMessage());
        }
    }

    @Override
    public void withWorldDb(long worldId, Consumer<Connection> action) {
        String uid = registryService.findById(worldId)
                .orElseThrow(() -> new BizException(404, "存档不存在：" + worldId))
                .worldUid();
        DataSource pooled = dataSourceFactory.peek(uid);
        if (pooled != null) {
            try (Connection conn = pooled.getConnection()) {
                action.accept(conn);
            } catch (SQLException e) {
                throw new BizException(500, "打开存档库失败（可能正被其他进程占用）：" + e.getMessage());
            }
            return;
        }
        Path dbFile = paths.worldDbFile(uid);
        if (!Files.isRegularFile(dbFile)) {
            throw new BizException(409, "该存档的世界库文件不存在：" + relative(dbFile));
        }
        String url = paths.worldDbUrl(uid) + ";ACCESS_MODE_DATA=r";
        try (Connection conn = DriverManager.getConnection(url, dbUser, dbPassword)) {
            action.accept(conn);
        } catch (SQLException e) {
            throw new BizException(500, "打开存档库失败（可能正被其他进程占用）：" + e.getMessage());
        }
    }

    /** 系统库（目录库）范围描述。 */
    private Map<String, Object> systemScope() {
        Path file = paths.registryDbFile();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("scope", SCOPE_SYSTEM);
        m.put("label", "系统库（应用）");
        m.put("dbPath", relative(file));
        m.put("dataDir", relative(paths.dataDir()));
        m.put("exists", Files.isRegularFile(file));
        m.put("sizeBytes", fileSize(file));
        m.put("tableCount", RegistryTables.ALL.size());
        m.put("note", "账户 / 设置 / 供应商 / Prompt / 用量 / AI 调用日志 / 世界索引；与世界存档无关的全局数据。");
        return m;
    }

    /**
     * 相对数据根目录的展示路径（绝对路径对排查没用，还会暴露本机目录结构）。
     *
     * @param p 路径
     *
     * @return 相对路径（无法相对时返回文件名）
     */
    private String relative(Path p) {
        if (p == null) {
            return null;
        }
        try {
            return paths.dataDir().relativize(p.toAbsolutePath().normalize()).toString().replace('\\', '/');
        } catch (IllegalArgumentException e) {
            return p.getFileName() == null ? p.toString() : p.getFileName().toString();
        }
    }

    /**
     * 文件大小（不存在或读失败返回 null）。
     *
     * @param p 路径
     *
     * @return 字节数
     */
    private Long fileSize(Path p) {
        try {
            return Files.isRegularFile(p) ? Files.size(p) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
