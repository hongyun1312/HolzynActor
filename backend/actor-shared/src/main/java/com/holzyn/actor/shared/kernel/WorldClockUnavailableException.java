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

package com.holzyn.actor.shared.kernel;

/**
 * 世界时钟不可读（{@link SimClock} 的唯一失败形态）。
 *
 * <p>不代表「世界停了」——暂停的世界照样有可读的时钟行，只是 {@code running=false}。
 * 本异常只覆盖「读不到」：没有时钟行、行损坏、数据源不可用。</p>
 *
 * <p>unchecked 是有意的：时钟不可读是编程/数据错误，不是调用方每层都该处理的业务分支；
 * 想降级的调用点在自己边界 catch 并留痕（AGENTS.md §8.5.8「fail-closed 必须留痕」）。</p>
 */
public class WorldClockUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final long projectId;

    /**
     * 构造。
     *
     * @param projectId 读不到时钟的项目 ID
     * @param message 失败原因
     * @param cause 原始异常（可为 null）
     */
    public WorldClockUnavailableException(long projectId, String message, Throwable cause) {
        super("世界时钟不可读（projectId=" + projectId + "）：" + message, cause);
        this.projectId = projectId;
    }

    /**
     * 读不到时钟的项目 ID。
     *
     * @return 项目 ID
     */
    public long projectId() {
        return projectId;
    }
}
