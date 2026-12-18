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

package com.holzyn.actor.domain.world.api;

import com.holzyn.actor.domain.world.dto.PlayerRequests;
import com.holzyn.actor.domain.world.player.PlayerAvatarService;
import com.holzyn.actor.shared.dto.character.AvatarDraft;
import com.holzyn.actor.shared.dto.character.AvatarView;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.support.web.RequiresModeCapability;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 玩家化身接口：进入 / 离场 / 快照 / 移动 / 说话 / 心跳 / 背包。
 *
 * <p><b>为什么快照要把「不在场」也答出来</b>：读不到化身不是错误，而是这个接口的正常答案之一。
 * 返回 404 会让前端把「他还没进来」当成一次失败去重试；返回 {@code present=false} 才能让界面
 * 安静地显示「进入世界」这一个动作。</p>
 *
 * <p><b>为什么写接口都声明 {@code player.avatar} 能力</b>：进入与移动会改变世界里能被感知到的事实，
 * 属于「动过之后的世界被改写」那一类。聊天模式下这类请求应当被拦成 409 并说明原因，
 * 而不是让人以为按钮坏了。读接口不声明——界面要靠它决定要不要显示「进入世界」。</p>
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/player")
@RequiredArgsConstructor
public class PlayerAvatarController {

    /** 化身服务（本表的唯一写入口） */
    private final PlayerAvatarService playerAvatarService;

    /**
     * 进入世界（已有身份则复用同一具身体恢复在场）。
     *
     * @param projectId 项目 ID
     *
     * @param draft 初始设定（可空：空则沿用上次的名字与位置）
     *
     * @return 在场化身
     */
    @PostMapping("/enter")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<AvatarView> enter(@PathVariable Long projectId,
                               @RequestBody(required = false) AvatarDraft draft) {
        return R.ok(playerAvatarService.enter(projectId, draft));
    }

    /**
     * 离场（幂等）。
     *
     * @param projectId 项目 ID
     *
     * @return 离场结果
     */
    @PostMapping("/leave")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<Map<String, Object>> leave(@PathVariable Long projectId) {
        playerAvatarService.leave(projectId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("left", true);
        return R.ok(body);
    }

    /**
     * 当前快照（位置 / 设定 / 背包）。
     *
     * @param projectId 项目 ID
     *
     * @return {@code {present, avatar}}
     */
    @GetMapping
    public R<Map<String, Object>> snapshot(@PathVariable Long projectId) {
        Optional<AvatarView> avatar = playerAvatarService.presentOf(projectId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("present", avatar.isPresent());
        body.put("avatar", avatar.orElse(null));
        return R.ok(body);
    }

    /**
     * 走到某个地点。
     *
     * @param projectId 项目 ID
     *
     * @param body 目标地点
     *
     * @return 移动后的化身
     */
    @PostMapping("/move")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<AvatarView> move(@PathVariable Long projectId,
                              @RequestBody(required = false) PlayerRequests.Move body) {
        return R.ok(playerAvatarService.move(projectId, body == null ? null : body.locationKey()));
    }

    /**
     * 在世界里说一句话。
     *
     * @param projectId 项目 ID
     *
     * @param body 说的话与对象
     *
     * @return {@code {eventId, locationName, heardBy, gameSecond}}
     */
    @PostMapping("/say")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<Map<String, Object>> say(@PathVariable Long projectId,
                                      @RequestBody(required = false) PlayerRequests.Say body) {
        PlayerAvatarService.SayResult result = playerAvatarService.say(projectId,
                body == null ? null : body.text(), body == null ? null : body.targetRef());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eventId", result.eventId());
        out.put("locationName", result.locationName());
        out.put("heardBy", result.heardBy());
        out.put("gameSecond", result.gameSecond());
        return R.ok(out);
    }

    /**
     * 心跳（前端定时调用；超过阈值未跳动即视为离线）。
     *
     * @param projectId 项目 ID
     *
     * @return {@code {present}}
     */
    @PostMapping("/heartbeat")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<Map<String, Object>> heartbeat(@PathVariable Long projectId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("present", playerAvatarService.heartbeat(projectId));
        return R.ok(body);
    }

    /**
     * 背包增减。
     *
     * @param projectId 项目 ID
     *
     * @param body 物品与变化量
     *
     * @return 变化后的化身（含最新背包）
     */
    @PostMapping("/items")
    @RequiresModeCapability(ModeCapabilities.PLAYER_AVATAR)
    public R<AvatarView> items(@PathVariable Long projectId,
                               @RequestBody(required = false) PlayerRequests.Items body) {
        int delta = body == null || body.delta() == null ? 0 : body.delta();
        return R.ok(playerAvatarService.changeItems(projectId,
                body == null ? null : body.defKey(), delta, body == null ? null : body.note()));
    }

    /**
     * 背包整包（只读）。
     *
     * @param projectId 项目 ID
     *
     * @return 物品列表
     */
    @GetMapping("/items")
    public R<List<com.holzyn.actor.shared.dto.item.PlayerItemView>> items(@PathVariable Long projectId) {
        return R.ok(playerAvatarService.itemsOf(projectId));
    }
}
