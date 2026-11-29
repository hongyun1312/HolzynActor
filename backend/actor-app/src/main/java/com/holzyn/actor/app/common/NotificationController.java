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

package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.dto.CompanionNotificationView;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.CompanionNotificationPort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通知中心接口：目前的数据源是陪伴未读（{@link CompanionNotificationPort}）。
 *
 * <p><b>为什么容器层只做汇总</b>：红点要"一条消息都没有时是 0"，这个判断必须由知道消息的模块回答。
 * 容器拿到的是契约（未读合计 + 最近几条），不碰陪伴的表，也不猜"哪张表算通知"。</p>
 *
 * <p><b>为什么插件缺席时不报错而是返回 0</b>：陪伴是可选插件。通知铃铛在没装陪伴的环境里
 * 应当安静地显示"没有新消息"，而不是每 30 秒在控制台刷一个 404。</p>
 *
 * <p><b>为什么列表项带 {@code route}</b>：铃铛点开一条要能落到"她那一页"。路由由这里给出，
 * 前端不必知道"陪伴图标的落地路径"这件事——那条规则属于界面拓扑，改一次不该改两处。</p>
 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    /** 陪伴未读的落地路径（前端直接跳转）。 */
    private static final String COMPANION_ROUTE = "/companion/";

    /** 陪伴通知的类型标识。 */
    private static final String TYPE_COMPANION = "companion";

    private final ObjectProvider<CompanionNotificationPort> companionNotifications;

    /**
     * 通知列表（陪伴未读按时间倒序）。
     *
     * @param page 页码（默认 1）
     *
     * @param size 每页条数（默认 8）
     *
     * @return 列表与总数
     */
    @GetMapping
    public R<Map<String, Object>> list(@RequestParam(name = "page", defaultValue = "1") int page,
                                       @RequestParam(name = "size", defaultValue = "8") int size) {
        int pageSize = Math.max(1, Math.min(50, size));
        List<Map<String, Object>> items = new ArrayList<>();
        CompanionNotificationPort port = companionNotifications.getIfAvailable();
        if (port != null) {
            for (CompanionNotificationView view : port.recent(Math.min(pageSize, 20))) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", view.messageId());
                item.put("type", TYPE_COMPANION);
                item.put("title", view.companionName() + " 发来消息");
                item.put("content", view.text());
                item.put("isRead", false);
                item.put("createdAt", LocalDateTime.ofInstant(Instant.ofEpochMilli(view.atEpochMilli()),
                        ZoneId.systemDefault()).toString());
                item.put("companionId", view.companionId());
                item.put("messageId", view.messageId());
                item.put("route", COMPANION_ROUTE + view.companionId());
                items.add(item);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("list", items);
        body.put("total", items.size());
        body.put("page", page);
        body.put("size", pageSize);
        return R.ok(body);
    }

    /**
     * 未读通知数（陪伴未读合计）。
     *
     * @return 未读数
     */
    @GetMapping("/unread-count")
    public R<Integer> unreadCount() {
        CompanionNotificationPort port = companionNotifications.getIfAvailable();
        return R.ok(port == null ? 0 : port.unreadTotal());
    }

    /**
     * 标记单条通知已读。
     *
     * <p>陪伴消息的已读走陪伴自己的回执接口（需要角色 ID），本端点保留给"非陪伴来源"的通知；
     * 现在没有别的来源，因此按幂等成功返回。</p>
     *
     * @param id 通知主键
     *
     * @return 标记结果
     */
    @PutMapping("/{id}/read")
    public R<Map<String, Object>> markRead(@PathVariable("id") Long id) {
        return R.ok(Map.of("id", id, "read", true));
    }

    /**
     * 全部标记已读（陪伴未读一次性清空）。
     *
     * @return 标记条数
     */
    @PutMapping("/read-all")
    public R<Map<String, Object>> markAllRead() {
        CompanionNotificationPort port = companionNotifications.getIfAvailable();
        int marked = port == null ? 0 : port.markAllRead();
        return R.ok(Map.of("readAll", true, "marked", marked));
    }
}
