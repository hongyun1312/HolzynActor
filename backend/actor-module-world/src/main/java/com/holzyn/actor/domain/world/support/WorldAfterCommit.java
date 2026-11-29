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

package com.holzyn.actor.domain.world.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 世界插件内的「事务提交后执行」工具（剩余次批）。
 *
 * <p><b>为什么要有一份</b>：{@code common.AfterCommit} 住在 legacy 模块，世界插件不能反向依赖它；
 * 而「事务里算派生数据、提交后再落盘/发事件」这条纪律在世界域同样适用（宏观事件的跨模块
 * 指令就是典型：宏指令要落库，meso 协同只应在宏事件提交后触发，否则回滚会留下幽灵指令）。</p>
 *
 * <p><b>语义与 legacy 版逐字一致</b>：有事务同步 → 注册 afterCommit；无事务 → 立即执行；
 * 异常只记日志不外抛（增强环节绝不反噬业务）。R4 拆构件时若把 {@code common} 的通用工具
 * 下沉到 {@code actor-support}，两份可合并为该处唯一一份。</p>
 */
@Slf4j
public final class WorldAfterCommit {

    private WorldAfterCommit() {
    }

    /**
     * 事务提交后执行（无事务同步时立即执行）；异常只记日志，不外抛。
     *
     * @param what 人类可读的动作名（日志定位用）
     *
     * @param action 待执行动作（null=空操作）
     */
    public static void runAfterCommit(String what, Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeRun(what, action);
                }
            });
            return;
        }
        // 无事务（单测/非事务调用）：立即执行，语义与 legacy 版一致
        safeRun(what, action);
    }

    /** 执行并吞掉异常（只告警）。 */
    private static void safeRun(String what, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.warn("[提交后执行] {} 失败（已隔离，不影响主流程）: {}", what, e.getMessage());
        }
    }
}
