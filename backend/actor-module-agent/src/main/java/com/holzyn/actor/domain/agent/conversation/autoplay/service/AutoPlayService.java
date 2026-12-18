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

package com.holzyn.actor.domain.agent.conversation.autoplay.service;

import com.holzyn.actor.domain.agent.event.ConversationLiveSseHub;
import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Auto play: the player hands over a scenario and one character keeps the scene moving until told to stop.
 *
 * The loop lives on the server because a performance lasts minutes and a page-driven loop dies the moment the
 * tab closes or the player switches conversations. It owns the beats, writes each one to the conversation, and
 * streams them to {@link ConversationLiveSseHub}; the page is only a viewer that can reconnect.
 *
 * A beat runs the very same single-chat generation as a normal reply
 * ({@link RoleplayService#generateSingleReplyHeadless}), only with a headless sink and the continuation task.
 * Two implementations would drift the moment either prompt or gate changes.
 *
 * Stops: the player's stop request, a new player message, the turn ceiling, the wall-clock ceiling, or a beat
 * that produced nothing. Every stop except the player's own message leaves one system note behind, so a
 * transcript shows where the performance ended instead of stopping mid-sentence without explanation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AutoPlayService {

    /** Conversation mode that carries one character next to the player. */
    private static final String MODE_SINGLE = "single";
    /** Role values written by this service. */
    private static final String ROLE_SYSTEM = "system";
    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";
    /** Message types written by this service. */
    private static final String TYPE_TEXT = "text";
    private static final String TYPE_SCENE = "scene";
    /** Scenario text ceiling, matching the composer limits of the page. */
    private static final int SCENARIO_MAX_CHARS = 2000;
    /** Slice used to keep the pause between beats interruptible. */
    private static final long SLEEP_SLICE_MS = 100L;

    private final ConversationPort conversationPort;
    private final RoleplayService roleplayService;
    private final ConversationLiveSseHub conversationLiveSseHub;
    private final MemoryPort memoryPort;

    /** Master switch; off means the start endpoint refuses instead of silently doing nothing. */
    @Value("${holzyn.actor.roleplay.auto-play.enabled:true}")
    private boolean enabled;

    /** Pause between two beats, so the reader can follow and still reach the stop button. */
    @Value("${holzyn.actor.roleplay.auto-play.interval-ms:2000}")
    private long intervalMs = 2000L;

    /** Beats in one performance, as a hard cost ceiling. */
    @Value("${holzyn.actor.roleplay.auto-play.max-turns:12}")
    private int maxTurns = 12;

    /** Wall-clock ceiling in milliseconds, for a model that answers slowly. */
    @Value("${holzyn.actor.roleplay.auto-play.max-wall-ms:600000}")
    private long maxWallMs = 600_000L;

    /** Running performances, one per conversation; an entry exists exactly while a loop is alive. */
    private final Map<Long, Session> sessions = new ConcurrentHashMap<>();

    /** Beats run off the request thread: one beat is a full streamed AI call. */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** One performance: the stop flag plus the counters the status endpoint reports. */
    private static final class Session {

        /** Message id the performance started after, used to tell a new player message from old history. */
        private final long markTurnId;
        private final long startedAt = System.currentTimeMillis();
        private final AtomicBoolean stopped = new AtomicBoolean(false);
        private final AtomicInteger turns = new AtomicInteger();
        /** True when the stop came from the player taking the floor: no closing note, the message speaks for it. */
        private volatile boolean silentStop;

        Session(long markTurnId) {
            this.markTurnId = markTurnId;
        }
    }

    // ==================== Public entry points ====================

    // Starts a performance after writing the scenario, then hands the beats to a background loop.
    // Returns the status snapshot plus the scenario message id when there was a scenario to write.
    public Map<String, Object> start(Long conversationId, Long userId, String scenario) {
        if (!enabled) {
            throw new BizException(400, "自动演出已在配置中关闭");
        }
        ConversationView conv = requireOwned(conversationId, userId);
        if (!MODE_SINGLE.equals(conv.mode())) {
            throw new BizException(400, "自动演出只支持单聊会话");
        }
        Long characterId = firstCharacterOf(conversationId);
        if (characterId == null) {
            throw new BizException(400, "会话里还没有角色，无法开始自动演出");
        }
        // The mark is taken before the scenario row so that row (system) is never read as a player message
        long markTurnId = lastTurnIdOf(conversationId);
        Session session = new Session(markTurnId);
        if (sessions.putIfAbsent(conversationId, session) != null) {
            throw new BizException(409, "该会话正在自动演出中");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            Long scenarioMessageId = writeScenario(conversationId, scenario);
            if (scenarioMessageId != null) {
                out.put("scenarioMessageId", scenarioMessageId);
            }
            executor.execute(() -> runLoop(conversationId, userId, characterId, session));
        } catch (RuntimeException e) {
            // Nothing was started: drop the registration so the next attempt is not blocked by a dead session
            sessions.remove(conversationId);
            throw e;
        }
        out.putAll(statusOf(conversationId, session));
        return out;
    }

    // Stops a performance and leaves the closing note, which is what the page button does.
    public Map<String, Object> stop(Long conversationId, Long userId) {
        return stop(conversationId, userId, false);
    }

    // Stops a performance. A silent stop means the player is taking the floor: their message ends the
    // performance, so no closing note is written under it.
    public Map<String, Object> stop(Long conversationId, Long userId, boolean silent) {
        requireOwned(conversationId, userId);
        Session session = sessions.get(conversationId);
        if (session == null) {
            return idleStatus();
        }
        session.silentStop = silent;
        session.stopped.set(true);
        Map<String, Object> out = statusOf(conversationId, session);
        out.put("stopping", true);
        return out;
    }

    // Reads the current performance state, so a reloaded page can resume watching; running=false is idle.
    public Map<String, Object> status(Long conversationId, Long userId) {
        requireOwned(conversationId, userId);
        Session session = sessions.get(conversationId);
        return session == null ? idleStatus() : statusOf(conversationId, session);
    }

    // ==================== Loop ====================

    // Drives beats until one of the stop conditions applies, then settles with a closing note.
    private void runLoop(Long conversationId, Long userId, Long characterId, Session session) {
        String closing = null;
        try {
            int turn = 0;
            while (true) {
                if (session.stopped.get()) {
                    closing = stopNote(session);
                    break;
                }
                if (turn >= maxTurns) {
                    closing = "（自动演出到达本次上限，先演到这里）";
                    break;
                }
                if (System.currentTimeMillis() - session.startedAt >= maxWallMs) {
                    closing = "（自动演出到达时长上限，先演到这里）";
                    break;
                }
                ConversationView fresh = conversationPort.conversationOf(conversationId);
                if (fresh == null) {
                    // Deleted while playing: nothing left to write into
                    break;
                }
                if (playerSpokeAfter(conversationId, session.markTurnId)) {
                    // The player took the floor: stop silently instead of narrating over their message
                    break;
                }
                turn++;
                session.turns.set(turn);
                long turnId = conversationPort.beginTurn(new ConversationTurnDraft(
                        conversationId, characterId, ROLE_ASSISTANT, TYPE_TEXT, ""));
                boolean advanced = roleplayService.generateSingleReplyHeadless(
                        fresh, turnId, characterId, userId, session.stopped);
                if (!advanced) {
                    closing = session.stopped.get()
                            ? stopNote(session)
                            : "（角色没有继续往下演，自动演出结束）";
                    break;
                }
                if (!pauseBetweenBeats(session)) {
                    closing = stopNote(session);
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("[自动演出] 演出中断：会话={} : {}", conversationId, e.getMessage());
            closing = "（自动演出中断，可再次开始）";
        } finally {
            sessions.remove(conversationId);
            settle(conversationId, userId, session.turns.get(), closing);
        }
    }

    // Closing note for a stop, or null when the player's own message ended the performance.
    private static String stopNote(Session session) {
        return session.silentStop ? null : "（你停止了自动演出）";
    }

    // Pauses before the next beat and wakes early when the player stops; false means do not continue.
    private boolean pauseBetweenBeats(Session session) {
        long remaining = intervalMs;
        while (remaining > 0) {
            if (session.stopped.get()) {
                return false;
            }
            long slice = Math.min(remaining, SLEEP_SLICE_MS);
            try {
                Thread.sleep(slice);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            remaining -= slice;
        }
        return !session.stopped.get();
    }

    // Only a trailing user row counts: the loop writes assistant rows, so its own beats can never trigger this.
    private boolean playerSpokeAfter(Long conversationId, long markTurnId) {
        ConversationTurnView last = conversationPort.lastTurnOf(conversationId);
        return last != null && last.id() != null && last.id() > markTurnId && ROLE_USER.equals(last.role());
    }

    // Closes the performance: one system note when the stop deserves an explanation, one memory extraction.
    // Memory is extracted here rather than per beat, because twelve extractions for one performance cost more
    // than the performance itself and only produce overlap.
    private void settle(Long conversationId, Long userId, int turns, String closing) {
        if (closing != null) {
            try {
                ConversationTurnView note = conversationPort.appendTurn(new ConversationTurnDraft(
                        conversationId, null, ROLE_SYSTEM, TYPE_TEXT, closing));
                broadcastSystem(conversationId, note, closing);
            } catch (Exception e) {
                log.debug("[自动演出] 收尾注释写入失败（忽略）: conv={} : {}", conversationId, e.getMessage());
            }
        }
        try {
            memoryPort.extractAfterRound(conversationId, userId);
        } catch (Exception e) {
            log.debug("[自动演出] 收尾记忆抽取失败（忽略）: conv={} : {}", conversationId, e.getMessage());
        }
        log.info("[自动演出] 结束：会话={} 轮次={} 收尾={}", conversationId, turns, closing);
    }

    // ==================== Helpers ====================

    // Writes the scenario as its own message type; returns null when no scenario was given.
    // It is not a world event: a world event goes to the event bus, other conversations at the place, and the
    // planning replan. A scenario belongs to this one conversation, and the AI reads it through 【Scene】.
    private Long writeScenario(Long conversationId, String scenario) {
        if (scenario == null || scenario.isBlank()) {
            return null;
        }
        String text = scenario.trim();
        if (text.length() > SCENARIO_MAX_CHARS) {
            text = text.substring(0, SCENARIO_MAX_CHARS);
        }
        ConversationTurnView row = conversationPort.appendTurn(new ConversationTurnDraft(
                conversationId, null, ROLE_SYSTEM, TYPE_SCENE, text));
        return row == null ? null : row.id();
    }

    /** First active member id, which is the character speaking every beat of a single chat. */
    private Long firstCharacterOf(Long conversationId) {
        List<ConversationMemberView> members = conversationPort.activeMembersOf(conversationId);
        if (members == null) {
            return null;
        }
        for (ConversationMemberView m : members) {
            if (m != null && m.characterId() != null) {
                return m.characterId();
            }
        }
        return null;
    }

    /** Last message id, 0 when the conversation is empty. */
    private long lastTurnIdOf(Long conversationId) {
        ConversationTurnView last = conversationPort.lastTurnOf(conversationId);
        return last == null || last.id() == null ? 0L : last.id();
    }

    /** Push the closing note to viewers so the page shows it without a reload. */
    private void broadcastSystem(Long conversationId, ConversationTurnView note, String content) {
        try {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("messageId", note == null ? null : note.id());
            frame.put("role", ROLE_SYSTEM);
            frame.put("type", TYPE_TEXT);
            frame.put("content", content);
            conversationLiveSseHub.broadcast(conversationId, frame);
        } catch (Exception e) {
            log.debug("[自动演出] 收尾注释广播失败（忽略）: conv={} : {}", conversationId, e.getMessage());
        }
    }

    /** Status snapshot of one running performance. */
    private Map<String, Object> statusOf(Long conversationId, Session session) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("running", true);
        out.put("conversationId", conversationId);
        out.put("turns", session.turns.get());
        out.put("maxTurns", maxTurns);
        out.put("elapsedMs", System.currentTimeMillis() - session.startedAt);
        out.put("maxWallMs", maxWallMs);
        out.put("intervalMs", intervalMs);
        return out;
    }

    /** Status snapshot for a conversation with no performance. */
    private Map<String, Object> idleStatus() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("running", false);
        out.put("turns", 0);
        out.put("maxTurns", maxTurns);
        out.put("intervalMs", intervalMs);
        return out;
    }

    /** Ownership lookup; missing and foreign conversations are the same 404, as everywhere else. */
    private ConversationView requireOwned(Long conversationId, Long userId) {
        if (conversationId == null || userId == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        ConversationView conv = conversationPort.conversationOfOwned(conversationId, userId);
        if (conv == null) {
            throw new BizException(404, "会话不存在或无权访问");
        }
        return conv;
    }
}
