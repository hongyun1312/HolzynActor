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

package com.holzyn.actor.domain.world.companion;

import com.holzyn.actor.domain.world.companion.entity.CompanionPresence;
import com.holzyn.actor.domain.world.companion.repository.CompanionPresenceRepository;
import com.holzyn.actor.domain.world.entity.PlayerAvatar;
import com.holzyn.actor.domain.world.repository.PlayerAvatarRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.CompanionPresenceView;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.LocationQueryPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.shared.util.WorldEventCommands;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 陪伴角色在世界内的影子（{@code wld.companion_presence} 的唯一写入口）。
 *
 * <p><b>她不是 NPC</b>：没有角色档案、没有需求与情绪、不参与人口、谱系与日程调度，也不会被
 * 世界推进带着走一步。影子只回答一个问题——「她此刻跟在你身边的哪个位置」。NPC 之所以能「看见她」，
 * 是因为感知把在场影子并入了所见，而不是因为她变成了一个角色。</p>
 *
 * <p><b>为什么入场必须有人在跟</b>：跟随者的落点就是玩家此刻站的地方。玩家不在场时给她一个位置，
 * 等于替玩家决定「你先站这儿」——世界里从此会有一个没人带过来的人。所以入场先问「玩家在不在」，
 * 不在就如实拒绝（409），而不是静默给她一个默认出生点。</p>
 *
 * <p><b>为什么入场写事件、离场不写</b>：她走进世界是别人可能注意到的事（同地点角色的【世界动态】里
 * 会出现「某某来了」）；她离开通常发生在界面关掉的那一刻，写一条事件只会让世界动态里塞满
 * 「她走了」——离开是安静的事，NPC 记住的是她来过。这两条都不写编年史：编年史记的是世界的大事，
 * 不是谁上线了。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanionPresenceService {

    /** 世界事件的类别：陪伴角色入场 */
    private static final String EVENT_KIND = "companion_presence";

    /** 世界事件的来源标识 */
    private static final String EVENT_SOURCE = "companion";

    /** 显示名长度上限（与表列同宽） */
    private static final int NAME_MAX = 64;

    /** 入场事件标题长度上限 */
    private static final int TITLE_MAX = 120;

    /** 影子行仓库（本表唯一写入口） */
    private final CompanionPresenceRepository presences;

    /** 玩家化身仓库（只读：入场落点与跟随目标都来自玩家此刻的位置） */
    private final PlayerAvatarRepository avatars;

    /** 项目存在性（世界没建好之前不该有人进来） */
    private final ProjectPort projects;

    /** 地点只读查询（地点中心决定坐标） */
    private final LocationQueryPort locations;

    /** 世界时钟（时间轴与审计列） */
    private final WorldClockService clock;

    /** 世界事件总线（入场事件） */
    private final WorldEventPublishPort eventBus;

    /** JSON 序列化（事件载荷） */
    private final ObjectMapper json;

    /**
     * 列出当前在场的影子。
     *
     * @param projectId 项目 ID
     *
     * @return 在场影子（非空；无人在场时为空列表）
     */
    @Transactional(readOnly = true)
    public List<CompanionPresenceView> presentAt(long projectId) {
        return presences.findByProjectIdAndLeavedAtIsNullOrderByIdAsc(projectId).stream()
                .map(CompanionPresenceService::toView)
                .toList();
    }

    /**
     * 读某个角色在这个世界的影子。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 在场影子；不在场时为空
     */
    @Transactional(readOnly = true)
    public Optional<CompanionPresenceView> presentOf(long projectId, long companionId) {
        return presences.findByProjectIdAndCompanionId(projectId, companionId)
                .filter(row -> row.getLeavedAt() == null)
                .map(CompanionPresenceService::toView);
    }

    /**
     * 入场（已在场时把位置拉回到玩家身边）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @param displayName 显示名（可空：空则沿用上一次的名字）
     *
     * @return 入场后的影子（非空）
     *
     * @throws BizException 项目不存在（404）、玩家不在场（409）
     */
    @Transactional
    public CompanionPresenceView enter(long projectId, long companionId, String displayName) {
        if (!projects.exists(projectId)) {
            throw new BizException(404, "项目不存在或已归档：" + projectId);
        }
        PlayerAvatar avatar = avatars.findByProjectId(projectId)
                .filter(row -> row.getLeavedAt() == null)
                .orElseThrow(() -> new BizException(409, "你还没进入这个世界，她没法跟过来"));
        LocalDateTime now = LocalDateTime.now();
        CompanionPresence row = presences.findByProjectIdAndCompanionId(projectId, companionId)
                .orElseGet(() -> {
                    CompanionPresence created = new CompanionPresence();
                    created.setProjectId(projectId);
                    created.setCompanionId(companionId);
                    created.setDisplayName(nameOf(displayName, null));
                    return created;
                });
        row.setDisplayName(nameOf(displayName, row.getDisplayName()));
        // 入场即「回到你身边」：位置取自玩家当前所在地点，而不是她上次站的地方
        String place = blankToNull(avatar.getLocationKey());
        row.setLocationKey(place);
        row.setX(avatar.getX());
        row.setY(avatar.getY());
        row.setEnteredAt(now);
        row.setLeavedAt(null);
        row.setVisible(true);
        row.setGameSecond(gameSecondOf(projectId));
        row.setUpdatedAt(now);
        CompanionPresence saved = presences.save(row);
        publishEntered(projectId, saved, place);
        log.info("[影子] 入场：project={} companion={} name={} at={}",
                projectId, companionId, saved.getDisplayName(), place);
        return toView(saved);
    }

    /**
     * 离场（幂等）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     */
    @Transactional
    public void leave(long projectId, long companionId) {
        CompanionPresence row = presences.findByProjectIdAndCompanionId(projectId, companionId).orElse(null);
        if (row == null || row.getLeavedAt() != null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        row.setLeavedAt(now);
        row.setUpdatedAt(now);
        row.setGameSecond(gameSecondOf(projectId));
        presences.save(row);
        log.info("[影子] 离场：project={} companion={} 停留至={}", projectId, companionId, row.getLocationKey());
    }

    /**
     * 把跟随中的影子挪到指定地点（玩家移动的同一拍调用）。
     *
     * <p><b>为什么不做「最近可达点」</b>：化身的移动是「跳到地点」，不是沿路推进，中间没有
     * 「到不了」的中间态——目标地点解析不出来时，玩家自己也过不去，这条路径根本不会被调用。
     * 硬造一个「停在半路」的位置，等于在世界上放一个哪儿都不在的人。</p>
     *
     * @param projectId 项目 ID
     *
     * @param locationKey 目标地点键（为空时不移动）
     */
    @Transactional
    public void followTo(long projectId, String locationKey) {
        String place = blankToNull(locationKey);
        if (place == null) {
            return;
        }
        List<CompanionPresence> following =
                presences.findByProjectIdAndLeavedAtIsNullOrderByIdAsc(projectId).stream()
                        .filter(CompanionPresence::isFollowAvatar)
                        .toList();
        if (following.isEmpty()) {
            return;
        }
        WorldLocationView target = centerOf(projectId, place);
        Double x = target == null ? null : target.centerX();
        Double y = target == null ? null : target.centerZ();
        LocalDateTime now = LocalDateTime.now();
        long gameSecond = gameSecondOf(projectId);
        for (CompanionPresence row : following) {
            row.setLocationKey(place);
            if (x != null && y != null) {
                row.setX(x);
                row.setY(y);
            }
            row.setGameSecond(gameSecond);
            row.setUpdatedAt(now);
            presences.save(row);
        }
        log.info("[影子] 跟随：project={} → {}（{} 人）", projectId, place, following.size());
    }

    /**
     * 切换跟随开关（她可以留在原地等人回来）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @param follow true=跟着走
     *
     * @return 变更后的影子
     *
     * @throws BizException 不在场（409）
     */
    @Transactional
    public CompanionPresenceView setFollowing(long projectId, long companionId, boolean follow) {
        CompanionPresence row = presences.findByProjectIdAndCompanionId(projectId, companionId)
                .filter(row0 -> row0.getLeavedAt() == null)
                .orElseThrow(() -> new BizException(409, "她不在这个世界里"));
        row.setFollowAvatar(follow);
        row.setUpdatedAt(LocalDateTime.now());
        row.setGameSecond(gameSecondOf(projectId));
        return toView(presences.save(row));
    }

    /** 入场事件：同地点角色的【世界动态】里会出现「她来了」。失败零阻断。 */
    private void publishEntered(long projectId, CompanionPresence row, String place) {
        if (eventBus == null) {
            return;
        }
        try {
            long gameSecond = row.getGameSecond() == null ? 0L : row.getGameSecond();
            String title = row.getDisplayName() + (place == null ? "跟着你进了这个世界" : "跟着你来到了" + place);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("companionId", row.getCompanionId());
            if (place != null) {
                payload.put("place", place);
            }
            eventBus.publish(null, projectId, WorldEventCommands.builder()
                    .kind(EVENT_KIND)
                    .source(EVENT_SOURCE)
                    .visibility("local")
                    .locationName(place)
                    .title(clip(title, TITLE_MAX))
                    .content(clip(title, TITLE_MAX))
                    .payloadJson(toJson(payload))
                    .importance(1)
                    .gameHour(Math.floorDiv(gameSecond, 3600L))
                    .sourceKey(EVENT_KIND + ":" + projectId + ":" + row.getCompanionId()
                            + ":" + System.nanoTime())
                    .build());
        } catch (RuntimeException e) {
            // 事件发布是 fail-open 的：没人注意到她来了，不等于她没来
            log.warn("[影子] 入场事件发布失败（不影响在场）：project={} : {}", projectId, e.getMessage());
        }
    }

    /** 地点中心：按地点名精确匹配（与化身同一口径）。 */
    private WorldLocationView centerOf(long projectId, String name) {
        List<WorldLocationView> all = locations.locationsOf(projectId);
        if (all == null) {
            return null;
        }
        for (WorldLocationView place : all) {
            if (place.name() != null && place.name().trim().equalsIgnoreCase(name.trim())) {
                return place;
            }
        }
        return null;
    }

    /** 世界当前游戏秒（读不到按 0：世界还没起来时影子也要能落库）。 */
    private long gameSecondOf(long projectId) {
        Long second = clock.currentEngineGameSecond(projectId);
        return second == null ? 0L : second;
    }

    /** 行 → 视图。 */
    private static CompanionPresenceView toView(CompanionPresence row) {
        return new CompanionPresenceView(row.getProjectId(), row.getCompanionId(), row.getDisplayName(),
                row.getLocationKey(),
                row.getX() == null ? 0d : row.getX(),
                row.getY() == null ? 0d : row.getY(),
                row.isFollowAvatar(),
                row.isVisible(),
                row.getEnteredAt() == null ? 0L
                        : row.getEnteredAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                row.getGameSecond() == null ? 0L : row.getGameSecond());
    }

    /** 名字：本次给的（非空）> 上一次的名字 > 「她」。 */
    private static String nameOf(String value, String previous) {
        if (value != null && !value.isBlank()) {
            return clip(value.trim(), NAME_MAX);
        }
        if (previous != null && !previous.isBlank()) {
            return clip(previous.trim(), NAME_MAX);
        }
        return "她";
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (Exception e) {
            return null;
        }
    }
}
