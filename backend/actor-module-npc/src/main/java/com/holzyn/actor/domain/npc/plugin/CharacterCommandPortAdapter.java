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

import com.holzyn.actor.domain.character.dto.CharacterDTO;
import com.holzyn.actor.domain.character.service.CharacterCardService;
import com.holzyn.actor.domain.character.service.CharacterService;
import com.holzyn.actor.domain.character.vo.CharacterVO;
import com.holzyn.actor.domain.npc.player.PlayerCharacterService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.character.CardGenerationSummary;
import com.holzyn.actor.shared.dto.character.CharacterDraft;
import com.holzyn.actor.shared.dto.character.NewbornDraft;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;

/**
 * {@link CharacterCommandPort} 的过渡实现（；扩两条写入面）。
 *
 * <p><b>为什么委托而不是重写</b>：{@code PlayerCharacterService} 已经有「按 controller=player
 * 查已有行 → 没有则建 → 撞唯一索引回查」的完整幂等逻辑，重写一遍就是第二份真值。</p>
 *
 * <p><b>为什么用 {@code ObjectProvider} 语义（允许 null）</b>：该服务的创建依赖
 * {@code world-loop} 开关，关着时它自己返回 null；适配器只做「行 → ID」的收窄，不替它决定
 * 开关该不该开。</p>
 */
public class CharacterCommandPortAdapter implements CharacterCommandPort {

    private final PlayerCharacterService playerCharacterService;

    private final ActorCharacterRepository characterRepository;

    /** 角色建档门面（project 导入/世界解析的建档入口）。 */
    private final CharacterService characterService;

    /** 角色卡生成门面（世界初始化第 ② 步）。 */
    private final CharacterCardService characterCardService;

    /**
     * 构造。
     *
     * @param playerCharacterService 玩家角色服务（可能为 null=未装配）
     *
     * @param characterRepository 角色档案仓储（位置补齐）
     *
     * @param characterService 角色建档门面
     *
     * @param characterCardService 角色卡生成门面
     */
    public CharacterCommandPortAdapter(PlayerCharacterService playerCharacterService,
                                       ActorCharacterRepository characterRepository,
                                       CharacterService characterService,
                                       CharacterCardService characterCardService) {
        this.playerCharacterService = playerCharacterService;
        this.characterRepository = characterRepository;
        this.characterService = characterService;
        this.characterCardService = characterCardService;
    }

    @Override
    public Long ensurePlayerCharacter(Long projectId, Long userId) {
        if (playerCharacterService == null) {
            return null;
        }
        ActorCharacter player = playerCharacterService.ensurePlayerCharacter(projectId, userId);
        return player == null ? null : player.getId();
    }

    @Override
    public void syncPlayerName(Long projectId, String name) {
        if (playerCharacterService == null) {
            return;
        }
        playerCharacterService.syncPlayerName(projectId, name);
    }

    @Override
    public void assignLocationIfAbsent(long characterId, long locationId) {
        ActorCharacter c = characterRepository.findById(characterId).orElse(null);
        if (c == null || c.getLocationId() != null) {
            // 行不存在或已有归一结果：不动（地点改名后旧引用保留快照语义）
            return;
        }
        c.setLocationId(locationId);
        characterRepository.save(c);
    }

    /**
     * 草稿 → HTTP 入参 DTO（{@code CharacterDTO}），再委托给角色建档门面。
     *
     * <p>草稿是契约（无校验注解、字段少），DTO 是入参（带 {@code @NotBlank}/{@code @Size}）。
     * 适配器在这里做一次搬运，校验仍由控制器层负责——建档门面自己不校验，重复校验只会
     * 让「哪一层报错」多一种可能。</p>
     */
    @Override
    public Long createCharacter(long projectId, CharacterDraft draft) {
        CharacterVO vo = characterService.create(projectId, new CharacterDTO(draft.type(), draft.name(),
                draft.title(), draft.detail(), draft.avatarUrl(), draft.isProtagonist(),
                draft.importance(), draft.location()));
        return vo == null ? null : vo.id();
    }

    /**
     * 角色卡批量生成：委托 {@code CharacterCardService}，只把「逐角色结果」收敛成计数。
     *
     * <p>两档语义直接落在服务已有的两个方法上（{@code generateAllCards}=force 全量、
     * {@code generateMissingCards}=只补未建档），适配器不再加判断。</p>
     */
    @Override
    public CardGenerationSummary generateCards(long projectId, boolean regenerateAll) {
        var results = regenerateAll
                ? characterCardService.generateAllCards(projectId)
                : characterCardService.generateMissingCards(projectId);
        int generated = 0;
        int skipped = 0;
        for (var r : results) {
            if (Boolean.TRUE.equals(r.get("success"))) {
                generated++;
            } else if (Boolean.TRUE.equals(r.get("skipped"))) {
                skipped++;
            }
        }
        return new CardGenerationSummary(generated, skipped);
    }

    // ==================== 成长域四个写入动词 ====================

    @Override
    public void applyPersona(long characterId, String personaJson, int personaVersion) {
        patch(characterId, c -> {
            c.setPersonaJson(personaJson);
            c.setPersonaVersion(personaVersion);
        });
    }

    @Override
    public void applyStage(long characterId, String stage, Integer age, Long birthGameSecond) {
        Integer safeAge = com.holzyn.actor.shared.util.CharacterAges.normalize(age);
        patch(characterId, c -> {
            if (stage != null) {
                c.setStage(stage);
            }
            if (safeAge != null) {
                c.setAge(safeAge);
            }
            if (birthGameSecond != null) {
                c.setBirthGameSecond(birthGameSecond);
            }
        });
    }

    @Override
    public void applyBrainTier(long characterId, String brainTier) {
        if (brainTier == null) {
            return;
        }
        patch(characterId, c -> c.setBrainTier(brainTier));
    }

    /**
     * 身份四件套补齐：{@code null} 的列不动（只写调用方算出来的那一列）。
     *
     * <p>与 {@link #applyStage} 的差别是多了 {@code gender}，且四列同一次落库——
     * 补齐链路的判据就是「这四列一起看才成立」，分开写会留下婚龄判断读到的中间态。</p>
     */
    @Override
    public void applyIdentity(long characterId, String gender, Integer age, Long birthGameSecond, String stage) {
        Integer safeAge = com.holzyn.actor.shared.util.CharacterAges.normalize(age);
        patch(characterId, c -> {
            if (gender != null) {
                c.setGender(com.holzyn.actor.shared.util.GenderTexts.normalize(gender));
            }
            if (safeAge != null) {
                c.setAge(safeAge);
            }
            if (birthGameSecond != null) {
                c.setBirthGameSecond(birthGameSecond);
            }
            if (stage != null) {
                c.setStage(stage);
            }
        });
    }

    /**
     * 新生儿登记：一次写入建行。
     *
     * <p>{@code type}/{@code importance}/{@code status} 的空值兜底放在这里而不是调用方：
     * 它们是「提供方对默认值的判断」，与 {@link #createCharacter} 的
     * {@code resolveDefaultImportance} 同一条纪律——调用方只说它知道的事实。</p>
     */
    @Override
    public Long registerNewborn(NewbornDraft draft) {
        if (draft == null || draft.projectId() == null || draft.name() == null || draft.name().isBlank()) {
            return null;
        }
        ActorCharacter child = new ActorCharacter();
        child.setProjectId(draft.projectId());
        child.setType(draft.type() == null || draft.type().isBlank() ? "common" : draft.type());
        child.setName(draft.name());
        child.setGender(com.holzyn.actor.shared.util.GenderTexts.normalize(draft.gender()));
        child.setRace(draft.race());
        child.setSubRace(draft.subRace());
        child.setAffiliation(draft.affiliation());
        child.setLocation(draft.location());
        child.setLocationId(draft.locationId());
        child.setBirthGameSecond(draft.birthGameSecond());
        Integer draftAge = com.holzyn.actor.shared.util.CharacterAges.normalize(draft.age());
        child.setAge(draftAge == null ? 0 : draftAge);
        child.setStage(draft.stage());
        child.setImportance(draft.importance() == null ? 1 : draft.importance());
        child.setStatus(draft.status() == null ? 1 : draft.status());
        child.setCurrentActivity(draft.currentActivity());
        ActorCharacter saved = characterRepository.save(child);
        return saved == null ? null : saved.getId();
    }

    /**
     * 行踪与在场展示（婴儿小时级跟随母亲 + 活动文本刷新）。
     *
     * <p>三列同一次写：读的人（角色卡/世界日志/Unity 场景）不会看到「人在甲地、说的事在乙地」。</p>
     */
    @Override
    public void applyWhereabouts(long characterId, String location, Long locationId, String currentActivity) {
        patch(characterId, c -> {
            c.setLocation(location);
            c.setLocationId(locationId);
            c.setCurrentActivity(currentActivity);
        });
    }

    /**
     * 「取行 → 改列 → 落库」的公共骨架。
     *
     * <p><b>为什么行不存在时静默跳过而不是抛异常</b>：四个动词都在生命周期钩子里（阶段 tick、
     * 人格修订、出生链、定档批），角色被软删或并发清理时这些钩子不该把整轮推进打断——
     * 与既有 {@link #assignLocationIfAbsent} 的「查不到就不动」同一口径。</p>
     *
     * @param characterId 角色 ID
     *
     * @param mutator 列修改动作
     */
    private void patch(long characterId, java.util.function.Consumer<ActorCharacter> mutator) {
        ActorCharacter c = characterRepository.findById(characterId).orElse(null);
        if (c == null) {
            return;
        }
        mutator.accept(c);
        characterRepository.save(c);
    }
}
