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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.repository.LifeOpenLoopRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 未完成事项：本人承诺落到"跟谁"，玩家角色名映射成 player:local。
 */
class LifeOpenLoopServiceTest {

    private final LifeOpenLoopRepository repository = mock(LifeOpenLoopRepository.class);

    private final LifeEntityIndexer entityIndexer = mock(LifeEntityIndexer.class);

    private LifeOpenLoopService service;

    @BeforeEach
    void setUp() {
        service = new LifeOpenLoopService(repository, entityIndexer);
        when(repository.findByProjectIdAndCharacterRefAndStatusOrderBySalienceDesc(1L, "npc:1", "open"))
                .thenReturn(List.of());
        when(repository.save(any(LifeOpenLoop.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(entityIndexer.namesOf(1L)).thenReturn(List.of("温叙", "青禾行者"));
        when(entityIndexer.nameOf(1L, "npc:1")).thenReturn("沈砚秋");
        when(entityIndexer.findByName(1L, "温叙")).thenReturn(Optional.of(entity(4L, "温叙")));
        when(entityIndexer.findByName(1L, "青禾行者")).thenReturn(Optional.of(entity(21L, "青禾行者")));
        when(entityIndexer.isPlayerCharacter(1L, "npc:21")).thenReturn(true);
    }

    @Test
    @DisplayName("『我答应你』开一条 promise，对方记为 player:local")
    void opensPromiseToPlayer() {
        List<LifeOpenLoop> loops = service.openFromText(1L, "npc:1",
                "我答应你，明日把药送到温叙那儿。", 9L, 100L);
        assertEquals(1, loops.size());
        assertEquals("promise", loops.get(0).getKind());
        assertEquals("player:local", loops.get(0).getWithRef());
        assertEquals("你", loops.get(0).getWithName());
        assertEquals("open", loops.get(0).getStatus());
    }

    @Test
    @DisplayName("承诺里提到玩家角色名时也映射成『你』，不落成另一个 NPC")
    void mapsPlayerCharacterNameToPlayerRef() {
        List<LifeOpenLoop> loops = service.openFromText(1L, "npc:1",
                "我答应青禾行者，明日把药送到温叙那儿。", 9L, 100L);
        assertEquals(1, loops.size());
        assertEquals("player:local", loops.get(0).getWithRef());
        assertEquals("你", loops.get(0).getWithName());
    }

    @Test
    @DisplayName("自称不是承诺：『我沈砚秋答应的』不开条目")
    void ignoresSelfReference() {
        assertTrue(service.openFromText(1L, "npc:1",
                "我沈砚秋答应的，自然是我应承过的事。", 9L, 100L).isEmpty());
    }

    private LifeEntityRef entity(Long id, String name) {
        LifeEntityRef entity = new LifeEntityRef();
        entity.setId(id);
        entity.setProjectId(1L);
        entity.setEntityRef("npc:" + id);
        entity.setEntityType("npc");
        entity.setName(name);
        return entity;
    }
}
