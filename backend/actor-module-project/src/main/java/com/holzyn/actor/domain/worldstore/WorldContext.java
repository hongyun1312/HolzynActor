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

import java.util.function.Supplier;

/**
 * 世界上下文：线程级的「显式走全局库」标记（V1.1.2-beta.1）。
 *
 * <p><b>为什么只有 GLOBAL 一个标记，没有 WORLD 标记</b>：单活动世界模型下"当前挂载的世界"
 * 是一个全局单例状态（{@link WorldSessionService} 持有），所有线程天然看到同一个值。
 * 所以路由只需要回答一个问题——"这次访问是不是要**绕过**当前世界去打目录库"。
 * 反过来，若把"当前世界"也塞进 ThreadLocal，就得给仓库里 63 处自建线程池逐个挂
 * TaskDecorator 才不会丢上下文（AGENTS 里那类漏挂必出事故的改造），而丢上下文本身在
 * 单活动世界下是安全的：会回落到"当前挂载世界"，不会写到另一个世界去。</p>
 *
 * <p><b>为什么是可嵌套的计数而不是布尔</b>：{@code @GlobalContext} 标注的服务可能在另一个
 * 全局上下文内被调用（如迁移过程中调配置读取），布尔标记会被内层的退出提前清掉，
 * 导致外层后续访问悄悄走回世界库。计数只在归零时才真正退出。</p>
 *
 * <p>用法（务必用 try-with-resources 或 {@code runAsGlobal}，手写 enter/exit 遇异常会漏还原）：</p>
 * <pre>{@code
 * try (var scope = WorldContext.global()) {
 *     repository.findAll();          // 打到目录库
 * }
 * String name = WorldContext.callAsGlobal(() -> project.getName());
 * }</pre>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public final class WorldContext {

    /** 当前线程的全局上下文嵌套深度（0 = 未进入） */
    private static final ThreadLocal<Integer> GLOBAL_DEPTH = ThreadLocal.withInitial(() -> 0);

    /**
     * 当前线程是否处在「世界内请求」里（{@code /api/worlds/{id}/...} 这类只有世界库能回答的路径）。
     *
     * <p>与 {@link #GLOBAL_DEPTH} 分开：全局标记只回答「要不要绕过当前世界」，这个标记回答
     * 「这次访问到底需不需要一个世界」。只有后者为真时，未挂载才是错误——后台线程、目录库接口
     * 在没有世界时仍然应该正常工作。</p>
     */
    private static final ThreadLocal<Integer> WORLD_DEPTH = ThreadLocal.withInitial(() -> 0);

    private WorldContext() {
    }

    /**
     * 当前线程是否处于"显式全局"上下文。
     *
     * @return true = 本次访问应打到目录库
     */
    public static boolean isGlobal() {
        return GLOBAL_DEPTH.get() > 0;
    }

    /** 当前线程的嵌套深度（仅诊断/测试用） */
    public static int depth() {
        return GLOBAL_DEPTH.get();
    }

    /**
     * 进入全局上下文（可嵌套）。
     *
     * @return 作用域，关闭时退出一层；建议 try-with-resources
     */
    public static Scope global() {
        GLOBAL_DEPTH.set(GLOBAL_DEPTH.get() + 1);
        return new Scope(GLOBAL_DEPTH);
    }

    /**
     * 当前线程是否处在世界内请求。
     *
     * @return true = 本次访问必须落在世界库上
     */
    public static boolean isWorldScoped() {
        return WORLD_DEPTH.get() > 0;
    }

    /**
     * 标记当前线程为世界内请求（可嵌套，由请求过滤器在进入处理器前设置）。
     *
     * @return 作用域，关闭时退出一层
     */
    public static Scope worldScope() {
        WORLD_DEPTH.set(WORLD_DEPTH.get() + 1);
        return new Scope(WORLD_DEPTH);
    }

    /**
     * 在全局上下文里执行。
     *
     * @param action 待执行动作
     */
    public static void runAsGlobal(Runnable action) {
        try (Scope ignored = global()) {
            action.run();
        }
    }

    /**
     * 在全局上下文里求值。
     *
     * @param supplier 求值动作
     * @param <T>      返回类型
     *
     * @return 求值结果
     */
    public static <T> T callAsGlobal(Supplier<T> supplier) {
        try (Scope ignored = global()) {
            return supplier.get();
        }
    }

    /**
     * 在「当前挂载世界」上下文里求值（临时挂起全局标记，结束后原样恢复）。
     *
     * <p><b>为什么需要</b>：打开世界是目录库生命周期请求（{@link WorldRequestContextFilter}
     * 判成 GLOBAL），但打开成功后的地基自检（失效坐标视图、回填地点中心）读的是<b>世界库</b>
     * 表。若继续带着 GLOBAL 标记执行，查询会被路由到目录库，出现
     * 「Table "actor_world_map" not found」并把 `@Transactional` 方法标记成 rollback-only
     * （2026-11-07 实测：每次开世界都刷一条 UnexpectedRollbackException）。</p>
     *
     * <p>挂起只影响当前线程；恢复时按原深度还原（可嵌套在已有 GLOBAL 内）。</p>
     *
     * @param supplier 求值动作
     * @param <T>      返回类型
     *
     * @return 求值结果
     */
    public static <T> T callAsWorld(Supplier<T> supplier) {
        int saved = GLOBAL_DEPTH.get();
        GLOBAL_DEPTH.remove();
        try {
            return supplier.get();
        } finally {
            if (saved > 0) {
                GLOBAL_DEPTH.set(saved);
            }
        }
    }

    /**
     * 清空当前线程的上下文。
     *
     * <p>只给测试与线程池提交前的防御性清理用：正常路径必须靠 {@link Scope} 自动退出，
     * 手动 clear 会掩盖"忘记退出"的缺陷。</p>
     */
    public static void clear() {
        GLOBAL_DEPTH.remove();
        WORLD_DEPTH.remove();
    }

    /** 全局上下文作用域（幂等关闭，防重复 close 把深度减成负数） */
    public static final class Scope implements AutoCloseable {

        /** 由哪个线程标记（全局/世界内）计数 */
        private final ThreadLocal<Integer> depth;

        private boolean closed;

        private Scope(ThreadLocal<Integer> depth) {
            this.depth = depth;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            int next = depth.get() - 1;
            if (next <= 0) {
                depth.remove();
            } else {
                depth.set(next);
            }
        }
    }
}
