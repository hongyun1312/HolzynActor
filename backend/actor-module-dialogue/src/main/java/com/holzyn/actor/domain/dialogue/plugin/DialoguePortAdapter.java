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

package com.holzyn.actor.domain.dialogue.plugin;

import com.holzyn.actor.domain.conversation.dto.ConversationDTO;
import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.conversation.vo.ConversationVO;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorTalkGroupMemberRepository;
import com.holzyn.actor.domain.dialogue.service.DialogueMessageService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;
import com.holzyn.actor.domain.dialogue.service.PlayerProfileService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.dto.dialogue.DialogueConversationView;
import com.holzyn.actor.shared.dto.dialogue.DialogueRelationUpdate;
import com.holzyn.actor.shared.dto.dialogue.DialogueSessionBrief;
import com.holzyn.actor.shared.dto.dialogue.DialogueTurnView;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * {@link DialoguePort} 的过渡实现。
 *
 * <p><b>为什么住在 legacy</b>：{@code domain.dialogue} 的全部实现仍落在 legacy
 * 「两代消息表 + 两处写入口 → 契约」这段映射只能暂时放这里， 随 {@code transition} 一起清零。</p>
 *
 * <p><b>行为等价性</b>：</p>
 * <ul>
 * <li>{@link #turnsOf} 就是原来消费方自己写的 channel 分支：{@code "dialogue"} 读
 * {@code actor_talk_message}，其余读 {@code actor_dialogue_message}；</li>
 * <li>角色名解析（ref/id → {@code actor_profile.name}，解析不到回 {@code "角色"}）从消费方搬到这里，
 * 与原来 {@code DialogDigestService#nameOf} 的降级口径一致；</li>
 * <li>{@link #eventTurnsOf} 与原来 TimelineService 的两段查询同序（会话按更新时间倒序 → 消息按 ID 升序）；</li>
 * <li>{@link #conversationsMissingLocation} + {@link #relocateConversation} 把原来
 * {@code LocationBackfillRunner} 的「findAll 后逐行判空再 save」拆成「读待补行 / 写单行」，
 * 判定条件仍留在提供方，调用方只负责算 ID。</li>
 * </ul>
 *
 * <p><b>为什么允许服务缺席</b>：与 legacy 调用方的 {@code if (x != null)} 口径一致——纯对谈单测或
 * 未装配对话子系统的上下文里，读方法返回空列表、写方法静默 no-op，而不是抛 NPE 把「对话抽取」
 * 这条可选增强变成必需依赖。</p>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2）；{@link #consolidateRelation} 的短事务由
 * {@code PlayerProfileService} 自己声明。</p>
 */
@Slf4j
public class DialoguePortAdapter implements DialoguePort {

    /** 新对谈消息服务（可空） */
    private final DialogueMessageService dialogueMessageService;

    /** 旧对话消息仓储（可空） */
    private final ActorMessageRepository messageRepository;

    /** 旧对话会话仓储（可空） */
    private final ActorConversationRepository conversationRepository;

    /** 玩家档案服务（可空） */
    private final PlayerProfileService playerProfileService;

    /** 角色查询契约（可空：只用于把 ref/id 渲染成名字； 起不再注入 npc 仓储） */
    private final CharacterQueryPort characterQueryPort;

    /** 会话成员仓储（可空：单聊「找或建」用） */
    private final ActorConversationMemberRepository memberRepository;

    /** 会话服务（可空：单聊「找或建」的创建入口） */
    private final ConversationService conversationService;

    /** 话题组成员仓储（可空：角色删除时的对话侧清理） */
    private final ActorTalkGroupMemberRepository talkGroupMemberRepository;

    /** 新对谈会话服务（可空： 起 ops 调试台要列会话，走这里而不是直连 VO） */
    private final DialogueSessionService dialogueSessionService;

    /**
     * 构造适配器。
     *
     * @param dialogueMessageService 新对谈消息服务（可空）
     *
     * @param messageRepository 旧对话消息仓储（可空）
     *
     * @param conversationRepository 旧对话会话仓储（可空）
     *
     * @param playerProfileService 玩家档案服务（可空）
     *
     * @param characterQueryPort 角色查询契约（可空）
     *
     * @param memberRepository 会话成员仓储（可空）
     *
     * @param conversationService 会话服务（可空）
     *
     * @param talkGroupMemberRepository 话题组成员仓储（可空）
     *
     * @param dialogueSessionService 新对谈会话服务（可空）
     */
    public DialoguePortAdapter(DialogueMessageService dialogueMessageService,
                               ActorMessageRepository messageRepository,
                               ActorConversationRepository conversationRepository,
                               PlayerProfileService playerProfileService,
                               CharacterQueryPort characterQueryPort,
                               ActorConversationMemberRepository memberRepository,
                               ConversationService conversationService,
                               ActorTalkGroupMemberRepository talkGroupMemberRepository,
                               DialogueSessionService dialogueSessionService) {
        this.dialogueMessageService = dialogueMessageService;
        this.messageRepository = messageRepository;
        this.conversationRepository = conversationRepository;
        this.playerProfileService = playerProfileService;
        this.characterQueryPort = characterQueryPort;
        this.memberRepository = memberRepository;
        this.conversationService = conversationService;
        this.talkGroupMemberRepository = talkGroupMemberRepository;
        this.dialogueSessionService = dialogueSessionService;
    }

    @Override
    public List<DialogueTurnView> turnsOf(long projectId, long sessionId, String channel) {
        if ("dialogue".equals(channel)) {
            if (dialogueMessageService == null) {
                return List.of();
            }
            return dialogueMessageService.listEntities(projectId, sessionId).stream()
                    .map(this::ofNewDialogue)
                    .toList();
        }
        if (messageRepository == null) {
            return List.of();
        }
        return messageRepository.findByConversationIdOrderByIdAsc(sessionId).stream()
                .map(this::ofLegacyMessage)
                .toList();
    }

    @Override
    public List<com.holzyn.actor.shared.dto.dialogue.DialogueSessionView> sessionsOfProject(long projectId) {
        if (dialogueSessionService == null) {
            return List.of();
        }
        return dialogueSessionService.list(projectId).stream()
                .map(v -> new com.holzyn.actor.shared.dto.dialogue.DialogueSessionView(v.id(), v.projectId(), v.title(),
                        v.type(), v.characterRef(), v.characterName(), v.locationName(), v.frozenGameSecond(),
                        v.frozenTimeText(), v.status(), v.messageCount(), v.createdAt(), v.updatedAt()))
                .toList();
    }

    @Override
    public List<DialogueTurnView> eventTurnsOf(long projectId, long userId) {
        if (conversationRepository == null || messageRepository == null) {
            return List.of();
        }
        List<Long> conversationIds = conversationRepository
                .findByProjectIdAndUserIdOrderByUpdatedAtDesc(projectId, userId)
                .stream().map(ActorConversation::getId).toList();
        if (conversationIds.isEmpty()) {
            return List.of();
        }
        return messageRepository.findByTypeAndConversationIdInOrderByIdAsc("event", conversationIds).stream()
                .map(this::ofLegacyMessage)
                .toList();
    }

    @Override
    public List<DialogueConversationView> conversationsMissingLocation() {
        if (conversationRepository == null) {
            return List.of();
        }
        return conversationRepository.findAll().stream()
                .filter(c -> c.getLocationId() == null && c.getLocation() != null && !c.getLocation().isBlank())
                .map(c -> new DialogueConversationView(c.getId(), c.getProjectId(), c.getLocation(),
                        c.getLocationId()))
                .toList();
    }

    @Override
    public void relocateConversation(long conversationId, Long locationId) {
        if (conversationRepository == null || locationId == null) {
            return;
        }
        conversationRepository.findById(conversationId).ifPresent(c -> {
            c.setLocationId(locationId);
            conversationRepository.save(c);
        });
    }

    @Override
    public String playerNameOf(long userId) {
        if (playerProfileService == null) {
            return null;
        }
        var profile = playerProfileService.profileOf(userId);
        String name = profile == null ? null : profile.getName();
        return name == null || name.isBlank() ? null : name;
    }

    @Override
    public void consolidateRelation(DialogueRelationUpdate update) {
        if (playerProfileService == null || update == null || update.characterRef() == null) {
            return;
        }
        playerProfileService.applyConsolidatedRelation(update.projectId(), update.userId(),
                update.characterRef(), update.affinityDelta(), update.trustDelta(),
                update.stage(), update.note(), update.stateSummary());
    }

    @Override
    public DialogueSessionBrief ensureSingleConversation(long projectId, String npcRef, String npcType) {
        String memberType = npcType == null || npcType.isBlank() ? NpcRefs.TYPE_SPECIAL : npcType;
        Long npcId = NpcRefs.idOf(npcRef);
        if (memberRepository == null || conversationRepository == null || conversationService == null) {
            log.warn("[对话端口] 会话服务未装配，插话会话无法建立: project={} npc={}", projectId, npcRef);
            return new DialogueSessionBrief(0L, "single");
        }
        List<ActorConversation> existing = memberRepository.findByCharacterId(npcId).stream()
                .filter(m -> memberType.equals(NpcRefs.normalizeType(m.getMemberType())))
                .map(ActorConversationMember::getConversationId)
                .distinct()
                .map(conversationRepository::findById)
                .flatMap(Optional::stream)
                .filter(c -> Long.valueOf(projectId).equals(c.getProjectId()))
                .filter(c -> "single".equals(c.getMode()))
                .filter(c -> "active".equals(c.getStatus()))
                .sorted(Comparator.comparing(ActorConversation::getUpdatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        if (!existing.isEmpty()) {
            ConversationVO vo = conversationService.detail(existing.get(0).getId());
            return new DialogueSessionBrief(vo.id(), vo.mode());
        }
        ConversationVO created = conversationService.create(projectId,
                new ConversationDTO("single", null, null, List.of(npcRef), null, null));
        return new DialogueSessionBrief(created.id(), created.mode());
    }

    @Override
    public Long projectIdOfConversation(long conversationId) {
        if (conversationRepository == null) {
            return null;
        }
        return conversationRepository.findById(conversationId)
                .map(ActorConversation::getProjectId).orElse(null);
    }

    /**
     * 新对谈消息 → 契约投影。
     *
     * @param m 新对谈消息
     *
     * @return 契约投影
     */
    private DialogueTurnView ofNewDialogue(ActorDialogueMessage m) {
        return new DialogueTurnView(m.getId(), m.getSessionId(),
                NpcRefs.idOf(m.getCharacterRef()), m.getCharacterRef(), nameOfRef(m.getCharacterRef()),
                m.getRole(), m.getContent(), m.getCreatedAt());
    }

    /**
     * 旧对话消息 → 契约投影（角色名在这里解析，消费方只要拼文本行）。
     *
     * @param m 旧对话消息
     *
     * @return 契约投影
     */
    private DialogueTurnView ofLegacyMessage(ActorMessage m) {
        String ref = NpcRefs.of(m.getCharacterId());
        return new DialogueTurnView(m.getId(), m.getConversationId(), m.getCharacterId(), ref,
                nameOfRef(ref), m.getRole(), m.getContent(), m.getCreatedAt());
    }

    /**
     * 角色引用 → 显示名（与 legacy {@code nameOf(ref)} 同口径：解析不到就用 {@code "角色"}）。
     *
     * @param ref 角色引用（可空）
     *
     * @return 显示名；{@code ref} 为空时返回 {@code null}（玩家/系统行）
     */
    private String nameOfRef(String ref) {
        if (ref == null) {
            return null;
        }
        if (characterQueryPort == null) {
            return "角色";
        }
        Long id = NpcRefs.idOf(ref);
        if (id == null) {
            return "角色";
        }
        try {
            String name = characterQueryPort.nameOf(id);
            return name != null ? name : "角色";
        } catch (RuntimeException e) {
            log.debug("[对话端口] 角色名解析失败（降级为「角色」）: ref={} : {}", ref, e.getMessage());
            return "角色";
        }
    }

    @Override
    public void forgetCharacter(long characterId, String characterRef) {
        // 两张成员表的清理必须一起发生：只删一张会留下「会话里还有人、但角色已不存在」的悬挂行
        if (memberRepository != null) {
            try {
                memberRepository.deleteByCharacterId(characterId);
            } catch (RuntimeException e) {
                log.warn("[对话端口] 会话成员清理失败（继续清话题组）: character={} : {}",
                        characterId, e.getMessage());
            }
        }
        if (talkGroupMemberRepository != null && characterRef != null) {
            talkGroupMemberRepository.deleteByCharacterRef(characterRef);
        }
    }
}
