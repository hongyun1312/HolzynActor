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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.platform.SettingEntryView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 设置项读写契约（P98）。
 *
 * <p><b>谁提供</b>：platform（{@code actor_setting} 的唯一写者）。<b>谁消费</b>：npc 的状态调参面
 * （把 {@code npc.state.*} 前缀的运行时覆盖值读写到同一张设置表）。</p>
 *
 * <p><b>为什么返回值只有键值两列</b>：调参面按前缀扫描、按整键读写；代理主键与审计列对它是噪声，
 * 带进契约只会诱使调用方用 id 做「同键多行」的分支——而 {@code setting_key} 上本来就有一条唯一索引。</p>
 *
 * <p><b>为什么 {@link #clearPrefix} 而不是「先 list 再逐个 delete」</b>：批量恢复默认的语义是
 * 「这个前缀下的覆盖全部撤销」，两段式调用会让中间态（删了一半）被别的读线程看见，
 * 也会把「删了 N 条」变成两次往返。提供方用一个 {@code delete ... where key like ?} 事务完成。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P98；B7 替代 npc 直接注入 ActorSettingRepository")
public interface SettingsStorePort {

    /**
     * 全部设置项（按主键升序，与 legacy {@code findAllByOrderByIdAsc} 同序）。
     *
     * @return 设置项列表（无数据返回空列表）
     */
    List<SettingEntryView> all();

    /**
     * 指定键是否存在。
     *
     * @param key 设置键
     *
     * @return true=存在
     */
    boolean exists(String key);

    /**
     * 读取指定键的值。
     *
     * @param key 设置键
     *
     * @return 值；不存在返回 {@code null}
     */
    String valueOf(String key);

    /**
     * 写入（不存在则新建）一条设置项。
     *
     * @param key 设置键
     *
     * @param value 值（文本）
     *
     * @param description 说明（写进 {@code actor_setting.description}；可空=不改）
     */
    void put(String key, String value, String description);

    /**
     * 删除指定键。
     *
     * @param key 设置键
     */
    void remove(String key);

    /**
     * 删除某个前缀下的全部设置项。
     *
     * @param prefix 键前缀
     *
     * @return 删除条数
     */
    int clearPrefix(String prefix);
}
