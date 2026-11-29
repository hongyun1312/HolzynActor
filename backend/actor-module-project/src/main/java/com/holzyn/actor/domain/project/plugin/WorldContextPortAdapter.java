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

import com.holzyn.actor.domain.worldstore.WorldContext;
import com.holzyn.actor.shared.port.WorldContextPort;
import org.springframework.stereotype.Component;

/**
 * 显式换库入口的实现（{@link WorldContextPort}）。
 *
 * <p><b>为什么薄得只剩转调</b>：换库的语义（可嵌套计数、退出还原、跨库不共享事务）全部由
 * {@link WorldContext} 与路由数据源解释。适配器里再包一层判断，就会出现「端口说的和路由做的不是
 * 同一件事」——这类分叉在真跑起来时才显形，而且表现为数据写错库。</p>
 */
@Component
public class WorldContextPortAdapter implements WorldContextPort {

    @Override
    public void runAsGlobal(Runnable action) {
        WorldContext.runAsGlobal(action);
    }
}
