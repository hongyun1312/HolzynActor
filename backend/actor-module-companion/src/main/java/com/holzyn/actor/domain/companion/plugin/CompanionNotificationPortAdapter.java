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

package com.holzyn.actor.domain.companion.plugin;

import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.CompanionNotificationView;
import com.holzyn.actor.shared.port.CompanionNotificationPort;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * {@link CompanionNotificationPort} 的提供方实现：把"她发来但还没看的消息"汇总给通知中心。
 *
 * <p><b>为什么现算而不落一张通知表</b>：未读是消息表的一个状态（{@code read_at is null}），
 * 另存一份就要维护两者同步；而这里的数据量是"每个角色最多几条"，现算的成本可以忽略。</p>
 *
 * <p><b>为什么按时间倒序再截断</b>：红点列表的第一条一定是"最近她说的那句话"。按角色顺序收集
 * 再截断，会把最近说话的角色排在后面，用户点开看到的第一条却是三天前的。</p>
 *
 * <p><b>为什么整类都要显式切到目录库上下文</b>：{@code cmp.*} 只在目录库存在，而默认路由是
 * "当前挂载世界"。通知中心是容器层接口（{@code /api/notifications}），不在陪伴路径白名单里；
 * 一旦世界里挂着，这里的查询会被路由到世界库，请求直接 500（实测「点开铃铛必失败」）。
 * 数据属于本模块，路由就由本模块保证——不依赖调用方的 URL 长什么样。</p>
 */
@Component
public class CompanionNotificationPortAdapter implements CompanionNotificationPort {

    /** 汇总时每个角色最多看几条。 */
    private static final int PER_COMPANION_SCAN = 8;

    /** 摘要截断长度。 */
    private static final int TEXT_CLIP = 60;

    /** {@link #recent(int)} 的条数上限。 */
    private static final int MAX_RECENT = 20;

    private final CompanionProfileService profiles;
    private final CompanionMessageService messages;

    /** 目录库上下文切换（陪伴数据住在目录库；未装配时按当前线程原有上下文执行） */
    private final com.holzyn.actor.shared.port.WorldContextPort worldContext;

    public CompanionNotificationPortAdapter(CompanionProfileService profiles, CompanionMessageService messages,
                                            com.holzyn.actor.shared.port.WorldContextPort worldContext) {
        this.profiles = profiles;
        this.messages = messages;
        this.worldContext = worldContext;
    }

    @Override
    public int unreadTotal() {
        return inRegistry(this::countUnread);
    }

    @Override
    public List<CompanionNotificationView> recent(int limit) {
        int size = Math.max(1, Math.min(MAX_RECENT, limit));
        return inRegistry(() -> collectRecent(size));
    }

    @Override
    public int markAllRead() {
        return inRegistry(this::markAllReadNow);
    }

    /**
     * 在目录库上下文里求值（未装配切换器时直接执行）。
     *
     * @param body 求值动作
     *
     * @param <T>  返回值类型
     *
     * @return 求值结果
     */
    private <T> T inRegistry(java.util.function.Supplier<T> body) {
        if (worldContext == null) {
            return body.get();
        }
        // 契约只提供 void 形式（签名里不允许出现 Object），结果由局部持有者承接
        Object[] holder = new Object[1];
        worldContext.runAsGlobal(() -> holder[0] = body.get());
        @SuppressWarnings("unchecked")
        T value = (T) holder[0];
        return value;
    }

    /** 未读合计（调用方负责上下文）。 */
    private int countUnread() {
        long total = 0;
        for (CompanionProfile profile : profiles.listActive()) {
            total += messages.unread(profile.getId());
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** 最近未读汇总（调用方负责上下文与条数上限）。 */
    private List<CompanionNotificationView> collectRecent(int size) {
        List<CompanionNotificationView> views = new ArrayList<>();
        for (CompanionProfile profile : profiles.listActive()) {
            ZoneId zone = ZoneId.of(profile.getTimezone() == null
                    ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone());
            for (CompanionMessage message : messages.recent(profile.getId(), PER_COMPANION_SCAN)) {
                if (!CompanionMessage.ROLE_COMPANION.equals(message.getRole()) || message.getReadAt() != null) {
                    continue;
                }
                views.add(new CompanionNotificationView(profile.getId(), profile.getName(),
                        clip(message.getContent()), epochOf(message.getCreatedAt(), zone), message.getId()));
            }
        }
        views.sort(Comparator.comparingLong(CompanionNotificationView::atEpochMilli).reversed());
        return views.size() <= size ? views : new ArrayList<>(views.subList(0, size));
    }

    /** 全部标记已读（调用方负责上下文）。 */
    private int markAllReadNow() {
        int marked = 0;
        long now = System.currentTimeMillis();
        for (CompanionProfile profile : profiles.listActive()) {
            ZoneId zone = ZoneId.of(profile.getTimezone() == null
                    ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone());
            marked += messages.markRead(profile.getId(), null,
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone));
        }
        return marked;
    }

    private static String clip(String text) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return value.length() <= TEXT_CLIP ? value : value.substring(0, TEXT_CLIP) + "…";
    }

    private static long epochOf(LocalDateTime time, ZoneId zone) {
        return time == null ? 0L : time.atZone(zone).toInstant().toEpochMilli();
    }
}
