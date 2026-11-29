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

package com.holzyn.actor;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 测试侧的仓库路径定位（`backend/architecture/` 下的台账与基线）。
 *
 * <p><b>为什么需要它</b>：surefire 的工作目录是<b>构件目录</b>（{@code backend/actor-app}），
 * 不是仓库根；而 {@code architecture/*.txt} 这类台账按设计住在 {@code backend/architecture}。
 * 从当前目录逐级向上找 {@code architecture} 目录，是唯一与「从哪一层启动测试」无关的定位方式。</p>
 *
 * <p><b>为什么集中成一个方法而不是每个测试各写一份</b>：{@code MappingsSnapshotTest}（路由基线）与
 * {@code RandomSourceGuardTest}（随机源白名单）读的是同一个目录、同一套「找不到就直接失败」的语义。
 * 两份拷贝迟早会漂移成「一个找 {@code architecture}、一个找 {@code backend/architecture}」，
 * 而症状是「基线看起来更新了、其实写到了别处」——静默失效，比报错难查得多。</p>
 */
final class BackendPaths {

    /** 向上查找的最大层数（构件目录 → backend → 仓库根，留一层余量）。 */
    private static final int MAX_DEPTH = 4;

    private BackendPaths() {
    }

    /**
     * 定位 {@code backend/architecture/} 下的文件。
     *
     * @param fileName 文件名（如 {@code mappings-baseline.txt}）
     *
     * @return 绝对路径（可能尚不存在——存在性由调用方判定）
     *
     * @throws IllegalStateException 向上四层都找不到 {@code architecture} 目录
     */
    static Path architecture(String fileName) {
        return backendRoot().resolve("architecture").resolve(fileName);
    }

    /**
     * 定位 {@code backend/} 目录（同时是「主源码扫描」的根：legacy 的 {@code src/main/java}
     * 与每个 {@code actor-*} 构件下的同名目录都在它下面）。
     *
     * @return backend 目录的绝对路径
     *
     * @throws IllegalStateException 向上四层都找不到 {@code architecture} 目录
     */
    static Path backendRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < MAX_DEPTH && dir != null; depth++) {
            if (isBackendRoot(dir)) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException(
                "找不到 backend 目录（应包含 architecture/ 或 actor-app/pom.xml，见 BackendPaths 注释）");
    }

    /**
     * 判定某层目录是否是 {@code backend/}。
     *
     * <p>两个地标任一成立即可：{@code architecture/}（台账所在的完整检出版）或 {@code actor-app/pom.xml}
     * （不含台账、仅源码的检出）。后者让只做源码扫描的守卫在精简检出里仍可运行，
     * 而读取台账的守卫仍会因文件缺失而明确失败，不会静默放行。</p>
     */
    private static boolean isBackendRoot(Path dir) {
        return Files.isDirectory(dir.resolve("architecture"))
                || Files.isRegularFile(dir.resolve("actor-app").resolve("pom.xml"));
    }
}
