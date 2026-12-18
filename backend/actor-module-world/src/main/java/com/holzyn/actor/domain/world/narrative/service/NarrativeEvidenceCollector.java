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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Watches the event stream and records what actually happened to each planned beat.
 *
 * <p>This is the half that keeps the director honest: a beat is only a plan until something in
 * the world touches it. Evidence arrives either through the beat payload (the event says which
 * thread it belongs to) or through the payoff keywords, and a keyword hit is what closes the
 * line - not the model's claim that the day went well.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeEvidenceCollector implements WorldEventListener {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Upper bound on evidence ids kept per beat; the story prompt never needs more. */
    private static final int MAX_EVIDENCE = 20;

    private final NarrativeProperties properties;
    private final NarrativeBeatRepository beatRepository;
    private final NarrativeThreadService threadService;
    private final NarrativeBeatInjector injector;
    private final WorldEventPublishPort worldEventPublishPort;
    private final WorldEventQueryPort worldEventQueryPort;

    /**
     * Registers as a bus subscriber so evidence is collected as events happen.
     */
    @PostConstruct
    void register() {
        worldEventPublishPort.subscribe(this);
        log.info("[叙事] 已注册世界事件订阅者（节拍证据回填）");
    }

    /**
     * One event arrived: try to match it against the beats of its day.
     *
     * @param event event snapshot
     */
    @Override
    public void onEvent(WorldEventView event) {
        if (!properties.isEnabled() || event == null || event.projectId() == null) {
            return;
        }
        if (isDirectorEvent(event)) {
            // The beat event is the plan, not evidence for it.
            return;
        }
        long day = dayOf(event);
        if (day < 0) {
            return;
        }
        try {
            matchDay(event.projectId(), day, event);
        } catch (Exception e) {
            log.warn("[叙事] 证据匹配失败（隔离）: project={} event={} : {}",
                    event.projectId(), event.id(), e.getMessage());
        }
    }

    /**
     * Re-scans one day at its boundary, in case an event arrived before its beat was injected.
     *
     * @param projectId project id
     * @param day the day that just ended
     */
    public void settle(long projectId, long day) {
        if (!properties.isEnabled()) {
            return;
        }
        List<NarrativeBeat> beats = beatRepository.findByProjectIdAndGameDayOrderByIdAsc(projectId, day);
        if (beats.isEmpty()) {
            return;
        }
        List<WorldEventView> events;
        try {
            events = worldEventQueryPort.query(projectId, WorldEventQuery.window(day * 24L, day * 24L + 23L, 60));
        } catch (Exception e) {
            return;
        }
        for (WorldEventView event : events) {
            if (event == null || isDirectorEvent(event)) {
                continue;
            }
            matchDay(projectId, day, event);
        }
        log.info("[叙事] 当日证据结算: project={} day={} 事件={} 节拍={}", projectId, day, events.size(), beats.size());
    }

    /**
     * Whether the event was written by the director itself.
     *
     * <p>The kind alone is not enough: an unknown kind is normalised to a generic one on the way
     * through the bus, so the source and the payload are what identify a beat's own event.</p>
     *
     * @param event event snapshot
     * @return true for events the director published
     */
    static boolean isDirectorEvent(WorldEventView event) {
        return event != null
                && ("director".equals(event.source()) || "narrative".equals(event.kind())
                || "narrative_climax".equals(event.kind()));
    }

    /**
     * Matches one event against the injected beats of that day.
     */
    private void matchDay(long projectId, long day, WorldEventView event) {
        List<NarrativeBeat> beats = beatRepository.findByProjectIdAndGameDayAndStatusIn(projectId, day,
                List.of(NarrativeBeat.STATUS_PLANNED, NarrativeBeat.STATUS_INJECTED, NarrativeBeat.STATUS_LANDED));
        if (beats.isEmpty()) {
            return;
        }
        Long payloadThreadId = threadIdOf(event.payloadJson());
        String text = (event.title() == null ? "" : event.title())
                + (event.content() == null ? "" : event.content());
        for (NarrativeBeat beat : beats) {
            if (beat.getEventId() != null && beat.getEventId().equals(event.id())) {
                continue;
            }
            boolean byThread = payloadThreadId != null && payloadThreadId.equals(beat.getThreadId());
            List<String> keywords = keywordsOf(beat.getPayoffCondition());
            int hits = matches(text, keywords);
            boolean byKeyword = hits > 0;
            if (!byThread && !byKeyword) {
                continue;
            }
            recordEvidence(projectId, day, beat, event);
            // Closing on the first generic word is what turned a five-day line into a one-day errand:
            // an ordinary event mentioning 分水 paid off a plot about a water war within seconds. A
            // payoff now has to land after the beat was injected, and it must either hit two distinct
            // keywords or use a single decisive one (the model writes those only when the ending is
            // meant to be sharp).
            if (byKeyword && landedAfterBeat(beat, event) && (keywords.size() < 2 || hits >= 2)) {
                payoff(projectId, day, beat, event);
            }
        }
    }

    /**
     * Appends the event to the beat's evidence list and refreshes the thread's last evidence day.
     */
    private void recordEvidence(long projectId, long day, NarrativeBeat beat, WorldEventView event) {
        List<Long> ids = parseIds(beat.getEvidenceEventIds());
        if (event.id() != null && ids.contains(event.id())) {
            return;
        }
        if (event.id() != null && ids.size() < MAX_EVIDENCE) {
            ids.add(event.id());
            beat.setEvidenceEventIds(joinIds(ids));
        }
        beat.setStatus(NarrativeBeat.STATUS_LANDED);
        beatRepository.save(beat);
        threadService.recordEvidence(beat.getThreadId(), day);
        if (NarrativeBeat.TYPE_TURN.equals(beat.getBeatType())) {
            threadService.markTurning(beat.getThreadId(), day);
        }
        log.info("[叙事] 证据回填: project={} day={} 线={} 节拍={} 事件={}",
                projectId, day, beat.getThreadId(), beat.getId(), event.id());
    }

    /**
     * Closes the line and publishes the climax event that marks the payoff in the timeline.
     */
    private void payoff(long projectId, long day, NarrativeBeat beat, WorldEventView event) {
        boolean closed = threadService.close(beat.getThreadId(), day);
        if (!closed) {
            return;
        }
        NarrativeThread thread = threadService.thread(projectId, beat.getThreadId());
        String title = thread == null ? "线索有了结果" : "「" + thread.getTitle() + "」有了结果";
        try {
            worldEventPublishPort.publish(null, projectId, new WorldEventCommand(
                    "narrative_climax", "director", "global", abbreviate(title, 40),
                    abbreviate(climaxBody(thread, beat, event), 200), 5,
                    day * 24L + 23L, "narrative_climax:" + projectId + ":" + day + ":" + beat.getThreadId(),
                    null, null, null, null, event.locationId(), event.locationName(), null, beat.getEventId(), null));
        } catch (Exception e) {
            log.warn("[叙事] 收束事件发布失败（隔离）: project={} : {}", projectId, e.getMessage());
        }
        if (thread != null) {
            injector.closeGoal(projectId, thread, beat, day);
        }
        log.info("[叙事] 线收束（证据命中收束条件）: project={} day={} 线={} 证据={}",
                projectId, day, beat.getThreadId(), event.id());
    }

    /**
     * Copy of the climax event shown in the timeline.
     *
     * <p>The event that satisfies the payoff condition is frequently bookkeeping - a relation delta
     * printed as "好感 17→27（累计 Δ10，5 次往来），信任 0→3" - and using its content as the climax
     * put a ledger row where the story's ending belongs. When the trigger is bookkeeping the line's
     * own turn is the ending; otherwise the event speaks for itself.</p>
     *
     * @param thread the line that just closed (may be null)
     * @param beat the beat that carried the payoff condition (may be null)
     * @param event the event that matched it
     * @return one or two sentences for the timeline
     */
    private static String climaxBody(NarrativeThread thread, NarrativeBeat beat, WorldEventView event) {
        if (event != null && !looksLikeLedger(event) && event.content() != null && !event.content().isBlank()) {
            return event.content();
        }
        String line = thread == null || thread.getTitle() == null ? "这桩事" : "「" + thread.getTitle() + "」";
        String turn = beat == null || beat.getTurnHint() == null ? "" : beat.getTurnHint().trim();
        if (turn.isEmpty()) {
            String intent = beat == null || beat.getIntent() == null ? "" : beat.getIntent().trim();
            return intent.isEmpty() ? line + "有了结果。" : line + "走到这一步：" + intent;
        }
        return line + "走到这一步：" + turn;
    }

    /** True when the event is a state accounting row rather than a scene. */
    private static boolean looksLikeLedger(WorldEventView event) {
        if (event == null) {
            return false;
        }
        if ("relation".equals(event.kind())) {
            return true;
        }
        String text = event.content() == null ? "" : event.content();
        return text.contains("好感") && text.contains("信任");
    }

    /** Game day of an event; -1 when the event carries no usable time. */
    private static long dayOf(WorldEventView event) {
        if (event.gameHour() == null) {
            return -1L;
        }
        return Math.floorDiv(event.gameHour(), 24L);
    }

    /** Reads {@code threadId} out of the beat payload. */
    static Long threadIdOf(String payloadJson) {
        if (payloadJson == null || payloadJson.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(payloadJson);
            JsonNode threadId = node.path("threadId");
            return threadId.isNumber() ? threadId.asLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Splits the payoff condition into keywords. */
    static List<String> keywordsOf(String payoffCondition) {
        if (payoffCondition == null || payoffCondition.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : payoffCondition.split("[,，、;；|]")) {
            String keyword = part.trim();
            if (keyword.length() >= 2) {
                out.add(keyword);
            }
        }
        return out;
    }

    /** True when the text contains at least one keyword. */
    static boolean containsAny(String text, List<String> keywords) {
        return matches(text, keywords) > 0;
    }

    /** Number of distinct keywords the text hits. */
    static int matches(String text, List<String> keywords) {
        if (text == null || text.isBlank() || keywords == null) {
            return 0;
        }
        int hits = 0;
        for (String keyword : keywords) {
            if (!keyword.isBlank() && text.contains(keyword)) {
                hits++;
            }
        }
        return hits;
    }

    /**
     * Whether the event was published after the beat's own event.
     *
     * <p>Event ids are identity columns, so a higher id means later. Evidence that predates the beat
     * was already on the record before the director chose this line, and cannot be its payoff.</p>
     */
    private static boolean landedAfterBeat(NarrativeBeat beat, WorldEventView event) {
        return beat != null && beat.getEventId() != null && event != null && event.id() != null
                && event.id() > beat.getEventId();
    }

    private static List<Long> parseIds(String csv) {
        List<Long> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        for (String part : csv.split(",")) {
            try {
                out.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
                // Malformed ids are dropped rather than blocking the whole beat.
            }
        }
        return out;
    }

    private static String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.toString();
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
