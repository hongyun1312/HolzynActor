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

package com.holzyn.actor.domain.npc.player;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 玩家同构服务单元测试（V1.2 §4.4.3 / A5）。
 *
 * <p>锁四条：① 开关关闭零行为；② 幂等（已有行直接返回，不插第二行）；
 * ③ 名字取玩家档案昵称、空则「旅行者」、超长截断 50；④ 并发唯一索引冲突回查。</p>
 */
class PlayerCharacterServiceTest {

    private ActorCharacterRepository characterRepository;
    private DialoguePort playerProfileService;
    private PlayerCharacterService service;

    @BeforeEach
    void setUp() {
        characterRepository = mock(ActorCharacterRepository.class);
        //：依赖由 PlayerProfileService 换成 DialoguePort（playerNameOf 已把「空白 → null」收在实现侧）
        playerProfileService = mock(DialoguePort.class);
        //：开关改为原始 boolean（原 WorldLoopProperties 只为读一个 isEnabled()，
        // 却把 npc -> world 整条边挂在它身上）。测试不再需要构造配置类，直接传开关值。
        service = new PlayerCharacterService(characterRepository, playerProfileService, true);
        when(characterRepository.save(any(ActorCharacter.class))).thenAnswer(inv -> {
            ActorCharacter ch = inv.getArgument(0);
            if (ch.getId() == null) {
                ch.setId(100L);
            }
            return ch;
        });
    }

    @Test
    @DisplayName("开关关闭：不查库、不创建（M0 默认行为与基线一致）")
    void disabledIsNoop() {
        PlayerCharacterService disabled = new PlayerCharacterService(
                characterRepository, playerProfileService, false);
        assertNull(disabled.ensurePlayerCharacter(1L, 9L));
        verify(characterRepository, never()).findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(
                anyLong(), anyString(), anyInt());
        verify(characterRepository, never()).save(any(ActorCharacter.class));
    }

    @Test
    @DisplayName("幂等：已有 controller=player 行直接返回，不插第二行（A5）")
    void existingPlayerReturned() {
        ActorCharacter existing = new ActorCharacter();
        existing.setId(7L);
        existing.setProjectId(1L);
        existing.setController("player");
        existing.setName("老玩家");
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.of(existing));

        assertTrue(existing == service.ensurePlayerCharacter(1L, 9L));
        verify(characterRepository, never()).save(any(ActorCharacter.class));
    }

    @Test
    @DisplayName("创建：昵称取玩家档案、controller=player、importance=5、不置 is_protagonist")
    void createsPlayerFromProfileNickname() {
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        when(playerProfileService.playerNameOf(9L)).thenReturn("小明");

        ActorCharacter player = service.ensurePlayerCharacter(1L, 9L);

        assertEquals(Long.valueOf(100L), player.getId());
        assertEquals("小明", player.getName());
        assertEquals("player", player.getController());
        assertEquals("9", player.getPlayerUserId());
        assertEquals("special", player.getType());
        assertEquals(Integer.valueOf(5), player.getImportance());
        assertEquals(Integer.valueOf(0), player.getIsProtagonist(), "玩家不置 is_protagonist");
        assertEquals(Integer.valueOf(1), player.getStatus());
        assertEquals(Integer.valueOf(0), player.getDeleted());
        assertTrue(player.isPlayer());
        assertEquals("npc:100", player.npcRef(), "引用沿用 npc: 前缀（R5）");
    }

    @Test
    @DisplayName("昵称为空 → 旅行者；档案读取异常也回退旅行者")
    void fallsBackToTravelerName() {
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        // 端口契约：空白昵称已在实现侧归一为 null
        when(playerProfileService.playerNameOf(9L)).thenReturn(null);
        ActorCharacter first = service.ensurePlayerCharacter(1L, 9L);
        assertEquals("旅行者", first.getName());

        when(playerProfileService.playerNameOf(10L)).thenThrow(new IllegalStateException("account db down"));
        ActorCharacter second = service.ensurePlayerCharacter(1L, 10L);
        assertEquals("旅行者", second.getName(), "档案异常不得阻断玩家创建");
    }

    @Test
    @DisplayName("英文世界：默认名取英文，不再回退中文「旅行者」")
    void defaultNameFollowsWorldLanguage() {
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        when(playerProfileService.playerNameOf(9L)).thenReturn(null);

        try (com.holzyn.actor.shared.i18n.RequestLanguage.Scope ignored =
                     com.holzyn.actor.shared.i18n.RequestLanguage.scope(
                             com.holzyn.actor.shared.view.ContentLanguage.EN_US)) {
            ActorCharacter player = service.ensurePlayerCharacter(1L, 9L);
            assertEquals("Traveller", player.getName());
        }
    }

    @Test
    @DisplayName("昵称超长截断到 50 字（actor_profile.name varchar(50)）")
    void truncatesLongName() {        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        when(playerProfileService.playerNameOf(9L)).thenReturn("名".repeat(60));

        ActorCharacter player = service.ensurePlayerCharacter(1L, 9L);

        assertEquals(50, player.getName().length());
    }

    @Test
    @DisplayName("并发唯一索引冲突：回查返回先创建的行，不抛异常")
    void raceFallsBackToExistingRow() {
        ActorCharacter winner = new ActorCharacter();
        winner.setId(88L);
        winner.setProjectId(1L);
        winner.setController("player");
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(characterRepository.save(any(ActorCharacter.class)))
                .thenThrow(new DataIntegrityViolationException("ux_profile_player"));

        ActorCharacter player = service.ensurePlayerCharacter(1L, 9L);

        assertTrue(winner == player);
    }

    @Test
    @DisplayName("创建失败（非唯一索引）：返回 null 并允许下次入口重试")
    void creationFailureIsSwallowed() {
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        when(playerProfileService.playerNameOf(9L)).thenReturn(null);
        when(characterRepository.save(any(ActorCharacter.class)))
                .thenThrow(new IllegalStateException("disk full"));

        assertNull(service.ensurePlayerCharacter(1L, 9L));
    }

    @Test
    @DisplayName("playerOf：查不到返回 null；入参 null 不查库")
    void playerOfIsLenient() {
        assertNull(service.playerOf(null));
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.empty());
        assertNull(service.playerOf(1L));
    }

    @Test
    @DisplayName("默认实体：controller=npc、isPlayer=false（旧存档兼容）")
    void defaultControllerIsNpc() {
        ActorCharacter npc = new ActorCharacter();
        assertEquals("npc", npc.getController());
        assertFalse(npc.isPlayer());
    }

    @Test
    @DisplayName("称呼对齐：化身入场名覆盖账号昵称；同名/空白不写库")
    void syncPlayerNameAlignsWithAvatar() {
        ActorCharacter player = new ActorCharacter();
        player.setId(33L);
        player.setProjectId(1L);
        player.setController("player");
        player.setName("青禾行者");
        when(characterRepository.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.of(player));

        service.syncPlayerName(1L, " 旅人 ");
        assertEquals("旅人", player.getName(), "世界内称呼以化身名为准");
        verify(characterRepository).save(player);

        // 同名（含首尾空白差异）不重复写；空白名不写
        service.syncPlayerName(1L, "旅人 ");
        service.syncPlayerName(1L, "  ");
        verify(characterRepository, times(1)).save(any(ActorCharacter.class));
    }
}
