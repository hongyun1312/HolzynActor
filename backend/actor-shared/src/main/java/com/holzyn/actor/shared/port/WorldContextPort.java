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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 显式换库入口（P175）。
 *
 * <p><b>为什么需要它</b>：请求默认按 URL 决定打哪个库——{@code /api/worlds/**} 走世界库，
 * 其余走目录库。可有些用例天生横跨两库：她走进一个世界，既要在世界里留下「站在哪」，
 * 也要在目录库记下「她此刻在哪个世界」。跨库没有事务，也不该有，所以这类用例必须能<b>显式</b>
 * 说明「接下来这段属另一个库」。</p>
 *
 * <p><b>为什么不是一个 @Transactional 的跨库服务</b>：一个事务只能绑一个连接。把两库写包进同一个
 * 事务，第二段会悄悄落在第一个连接上——那是最难查的一类数据错乱（表不存在的报错还算好的，
 * 糟糕的是两张表恰好在同一 schema 下重名）。所以这里不提供事务，只提供上下文切换：
 * 切换后由各自的 {@code @Transactional} 各开各的事务。</p>
 *
 * <p><b>为什么只在两个事务之间调用</b>：已在事务中时切换没有意义——连接早就绑好了，
 * 上下文只影响下一次取连接。</p>
 *
 * <p><b>为什么只有一个 void 方法</b>：契约签名里不允许出现 {@code Object}（泛型擦除后就是它），
 * 所以「在另一个库里求值」由调用方用局部持有者承接，而不是让契约返回泛型。这一条限制换来的是
 * 契约层能被静态断言守住——值不值的交换不值得为它开口子。</p>
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "只切上下文不开事务；回调内不得跨库引用另一侧的实体或仓储")
public interface WorldContextPort {

    /**
     * 在目录库上下文里执行。
     *
     * @param action 待执行动作（内部各自开事务）
     */
    void runAsGlobal(Runnable action);
}
