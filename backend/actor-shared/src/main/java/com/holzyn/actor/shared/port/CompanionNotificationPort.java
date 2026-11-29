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
import com.holzyn.actor.shared.dto.CompanionNotificationView;

import java.util.List;

/**
 * 陪伴未读对外的一层只读汇总（P171）：通知中心的红点与下拉列表。
 *
 * <p><b>为什么不让通知中心直接读陪伴的表</b>：通知中心在容器层，陪伴的表在目录库的 {@code cmp} 域。
 * 容器直接读业务表会把"这一列叫什么"扩散到两个模块，之后改表就要改两处；而这条契约只承诺
 * 「有多少条未读」「最近的是哪几条」，实现怎么算由提供方决定。</p>
 *
 * <p><b>为什么只暴露未读</b>：通知列表里出现的每一条都必须能点开并变成已读，否则红点会永远消不掉。
 * 已读、连播、置顶这些语义属于陪伴自己的接口，通知中心只借一个数字与一份摘要。</p>
 *
 * <p><b>为什么没有 {@code projectId} 参数</b>：陪伴角色可以不属于任何项目；按项目过滤会让
 * 陪伴空间的未读在通知中心里永远看不见。</p>
 */
@FrozenApi(since = "1.3.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "只读汇总；已读回执走陪伴自己的消息接口")
public interface CompanionNotificationPort {

    /**
     * 全部角色的未读合计。
     *
     * @return 未读条数（没有角色或插件关闭时为 0）
     */
    int unreadTotal();

    /**
     * 最近的未读（按时间倒序）。
     *
     * @param limit 条数上限（1–20）
     *
     * @return 未读列表（非空；没有未读时为空列表）
     */
    List<CompanionNotificationView> recent(int limit);

    /**
     * 把全部未读标记为已读。
     *
     * @return 本次标记的条数
     */
    int markAllRead();
}
