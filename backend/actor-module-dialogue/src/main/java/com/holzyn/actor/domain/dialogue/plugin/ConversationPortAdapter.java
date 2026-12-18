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

import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.shared.dto.dialogue.ConversationDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnEnd;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.util.NpcRefs;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/**
 * {@link ConversationPort} 的过渡实现（P125， 随 dialogue 构件收口）。
 *
 * <p><b>为什么它住在 legacy 的 {@code transition.dialogue}</b>：与 P54 的适配器同处一个包——
 * 它们都是「对话域的表 ↔ 跨域契约」的接缝。段内三个适配器（DialoguePort / ConversationLive /
 * 本类）一起在 随 transition 包清零；把它们搬进构件会重建刚清掉的入边。</p>
 *
 * <p><b>为什么全部走 {@link ObjectProvider}</b>：裁剪装配（单测、评估台只跑一部分 Bean）里三张表的
 * 仓储可能不同时存在。端口语义已经规定「查不到返回 null/空列表」，缺席时退化为同样的空值，
 * 比抛 NPE 更符合调用方的 fail-open 习惯。</p>
 *
 * <p><b>为什么 {@code appendTurn} 会顺手刷新 {@code lastMessageAt}</b>：旧表的会话列表按
 * {@code last_message_at} 排序，而每个写消息的调用方都得记着「还要更新会话」，漏一处就是
 * 「新消息的会话沉到列表底部」。这条不变量属于表，不属于调用方，所以收进实现。</p>
 *
 * <p><b>事务语义</b>：本类不开事务（T2）。{@code deleteConversation} 的三条删除由调用方
 * （归档/回收路径）的事务包住；仓储自身是 JpaRepository 的单条操作。</p>
 */
public class ConversationPortAdapter implements ConversationPort {

    /** 会话仓储（可空：缺席时读退化为空、写为 no-op） */
    private final ActorConversationRepository conversationRepository;

    /** 消息仓储（可空） */
    private final ActorMessageRepository messageRepository;

    /** 成员仓储（可空） */
    private final ActorConversationMemberRepository memberRepository;

    /** 群聊配置服务（可空：缺席时读缺省上限、写回入参） */
    private final com.holzyn.actor.domain.conversation.service.GroupChatConfigService groupChatConfigService;

    /**
     * 构造。
     *
     * @param conversationRepositoryProvider 会话仓储（可能不存在）
     *
     * @param messageRepositoryProvider 消息仓储（可能不存在）
     *
     * @param memberRepositoryProvider 成员仓储（可能不存在）
     */
    public ConversationPortAdapter(ObjectProvider<ActorConversationRepository> conversationRepositoryProvider,
                                   ObjectProvider<ActorMessageRepository> messageRepositoryProvider,
                                   ObjectProvider<ActorConversationMemberRepository> memberRepositoryProvider,
                                   ObjectProvider<com.holzyn.actor.domain.conversation.service.GroupChatConfigService>
                                           groupChatConfigServiceProvider) {
        this.conversationRepository = conversationRepositoryProvider.getIfAvailable();
        this.messageRepository = messageRepositoryProvider.getIfAvailable();
        this.memberRepository = memberRepositoryProvider.getIfAvailable();
        this.groupChatConfigService = groupChatConfigServiceProvider.getIfAvailable();
    }

    // ==================== 会话头 ====================

    @Override
    public ConversationView conversationOf(long conversationId) {
        if (conversationRepository == null) {
            return null;
        }
        return conversationRepository.findById(conversationId).map(ConversationPortAdapter::view).orElse(null);
    }

    @Override
    public ConversationView conversationOfOwned(long conversationId, long userId) {
        ConversationView view = conversationOf(conversationId);
        if (view == null || view.userId() == null || view.userId() != userId) {
            return null;
        }
        return view;
    }

    @Override
    public List<ConversationView> conversationsOfProjectAndUser(long projectId, long userId) {
        if (conversationRepository == null) {
            return List.of();
        }
        return views(conversationRepository.findByProjectIdAndUserIdOrderByUpdatedAtDesc(projectId, userId));
    }

    @Override
    public List<ConversationView> conversationsOfProjectByType(long projectId, String conversationType,
                                                              String status) {
        if (conversationRepository == null || conversationType == null || conversationType.isBlank()) {
            // 类型是必填（历史调用只查 npc_group）：SQL 里 `= null` 永远不匹配，
            // 空值静默放行会让「查不到内群」看起来像「项目里没有会话」，比直接返回空更难排查。
            return List.of();
        }
        return views(conversationRepository.findByProjectIdAndConversationTypeAndStatus(
                projectId, conversationType, status));
    }

    @Override
    public List<ConversationView> conversationsOfProjectByMode(long projectId, String mode) {
        if (conversationRepository == null) {
            return List.of();
        }
        return views(conversationRepository.findByProjectIdAndMode(projectId, mode));
    }

    @Override
    public long createConversation(ConversationDraft draft) {
        if (conversationRepository == null || draft == null) {
            return 0L;
        }
        ActorConversation c = new ActorConversation();
        c.setProjectId(draft.projectId());
        c.setUserId(draft.userId());
        c.setMode(draft.mode() == null || draft.mode().isBlank() ? "single" : draft.mode());
        c.setTitle(draft.title());
        c.setLocation(draft.location());
        c.setLocationId(draft.locationId());
        c.setGameTimeText(draft.gameTimeText());
        c.setConversationType(draft.conversationType());
        c.setStatus("active");
        c.setLastMessageAt(null);
        ActorConversation saved = conversationRepository.save(c);
        return saved == null || saved.getId() == null ? 0L : saved.getId();
    }

    @Override
    public void markLastMessageAt(long conversationId) {
        if (conversationRepository == null) {
            return;
        }
        conversationRepository.findById(conversationId).ifPresent(c -> {
            c.setLastMessageAt(LocalDateTime.now());
            conversationRepository.save(c);
        });
    }

    @Override
    public void markPlayerParticipated(long conversationId) {
        if (conversationRepository == null) {
            return;
        }
        conversationRepository.findById(conversationId).ifPresent(c -> {
            if (c.getPlayerParticipatedAt() == null) {
                c.setPlayerParticipatedAt(LocalDateTime.now());
                conversationRepository.save(c);
            }
        });
    }

    @Override
    public void archiveConversation(long conversationId) {
        if (conversationRepository == null) {
            return;
        }
        conversationRepository.findById(conversationId).ifPresent(c -> {
            c.setStatus("archived");
            conversationRepository.save(c);
        });
    }

    @Override
    public void setWorldEventEnabled(long conversationId, boolean enabled) {
        if (conversationRepository == null) {
            return;
        }
        conversationRepository.findById(conversationId).ifPresent(c -> {
            c.setWorldEventEnabled(enabled ? 1 : 0);
            conversationRepository.save(c);
        });
    }

    @Override
    public void deleteConversation(long conversationId) {
        if (conversationRepository == null) {
            return;
        }
        if (messageRepository != null) {
            messageRepository.deleteByConversationId(conversationId);
        }
        if (memberRepository != null) {
            memberRepository.deleteByConversationId(conversationId);
        }
        conversationRepository.findById(conversationId)
                .ifPresent(conversationRepository::delete);
    }

    // ==================== 消息 ====================

    @Override
    public List<ConversationTurnView> turnsOf(long conversationId) {
        if (messageRepository == null) {
            return List.of();
        }
        return turns(messageRepository.findByConversationIdOrderByIdAsc(conversationId));
    }

    @Override
    public ConversationTurnView lastTurnOf(long conversationId) {
        if (messageRepository == null) {
            return null;
        }
        Optional<ActorMessage> last = messageRepository.findTopByConversationIdOrderByIdDesc(conversationId);
        return last.map(ConversationPortAdapter::turn).orElse(null);
    }

    @Override
    public List<ConversationTurnView> turnsOfType(List<Long> conversationIds, String type) {
        if (messageRepository == null || conversationIds == null || conversationIds.isEmpty()) {
            return List.of();
        }
        Collection<Long> ids = new LinkedHashSet<>(conversationIds);
        if (type == null || type.isBlank()) {
            List<ConversationTurnView> out = new ArrayList<>();
            for (Long id : ids) {
                out.addAll(turnsOf(id == null ? 0L : id));
            }
            return out;
        }
        return turns(messageRepository.findByTypeAndConversationIdInOrderByIdAsc(type, ids));
    }

    @Override
    public ConversationTurnView appendTurn(ConversationTurnDraft draft) {
        if (messageRepository == null || draft == null || draft.conversationId() == null) {
            return null;
        }
        ActorMessage m = new ActorMessage();
        m.setConversationId(draft.conversationId());
        m.setCharacterId(draft.characterId());
        m.setRole(draft.role());
        m.setType(draft.type() == null || draft.type().isBlank() ? "text" : draft.type());
        m.setContent(draft.content());
        m.setStatus("done");
        ActorMessage saved = messageRepository.save(m);
        // 会话列表按 lastMessageAt 排序：写消息顺手刷新，避免每个调用方各记一遍（见类注释）。
        if (conversationRepository != null && draft.conversationId() != null) {
            conversationRepository.findById(draft.conversationId()).ifPresent(c -> {
                c.setLastMessageAt(LocalDateTime.now());
                conversationRepository.save(c);
            });
        }
        return saved == null ? null : turn(saved);
    }

    @Override
    public void clearTurns(long conversationId) {
        if (messageRepository == null) {
            return;
        }
        messageRepository.deleteByConversationId(conversationId);
    }

    @Override
    public long beginTurn(ConversationTurnDraft draft) {
        if (messageRepository == null || draft == null || draft.conversationId() == null) {
            return 0L;
        }
        ActorMessage m = new ActorMessage();
        m.setConversationId(draft.conversationId());
        m.setCharacterId(draft.characterId());
        m.setRole(draft.role());
        m.setType(draft.type() == null || draft.type().isBlank() ? "text" : draft.type());
        m.setContent(draft.content() == null ? "" : draft.content());
        // 占位行的状态是 streaming：前端据此渲染「正在输入」，sendMessage 后的 stream 也按它找目标行
        m.setStatus("streaming");
        ActorMessage saved = messageRepository.save(m);
        return saved == null || saved.getId() == null ? 0L : saved.getId();
    }

    @Override
    public void finishTurn(long turnId, ConversationTurnEnd end) {
        if (messageRepository == null || end == null) {
            return;
        }
        messageRepository.findById(turnId).ifPresent(m -> {
            m.setContent(end.content());
            m.setStatus("done");
            // 用量字段为 null = 本次没上报，保留原值（写 0 会让「未上报」与「零命中」不可区分）
            if (end.rawStream() != null) {
                m.setRawStream(end.rawStream());
            }
            if (end.tokenIn() != null) {
                m.setTokenIn(end.tokenIn());
            }
            if (end.tokenOut() != null) {
                m.setTokenOut(end.tokenOut());
            }
            if (end.cacheHitTokens() != null) {
                m.setCacheHitTokens(end.cacheHitTokens());
            }
            if (end.cacheMissTokens() != null) {
                m.setCacheMissTokens(end.cacheMissTokens());
            }
            messageRepository.save(m);
        });
    }

    @Override
    public void failTurn(long turnId, String content) {
        if (messageRepository == null) {
            return;
        }
        messageRepository.findById(turnId).ifPresent(m -> {
            m.setStatus("failed");
            m.setContent(content);
            messageRepository.save(m);
        });
    }

    @Override
    public void stopTurn(long turnId, String content) {
        if (messageRepository == null) {
            return;
        }
        messageRepository.findById(turnId).ifPresent(m -> {
            m.setStatus("stopped");
            if (content != null) {
                m.setContent(content);
            }
            messageRepository.save(m);
        });
    }

    @Override
    public void deleteTurn(long turnId) {
        if (messageRepository == null) {
            return;
        }
        messageRepository.findById(turnId).ifPresent(messageRepository::delete);
    }

    // ==================== 成员 ====================

    @Override
    public List<ConversationMemberView> activeMembersOf(long conversationId) {
        if (memberRepository == null) {
            return List.of();
        }
        return members(memberRepository.findActiveByConversationId(conversationId));
    }

    @Override
    public List<ConversationMemberView> membersOfCharacter(long characterId) {
        if (memberRepository == null) {
            return List.of();
        }
        return members(memberRepository.findByCharacterId(characterId));
    }

    @Override
    public long addMember(ConversationMemberDraft draft) {
        if (memberRepository == null || draft == null || draft.conversationId() == null
                || draft.characterId() == null) {
            return 0L;
        }
        // 幂等：同一会话同一成员只保留一行（重复入群不该产生重复发言）
        for (ActorConversationMember existing : memberRepository.findActiveByConversationId(
                draft.conversationId())) {
            if (existing != null && draft.characterId().equals(existing.getCharacterId())) {
                return existing.getId() == null ? 0L : existing.getId();
            }
        }
        ActorConversationMember m = new ActorConversationMember();
        m.setConversationId(draft.conversationId());
        m.setCharacterId(draft.characterId());
        m.setMemberType(draft.memberType() == null || draft.memberType().isBlank()
                ? "special" : NpcRefs.normalizeType(draft.memberType()));
        m.setMemberName(draft.memberName());
        ActorConversationMember saved = memberRepository.save(m);
        return saved == null || saved.getId() == null ? 0L : saved.getId();
    }

    @Override
    public void removeMember(long conversationId, long characterId) {
        if (memberRepository == null) {
            return;
        }
        for (ActorConversationMember m : memberRepository.findActiveByConversationId(conversationId)) {
            if (m != null && Long.valueOf(characterId).equals(m.getCharacterId())) {
                memberRepository.deleteById(m.getId());
            }
        }
    }

    @Override
    public void removeCharacterFromAll(long characterId) {
        if (memberRepository == null) {
            return;
        }
        memberRepository.deleteByCharacterId(characterId);
    }

    @Override
    public int maxRepliesOf(long userId) {
        if (groupChatConfigService == null) {
            // 与服务同源的缺省值：没有配置服务时「上限」仍是 5，而不是 0（0 会让群聊一轮都不回）
            return 5;
        }
        return groupChatConfigService.getMaxReplies(userId);
    }

    @Override
    public int saveMaxReplies(long userId, int maxReplies) {
        if (groupChatConfigService == null) {
            return maxReplies;
        }
        Integer saved = groupChatConfigService.saveMaxReplies(userId, maxReplies);
        return saved == null ? maxReplies : saved;
    }

    @Override
    public boolean suggestionsEnabledOf(long userId) {
        if (groupChatConfigService == null) {
            // Without the config service the feature stays on: a missing bean must not silently
            // switch off a user-visible capability that was never turned off by the user.
            return true;
        }
        return groupChatConfigService.isSuggestionsEnabled(userId);
    }

    @Override
    public boolean saveSuggestionsEnabled(long userId, boolean enabled) {
        if (groupChatConfigService == null) {
            return enabled;
        }
        return groupChatConfigService.saveSuggestionsEnabled(userId, enabled);
    }

    @Override
    public String suggestionsOf(long turnId) {
        if (messageRepository == null) {
            return "";
        }
        return messageRepository.findById(turnId)
                .map(ActorMessage::getSuggestionsJson)
                .orElse("");
    }

    @Override
    public void saveSuggestions(long turnId, String suggestionsJson) {
        if (messageRepository == null) {
            return;
        }
        messageRepository.findById(turnId).ifPresent(m -> {
            m.setSuggestionsJson(suggestionsJson == null || suggestionsJson.isBlank() ? null : suggestionsJson);
            messageRepository.save(m);
        });
    }

    // ==================== 投影 ====================

    private static List<ConversationView> views(List<ActorConversation> rows) {
        List<ConversationView> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (ActorConversation c : rows) {
            if (c != null) {
                out.add(view(c));
            }
        }
        return out;
    }

    private static ConversationView view(ActorConversation c) {
        return new ConversationView(c.getId(), c.getProjectId(), c.getUserId(), c.getMode(), c.getTitle(),
                c.getLocation(), c.getLocationId(), c.getGameTimeText(), c.getWorldEventEnabled(),
                c.getConversationType(), c.getStatus(), c.getPlayerParticipatedAt(), c.getLastMessageAt(),
                c.getCreatedAt(), c.getUpdatedAt());
    }

    private static List<ConversationTurnView> turns(List<ActorMessage> rows) {
        List<ConversationTurnView> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (ActorMessage m : rows) {
            if (m != null) {
                out.add(turn(m));
            }
        }
        return out;
    }

    private static ConversationTurnView turn(ActorMessage m) {
        return new ConversationTurnView(m.getId(), m.getConversationId(), m.getCharacterId(), m.getRole(),
                m.getType(), m.getContent(), m.getRawStream(), m.getStatus(), m.getCreatedAt());
    }

    private static List<ConversationMemberView> members(List<ActorConversationMember> rows) {
        List<ConversationMemberView> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (ActorConversationMember m : rows) {
            if (m == null) {
                continue;
            }
            out.add(new ConversationMemberView(m.getId(), m.getConversationId(), m.getCharacterId(),
                    NpcRefs.normalizeType(m.getMemberType()), m.getMemberName(), m.getJoinTime()));
        }
        return out;
    }
}
