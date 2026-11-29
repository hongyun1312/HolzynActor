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

package com.holzyn.actor.domain.companion.presence;

import com.holzyn.actor.domain.companion.plugin.CompanionAvailability;
import com.holzyn.actor.shared.dto.CompanionPresenceView;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.support.web.RequiresModeCapability;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 陪伴角色入场的接口。
 *
 * <p><b>为什么写接口声明 {@code companion.presence} 能力、读接口不声明</b>：带她进世界要有一个
 * 正在跑的世界（她跟着你走），聊天模式下那个世界是冻结的，请求应当被拦成 409 并说明原因；
 * 而「她在不在」是界面用来决定要不要显示按钮的事实，读不到就什么都不能显示。</p>
 *
 * <p><b>为什么索引接口没有 {@code projectId}</b>：它回答的是跨世界的问题——她现在在哪个世界。
 * 塞进项目路径段，就等于宣称「必须先知道她在哪，才能问她去哪了」。</p>
 */
@RestController
@RequestMapping("/api")
public class CompanionPresenceController {

    /** 插件开关与提示 */
    private final CompanionAvailability availability;

    /** 入场用例 */
    private final CompanionWorldPresenceService presences;

    public CompanionPresenceController(CompanionAvailability availability,
                                       CompanionWorldPresenceService presences) {
        this.availability = availability;
        this.presences = presences;
    }

    /**
     * 带她进世界（落点是你此刻站的地方）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 入场后的影子（含位置）
     */
    @PostMapping("/worlds/{projectId}/companions/{companionId}/enter")
    @RequiresModeCapability(ModeCapabilities.COMPANION_PRESENCE)
    public R<CompanionPresenceView> enter(@PathVariable Long projectId,
                                          @PathVariable Long companionId) {
        availability.requireEnabled();
        return R.ok(presences.enter(projectId, companionId));
    }

    /**
     * 让她回去（幂等）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return {@code {left: true}}
     */
    @PostMapping("/worlds/{projectId}/companions/{companionId}/leave")
    @RequiresModeCapability(ModeCapabilities.COMPANION_PRESENCE)
    public R<java.util.Map<String, Object>> leave(@PathVariable Long projectId,
                                                  @PathVariable Long companionId) {
        availability.requireEnabled();
        presences.leave(projectId, companionId);
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("left", true);
        return R.ok(body);
    }

    /**
     * 世界里在场的人（含位置）。
     *
     * @param projectId 项目 ID
     *
     * @return 在场影子列表（无人在场时为空列表）
     */
    @GetMapping("/worlds/{projectId}/companions")
    public R<List<CompanionPresenceView>> present(@PathVariable Long projectId) {
        availability.requireEnabled();
        return R.ok(presences.presentAt(projectId));
    }

    /**
     * 跨世界的入场索引：她现在在哪个世界。
     *
     * @return 索引条目（无人在世界里时为空列表）
     */
    @GetMapping("/companions/present")
    public R<List<CompanionPresenceViews.IndexEntry>> presentIndex() {
        availability.requireEnabled();
        return R.ok(presences.presentIndex());
    }
}
