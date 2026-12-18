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

package com.holzyn.actor.domain.world.player;

import com.holzyn.actor.domain.world.config.PlayerAvatarProperties;
import com.holzyn.actor.domain.world.dialog.service.ConversationTimeCostService;
import com.holzyn.actor.domain.world.entity.PlayerAvatar;
import com.holzyn.actor.domain.world.entity.PlayerItem;
import com.holzyn.actor.domain.world.repository.PlayerAvatarRepository;
import com.holzyn.actor.domain.world.repository.PlayerItemRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.character.AvatarDraft;
import com.holzyn.actor.shared.dto.character.AvatarView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 玩家化身的在场、移动、说话与背包。
 *
 * <p>这里全部用替身，不碰库也不碰地图：被测的是「什么情况算在场」「离线后还能不能动」
 * 这类判定，一旦靠真实数据去试，改一个阈值就再也没有东西能挡住「他离线了却还在世界里走动」。</p>
 */
class PlayerAvatarServiceTest {

    private static final long PROJECT = 7L;

    private PlayerAvatarRepository avatars;
    private PlayerItemRepository items;
    private LocationQueryPort locations;
    private CharacterQueryPort characters;
    private ProjectPort projects;
    private WorldClockService clock;
    private ConversationTimeCostService timeCost;
    private WorldEventPublishPort eventBus;
    private PlayerAvatarProperties properties;
    private PlayerAvatarService service;

    @BeforeEach
    void setUp() {
        avatars = mock(PlayerAvatarRepository.class);
        items = mock(PlayerItemRepository.class);
        locations = mock(LocationQueryPort.class);
        characters = mock(CharacterQueryPort.class);
        projects = mock(ProjectPort.class);
        clock = mock(WorldClockService.class);
        timeCost = mock(ConversationTimeCostService.class);
        eventBus = mock(WorldEventPublishPort.class);
        properties = new PlayerAvatarProperties();
        when(projects.exists(anyLong())).thenReturn(true);
        when(clock.currentEngineGameSecond(anyLong())).thenReturn(36_000L);
        when(avatars.save(any(PlayerAvatar.class))).thenAnswer(call -> call.getArgument(0));
        when(items.save(any(PlayerItem.class))).thenAnswer(call -> call.getArgument(0));
        when(items.findByProjectIdOrderByDefKeyAsc(anyLong())).thenReturn(List.of());
        when(locations.locationsOf(anyLong())).thenReturn(List.of(
                new WorldLocationView(1L, "河神庙", "temple", "", 2, 0, 120d, 80d, 10d, ""),
                new WorldLocationView(2L, "集市", "market", "", 1, 1, 300d, 260d, 20d, ""),
                new WorldLocationView(3L, "无名渡口", "dock", "", 3, 2, null, null, 5d, "")));
        service = new PlayerAvatarService(avatars, items, locations, characters, projects,
                clock, timeCost, eventBus, properties, new ObjectMapper(), null);
    }

    @Test
    @DisplayName("第一次进入：默认名字，落在最重要且带坐标的地点")
    void enterUsesSpawnPoint() {
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.empty());

        AvatarView view = service.enter(PROJECT, null);

        assertEquals("你", view.name(), "没给名字时应显示「你」而不是空");
        assertEquals("集市", view.locationKey(), "出生点应取 importance 最高的地点（importance 越小越重要）");
        assertEquals(300d, view.x(), 1e-9);
        assertTrue(view.enteredAtEpochMilli() > 0);
    }

    @Test
    @DisplayName("再次进入：复用同一具身体，回到上次站的地方（不重置到出生点）")
    void reenterKeepsPosition() {
        PlayerAvatar row = row("阿禾", "磨坊", 10d, 20d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(row));

        AvatarView view = service.enter(PROJECT, new AvatarDraft("阿禾", null));

        assertEquals("磨坊", view.locationKey(), "重进不该把他挪回出生点");
        assertEquals(20d, view.y(), 1e-9);
        assertNull(row.getLeavedAt());
    }

    @Test
    @DisplayName("在场判定：已离场或心跳超时都不算在场")
    void presentRequiresFreshHeartbeat() {
        PlayerAvatar left = row("阿禾", "集市", 1d, 2d, LocalDateTime.now(), LocalDateTime.now());
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(left));
        assertTrue(service.presentOf(PROJECT).isEmpty(), "已离场不应在场");

        PlayerAvatar stale = row("阿禾", "集市", 1d, 2d, LocalDateTime.now().minusMinutes(10), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(stale));
        assertTrue(service.presentOf(PROJECT).isEmpty(), "心跳超时不应在场");

        PlayerAvatar fresh = row("阿禾", "集市", 1d, 2d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(fresh));
        assertTrue(service.presentOf(PROJECT).isPresent());
    }

    @Test
    @DisplayName("心跳：有效期内续命；超时则补写离场并返回 false（不悄悄复活）")
    void heartbeatClosesStaleSession() {
        PlayerAvatar fresh = row("阿禾", "集市", 1d, 2d, LocalDateTime.now().minusSeconds(30), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(fresh));
        assertTrue(service.heartbeat(PROJECT));
        assertNotNull(fresh.getLastSeenAt());

        PlayerAvatar stale = row("阿禾", "集市", 1d, 2d, LocalDateTime.now().minusMinutes(30), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(stale));
        assertFalse(service.heartbeat(PROJECT));
        assertNotNull(stale.getLeavedAt(), "超时的心跳应把这一场收尾");
    }

    @Test
    @DisplayName("不在场时不能移动，也不能说话（409，而不是悄悄失败）")
    void absentCannotAct() {
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.empty());
        assertEquals(409, assertThrows(BizException.class, () -> service.move(PROJECT, "集市")).getCode());
        assertEquals(409, assertThrows(BizException.class, () -> service.say(PROJECT, "有人吗", null)).getCode());
    }

    @Test
    @DisplayName("移动：支持地点名与数字 ID；解析不到就拒绝（400）")
    void moveResolvesLocation() {
        PlayerAvatar row = row("阿禾", "集市", 300d, 260d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(row));

        AvatarView byName = service.move(PROJECT, "河神庙");
        assertEquals("河神庙", byName.locationKey());
        assertEquals(120d, byName.x(), 1e-9);

        AvatarView byId = service.move(PROJECT, "1");
        assertEquals("河神庙", byId.locationKey());

        assertEquals(400, assertThrows(BizException.class, () -> service.move(PROJECT, "不存在的地方")).getCode());
    }

    @Test
    @DisplayName("说话：事件落在当前地点，听见的人只取同地点且在世者")
    void sayPublishesEventAndFindsListeners() {
        PlayerAvatar row = row("阿禾", "集市", 300d, 260d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(row));
        when(characters.profilesOfProject(PROJECT)).thenReturn(List.of(
                profile("李掌柜", "集市", false),
                profile("王二", "集市", false),
                profile("张三", "河神庙", false),
                profile("已故的人", "集市", true)));
        when(eventBus.publish(any(), eq(PROJECT), any(WorldEventCommand.class))).thenReturn(event(99L));

        PlayerAvatarService.SayResult result = service.say(PROJECT, "有人知道去渡口的路吗", null);

        assertEquals(99L, result.eventId());
        assertEquals("集市", result.locationName());
        assertEquals(List.of("李掌柜", "王二"), result.heardBy(), "只算同地点且还在世的人");
        verify(timeCost).onPlayerRound(PROJECT);
        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(eventBus).publish(any(), eq(PROJECT), captor.capture());
        assertEquals("player_say", captor.getValue().kind());
        assertEquals("集市", captor.getValue().locationName());
        assertTrue(captor.getValue().payloadJson().contains("去渡口的路"), "载荷里应带上原话");
    }

    @Test
    @DisplayName("说话事件写失败时仍然算说过：不抛异常，时间成本照扣")
    void sayToleratesEventFailure() {
        PlayerAvatar row = row("阿禾", "集市", 300d, 260d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(row));
        when(characters.profilesOfProject(PROJECT)).thenReturn(List.of());
        when(eventBus.publish(any(), anyLong(), any(WorldEventCommand.class)))
                .thenThrow(new IllegalStateException("事件总线关闭"));

        PlayerAvatarService.SayResult result = service.say(PROJECT, "喂", null);

        assertEquals(0L, result.eventId());
        assertTrue(result.heardBy().isEmpty());
        verify(timeCost).onPlayerRound(PROJECT);
    }

    @Test
    @DisplayName("背包：按 def_key 聚合，用光删行，不够就拒绝")
    void itemsAggregateAndDeleteAtZero() {
        PlayerAvatar row = row("阿禾", "集市", 300d, 260d, LocalDateTime.now(), null);
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.of(row));
        when(items.findByProjectIdAndDefKey(PROJECT, "石头")).thenReturn(Optional.empty());
        when(items.findByProjectIdAndDefKey(PROJECT, "干粮"))
                .thenReturn(Optional.of(item("干粮", 2)));

        service.changeItems(PROJECT, "石头", 3, "路边捡的");
        ArgumentCaptor<PlayerItem> saved = ArgumentCaptor.forClass(PlayerItem.class);
        verify(items).save(saved.capture());
        assertEquals("石头", saved.getValue().getDefKey());
        assertEquals(3, saved.getValue().getQty(), "新捡到的东西应插一行，数量为 3");
        assertEquals("路边捡的", saved.getValue().getNote());

        service.changeItems(PROJECT, "干粮", -2, null);
        verify(items).delete(any(PlayerItem.class));

        assertEquals(400, assertThrows(BizException.class,
                () -> service.changeItems(PROJECT, "干粮", -5, null)).getCode(), "数量不足应拒绝而不是变负数");
    }

    @Test
    @DisplayName("心跳判定：没有心跳时间就是离线；未来时间按在线处理")
    void onlineRules() {
        assertFalse(PlayerAvatarService.isOnline(null, LocalDateTime.now(), 300_000L));
        assertTrue(PlayerAvatarService.isOnline(LocalDateTime.now().plusMinutes(5), LocalDateTime.now(), 300_000L),
                "时钟回拨/时区错乱时不应让用户莫名其妙地「被离线」");
        assertTrue(PlayerAvatarService.isOnline(LocalDateTime.now().minusMinutes(4), LocalDateTime.now(), 300_000L));
        assertFalse(PlayerAvatarService.isOnline(LocalDateTime.now().minusMinutes(6), LocalDateTime.now(), 300_000L));
    }

    @Test
    @DisplayName("没有地点数据时也能进入：位置留空，界面自己决定怎么画")
    void enterWithoutLocations() {
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.empty());
        when(locations.locationsOf(PROJECT)).thenReturn(List.of());

        AvatarView view = service.enter(PROJECT, new AvatarDraft("阿禾", "{\"from\":\"远方\"}"));

        assertEquals("阿禾", view.name());
        assertNull(view.locationKey(), "没有地点就不该编一个位置出来");
        assertEquals(0d, view.x(), 1e-9);
    }

    @Test
    @DisplayName("地点都没有坐标时：落在最重要的地点上，只记名字不编坐标")
    void enterWithoutCoordinatesKeepsPlaceName() {
        when(avatars.findByProjectId(PROJECT)).thenReturn(Optional.empty());
        when(locations.locationsOf(PROJECT)).thenReturn(List.of(
                new WorldLocationView(3L, "无名渡口", "dock", "", 3, 2, null, null, 5d, ""),
                new WorldLocationView(4L, "旧祠堂", "shrine", "", 1, 0, null, null, 8d, "")));

        AvatarView view = service.enter(PROJECT, null);

        assertEquals("旧祠堂", view.locationKey(),
                "地点存在但还没跑过地图落位时，仍应落在一个真实地点上（否则 NPC 永远看不见他）");
        assertEquals(0d, view.x(), 1e-9, "没有坐标时视图给 0，不编一个假坐标");
    }

    // ==================== 构造替身 ====================

    private static PlayerAvatar row(String name, String place, Double x, Double y,
                                    LocalDateTime lastSeen, LocalDateTime leavedAt) {
        PlayerAvatar row = new PlayerAvatar();
        row.setId(1L);
        row.setProjectId(PROJECT);
        row.setName(name);
        row.setLocationKey(place);
        row.setX(x);
        row.setY(y);
        row.setEnteredAt(LocalDateTime.now().minusHours(1));
        row.setLastSeenAt(lastSeen);
        row.setLeavedAt(leavedAt);
        row.setGameSecond(36_000L);
        return row;
    }

    private static PlayerItem item(String key, int qty) {
        PlayerItem item = new PlayerItem();
        item.setId(5L);
        item.setProjectId(PROJECT);
        item.setDefKey(key);
        item.setQty(qty);
        return item;
    }

    private static CharacterProfileView profile(String name, String location, boolean deceased) {
        return new CharacterProfileView(1L, name, null, null, null, null, null, null, 3, false,
                null, null, "ordinary", location, 1L, null, null, LocalDateTime.now(), deceased, false,
                PROJECT, null, false);
    }

    private static WorldEventView event(long id) {
        return new WorldEventView(id, PROJECT, "player_say", "player", "local", "标题", "正文", null,
                List.of(), null, "集市", 1, 10L, "k", null, null, null, null, null, 0, null);
    }
}
