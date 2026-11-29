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
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * HTTP 请求的上下文判定（V1.1.2-beta.1，唯一实现）。
 *
 * <p>两件事：</p>
 * <ol>
 *   <li><b>路径级默认</b>：只有"存档生命周期"那几个路径语义上永远是对着目录库的
 *       （列表 / 新建 / 详情 / 改名删除 / 当前挂载 / 打开关闭 / 清单 / 包导入），
 *       以及整段 {@code /api/companions/**}（陪伴角色不属于任何世界，表住在目录库），
 *       其余 {@code /api/worlds/{id}/...} 都是<b>世界内接口</b>（时钟、角色、记忆、知识…），
 *       必须打到世界库；</li>
 *   <li><b>未挂载时提前拒绝</b>：世界内接口在没有世界挂载时直接返回 503（可重试），
 *       不让它落到目录库撞上 {@code Schema "wld" not found} 的 500——后者看起来像数据库坏了，
 *       而真实原因只是世界正在打开/关闭；</li>
 *   <li><b>兜底清理</b>：无论如何都在 {@code finally} 里清空线程上下文。这一步不是可选项——
 *       本项目 350 个测试类没有 {@code @SpringBootTest}，任何"忘记还原"的标记都只会在真实
 *       运行里表现为"进过某个页面之后，别的页面开始读错库"，而且重启即消失，几乎不可能复现。</li>
 * </ol>
 *
 * <p><b>为什么不是"整个 /api/worlds 前缀都算全局"</b>（实测教训）：把世界内接口
 * 从旧的"项目"前缀改名成 {@code /api/worlds/{id}/...} 之后，前缀级判定
 * 会把 {@code GET /api/worlds/1/world-clock} 也判成全局请求 → 路由到目录库 → 目录库没有
 * {@code actor_world_clock}，直接 500 {@code Table "actor_world_clock" not found}。
 * 生命周期控制器本身有类级 {@code @GlobalContext}，这里的路径规则只是"提前判定 + 兜底清理"，
 * 因此<b>宁可窄</b>：判错成世界内会被路由到世界库（世界库确实有那些表），判错成全局则必然 500。</p>
 *
 * <p>为什么用过滤器而不是只在拦截器里做：拦截器只在 DispatcherServlet 命中处理器之后才执行，
 * 404、静态资源、异常提前返回等路径不会经过拦截器；而 {@code finally} 必须覆盖所有路径。</p>
 *
 * <p>顺序刻意靠前（{@code HIGHEST_PRECEDENCE + 100}）：必须早于任何会碰数据库的过滤器/拦截器，
 * 否则那一段的数据库访问仍看到上一次请求残留的上下文。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class WorldRequestContextFilter extends OncePerRequestFilter {

    /** 语义上永远读目录库的路径前缀（存档生命周期） */
    static final String WORLDS_API_PREFIX = "/api/worlds";

    /**
     * 对外 API 版本别名前缀（{@code /api/v1}）。
     *
     * <p>别名由 {@code actor-app} 的版本别名过滤器在进入处理器前还原成 {@code /api}，
     * 但那是<b>后置</b>的（排在本过滤器之后），本过滤器读到的仍是带版本的原始 URI。
     * 上下文判定必须与别名同口径，否则 {@code /api/v1/companions} 会被判成世界内请求、
     * 路由到挂载世界的库，撞上「Schema "cmp" not found」——开着世界时陪伴接口必 500，
     * 而同一个接口不带版本前缀时正常。</p>
     */
    static final String VERSION_ALIAS_PREFIX = "/api/v1";

    /**
     * 陪伴空间与陪伴角色的全部接口。
     *
     * <p>陪伴角色不属于任何世界（{@code project_id} 可空），它的表住在目录库 {@code cmp} schema 里。
     * 一旦默认路由指向当前挂载的世界库，这些接口就会去一个从不建 {@code cmp.*} 的库里查表——
     * 症状是「开着世界时陪她说话必定 500」，而关掉世界又正常，最难排查的那类环境相关故障。</p>
     *
     * <p>只认 {@code /api/companions} 这个前缀：世界内的陪伴入场接口在
     * {@code /api/worlds/{id}/companions/**} 下，那是世界内语义，必须继续按世界库路由。</p>
     */
    static final java.util.regex.Pattern COMPANION_GLOBAL_PATH =
            java.util.regex.Pattern.compile("^/api/companions(?:/.*)?$");

    /**
     * 本地账号与偏好接口（写的是目录库的全局表）。
     *
     * <p>{@code sys.local_account} 在 {@link MirrorTables} 里是<b>镜像表</b>：世界库里那份只是
     * 目录库的拷贝，重开世界会被整体覆盖。这类接口在世界挂载期间若按默认路由落到世界库，
     * 会被 {@link GlobalMirrorWriteGuard} 拦成 409 并打一条 ERROR——实测进每个项目空间都刷一次
     * （前端进项目即上报「上次所在项目」）。写入本身是合法的全局配置，所以按路径判成全局，
     * 让它落到目录库，而不是把守卫降级成静默丢弃。</p>
     */
    static final java.util.regex.Pattern ACCOUNT_GLOBAL_PATH =
            java.util.regex.Pattern.compile("^/api/local-account(?:/.*)?$");

    /**
     * 生命周期路径（{@code /api/worlds} 之后的形态）。
     *
     * <p>命中的都是"目录库自己就能回答"的请求：列表、新建、当前挂载、单档详情、改名删除、
     * 打开/关闭、清单、导入、导出。导出也在这里：它读的是<b>磁盘上的世界目录</b>与目录库索引，
     * 不经过路由数据源，所以判成全局是安全的，也免掉"必须挂载着才能导出"的伪约束。</p>
     *
     * <p>注意 {@code /api/worlds/import} 只认<b>精确</b>那一条：文件解析建世界的接口在
     * {@code /api/worlds/parse/**}（从 {@code /import/**} 迁出），它必须按"世界内"路由，
     * 因为确认创建后要立刻往新挂载的世界库里写角色/地点。</p>
     */
    private static final java.util.regex.Pattern LIFECYCLE_PATH =
            java.util.regex.Pattern.compile(
                    "^/api/worlds(?:/current|/import|/\\d+(?:/(?:open|close|manifest|export))?)?/?$");

    /**
     * 世界内路径（{@code /api/worlds/...} 里除去生命周期与文件解析建世界之外的其余部分）的形态。
     *
     * <p>命中的请求<b>必须</b>有世界挂载着：它们读的是 {@code wld}/{@code act}/{@code soc} 等只有
     * 世界库才有的 schema。未挂载时提前返回 503（可重试），而不是让请求落到目录库后炸出
     * {@code Schema "wld" not found}——那条 500 会被用户当成「数据库坏了」。</p>
     */
    private static final java.util.regex.Pattern WORLD_PATH =
            java.util.regex.Pattern.compile("^/api/worlds/.+");

    /**
     * 文件解析建世界的接口（{@code /api/worlds/parse/**}）。
     *
     * <p>它虽然挂在 {@code /api/worlds} 下，但语义是「从零建一个新世界」：解析阶段读的是目录库，
     * 此时往往<b>还没有任何世界被打开</b>。所以它既不算生命周期（确认创建后要写进新挂载的世界库），
     * 也不能要求「必须已挂载」。</p>
     */
    private static final java.util.regex.Pattern PARSE_PATH =
            java.util.regex.Pattern.compile("^/api/worlds/parse(?:/.*)?$");

    /** 当前挂载世界的读取入口（只读一个 volatile 字段，不碰数据库） */
    private final MountedWorld mountedWorld;

    /**
     * 构造（新增依赖只用于「世界内请求 + 未挂载」的提前拒绝）。
     *
     * @param mountedWorld 当前挂载世界
     */
    public WorldRequestContextFilter(MountedWorld mountedWorld) {
        this.mountedWorld = mountedWorld;
    }

    /**
     * 判定本次请求的上下文并保证还原。
     *
     * @param request  请求
     * @param response 响应
     * @param chain    过滤器链
     *
     * @throws ServletException 下游过滤器异常
     * @throws IOException      下游 IO 异常
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // 防御：上一个用到本线程的请求可能因异步/异常没还原
        WorldContext.clear();
        boolean global = isGlobalPath(request);
        boolean worldScoped = !global && isWorldScopedPath(request);
        if (worldScoped && !mountedWorld.isMounted()) {
            rejectNotMounted(response);
            return;
        }
        WorldContext.Scope globalScope = global ? WorldContext.global() : null;
        WorldContext.Scope worldScope = worldScoped ? WorldContext.worldScope() : null;
        try {
            chain.doFilter(request, response);
        } catch (WorldUnavailableException e) {
            // 挂载状态在请求处理中途被摘掉（关闭世界的窗口）：改成可重试的 503，而不是 500
            if (!response.isCommitted()) {
                rejectNotMounted(response);
            }
        } finally {
            if (globalScope != null) {
                globalScope.close();
            }
            if (worldScope != null) {
                worldScope.close();
            }
            WorldContext.clear();
        }
    }

    /**
     * 返回可重试的 503（世界未挂载/正在切换）。
     *
     * @param response 响应
     *
     * @throws IOException 写响应失败
     */
    private static void rejectNotMounted(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":503,\"message\":\"" + WorldUnavailableException.MESSAGE + "\"}");
    }

    /**
     * 是否路径级全局请求。
     *
     * @param request 请求
     *
     * @return true = 本次请求必须读目录库
     */    static boolean isGlobalPath(HttpServletRequest request) {
        String uri = internalPath(request.getRequestURI());
        if (uri == null) {
            return false;
        }
        return LIFECYCLE_PATH.matcher(uri).matches() || COMPANION_GLOBAL_PATH.matcher(uri).matches()
                || ACCOUNT_GLOBAL_PATH.matcher(uri).matches();
    }

    /**
     * 是否「必须有世界挂载」的世界内路径。
     *
     * @param request 请求
     *
     * @return true = 本次请求读的是世界库
     */
    static boolean isWorldScopedPath(HttpServletRequest request) {
        String uri = internalPath(request.getRequestURI());
        if (uri == null || isGlobalPath(request)) {
            return false;
        }
        return WORLD_PATH.matcher(uri).matches() && !PARSE_PATH.matcher(uri).matches();
    }

    /**
     * 去掉对外版本前缀，还原成内部路径口径。
     *
     * <p>只剥一层 {@code /api/v1}：{@code /api/v1x} 这类前缀相同的路径不是别名，原样返回。</p>
     *
     * @param uri 原始请求 URI
     *
     * @return 内部口径路径（非版本化请求原样返回）
     */
    static String internalPath(String uri) {
        if (uri == null || uri.isEmpty()) {
            return uri;
        }
        if (uri.equals(VERSION_ALIAS_PREFIX)) {
            return "/api";
        }
        if (uri.startsWith(VERSION_ALIAS_PREFIX + "/")) {
            return "/api" + uri.substring(VERSION_ALIAS_PREFIX.length());
        }
        return uri;
    }
}
