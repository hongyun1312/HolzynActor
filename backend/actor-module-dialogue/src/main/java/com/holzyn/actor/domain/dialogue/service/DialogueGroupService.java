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

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.entity.ActorTalkGroupMember;
import com.holzyn.actor.domain.dialogue.repository.ActorTalkGroupMemberRepository;
import com.holzyn.actor.domain.dialogue.vo.DialogueGroupMemberVO;
import com.holzyn.actor.domain.dialogue.vo.DialogueSessionVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Location-scoped group chat roster. No AI calls, short transactions only.
 *
 * A group session owns a scene location; default members are the characters standing there at
 * the frozen instant, and switching the scene recomputes them while manual invites survive.
 * This service is the only writer of actor_talk_group_member; the session row's location is
 * written through {@link DialogueSessionService#updateLocation}, so both write paths stay single-entry.
 *
 * Fail-open throughout: a missing character source yields an empty roster (the session can still
 * be created or re-scened and members invited later), and an unresolvable location stays null.
 */
@Slf4j
@Service
public class DialogueGroupService {

    /** Member found on the scene; recomputed on every scene switch. */
    public static final String SOURCE_PRESENT = "present";

    /** Member invited by hand; kept across scene switches. */
    public static final String SOURCE_MANUAL = "manual";

    /** A member whose last action mentions any of these counts as asleep. */
    private static final List<String> SLEEP_KEYWORDS = List.of(
            "入睡", "沉睡", "就寝", "歇息", "卧床", "酣睡", "安睡", "睡着", "睡觉", "睡下", "入眠", "打盹", "小憩");

    /** Session service; also the only writer of the session's scene location. */
    @Lazy
    @Autowired(required = false)
    private DialogueSessionService sessionService;

    /** Roster rows for every group session. */
    @Autowired(required = false)
    private ActorTalkGroupMemberRepository memberRepository;

    /** Character contract: presence, names and ownership all resolve here. */
    @Autowired
    private CharacterQueryPort characterQueryPort;

    /** World location catalog, the primary name source for a scene with no character standing in it. */
    @Autowired
    private com.holzyn.actor.shared.port.world.LocationQueryPort worldLocationRepository;

    /** Read-only state contract for the awake filter; null means filter nothing. */
    @Lazy
    @Autowired
    private NpcStatePort npcStatePort;

    /**
     * Creates a group session whose roster is the scene it opens on.
     *
     * The session freezes the world on entry, so the scene is picked once (explicitly, or the
     * location holding most characters) and then written before the roster is recomputed.
     */
    @Transactional
    public DialogueSessionVO createGroup(Long projectId, Long userId, Long locationId, String title) {
        DialogueSessionVO created = sessionService.create(projectId, userId, "group", null, title);
        resolveAndApplyLocation(projectId, created.id(), locationId);
        initPresentMembers(projectId, created.id());
        return sessionService.get(projectId, created.id());
    }

    /**
     * Switches the scene: the location is rewritten and present members are recomputed from it.
     * Invited (manual) members stay.
     */
    @Transactional
    public DialogueSessionVO changeLocation(Long projectId, Long sessionId, Long locationId) {
        requireGroup(projectId, sessionId);
        resolveAndApplyLocation(projectId, sessionId, locationId);
        replacePresentMembers(projectId, sessionId);
        return sessionService.get(projectId, sessionId);
    }

    /** Invites a character by hand; the row survives later scene switches. */
    @Transactional
    public List<DialogueGroupMemberVO> invite(Long projectId, Long sessionId, String characterRef) {
        requireGroup(projectId, sessionId);
        if (characterRef == null || characterRef.isBlank()) {
            throw new BizException(400, "请指定要拉入的角色");
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null ) {
            throw new BizException(404, "角色不存在");
        }
        CharacterProfileView ch = characterQueryPort.profileInProject(id, projectId);
        if (ch == null) {
            throw new BizException(404, "角色不存在或不属于该项目");
        }
        if (memberRepository.findBySessionIdAndCharacterRef(sessionId, characterRef).isPresent()) {
            throw new BizException(400, "该角色已在群聊中");
        }
        ActorTalkGroupMember m = new ActorTalkGroupMember();
        m.setSessionId(sessionId);
        m.setCharacterRef(characterRef);
        m.setCharacterName(ch.name());
        m.setSource(SOURCE_MANUAL);
        m.setCreatedAt(LocalDateTime.now());
        memberRepository.save(m);
        return members(projectId, sessionId);
    }

    /** Drops a member; a present member walks back in when the scene is recomputed. */
    @Transactional
    public void removeMember(Long projectId, Long sessionId, String characterRef) {
        requireGroup(projectId, sessionId);
        ActorTalkGroupMember m = memberRepository.findBySessionIdAndCharacterRef(sessionId, characterRef)
                .orElseThrow(() -> new BizException(404, "该角色不在群聊中"));
        memberRepository.delete(m);
    }

    /** Roster of a session: present members first, then invites, each group by join order. */
    public List<DialogueGroupMemberVO> members(Long projectId, Long sessionId) {
        requireGroup(projectId, sessionId);
        return memberRepository.findBySessionIdOrderByIdAsc(sessionId).stream()
                .filter(m -> isActiveMember(projectId, m))
                .sorted(Comparator.comparingInt((ActorTalkGroupMember m) ->
                        SOURCE_MANUAL.equals(m.getSource()) ? 1 : 0)
                        .thenComparingLong(ActorTalkGroupMember::getId))
                .map(this::toVO)
                .toList();
    }

    /**
     * Whether a roster row still points at a live, non-player character of this project.
     *
     * Rows whose ref is not numeric are kept: they cannot be checked, and dropping them would
     * hide legitimately named speakers. Numeric refs must resolve to a profile that exists, belongs
     * to this project and is not soft-deleted. Player avatars are reported as inactive because a
     * player is the conversation partner, never a speaker on the roster.
     */
    private boolean isActiveMember(Long projectId, ActorTalkGroupMember m) {
        if (m == null ) {
            return m != null;
        }
        Long cid = NpcRefs.parseLenient(m.getCharacterRef());
        if (cid == null || cid <= 0) {
            return true;
        }
        CharacterProfileView profile = characterQueryPort.profileInProject(cid, projectId);
        // Player avatars are a separate party in a conversation, never an NPC speaker.
        return profile != null && !profile.deleted() && !profile.player();
    }

    /**
     * Members that are awake, shared by the reply orchestration and the opening line.
     * A missing state means awake; a sleep-like activity state or a last action naming sleep
     * means asleep and the member is skipped.
     */
    public List<DialogueGroupMemberVO> awakeMembers(Long projectId, Long sessionId) {
        List<DialogueGroupMemberVO> all = members(projectId, sessionId);
        List<DialogueGroupMemberVO> out = new ArrayList<>();
        for (DialogueGroupMemberVO m : all) {
            if (isAwake(projectId, m.characterRef())) {
                out.add(m);
            }
        }
        return out;
    }

    /** Awake check; a failed read counts as awake. */
    private boolean isAwake(Long projectId, String characterRef) {
        try {
            NpcInnerStateView st = npcStatePort.innerStateOf(projectId, characterRef);
            if (st == null) {
                return true;
            }
            String act = st.activityState();
            if (act != null) {
                String a = act.trim().toLowerCase();
                if (a.contains("sleep") || a.contains("rest") || a.contains("睡") || a.contains("休息")) {
                    return false;
                }
            }
            String last = st.lastAction();
            if (last != null) {
                for (String k : SLEEP_KEYWORDS) {
                    if (last.contains(k)) {
                        return false;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            log.debug("[群聊] 清醒判定失败（视为清醒 fail-open）: ref={} : {}", characterRef, e.getMessage());
            return true;
        }
    }

    // ==================== internals ====================

    /** Rejects any session that is not a group chat. */
    private void requireGroup(Long projectId, Long sessionId) {
        ActorDialogueSession s = sessionService.require(projectId, sessionId);
        if (!"group".equals(s.getType())) {
            throw new BizException(400, "仅群聊会话支持该操作");
        }
    }

    /** Resolves the scene and writes it through the session service. */
    private void resolveAndApplyLocation(Long projectId, Long sessionId, Long locationId) {
        LocationKey key = resolveLocation(projectId, locationId);
        sessionService.updateLocation(projectId, sessionId, key.locationId(), key.locationName());
    }

    /** Explicit location wins; otherwise the busiest location, and an empty one when nobody is placed. */
    private LocationKey resolveLocation(Long projectId, Long locationId) {
        if (locationId != null) {
            return LocationKey.of(locationId, locationNameOf(projectId, locationId));
        }
        LocationKey best = autoPickLocation(projectId);
        return best == null ? new LocationKey(null, null) : best;
    }

    /**
     * Name of a location, resolved from the world catalog first because an empty scene has no
     * character to borrow the name from; a stock character location is only the fallback, and a
     * missing name stays null rather than blanking the session title search.
     */
    private String locationNameOf(Long projectId, Long locationId) {
        if (locationId != null) {
            try {
                com.holzyn.actor.shared.dto.world.WorldLocationView loc =
                        worldLocationRepository.findById(locationId);
                if (loc != null && loc.name() != null && !loc.name().isBlank()) {
                    return loc.name();
                }
            } catch (Exception e) {
                log.debug("[群聊] 地点表名称解析失败（回退角色 location）: {}", e.getMessage());
            }
        }
        try {
            for (CharacterProfileView c : allCharacters(projectId)) {
                if (c.locationId() != null && c.locationId().equals(locationId) && c.location() != null) {
                    return c.location();
                }
            }
        } catch (Exception e) {
            log.debug("[群聊] 地点名解析失败（降级 null）: {}", e.getMessage());
        }
        return null;
    }

    /** The location holding most characters; ties break on the smaller id, then on the name. */
    private LocationKey autoPickLocation(Long projectId) {
        List<CharacterProfileView> all = allCharactersSafe(projectId);
        if (all.isEmpty()) {
            return null;
        }
        Map<LocationKey, int[]> tally = new LinkedHashMap<>();
        for (CharacterProfileView c : all) {
            LocationKey key = keyOf(c);
            if (key.locationId() == null && key.locationName() == null) {
                continue;
            }
            tally.computeIfAbsent(key, k -> new int[]{0})[0]++;
        }
        if (tally.isEmpty()) {
            return null;
        }
        return tally.entrySet().stream()
                .min(Comparator.comparingInt((Map.Entry<LocationKey, int[]> e) -> -e.getValue()[0])
                        .thenComparing(e -> e.getKey().locationId() == null ? Long.MAX_VALUE : e.getKey().locationId())
                        .thenComparing(e -> e.getKey().locationName() == null ? "" : e.getKey().locationName()))
                .map(Map.Entry::getKey)
                .orElse(null);
    }

    /** Location key of a character, preferring the id over the bare name. */
    private static LocationKey keyOf(CharacterProfileView c) {
        if (c.locationId() != null) {
            return new LocationKey(c.locationId(), c.location());
        }
        return new LocationKey(null, c.location());
    }

    /** Fresh session: the roster starts empty and is rebuilt from the scene. */
    private void initPresentMembers(Long projectId, Long sessionId) {
        if (memberRepository == null) {
            return;
        }
        memberRepository.deleteBySessionId(sessionId);
        insertPresentMembers(projectId, sessionId);
    }

    /** Scene switch: present rows are dropped and rebuilt, invites are untouched. */
    private void replacePresentMembers(Long projectId, Long sessionId) {
        if (memberRepository == null) {
            return;
        }
        memberRepository.deleteBySessionIdAndSource(sessionId, SOURCE_PRESENT);
        insertPresentMembers(projectId, sessionId);
    }

    /**
     * Inserts a present row for every non-player character standing at the session's location.
     * Characters already invited stay as invites, so nobody is listed twice.
     */
    private void insertPresentMembers(Long projectId, Long sessionId) {
        if (memberRepository == null ) {
            return;
        }
        ActorDialogueSession s = sessionService.require(projectId, sessionId);
        Long locationId = s.getLocationId();
        String locationName = s.getLocationName();
        List<ActorTalkGroupMember> rows = new ArrayList<>();
        try {
            for (CharacterProfileView c : allCharacters(projectId)) {
                if (c.player()) {
                    continue;
                }
                boolean samePlace = (locationId != null && c.locationId() != null && c.locationId().equals(locationId))
                        || (locationName != null && locationName.isBlank() == false
                        && locationName.equals(c.location()));
                if (!samePlace) {
                    continue;
                }
                String ref = NpcRefs.of(c.characterId());
                if (ref == null) {
                    continue;
                }
                if (memberRepository.findBySessionIdAndCharacterRef(sessionId, ref).isPresent()) {
                    continue; // already invited
                }
                ActorTalkGroupMember m = new ActorTalkGroupMember();
                m.setSessionId(sessionId);
                m.setCharacterRef(ref);
                m.setCharacterName(c.name());
                m.setSource(SOURCE_PRESENT);
                m.setCreatedAt(LocalDateTime.now());
                rows.add(m);
            }
        } catch (Exception e) {
            log.warn("[群聊] 在场成员重算失败（fail-open 空表）: project={} session={} : {}",
                    projectId, sessionId, e.getMessage());
            return;
        }
        memberRepository.saveAll(rows);
    }

    /** All live characters of a project. */
    private List<CharacterProfileView> allCharacters(Long projectId) {
        return characterQueryPort.profilesOfProject(projectId);
    }

    /** Same as {@link #allCharacters}, degrading to an empty list. */
    private List<CharacterProfileView> allCharactersSafe(Long projectId) {
        try {
            return allCharacters(projectId);
        } catch (Exception e) {
            log.debug("[群聊] 角色列表读取失败（降级空表）: {}", e.getMessage());
            return List.of();
        }
    }

    /** Row to view. */
    private DialogueGroupMemberVO toVO(ActorTalkGroupMember m) {
        return new DialogueGroupMemberVO(m.getId(), m.getSessionId(), m.getCharacterRef(), m.getCharacterName(),
                m.getSource(), m.getCreatedAt());
    }

    /** Scene key: id and name travel together because either may be the only one known. */
    record LocationKey(Long locationId, String locationName) {
        static LocationKey of(Long locationId, String locationName) {
            return new LocationKey(locationId, locationName);
        }
    }
}
