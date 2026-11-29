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
import com.holzyn.actor.shared.dto.WorldEventCommand;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.LocationQueryPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 陪伴影子在世界里的入场、跟随与离场。
 *
 * <p>被测的是判定而不是数据：什么情况算「她跟着你」，玩家不在时能不能把她放进世界，
 * 关掉跟随之后她还会不会被挪走。这些一旦靠真实世界去试，改一个默认值就再也没有东西能挡住
 * 「玩家不在场，她却被放在出生点」这种世界被凭空写入的事。</p>
 */
class CompanionPresenceServiceTest {

    private static final long PROJECT = 9L;

    private static final long COMPANION = 42L;

    private CompanionPresenceRepository presences;
    private PlayerAvatarRepository avatars;
    private ProjectPort projects;
    private LocationQueryPort locations;
    private WorldClockService clock;
    private WorldEventPublishPort eventBus;
    private CompanionPresenceService service;

    @BeforeEach
    void setUp() {
        presences = mock(CompanionPresenceRepository.class);
        avatars = mock(PlayerAvatarRepository.class);
        projects = mock(ProjectPort.class);
        locations = mock(LocationQueryPort.class);
        clock = mock(WorldClockService.class);
        eventBus = mock(WorldEventPublishPort.class);
        when(projects.exists(anyLong())).thenReturn(true);
        when(clock.currentEngineGameSecond(anyLong())).thenReturn(36_000L);
        when(presences.save(any(CompanionPresence.class))).thenAnswer(call -> call.getArgument(0));
        when(presences.findByProjectIdAndLeavedAtIsNullOrderByIdAsc(anyLong())).thenReturn(List.of());
        when(presences.findByProjectIdAndCompanionId(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(locations.locationsOf(anyLong())).thenReturn(List.of(
                new WorldLocationView(1L, "集市", "market", "", 1, 0, 300d, 260d, 20d, ""),
                new WorldLocationView(2L, "河神庙", "temple", "", 2, 1, 120d, 80d, 10d, "")));
        service = new CompanionPresenceService(presences, avatars, projects, locations, clock, eventBus,
                new ObjectMapper());
    }

    private void avatarAt(String place, Double x, Double y) {
        PlayerAvatar avatar = new PlayerAvatar();
        avatar.setId(1L);
        avatar.setProjectId(PROJECT);
        avatar.setName("阿禾");
        avatar.setLocationKey(place);
        avatar.setX(x);
        avatar.setY(y);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(avatar));
    }

    @Test
    @DisplayName("入场：落在玩家此刻站的地方，并写一条入场事件")
    void enterFollowsAvatarPlace() {
        avatarAt("集市", 300d, 260d);

        CompanionPresenceView view = service.enter(PROJECT, COMPANION, "小鱼");

        assertEquals("小鱼", view.displayName());
        assertEquals("集市", view.locationKey(), "她的落点应该是你此刻站的地方");
        assertEquals(300d, view.x(), 1e-9);
        assertTrue(view.visible(), "默认对她可见——否则 NPC 永远看不到她");
        assertTrue(view.followAvatar(), "默认跟随");
        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(eventBus).publish(any(), eq(PROJECT), captor.capture());
        assertEquals("companion_presence", captor.getValue().kind());
        assertEquals("companion", captor.getValue().source());
        assertEquals("local", captor.getValue().visibility());
        assertEquals("集市", captor.getValue().locationName());
    }

    @Test
    @DisplayName("入场：玩家不在场时拒绝（不能替玩家决定她站哪儿）")
    void enterRejectedWithoutAvatar() {
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.empty());

        BizException e = assertThrows(BizException.class, () -> service.enter(PROJECT, COMPANION, "小鱼"));

        assertEquals(409, e.getCode());
        verify(presences, never()).save(any(CompanionPresence.class));
        verify(eventBus, never()).publish(any(), anyLong(), any());
    }

    @Test
    @DisplayName("入场：已在场时复用同一副身体，位置拉回到你身边")
    void reenterReusesRow() {
        avatarAt("河神庙", 120d, 80d);
        CompanionPresence row = new CompanionPresence();
        row.setId(5L);
        row.setProjectId(PROJECT);
        row.setCompanionId(COMPANION);
        row.setDisplayName("小鱼");
        row.setLocationKey("集市");
        when(presences.findByProjectIdAndCompanionId(PROJECT, COMPANION)).thenReturn(Optional.of(row));

        CompanionPresenceView view = service.enter(PROJECT, COMPANION, null);

        assertEquals("河神庙", view.locationKey());
        assertEquals("小鱼", view.displayName(), "没给名字时沿用上一次的，不能变成「她」");
        assertNull(row.getLeavedAt());
    }

    @Test
    @DisplayName("跟随：只挪跟随中的人，坐标取自地点中心")
    void followMovesFollower() {
        CompanionPresence follower = new CompanionPresence();
        follower.setId(6L);
        follower.setProjectId(PROJECT);
        follower.setCompanionId(COMPANION);
        follower.setDisplayName("小鱼");
        follower.setLocationKey("集市");
        follower.setFollowAvatar(true);
        CompanionPresence staying = new CompanionPresence();
        staying.setId(7L);
        staying.setProjectId(PROJECT);
        staying.setCompanionId(77L);
        staying.setDisplayName("阿雀");
        staying.setLocationKey("集市");
        staying.setFollowAvatar(false);
        when(presences.findByProjectIdAndLeavedAtIsNullOrderByIdAsc(PROJECT))
                .thenReturn(List.of(follower, staying));

        service.followTo(PROJECT, "河神庙");

        assertEquals("河神庙", follower.getLocationKey());
        assertEquals(120d, follower.getX(), 1e-9);
        assertEquals("集市", staying.getLocationKey(), "关掉跟随的人应该留在原地");
    }

    @Test
    @DisplayName("跟随：没有地址或没人在跟时是无操作（这条路径每次移动都会走一遍）")
    void followNoopWhenNothingToDo() {
        service.followTo(PROJECT, "  ");
        verify(presences, never()).save(any(CompanionPresence.class));

        service.followTo(PROJECT, "集市");
        verify(presences, never()).save(any(CompanionPresence.class));
    }

    @Test
    @DisplayName("离场：写离场时间且幂等")
    void leaveIsIdempotent() {
        CompanionPresence row = new CompanionPresence();
        row.setId(8L);
        row.setProjectId(PROJECT);
        row.setCompanionId(COMPANION);
        row.setDisplayName("小鱼");
        when(presences.findByProjectIdAndCompanionId(PROJECT, COMPANION)).thenReturn(Optional.of(row));

        service.leave(PROJECT, COMPANION);
        assertNotNull(row.getLeavedAt());

        service.leave(PROJECT, COMPANION);
        assertEquals(1, org.mockito.Mockito.mockingDetails(presences).getInvocations().stream()
                .filter(i -> "save".equals(i.getMethod().getName())).count(), "第二次离场不该再写一次");
    }

    @Test
    @DisplayName("在场清单：只含未离场的人")
    void presentAtListsOnlyPresent() {
        CompanionPresence row = new CompanionPresence();
        row.setProjectId(PROJECT);
        row.setCompanionId(COMPANION);
        row.setDisplayName("小鱼");
        row.setLocationKey("集市");
        when(presences.findByProjectIdAndLeavedAtIsNullOrderByIdAsc(PROJECT)).thenReturn(List.of(row));

        List<CompanionPresenceView> views = service.presentAt(PROJECT);

        assertEquals(1, views.size());
        assertEquals("集市", views.get(0).locationKey());
    }

    @Test
    @DisplayName("切换跟随：不在场时拒绝")
    void setFollowingRequiresPresence() {
        BizException e = assertThrows(BizException.class,
                () -> service.setFollowing(PROJECT, COMPANION, false));
        assertEquals(409, e.getCode());
    }
}
