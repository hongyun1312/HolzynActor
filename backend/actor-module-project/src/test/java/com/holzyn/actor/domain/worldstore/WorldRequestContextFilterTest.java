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

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 请求上下文判定（{@link WorldRequestContextFilter#isGlobalPath}）的路径口径测试。
 *
 * <p>为什么值得单独一个测试：这里的判定错了不会编译失败，运行期表现是"某个页面 500：
 * 表不存在"——M5 把世界内接口改名到 {@code /api/worlds/{id}/...} 之后，前缀级判定曾把所有
 * 世界内请求都判成"全局"，`GET /api/worlds/1/world-clock` 直接打在目录库上，500
 * {@code Table "actor_world_clock" not found}。这类错误只有真跑起来才会撞到，必须留网。</p> *
 * <p>规则一句话：<b>目录库自己能回答的（生命周期）算全局，世界库才有的（世界内接口）不算</b>。
 * 判错成世界内 → 路由到世界库（世界库确实有那些表，能跑）；判错成全局 → 必然 500。</p>
 *
 * <p>所属模块：test/domain/worldstore</p>
 */
class WorldRequestContextFilterTest {

    @Test
    @DisplayName("存档生命周期路径 → 全局（只读目录库）")
    void lifecyclePathsAreGlobal() {
        String[] globals = {
                "/api/worlds",              // 列表 / 新建
                "/api/worlds/",             // 带斜杠的列表
                "/api/worlds/current",      // 当前挂载
                "/api/worlds/1",            // 详情 / 改名 / 归档删除
                "/api/worlds/1/open",
                "/api/worlds/1/close",
                "/api/worlds/1/manifest",
                "/api/worlds/1/export",     // M6：导出读磁盘目录 + 目录库索引，不走世界库路由
                "/api/worlds/import"
        };
        for (String uri : globals) {
            assertTrue(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "应判为全局（目录库）：" + uri);
        }
    }

    @Test
    @DisplayName("陪伴接口 → 全局（陪伴角色的表住在目录库 cmp，世界库里没有）")
    void companionPathsAreGlobal() {
        String[] globals = {
                "/api/companions",
                "/api/companions/",
                "/api/companions/1",
                "/api/companions/1/messages",
                "/api/companions/1/messages/9/read",
                "/api/companions/1/status",
                "/api/companions/1/schedule"
        };
        for (String uri : globals) {
            assertTrue(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "陪伴接口应判为全局（目录库）：" + uri);
        }
    }

    @Test
    @DisplayName("世界内的陪伴入场接口仍按世界库路由（/api/worlds/{id}/companions/**）")
    void worldScopedCompanionPathsAreNotGlobal() {
        String[] worldScoped = {
                "/api/worlds/1/companions/present",
                "/api/worlds/1/companions/2/enter",
                "/api/worlds/1/companions/2/leave"
        };
        for (String uri : worldScoped) {
            assertFalse(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "世界内陪伴接口必须打到世界库：" + uri);
        }
    }

    @Test
    @DisplayName("本地账号接口 → 全局（sys.local_account 是镜像表，写世界库会被守卫拦成 409）")
    void accountPathsAreGlobal() {
        String[] globals = {
                "/api/local-account",
                "/api/local-account/me",
                "/api/local-account/last-project",
                "/api/local-account/onboarded",
                "/api/local-account/first-run-guide"
        };
        for (String uri : globals) {
            assertTrue(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "账号接口应判为全局（目录库）：" + uri);
        }
    }

    @Test
    @DisplayName("世界内接口 → 非全局（必须打到世界库，否则 500 表不存在）")
    void worldScopedPathsAreNotGlobal() {
        String[] worldScoped = {
                "/api/worlds/1/world-clock",                       // M5 实测踩过：曾被判成全局 → 500
                "/api/worlds/1/characters",
                "/api/worlds/1/characters/7/goals",
                "/api/worlds/1/memories",
                "/api/worlds/1/knowledge-docs",
                "/api/worlds/1/scenes",
                "/api/worlds/1/timeline",
                "/api/worlds/1/world-setting",
                "/api/worlds/1/ordinary-npcs",
                "/api/worlds/parse/parse",                         // M6：文件解析建世界（确认创建后要写世界库）
                "/api/worlds/parse/confirm",
                "/api/worlds/1/1/open"                              // 多段数字不是生命周期形态
        };
        for (String uri : worldScoped) {
            assertFalse(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "不应判为全局（会打到目录库）：" + uri);
        }
    }

    @Test
    @DisplayName("非 /api/worlds 路径不因前缀相似被误判（普通世界接口与静态资源）")
    void otherPathsAreUntouched() {
        for (String uri : new String[]{"/api/settings", "/world/1/sandbox", "/", "/api/legacy-prefix",
                "/api/local-accountx"}) {
            assertFalse(WorldRequestContextFilter.isGlobalPath(request(uri)), "不该判为全局：" + uri);
        }
    }

    @Test
    @DisplayName("对外版本别名 /api/v1/** 与内部口径同判（陪伴全局、世界内非全局）")
    void versionedAliasSharesTheSameVerdict() {
        String[] globals = {
                "/api/v1/companions",
                "/api/v1/companions/1",
                "/api/v1/companions/1/messages",
                "/api/v1/worlds",
                "/api/v1/worlds/current",
                "/api/v1/worlds/1/open",
                "/api/v1/worlds/1/close",
                "/api/v1/worlds/1/manifest",
                "/api/v1/worlds/1/export",
                "/api/v1/local-account/last-project"
        };
        for (String uri : globals) {
            assertTrue(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "版本别名下应判为全局（目录库）：" + uri);
        }
        String[] worldScoped = {
                "/api/v1/worlds/1/world-clock",
                "/api/v1/worlds/1/characters",
                "/api/v1/worlds/1/memories",
                "/api/v1/worlds/1/companions/2/enter",
                "/api/v1x/companions"
        };
        for (String uri : worldScoped) {
            assertFalse(WorldRequestContextFilter.isGlobalPath(request(uri)),
                    "版本别名下仍应打到世界库：" + uri);
        }
        assertEquals("/api/companions", WorldRequestContextFilter.internalPath("/api/v1/companions"));
        assertEquals("/api", WorldRequestContextFilter.internalPath("/api/v1"));
        assertEquals("/api/worlds/1", WorldRequestContextFilter.internalPath("/api/worlds/1"));
    }

    /** 构造只带 URI 的请求（{@code getRequestURI} 即真实路径，不带 query） */
    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", uri);
        req.setRequestURI(uri);
        return req;
    }

    @Test
    @DisplayName("世界内路径判定：生命周期/陪伴/文件解析不算，其余 /api/worlds/** 都算")
    void worldScopedPathRecognition() {
        assertTrue(WorldRequestContextFilter.isWorldScopedPath(request("/api/worlds/434/world-clock")));
        assertTrue(WorldRequestContextFilter.isWorldScopedPath(request("/api/worlds/434/timeline")));
        assertTrue(WorldRequestContextFilter.isWorldScopedPath(request("/api/v1/worlds/434/characters")));
        assertFalse(WorldRequestContextFilter.isWorldScopedPath(request("/api/worlds")),
                "列表/新建是目录库接口");
        assertFalse(WorldRequestContextFilter.isWorldScopedPath(request("/api/worlds/434/open")),
                "打开世界本身不能要求「已经挂载」");
        assertFalse(WorldRequestContextFilter.isWorldScopedPath(request("/api/companions/1")),
                "陪伴接口住在目录库，不需要世界");
        assertFalse(WorldRequestContextFilter.isWorldScopedPath(request("/api/worlds/parse/parse")),
                "从零建世界时还没有任何世界被打开");
    }

    @Test
    @DisplayName("未挂载世界时，世界内请求直接 503（可重试），不再落到目录库炸 Schema 不存在")
    void rejectsWorldScopedRequestWhenNothingMounted() throws Exception {
        WorldRequestContextFilter filter = new WorldRequestContextFilter(new MountedWorld());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> reached.set(true);

        filter.doFilterInternal(request("/api/worlds/434/world-clock"), response, chain);

        assertFalse(reached.get(), "未挂载时不得进入处理器");
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains("稍后重试"), "提示要可操作，不能是内部错误文案");
    }

    @Test
    @DisplayName("已挂载世界时，世界内请求正常放行并带上世界内标记；请求结束后标记必须清空")
    void passesWorldScopedRequestWhenMounted() throws Exception {
        MountedWorld mounted = new MountedWorld();
        mounted.mount("4f6a2c1e-0000-0000-0000-00000000abcd");
        WorldRequestContextFilter filter = new WorldRequestContextFilter(mounted);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean marked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> marked.set(WorldContext.isWorldScoped());

        filter.doFilterInternal(request("/api/worlds/434/timeline"), response, chain);

        assertTrue(marked.get(), "处理器内应看到世界内标记");
        assertFalse(WorldContext.isWorldScoped(), "请求结束后标记必须清空（否则下一个请求会误判）");
    }

    @Test
    @DisplayName("未挂载时目录库接口照常放行（后台任务/健康检查不能被误伤）")
    void passesRegistryPathsWithoutMountedWorld() throws Exception {
        WorldRequestContextFilter filter = new WorldRequestContextFilter(new MountedWorld());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> reached.set(true);

        filter.doFilterInternal(request("/api/local-account/me"), response, chain);

        assertTrue(reached.get(), "目录库接口不该被 503 拦住");
    }
}
