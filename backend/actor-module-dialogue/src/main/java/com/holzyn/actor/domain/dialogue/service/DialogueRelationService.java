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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.domain.dialogue.entity.ActorPlayerProfile;
import com.holzyn.actor.domain.dialogue.entity.ActorPlayerRelation;
import com.holzyn.actor.domain.dialogue.repository.ActorPlayerProfileRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorPlayerRelationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import com.holzyn.actor.domain.dialogue.service.DialogueConsolidationService;
import com.holzyn.actor.domain.dialogue.service.PlayerProfileService;

/**
 * Player-character relation service: renders the "how you stand with the player" segment
 * (affinity, trust, stage, notes from {@code actor_talk_player_relation} plus the relation
 * setting stored on the player profile) and the "about the player" segment (the six profile
 * dimensions). Both are injected into the dialogue context.
 *
 * <p>Read-only: the write entry point is {@link PlayerProfileService}, and consolidation is
 * handled by {@link DialogueConsolidationService}.</p>
 */
@Slf4j
@Service
public class DialogueRelationService {

    /** Jackson 3 序列化器（关系设定 JSON 解析） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 玩家档案仓库 */
    @Autowired(required = false)
    private ActorPlayerProfileRepository profileRepository;

    /** 玩家-角色关系仓库 */
    @Autowired(required = false)
    private ActorPlayerRelationRepository relationRepository;

    /** 身份契约（玩家名兜底：账户昵称；：P16，替代直连账户仓储） */
    @Autowired
    private com.holzyn.actor.shared.port.IdentityPort identityPort;

    /** 玩家档案服务（世界内显示名 = 在场化身的名字；@Lazy 防装配环） */
    private PlayerProfileService playerProfileService;

    /**
     * 注入玩家档案服务（可缺失；@Lazy 破潜在装配环）。
     *
     * @param playerProfileService 玩家档案服务
     */
    @org.springframework.context.annotation.Lazy
    @Autowired(required = false)
    public void setPlayerProfileService(PlayerProfileService playerProfileService) {
        this.playerProfileService = playerProfileService;
    }

    /**
     * Resolve the player name: world avatar name, then profile name, then account nickname,
     * then the generic "you".
     *
     * <p>The avatar name wins because the name a character uses in dialogue must match the
     * person standing in the world. The profile row is a global mirror and may still hold the
     * account nickname from before the avatar existed.</p>
     */
    public String playerNameOf(Long userId) {
        if (playerProfileService != null && userId != null) {
            try {
                String avatarName = playerProfileService.worldAvatarNameOf();
                if (avatarName != null && !avatarName.isBlank()) {
                    return avatarName;
                }
            } catch (Exception e) {
                log.debug("[对谈关系] 化身名读取失败（回退玩家档案）: {}", e.getMessage());
            }
        }
        if (profileRepository != null && userId != null) {
            try {
                ActorPlayerProfile p = profileRepository.findByUserId(userId).orElse(null);
                if (p != null && p.getName() != null && !p.getName().isBlank()) {
                    return p.getName().trim();
                }
            } catch (Exception e) {
                log.debug("[对谈关系] 玩家档案读取失败（兜底账户昵称）: {}", e.getMessage());
            }
        }
        if (userId != null) {
            try {
                String nickname = identityPort.nicknameOf(userId);
                if (nickname != null && !nickname.isBlank()) {
                    return nickname.trim();
                }
            } catch (Exception e) {
                log.debug("[对谈关系] 账户昵称读取失败（兜底「你」）: {}", e.getMessage());
            }
        }
        return "you";
    }

    /**
     * Render the "how you stand with the player" segment: the relation setting stored on the
     * profile (past, existing tie, attitude), the current affinity, trust and stage, the latest
     * state summary and a behavioural hint tied to the relation tier. Returns an empty string
     * when nothing is known.
     */
    public String relationSegmentOf(Long projectId, String characterRef, String playerName) {
        if (projectId == null || characterRef == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String relationSetting = relationSettingOf(projectId, characterRef);
        if (relationSetting != null && !relationSetting.isBlank()) {
            sb.append("Relation so far: ").append(relationSetting.trim());
        }
        ActorPlayerRelation r = relationOf(projectId, characterRef);
        if (r != null) {
            List<String> bits = new java.util.ArrayList<>();
            if (r.getStage() != null && !r.getStage().isBlank()) {
                bits.add("stage: " + r.getStage().trim());
            }
            if (r.getAffinity() != null) {
                bits.add("affinity " + r.getAffinity());
            }
            if (r.getTrust() != null) {
                bits.add("trust " + r.getTrust());
            }
            if (r.getStateSummary() != null && !r.getStateSummary().isBlank()) {
                bits.add("lately: " + r.getStateSummary().trim());
            }
            if (!bits.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(String.join(", ", bits));
            }
        }
        if (sb.length() == 0) {
            return "";
        }
        String who = playerName == null || playerName.isBlank() ? "you" : playerName;
        // Affinity and trust drive the register: strangers stay polite and probing, familiar
        // characters skip the small talk. Tiers change rarely, so the prompt prefix stays cached.
        int affinity = r == null || r.getAffinity() == null ? 0 : r.getAffinity();
        int trust = r == null || r.getTrust() == null ? 0 : r.getTrust();
        if (affinity < 15) {
            sb.append("; you are not close to ").append(who).append(" yet: stay polite and probing, keep"
                    + " your lines short, do not pry into private matters, and weigh a question before"
                    + " answering it.");
        } else if (affinity > 45 && trust >= 40) {
            sb.append("; you are close to ").append(who).append(": drop the pleasantries, you may stay"
                    + " silent for a moment before speaking, cut in, and say things plainly.");
        } else {
            sb.append("; you know ").append(who).append(" by sight: still a little formal, but you can"
                    + " speak your mind.");
        }
        return "【Bond: " + who + "】" + sb;
    }

    /**
     * Render the "about the player" segment: the six profile dimensions (identity, background,
     * personality, voice, goals, ability) so a character knows who they are talking to. Returns
     * an empty string when the profile is missing.
     */
    public String playerPersonaSegmentOf(Long userId, String playerName) {
        if (profileRepository == null || userId == null) {
            return "";
        }
        try {
            ActorPlayerProfile p = profileRepository.findByUserId(userId).orElse(null);
            if (p == null || p.getPersonaJson() == null || p.getPersonaJson().isBlank()) {
                return "";
            }
            JsonNode root = MAPPER.readTree(p.getPersonaJson());
            if (!root.isObject()) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            appendField(sb, "identity", root.path("identity"));
            appendField(sb, "background", root.path("background"));
            appendField(sb, "personality", root.path("personality"));
            appendField(sb, "voice", root.path("voice"));
            appendField(sb, "goals", root.path("goals"));
            appendField(sb, "ability", root.path("ability"));
            if (sb.length() == 0) {
                return "";
            }
            String who = playerName == null || playerName.isBlank() ? "you" : playerName;
            return "【About: " + who + "】" + sb;
        } catch (Exception e) {
            log.debug("[对谈关系] 玩家 persona 解析失败（跳过）: {}", e.getMessage());
            return "";
        }
    }

    // ==================== 内部 ====================

    /** 玩家档案 relation_settings 中该角色的关系设定（无则空串）。 */
    private String relationSettingOf(Long projectId, String characterRef) {
        if (profileRepository == null) {
            return "";
        }
        try {
            ActorPlayerProfile p = profileRepository.findByUserId(1L).orElse(null);
            if (p == null || p.getRelationSettingsJson() == null || p.getRelationSettingsJson().isBlank()) {
                return "";
            }
            JsonNode root = MAPPER.readTree(p.getRelationSettingsJson());
            if (!root.isObject()) {
                return "";
            }
            JsonNode entry = root.path(characterRef);
            if (entry.isMissingNode() || entry.isNull()) {
                return "";
            }
            if (entry.isTextual()) {
                return entry.asText().trim();
            }
            if (entry.isObject()) {
                StringBuilder sb = new StringBuilder();
                appendField(sb, "past", entry.path("past"));
                appendField(sb, "existing tie", entry.path("identity"));
                appendField(sb, "attitude", entry.path("attitude"));
                return sb.toString();
            }
            return "";
        } catch (Exception e) {
            log.debug("[对谈关系] 关系设定解析失败（跳过）: {}", e.getMessage());
            return "";
        }
    }

    /** 关系行（无则 null）。 */
    private ActorPlayerRelation relationOf(Long projectId, String characterRef) {
        if (relationRepository == null) {
            return null;
        }
        try {
            return relationRepository.findByProjectIdAndCharacterRef(projectId, characterRef).orElse(null);
        } catch (Exception e) {
            log.debug("[对谈关系] 关系行读取失败（跳过）: {}", e.getMessage());
            return null;
        }
    }

    /** Append one labelled field (blank values are skipped). */
    private static void appendField(StringBuilder sb, String label, JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return;
        }
        String v = node.asText();
        if (v == null || v.isBlank()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append("; ");
        }
        sb.append(label).append(": ").append(v.trim());
    }
}
