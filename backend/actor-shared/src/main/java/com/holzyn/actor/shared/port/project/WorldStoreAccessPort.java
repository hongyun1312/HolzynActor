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

package com.holzyn.actor.shared.port.project;


import com.holzyn.actor.shared.port.map.SandboxQueryPort;
import java.sql.Connection;
import java.util.List;
import java.util.function.Consumer;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 分库存取契约（P146）。
 *
 * <p><b>用途</b>：开发者模式「数据」页要能<b>指定</b>看哪个库——系统库（目录库）还是某个存档的世界库，
 * 且未挂载的存档要能以只读连接打开、绝不触发建库或 Flyway 迁移。
 * 「库在哪、怎么连、连上之后复用哪个池」全是存储布局知识，属于 project；
 * 「哪些表允许看、怎么分页、哪些列要脱敏」是调试台的暴露策略，属于 ops。</p>
 *
 * <p><b>为什么交连接而不是行数据</b>：调试台的浏览逻辑（表清单/分页/关键字/脱敏）
 * 与 {@code /api/debug/db/*} 共用同一份实现，把它搬到 project 会立刻长出第二份白名单。
 * 反过来，只把「连接」借出去，暴露策略仍然只有一处。这与 {@code SandboxQueryPort}
 * 传 JSON 是同一条思路的两面：<b>谁拥有语义，谁就拥有实现</b>。</p>
 *
 * <p><b>为什么是 {@code Consumer} 而不是回调返回值</b>：契约签名里不允许出现
 * {@code Object}——泛型方法 {@code <T> T withDb(...)} 的擦除返回类型就是它，
 * {@code ContractGuardTest} 会判违规。需要结果时调用方在自己的容器里收集即可，
 * 这也正好对上「借出的连接返回即关」的资源语义。</p>
 *
 * <p><b>为什么是 {@link Connection} 而不是 {@code javax.sql.DataSource}</b>：
 * 契约层只允许 {@code java.*}（S3 依赖纯净性把 {@code javax.*} 一并算作外部依赖）。
 * 用连接还有一个额外好处：调用方拿不到池的引用，也就不可能「顺手关掉池」或
 * 把连接缓存到方法外——资源的生命周期被契约本身钉死在回调期间。</p>
 *
 * <p><b>只读约束</b>：实现必须保证存档库连接是<b>只读</b>的（挂载态复用池连接，未挂载态以
 * {@code ACCESS_MODE_DATA=r} 打开，回调返回即关）。本契约不提供任何写方法。</p>
 */
@FrozenApi(since = "1.3.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P146；ops 开发者数据页按范围借只读连接（连接即资源，回调结束即关）")
public interface WorldStoreAccessPort {

    /**
     * 数据页可选的「库范围」清单（JSON：{@code {system:{...}, archives:[...]}}）。
     *
     * @return 范围 JSON（永不为 {@code null}）
     */
    String scopesJson();

    /**
     * 某存档的目录结构（世界库文件 + 清单 + 资源目录；JSON）。
     *
     * @param worldId 存档 ID
     *
     * @return 目录 JSON（存档不存在由实现抛运行时异常）
     */
    String archiveFilesJson(long worldId);

    /**
     * 系统库（目录库）允许浏览的表清单（白名单的<b>事实来源</b>在 project：那是目录库 schema）。
     *
     * @return 表名列表（可能为空，永不 {@code null}）
     */
    List<String> systemTables();

    /**
     * 在系统库（目录库）上执行只读操作（复用常驻连接池，回调返回后连接归还）。
     *
     * @param action 只读操作（不得缓存 {@link Connection}、不得开写）
     */
    void withRegistryDb(Consumer<Connection> action);

    /**
     * 在某个存档库上执行只读操作（挂载态复用池，未挂载态只读打开；回调返回后连接即关）。
     *
     * @param worldId 存档 ID
     *
     * @param action  只读操作（不得缓存 {@link Connection}、不得开写）
     */
    void withWorldDb(long worldId, Consumer<Connection> action);
}
