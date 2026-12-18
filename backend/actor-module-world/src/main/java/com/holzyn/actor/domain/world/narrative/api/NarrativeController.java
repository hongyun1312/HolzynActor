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

package com.holzyn.actor.domain.world.narrative.api;

import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeHealthRow;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.service.NarrativeDirector;
import com.holzyn.actor.domain.world.narrative.service.NarrativeHealthService;
import com.holzyn.actor.domain.world.narrative.service.NarrativeThreadService;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeBeatVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeHealthVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeHookVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeStoryVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeThreadBriefVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeThreadVO;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeTodayVO;
import com.holzyn.actor.domain.world.service.WorldMemoryService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Narrative read surface: today's story, the lines, and the daily metrics.
 *
 * <p>Everything here is a view over data the director already wrote. The only write endpoint is
 * the manual advance, and it stays off unless explicitly enabled for development.</p>
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/narrative")
@RequiredArgsConstructor
public class NarrativeController {

    /** Upper bound for the thread list; the timeline grouping never needs more. */
    private static final int MAX_THREADS = 30;

    private final NarrativeThreadService threadService;
    private final NarrativeHealthService healthService;
    private final NarrativeDirector director;
    private final WorldMemoryService worldMemoryService;
    private final NarrativeProperties properties;
    private final SimClock simClock;
    private final ProjectPort projectPort;
    private final IdentityPort identityPort;

    /**
     * Today's story card: the current day, the story of the day that just ended, and the hooks.
     *
     * @param projectId project id
     * @return today view
     */
    @GetMapping("/today")
    public R<NarrativeTodayVO> today(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        Long day = currentDay(projectId);
        NarrativeStoryVO story = worldMemoryService.latestNarrativeStory(projectId);
        String source = story == null ? "none" : healthService.storySource(projectId, story.gameDay());
        List<NarrativeHookVO> hooks = new ArrayList<>();
        List<NarrativeThreadBriefVO> threads = new ArrayList<>();
        for (NarrativeThread thread : threadService.liveThreads(projectId)) {
            if (hooks.size() < Math.max(1, properties.getHookLimit())) {
                hooks.add(new NarrativeHookVO(thread.getId(), threadService.displayTitle(thread), thread.getStatus(),
                        thread.getTargetDay()));
            }
            threads.add(brief(thread));
            if (threads.size() >= MAX_THREADS) {
                break;
            }
        }
        return R.ok(new NarrativeTodayVO(day, story == null ? null : story.gameDay(),
                story == null ? "" : story.content(), source,
                hooks, threads));
    }

    /**
     * Threads of the project, optionally filtered by status, with their beats.
     *
     * @param projectId project id
     * @param status status filter (optional)
     * @return threads
     */
    @GetMapping("/threads")
    public R<List<NarrativeThreadVO>> threads(@PathVariable("projectId") Long projectId,
                                              @RequestParam(value = "status", required = false) String status) {
        requireProject(projectId);
        List<NarrativeThreadVO> out = new ArrayList<>();
        for (NarrativeThread thread : threadService.threads(projectId, status)) {
            if (out.size() >= MAX_THREADS) {
                break;
            }
            out.add(full(projectId, thread));
        }
        return R.ok(out);
    }

    /**
     * Daily metrics of a day range (defaults to the latest ten rows).
     *
     * @param projectId project id
     * @param fromDay first day (optional)
     * @param toDay last day (optional)
     * @return metrics rows, oldest first
     */
    @GetMapping("/health")
    public R<List<NarrativeHealthVO>> health(@PathVariable("projectId") Long projectId,
                                             @RequestParam(value = "fromDay", required = false) Long fromDay,
                                             @RequestParam(value = "toDay", required = false) Long toDay) {
        requireProject(projectId);
        List<NarrativeHealthVO> out = new ArrayList<>();
        for (NarrativeHealthRow row : healthService.range(projectId, fromDay, toDay)) {
            out.add(new NarrativeHealthVO(row.getGameDay(), row.getThreads(), row.getBeats(),
                    row.getClosedThreads(), row.getGoalsClosed(), row.getHooks(),
                    row.getRelationShare(), row.getTemplateShare(), row.getCausalityRate(),
                    row.getStorySource()));
        }
        return R.ok(out);
    }

    /**
     * Runs one day-boundary orchestration by hand (development and tests only).
     *
     * @param projectId project id
     * @return day, thread id and beat id of the run
     */
    @PostMapping("/advance")
    public R<Map<String, Object>> advance(@PathVariable("projectId") Long projectId) {
        requireProject(projectId);
        if (!properties.isDevAdvanceEnabled()) {
            throw new BizException(404, "叙事手动推进未开启");
        }
        Long day = currentDay(projectId);
        if (day == null) {
            throw new BizException(409, "世界时钟不可用");
        }
        NarrativeBeat beat = director.prepareDay(identityPort.currentUserId(), projectId, day, day * 24L);
        director.finishDay(identityPort.currentUserId(), projectId, day);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("day", day);
        body.put("threadId", beat == null ? null : beat.getThreadId());
        body.put("beatId", beat == null ? null : beat.getId());
        return R.ok(body);
    }

    /** Current game day, null when the world clock cannot answer. */
    private Long currentDay(Long projectId) {
        try {
            return Math.floorDiv(simClock.gameHour(projectId), 24L);
        } catch (Exception e) {
            return null;
        }
    }

    private NarrativeThreadBriefVO brief(NarrativeThread thread) {
        return new NarrativeThreadBriefVO(thread.getId(), threadService.displayTitle(thread), thread.getStatus(),
                thread.getOrigin(), thread.getTargetDay(),
                thread.getMainFlag() != null && thread.getMainFlag() != 0);
    }

    private NarrativeThreadVO full(Long projectId, NarrativeThread thread) {
        List<NarrativeBeatVO> beats = new ArrayList<>();
        for (NarrativeBeat beat : threadService.beatsOf(projectId, thread.getId())) {
            beats.add(new NarrativeBeatVO(beat.getId(), beat.getGameDay(), beat.getBeatType(),
                    beat.getIntent(), beat.getObstacle(), beat.getTurnHint(), beat.getPayoffCondition(),
                    beat.getStatus(), beat.getEventId(), parseIds(beat.getEvidenceEventIds())));
        }
        return new NarrativeThreadVO(thread.getId(), threadService.displayTitle(thread), thread.getPremise(),
                thread.getStakes(),
                thread.getStatus(), thread.getOrigin(), thread.getStartDay(), thread.getTargetDay(),
                thread.getMainFlag() != null && thread.getMainFlag() != 0, thread.getSalience(), beats);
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
                // Malformed evidence ids are dropped; the beat itself stays valid.
            }
        }
        return out;
    }

    /**
     * Verifies the project belongs to the current user.
     *
     * @param projectId project id
     */
    private void requireProject(Long projectId) {
        if (projectId == null || !projectPort.existsForUser(projectId, identityPort.currentUserId())) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }
}
