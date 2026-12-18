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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.character.CharacterSeedCommand;
import com.holzyn.actor.shared.port.character.CharacterSeedPort;

/**
 * 角色落库端口的过渡实现（随 npc 构件收口）。
 *
 * <p><b>为什么直接写仓储</b>：{@code actor_profile} 目前没有「创建角色」的门面服务——
 * 既有的 {@code PersonaBootstrapService}（growth）做的是「建档」（生成人格/目标/关系），
 * 不是「插入一行轮廓」。worldgen 要的正是后者。在 npc 侧硬造一个只包一层 save 的服务，
 * 只是把「单写入口」变成「多一个可以被绕过的入口」。</p>
 *
 * <p><b>为什么 {@code protagonist} 在这里转 0/1</b>：库里是 {@code is_protagonist} 整数列
 * （H2 历史结构，布尔列为少数派），契约层用布尔表达。转换必须且只能发生在适配器——
 * 直接让调用方写 0/1 就是把存储口径外泄。</p>
 */
public class CharacterSeedPortAdapter implements CharacterSeedPort {

    /** 角色档案仓储 */
    private final ActorCharacterRepository characterRepository;

    /**
     * 构造器。
     *
     * @param characterRepository 角色档案仓储
     */
    public CharacterSeedPortAdapter(ActorCharacterRepository characterRepository) {
        this.characterRepository = characterRepository;
    }

    @Override
    public long create(CharacterSeedCommand command) {
        ActorCharacter character = new ActorCharacter();
        character.setProjectId(command.projectId());
        character.setType("special");
        character.setName(command.name());
        character.setTitle(command.title());
        character.setGender(command.gender());
        character.setRace(command.race());
        character.setSubRace(command.subRace());
        character.setAffiliation(command.affiliation());
        character.setOccupation(command.occupation());
        character.setAge(com.holzyn.actor.shared.util.CharacterAges.normalize(command.age()));
        character.setImportance(command.importance());
        character.setIsProtagonist(command.protagonist() ? 1 : 0);
        character.setStatus(command.status());
        character.setDetail(command.detail());
        return characterRepository.save(character).getId();
    }
}
