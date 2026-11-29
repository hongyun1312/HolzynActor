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

import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionPresenceRecord;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.repository.CompanionPresenceRecordRepository;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.AvatarView;
import com.holzyn.actor.shared.dto.CompanionPresenceView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CompanionPresencePort;
import com.holzyn.actor.shared.port.PlayerAvatarPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.WorldContextPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 陪伴入场的两侧记账：世界里的影子 + 目录库的索引 + 带作用域标签的记忆。
 *
 * <p>被测的是「一次入场到底写了哪几处」与「哪一处失败时其余两处不该被写」。跨库没有事务，
 * 这条边界的正确性只能靠用例顺序与判定来表达；靠真实库去试，最坏情况是留下一个
 * 「影子在、索引缺」的世界，而没有任何东西会报错。</p>
 */
class CompanionWorldPresenceServiceTest {

    private static final long PROJECT = 3L;

    private static final long COMPANION = 21L;

    private CompanionPresenceRecordRepository records;
    private CompanionProfileService profiles;
    private CompanionMemoryService memories;
    private CompanionPresencePort worldPresence;
    private PlayerAvatarPort playerAvatar;
    private ProjectPort projects;
    private WorldContextPort worldContext;
    private CompanionWorldPresenceService service;

    @BeforeEach
    void setUp() {
        records = mock(CompanionPresenceRecordRepository.class);
        profiles = mock(CompanionProfileService.class);
        memories = mock(CompanionMemoryService.class);
        worldPresence = mock(CompanionPresencePort.class);
        playerAvatar = mock(PlayerAvatarPort.class);
        projects = mock(ProjectPort.class);
        worldContext = mock(WorldContextPort.class);
        // 换库是上下文切换，不是业务：测试里直接执行回调（真实现的换库语义由 WorldContext 自己的测试守）
        doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(worldContext).runAsGlobal(any(Runnable.class));
        CompanionProfile profile = new CompanionProfile();
        profile.setId(COMPANION);
        profile.setName("小鱼");
        when(profiles.require(COMPANION)).thenReturn(profile);
        when(profiles.find(COMPANION)).thenReturn(Optional.of(profile));
        when(records.save(any(CompanionPresenceRecord.class))).thenAnswer(call -> call.getArgument(0));
        when(records.findByCompanionIdAndProjectId(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(projects.nameOf(PROJECT)).thenReturn("冒烟之境");
        when(memories.rememberScoped(anyLong(), anyString(), anyString(), anyInt(), anyString(), anyString()))
                .thenReturn(true);
        service = new CompanionWorldPresenceService(records, profiles, memories, worldPresence,
                playerAvatar, projects, worldContext);
    }

    private void avatarPresent() {
        when(playerAvatar.presentOf(PROJECT)).thenReturn(Optional.of(new AvatarView(
                PROJECT, "阿禾", null, "集市", 300d, 260d, 1_000L, List.of())));
    }

    private CompanionPresenceView worldView() {
        return new CompanionPresenceView(PROJECT, COMPANION, "小鱼", "集市", 300d, 260d,
                true, true, 2_000L, 36_000L);
    }

    @Test
    @DisplayName("入场：同一用例里写世界影子、写索引、写一条世界作用域的记忆")
    void enterWritesBothSidesAndMemory() {
        avatarPresent();
        when(worldPresence.enter(PROJECT, COMPANION, "小鱼")).thenReturn(worldView());

        CompanionPresenceView view = service.enter(PROJECT, COMPANION);

        assertEquals("集市", view.locationKey());
        ArgumentCaptor<CompanionPresenceRecord> record = ArgumentCaptor.forClass(CompanionPresenceRecord.class);
        verify(records).save(record.capture());
        assertEquals(CompanionPresenceRecord.STATUS_PRESENT, record.getValue().getStatus());
        assertNull(record.getValue().getLeftAt(), "在场时不该留下离场时间");
        ArgumentCaptor<String> scope = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(memories).rememberScoped(eq(COMPANION), eq(CompanionMemory.KIND_ABOUT_SELF),
                content.capture(), anyInt(), eq(CompanionWorldPresenceService.SOURCE_WORLD), scope.capture());
        assertEquals("world:3", scope.getValue(), "世界内的经历必须带作用域标签");
        assertTrue(content.getValue().contains("冒烟之境"), "记忆里要写世界名而不是 ID：" + content.getValue());
        assertTrue(content.getValue().contains("集市"), "记忆里要写她先站在哪儿：" + content.getValue());
    }

    @Test
    @DisplayName("入场：玩家不在场时什么都不写（不能凭空多一个没人带过来的人）")
    void enterRejectedWithoutPlayer() {
        when(playerAvatar.presentOf(PROJECT)).thenReturn(Optional.empty());

        BizException e = assertThrows(BizException.class, () -> service.enter(PROJECT, COMPANION));

        assertEquals(409, e.getCode());
        verify(worldPresence, never()).enter(anyLong(), anyLong(), anyString());
        verify(records, never()).save(any(CompanionPresenceRecord.class));
        verify(memories, never()).rememberScoped(anyLong(), anyString(), anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    @DisplayName("入场：记忆写入失败不影响入场（她已经站在世界里了）")
    void enterToleratesMemoryFailure() {
        avatarPresent();
        when(worldPresence.enter(PROJECT, COMPANION, "小鱼")).thenReturn(worldView());
        when(memories.rememberScoped(anyLong(), anyString(), anyString(), anyInt(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("memory down"));

        CompanionPresenceView view = service.enter(PROJECT, COMPANION);

        assertEquals("集市", view.locationKey());
        verify(records).save(any(CompanionPresenceRecord.class));
    }

    @Test
    @DisplayName("离场：把索引置为已离场并写离场时间，不改写她去过这件事的记忆")
    void leaveMarksRecordLeft() {
        CompanionPresenceRecord record = new CompanionPresenceRecord();
        record.setCompanionId(COMPANION);
        record.setProjectId(PROJECT);
        record.setStatus(CompanionPresenceRecord.STATUS_PRESENT);
        record.setEnteredAt(LocalDateTime.now().minusHours(2));
        when(records.findByCompanionIdAndProjectId(COMPANION, PROJECT)).thenReturn(Optional.of(record));

        service.leave(PROJECT, COMPANION);

        assertEquals(CompanionPresenceRecord.STATUS_LEFT, record.getStatus());
        assertEquals(false, record.present());
        verify(worldPresence).leave(PROJECT, COMPANION);
        verify(memories, never()).rememberScoped(anyLong(), anyString(), anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    @DisplayName("索引：只列在场的人，名字取自主档")
    void presentIndexListsPresentOnly() {
        CompanionPresenceRecord record = new CompanionPresenceRecord();
        record.setCompanionId(COMPANION);
        record.setProjectId(PROJECT);
        record.setStatus(CompanionPresenceRecord.STATUS_PRESENT);
        record.setEnteredAt(LocalDateTime.now());
        when(records.findByStatusOrderByUpdatedAtDesc(CompanionPresenceRecord.STATUS_PRESENT))
                .thenReturn(List.of(record));

        List<CompanionPresenceViews.IndexEntry> index = service.presentIndex();

        assertEquals(1, index.size());
        assertEquals("小鱼", index.get(0).name());
        assertEquals(PROJECT, index.get(0).projectId());
        assertEquals(CompanionPresenceRecord.STATUS_PRESENT, index.get(0).status());
    }

    @Test
    @DisplayName("世界里在场清单：直接读世界侧（位置只在那里）")
    void presentAtDelegatesToWorld() {
        when(worldPresence.presentAt(PROJECT)).thenReturn(List.of(worldView()));

        assertEquals(1, service.presentAt(PROJECT).size());
    }
}
