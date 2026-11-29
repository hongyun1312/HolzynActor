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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.support.tx.AfterCommit;
import com.holzyn.actor.shared.port.AfterCommitPort;

/**
 * {@link AfterCommitPort} 的过渡实现：转发到 legacy 的 {@code common.AfterCommit}。
 *
 * <p>只有一行方法体，看似多余，但这层必须存在：{@code AfterCommit} 直接依赖 Spring 的
 * {@code TransactionSynchronizationManager}，插件不许碰 Spring 事务设施；而「有没有事务、
 * 要不要挂同步」的判断只有适配器这一侧能做。</p>
 */
public class AfterCommitPortAdapter implements AfterCommitPort {

    @Override
    public void runAfterCommit(String what, Runnable action) {
        AfterCommit.runAfterCommit(what, action);
    }
}
