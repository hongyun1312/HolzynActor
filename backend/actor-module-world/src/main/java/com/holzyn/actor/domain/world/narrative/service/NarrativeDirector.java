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
import com.holzyn.actor.domain.world.narrative.model.NarrativeBeatPlan;
import com.holzyn.actor.domain.world.narrative.model.NarrativeBeatPlanParse;
import com.holzyn.actor.domain.world.narrative.model.ScoredCandidate;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.util.PromptPhrases;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The director: once per game day it picks a line, plans one beat, and writes the day's story.
 *
 * <p>Two model calls at most, both outside any transaction (AI latency must never hold a row
 * lock). Everything else - selection, injection, evidence, metrics - is deterministic. The
 * day boundary is split into {@link #prepareDay} and {@link #finishDay} so the engine can keep
 * the beat event ahead of its own background event and still publish the story afterwards.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeDirector {

    /** Scene code of the beat plan call (trace and usage accounting). */
    public static final String SCENE_BEAT_PLAN = PromptCatalog.CODE_NARRATIVE_BEAT_PLAN;
    /** Scene code of the day story call. */
    public static final String SCENE_DAY_RENDER = PromptCatalog.CODE_NARRATIVE_DAY_RENDER;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final NarrativeProperties properties;
    private final NarrativeThreadService threadService;
    private final NarrativeBeatInjector injector;
    private final NarrativeEvidenceCollector evidenceCollector;
    private final NarrativeRenderer renderer;
    private final NarrativeHealthService healthService;
    private final NarrativeBeatRepository beatRepository;
    private final WorldEventQueryPort worldEventQueryPort;
    private final CharacterQueryPort characterQueryPort;
    private final PromptCatalog promptCatalog;
    private final AiGateway aiGateway;
    private final UsageMeter usageMeter;
    private final TraceContextPort traceContextPort;

    /**
     * Stable world prefix (setting plus current world dynamics). Optional: without it the
     * prompts still work, they just lose the cache-friendly head and the world flavour.
     */
    private AgentContextPort agentContextPort;

    /** Intensity gate: the programmatic tier must not spend a single call. */
    private AiIntensityPort aiIntensityPort;

    /**
     * Injects the world context provider when present.
     *
     * @param agentContextPort context provider
     */
    @Autowired(required = false)
    public void setAgentContextPort(AgentContextPort agentContextPort) {
        this.agentContextPort = agentContextPort;
    }

    /**
     * Injects the intensity gate when present.
     *
     * @param aiIntensityPort intensity gate
     */
    @Autowired(required = false)
    public void setAiIntensityPort(AiIntensityPort aiIntensityPort) {
        this.aiIntensityPort = aiIntensityPort;
    }

    /**
     * First half of the day boundary: settle the ending day, pick today's line, plan and inject.
     *
     * @param userId owner user id (may be null)
     * @param projectId project id
     * @param day the day that just started
     * @param hour the boundary game hour (day * 24)
     * @return the injected beat, or null when the layer is disabled or selection failed
     */
    public NarrativeBeat prepareDay(Long userId, long projectId, long day, long hour) {
        if (!properties.isEnabled()) {
            return null;
        }
        try {
            evidenceCollector.settle(projectId, day - 1);
        } catch (Exception e) {
            log.warn("[叙事] 证据结算失败（隔离继续）: project={} day={} : {}", projectId, day - 1, e.getMessage());
        }
        try {
            threadService.settle(projectId, day - 1);
        } catch (Exception e) {
            log.warn("[叙事] 线状态结算失败（隔离继续）: project={} day={} : {}", projectId, day - 1, e.getMessage());
        }
        NarrativeThread thread;
        NarrativeThreadService.Selection selection;
        try {
            selection = threadService.selectOrCreate(projectId, day);
            thread = selection.thread();
        } catch (Exception e) {
            log.warn("[叙事] 选线失败（本日无主线）: project={} day={} : {}", projectId, day, e.getMessage());
            return null;
        }
        if (thread.getTargetDay() != null && day > thread.getTargetDay()) {
            injector.blockGoal(projectId, thread, day);
        }
        // The engine may fire the boundary task more than once for the same day (retry after a
        // restart, an explicit advance), and (project, day, thread) is unique: reuse the beat.
        NarrativeBeat existing = beatRepository
                .findFirstByProjectIdAndGameDayAndThreadId(projectId, day, thread.getId())
                .orElse(null);
        if (existing != null) {
            NarrativeBeat repaired = repairEventId(userId, projectId, thread, existing, hour);
            log.info("[叙事] 当日节拍已存在（幂等命中）: project={} day={} 线={} 节拍={} 事件={}",
                    projectId, day, thread.getTitle(), existing.getId(), repaired.getEventId());
            return repaired;
        }
        NarrativeBeat beat;
        try {
            beat = planBeat(userId, projectId, thread, day, hour, selection.ranked());
        } catch (Exception e) {
            log.warn("[叙事] 节拍计划失败（降级模板）: project={} day={} : {}", projectId, day, e.getMessage());
            beat = templateBeat(thread, projectId, day, hour);
        }
        beat.setStatus(NarrativeBeat.STATUS_PLANNED);
        beat = beatRepository.save(beat);
        try {
            NarrativeBeatInjector.Injection injection = injector.inject(userId, projectId, thread, beat, day, hour);
            // Reload before writing back: publishing the beat event reaches the evidence collector
            // synchronously, and a save with the stale version would fail the whole day boundary.
            NarrativeBeat latest = beatRepository.findById(beat.getId()).orElse(beat);
            latest.setEventId(injection.eventId());
            latest.setStatus(injection.published() ? NarrativeBeat.STATUS_INJECTED : NarrativeBeat.STATUS_FAILED);
            return beatRepository.save(latest);
        } catch (Exception e) {
            NarrativeBeat latest = beatRepository.findById(beat.getId()).orElse(beat);
            latest.setStatus(NarrativeBeat.STATUS_FAILED);
            log.warn("[叙事] 节拍注入失败（世界继续）: project={} beat={} : {}", projectId, beat.getId(), e.getMessage());
            return beatRepository.save(latest);
        }
    }

    /**
     * Recovers the event id of a beat whose write-back was lost (the publish succeeded, the save
     * did not). Publishing is idempotent on (project, source key), so this finds the event that
     * already exists and never adds a second one.
     *
     * @param userId owner user id (may be null)
     * @param projectId project id
     * @param thread the line the beat belongs to
     * @param existing the beat already stored for this day
     * @param hour the boundary game hour
     * @return the beat with its event id set, or the untouched beat when nothing could be recovered
     */
    private NarrativeBeat repairEventId(Long userId, long projectId, NarrativeThread thread,
                                        NarrativeBeat existing, long hour) {
        if (existing.getEventId() != null) {
            return existing;
        }
        try {
            WorldEventView event = injector.publish(userId, projectId, thread, existing, hour);
            if (event == null || event.id() == null) {
                return existing;
            }
            NarrativeBeat latest = beatRepository.findById(existing.getId()).orElse(existing);
            latest.setEventId(event.id());
            if (NarrativeBeat.STATUS_PLANNED.equals(latest.getStatus())) {
                latest.setStatus(NarrativeBeat.STATUS_INJECTED);
            }
            log.info("[叙事] 节拍事件补写完成: project={} beat={} 事件={}", projectId, latest.getId(), event.id());
            return beatRepository.save(latest);
        } catch (Exception e) {
            log.warn("[叙事] 节拍事件补写失败（世界继续）: project={} beat={} : {}",
                    projectId, existing.getId(), e.getMessage());
            return existing;
        }
    }

    /**
     * Second half of the day boundary: write yesterday's story and freeze yesterday's metrics.
     *
     * @param userId owner user id (may be null)
     * @param projectId project id
     * @param day the day that just started (yesterday is {@code day - 1})
     */    public void finishDay(Long userId, long projectId, long day) {
        if (!properties.isEnabled()) {
            return;
        }
        long endingDay = day - 1;
        String source = NarrativeHealthRowSource.NONE;
        try {
            source = renderDay(userId, projectId, endingDay);
        } catch (Exception e) {
            log.warn("[叙事] 今日故事生成失败（隔离继续）: project={} day={} : {}", projectId, endingDay, e.getMessage());
        }
        try {
            healthService.persist(projectId, endingDay, source);
        } catch (Exception e) {
            log.warn("[叙事] 指标落库失败（隔离继续）: project={} day={} : {}", projectId, endingDay, e.getMessage());
        }
    }

    /**
     * Plans the beat: model first, rule-based template on any failure.
     */
    private NarrativeBeat planBeat(Long userId, long projectId, NarrativeThread thread, long day, long hour,
                                   List<ScoredCandidate> ranked) {
        NarrativeBeatPlan plan = null;
        if (properties.isBeatAiEnabled() && aiAllowed(projectId)) {
            plan = callBeatPlan(userId, projectId, thread, day, hour, ranked);
        }
        if (plan == null) {
            plan = NarrativeBeatPlan.template(thread);
        }
        NarrativeBeat beat = new NarrativeBeat();
        beat.setProjectId(projectId);
        beat.setThreadId(thread.getId());
        beat.setGameDay(day);
        beat.setBeatType(plan.normalizedBeatType());
        beat.setIntent(trim(plan.intent(), 300));
        beat.setObstacle(trim(plan.obstacle(), 300));
        beat.setTurnHint(trim(plan.turnHint(), 300));
        beat.setStakes(trim(plan.stakes(), 300));
        beat.setTargetRefs(plan.targetRefs().isEmpty() ? null : String.join(",", plan.targetRefs()));
        beat.setSceneName(trim(plan.sceneName(), 80));
        beat.setPayoffCondition(trim(plan.payoffCondition(), 300));
        return beat;
    }

    /**
     * One model call for the beat plan.
     */
    private NarrativeBeatPlan callBeatPlan(Long userId, long projectId, NarrativeThread thread, long day, long hour,
                                           List<ScoredCandidate> ranked) {
        Map<String, Object> placeholders = new LinkedHashMap<>();
        placeholders.put("day_context", "第 " + (day + 1) + " 游戏日，游戏时刻 " + hour + ":00。");
        placeholders.put("candidates", formatCandidates(ranked));
        placeholders.put("thread_context", formatThread(projectId, thread, day));
        placeholders.put("cast", formatCast(projectId));
        placeholders.put("evidence", formatEvidence(projectId, day - 1, thread.getId(), properties.getEvidenceLimit()));
        long startMs = System.currentTimeMillis();
        String content;
        String traceId;
        try {
            AiChatResult result = traceContextPort.traceAiCall(SCENE_BEAT_PLAN, null, 1, () -> {
                String prompt = promptCatalog.render(userId, projectId,
                        PromptCatalog.CODE_NARRATIVE_BEAT_PLAN, PromptVars.fromMap(placeholders));
                String system = systemOf(userId, projectId, PromptCatalog.CODE_NARRATIVE_BEAT_PLAN);
                return aiGateway.chatCompletionJson(userId, projectId, null, new AiChatRequest(
                        null, List.of(new AiChatRequest.ChatMessage("system", system),
                        new AiChatRequest.ChatMessage("user", prefix(projectId, prompt))),
                        temperatureOf(SCENE_BEAT_PLAN), tokensOf(SCENE_BEAT_PLAN), true));
            });
            content = result.content();
            traceId = null;
            usageMeter.record(new AiUsageRecord(userId, projectId, null,
                    result.providerId(), result.model(), SCENE_BEAT_PLAN,
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(),
                    (int) (System.currentTimeMillis() - startMs)));
        } catch (Exception e) {
            log.warn("[叙事] 节拍计划 AI 调用失败: project={} day={} : {}", projectId, day, e.getMessage());
            return null;
        }
        NarrativeBeatPlan plan = NarrativeBeatPlanParse.parse(content);
        if (plan == null) {
            log.info("[叙事] 节拍计划输出不可用，降级模板: project={} day={} 原文={}", projectId, day, abbreviate(content, 80));
            return null;
        }
        log.info("[叙事] 节拍计划已生成: project={} day={} 线={} 类型={} trace={}",
                projectId, day, thread.getTitle(), plan.normalizedBeatType(), traceId);
        return plan;
    }

    /**
     * Writes the story of one day; returns the source that ended up in the chronicle.
     */
    private String renderDay(Long userId, long projectId, long day) {
        List<NarrativeBeat> beats = beatRepository.findByProjectIdAndGameDayOrderByIdAsc(projectId, day);
        if (beats.isEmpty()) {
            return NarrativeHealthRowSource.NONE;
        }
        NarrativeBeat beat = beats.get(beats.size() - 1);
        NarrativeThread thread = threadService.thread(projectId, beat.getThreadId());
        List<WorldEventView> evidence = dayEvidence(projectId, day, thread, beat, properties.getEvidenceLimit());
        String previous = renderer.previousStory(projectId);
        String story = null;
        String source = NarrativeHealthRowSource.TEMPLATE;
        if (properties.isRenderAiEnabled() && aiAllowed(projectId)) {
            story = callDayRender(userId, projectId, thread, beat, day, evidence, null);
            if (story != null && sameStory(story, previous)) {
                // A verbatim repeat is what the output guard fails the call on, so naming the
                // repeat is the only way to keep the model channel instead of losing the day.
                String second = callDayRender(userId, projectId, thread, beat, day, evidence,
                        "The previous day's story was repeated word for word. Write only what happened today.");
                story = second != null && !sameStory(second, previous) ? second : null;
            }
            if (story != null) {
                source = NarrativeHealthRowSource.AI;
            }
        }
        if (story == null) {
            story = renderer.templateStory(thread, beat, evidence);
        }
        if (story == null || story.isBlank()) {
            return NarrativeHealthRowSource.NONE;
        }
        story = limitNamedCast(projectId, thread, beat, story);
        renderer.persist(projectId, day, story);
        log.info("[叙事] 今日故事已写入: project={} day={} 来源={} 字数={}", projectId, day, source, story.length());
        return source;
    }

    private String limitNamedCast(long projectId, NarrativeThread thread, NarrativeBeat beat, String story) {
        try {
            String hints = (thread == null ? "" : nullToEmpty(thread.getTitle()) + " "
                    + nullToEmpty(thread.getPremise())) + " " + nullToEmpty(beat.getIntent());
            return NarrativeCastPolicy.limit(story, hints, characterQueryPort.profilesOfProject(projectId));
        } catch (Exception e) {
            log.debug("[叙事] 角色名单读取失败，跳过具名角色上限保护: project={} : {}", projectId, e.getMessage());
            return story;
        }
    }

    /**
     * One model call for the day story.
     *
     * @param avoidRepeat instruction appended to the day context when the previous answer was a
     *                    repeat (null on the first attempt)
     */
    private String callDayRender(Long userId, long projectId, NarrativeThread thread, NarrativeBeat beat,
                                 long day, List<WorldEventView> evidence, String avoidRepeat) {
        Map<String, Object> placeholders = new LinkedHashMap<>();
        String dayContext = "第 " + (day + 1) + " 游戏日。";
        if (avoidRepeat != null) {
            dayContext = dayContext + avoidRepeat;
        }
        String lineContext = threadContext(thread);
        String beatContext = "意图：" + nullToEmpty(beat.getIntent())
                + "；阻碍：" + nullToEmpty(beat.getObstacle())
                + "；转折：" + nullToEmpty(beat.getTurnHint())
                + "；代价：" + nullToEmpty(beat.getStakes());
        String evidenceText = formatEvidence(evidence);
        String facts = characterFacts(projectId,
                lineContext + "\n" + beatContext + "\n" + evidenceText);
        placeholders.put("day_context", dayContext);
        placeholders.put("thread_context", lineContext);
        placeholders.put("beat", beatContext);
        placeholders.put("evidence", evidenceText);
        placeholders.put("character_facts", facts.isBlank()
                ? "No named character has a confirmed gender in this input. Prefer names over guessed pronouns."
                : facts);
        long startMs = System.currentTimeMillis();
        try {
            AiChatResult result = traceContextPort.traceAiCall(SCENE_DAY_RENDER, null, 1, () -> {
                String prompt = promptCatalog.render(userId, projectId,
                        PromptCatalog.CODE_NARRATIVE_DAY_RENDER, PromptVars.fromMap(placeholders));
                String system = systemOf(userId, projectId, PromptCatalog.CODE_NARRATIVE_DAY_RENDER);
                return aiGateway.chatCompletionJson(userId, projectId, null, new AiChatRequest(
                        null, List.of(new AiChatRequest.ChatMessage("system", system),
                        new AiChatRequest.ChatMessage("user", prefix(projectId, prompt))),
                        temperatureOf(SCENE_DAY_RENDER), tokensOf(SCENE_DAY_RENDER), true));
            });
            usageMeter.record(new AiUsageRecord(userId, projectId, null,
                    result.providerId(), result.model(), SCENE_DAY_RENDER,
                    result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(),
                    (int) (System.currentTimeMillis() - startMs)));
            return parseStory(result.content());
        } catch (Exception e) {
            log.warn("[叙事] 今日故事 AI 调用失败（降级模板）: project={} day={} : {}", projectId, day, e.getMessage());
            return null;
        }
    }

    /**
     * Whether two stories are the same text once whitespace and punctuation are ignored.
     *
     * <p>A model repeating itself tends to move a comma, so a literal equality check would let
     * the repeat through and the output guard would fail the call instead of the story.</p>
     */
    static boolean sameStory(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return normalizeStory(a).equals(normalizeStory(b));
    }

    private static String normalizeStory(String text) {
        return text.replaceAll("[\\s\\p{Punct}，。；：！？、「」『』（）〈〉《》—…·]", "");
    }

    /** Extracts the {@code story} field; rejects text too short to be a day. */
    static String parseStory(String aiText) {
        if (aiText == null || aiText.isBlank()) {
            return null;
        }
        String json = com.holzyn.actor.shared.util.JsonUtil.extractJson(aiText);
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            String story = root.path("story").asText("");
            if (story.isBlank()) {
                return null;
            }
            String text = story.trim();
            return text.length() < 20 ? null : text;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Evidence for one day: events attached to the beat, falling back to related day events.
     */
    private List<WorldEventView> dayEvidence(long projectId, long day, NarrativeThread thread,
                                             NarrativeBeat beat, int limit) {
        List<WorldEventView> dayEvents = new ArrayList<>();
        try {
            dayEvents = worldEventQueryPort.query(projectId,
                    WorldEventQuery.window(day * 24L, day * 24L + 23L, 500));
        } catch (Exception e) {
            log.debug("[叙事] 当日事件读取失败: project={} day={}", projectId, day);
        }
        List<WorldEventView> candidates = dayEvents;
        if (beat != null) {
            java.util.Set<Long> attached = NarrativeEvidencePolicy.parseIds(beat.getEvidenceEventIds());
            if (!attached.isEmpty()) {
                candidates = new ArrayList<>();
                for (WorldEventView event : dayEvents) {
                    if (event != null && event.id() != null && attached.contains(event.id())) {
                        candidates.add(event);
                    }
                }
                if (candidates.isEmpty()) {
                    candidates = dayEvents;
                }
            }
        }
        return NarrativeEvidencePolicy.select(candidates, beat, thread, limit);
    }

    /** Formats the call's evidence section. */
    private String formatEvidence(long projectId, long day, Long threadId, int limit) {
        List<WorldEventView> events;
        try {
            events = worldEventQueryPort.query(projectId, WorldEventQuery.window(day * 24L, day * 24L + 23L, 30));
        } catch (Exception e) {
            return "（读取失败）";
        }
        return formatEvidence(events.stream()
                .filter(e -> e != null && !isAccounting(e))
                .limit(limit)
                .toList());
    }

    /** Formats evidence views into prompt lines. */
    private static String formatEvidence(List<WorldEventView> events) {
        if (events == null || events.isEmpty()) {
            return "（当日没有留下记录）";
        }
        StringBuilder sb = new StringBuilder();
        for (WorldEventView event : events) {
            sb.append("- ").append(abbreviate(nullToEmpty(event.title()), 60)).append("：")
                    .append(abbreviate(NarrativeEvidencePolicy.cleanEvidenceText(event), 110)).append("\n");
        }
        return sb.toString().trim();
    }

    private String characterFacts(long projectId, String sourceText) {
        try {
            return formatCharacterFacts(characterQueryPort.profilesOfProject(projectId), sourceText);
        } catch (Exception e) {
            log.debug("[叙事] 角色性别事实读取失败，降级为姓名优先: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    /**
     * Lists authoritative gender facts for named characters that occur in the story input.
     *
     * @param profiles project character profiles
     * @param sourceText thread, beat and evidence text for one day
     * @return one fact per named character, or an empty string when none can be confirmed
     */
    static String formatCharacterFacts(List<CharacterProfileView> profiles, String sourceText) {
        if (profiles == null || profiles.isEmpty() || sourceText == null || sourceText.isBlank()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (CharacterProfileView profile : profiles) {
            if (profile == null || profile.deceased() || profile.player() || profile.deleted()) {
                continue;
            }
            String name = nullToEmpty(profile.name()).trim();
            String gender = nullToEmpty(profile.gender()).trim();
            if (name.isEmpty() || gender.isEmpty() || !sourceText.contains(name)) {
                continue;
            }
            if (count++ >= 12) {
                break;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append("- ").append(name).append(": gender ").append(gender)
                    .append(". Keep pronouns and forms of address consistent with this gender;")
                    .append(" never switch them or infer gender from a role or name.");
        }
        return sb.toString();
    }

    /** Formats candidates for the prompt. */
    private static String formatCandidates(List<ScoredCandidate> ranked) {
        if (ranked == null || ranked.isEmpty()) {
            return "（没有候选项）";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (ScoredCandidate scored : ranked) {
            if (i++ >= 6) {
                break;
            }
            sb.append("- [").append(scored.candidate().origin()).append("] ")
                    .append(scored.candidate().title()).append("：")
                    .append(abbreviate(scored.candidate().premise(), 100))
                    .append("（得分 ").append(scored.score()).append("）\n");
        }
        return sb.toString().trim();
    }

    /** Formats the current line and its recent beats. */
    private String formatThread(long projectId, NarrativeThread thread, long day) {
        if (thread == null) {
            return "（今日新建一条线）";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(threadContext(thread)).append("\n");
        List<NarrativeBeat> beats = beatRepository.findByProjectIdAndThreadIdOrderByGameDayAscIdAsc(
                projectId, thread.getId());
        int from = Math.max(0, beats.size() - 3);
        for (int i = from; i < beats.size(); i++) {
            NarrativeBeat beat = beats.get(i);
            long diff = day - (beat.getGameDay() == null ? day : beat.getGameDay());
            String when = diff <= 0 ? "当日" : diff == 1 ? "前一日" : "前 " + diff + " 日";
            sb.append("- ").append(when).append("[").append(beat.getBeatType()).append("/")
                    .append(beat.getStatus()).append("] ");
            appendField(sb, "意图", beat.getIntent());
            appendField(sb, "阻碍", beat.getObstacle());
            appendField(sb, "转折", beat.getTurnHint());
            appendField(sb, "代价", beat.getStakes());
            appendField(sb, "收束", beat.getPayoffCondition());
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    String threadContext(NarrativeThread thread) {
        if (thread == null) {
            return "（无）";
        }
        String title = threadService.displayTitle(thread);
        String premise = NarrativeThreadService.cleanPremise(thread.getPremise(), title);
        if (premise.isEmpty() || premise.equals(title) || title.contains(premise)) {
            return title;
        }
        return title + "：" + premise;
    }

    private static void appendField(StringBuilder sb, String label, String value) {
        String text = trimToEmpty(value);
        if (!text.isEmpty()) {
            sb.append(label).append("：").append(abbreviate(text, 100)).append("；");
        }
    }

    private static String trimToEmpty(String text) {
        return text == null ? "" : text.trim();
    }

    /** Formats cast members: ref, name, occupation, home location. */
    private String formatCast(long projectId) {
        List<CharacterProfileView> profiles;
        try {
            profiles = characterQueryPort.profilesOfProject(projectId);
        } catch (Exception e) {
            return "（角色读取失败）";
        }
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (CharacterProfileView profile : profiles) {
            if (profile == null || profile.deceased() || profile.player() || profile.deleted()) {
                continue;
            }
            if (count++ >= 12) {
                break;
            }
            sb.append("- ").append(NpcRefs.of(profile.characterId())).append(" ")
                    .append(nullToEmpty(profile.name()));
            if (profile.occupation() != null && !profile.occupation().isBlank()) {
                sb.append("（").append(profile.occupation()).append("）");
            }
            if (profile.location() != null && !profile.location().isBlank()) {
                sb.append(" 常在").append(profile.location());
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    /** Prompt head: world setting plus current world dynamics (stable across the day). */
    private String prefix(long projectId, String prompt) {
        if (agentContextPort == null) {
            return prompt;
        }
        try {
            String head = agentContextPort.worldContextPrefix(projectId, null);
            return head == null || head.isBlank() ? prompt : head + "\n\n" + prompt;
        } catch (Exception e) {
            return prompt;
        }
    }

    /** System message of a scene, falling back to the JSON-only phrase. */
    private String systemOf(Long userId, long projectId, String code) {
        String system = promptCatalog.systemMessage(userId, projectId, code, null);
        return system == null || system.isBlank() ? PromptPhrases.JSON_ONLY : system;
    }

    /** Programmatic intensity forbids calls; a missing gate allows them. */
    private boolean aiAllowed(long projectId) {
        try {
            return aiIntensityPort == null || aiIntensityPort.allowsAi(projectId);
        } catch (Exception e) {
            return true;
        }
    }

    /** Temperature of the registered scene, with a local fallback for unit tests. */
    private double temperatureOf(String scene) {
        try {
            return promptCatalog == null ? 0.6d : promptCatalog.temperatureOf(scene);
        } catch (Exception e) {
            return 0.6d;
        }
    }

    /** Output budget of the registered scene, with a local fallback for unit tests. */
    private int tokensOf(String scene) {
        try {
            return promptCatalog == null ? 600 : promptCatalog.maxOutputTokensOf(scene);
        } catch (Exception e) {
            return 600;
        }
    }

    private static boolean isAccounting(WorldEventView event) {
        return "relation".equals(event.kind()) || "action".equals(event.kind()) || "crowd".equals(event.kind());
    }

    private static boolean isOwnBeatEvent(WorldEventView event) {
        return "narrative".equals(event.kind());
    }

    private NarrativeBeat templateBeat(NarrativeThread thread, long projectId, long day, long hour) {
        NarrativeBeatPlan plan = NarrativeBeatPlan.template(thread);
        NarrativeBeat beat = new NarrativeBeat();
        beat.setProjectId(projectId);
        beat.setThreadId(thread.getId());
        beat.setGameDay(day);
        beat.setBeatType(plan.normalizedBeatType());
        beat.setIntent(trim(plan.intent(), 300));
        beat.setObstacle(trim(plan.obstacle(), 300));
        beat.setStakes(trim(plan.stakes(), 300));
        beat.setPayoffCondition(trim(plan.payoffCondition(), 300));
        return beat;
    }

    private static String trim(String text, int max) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    /** Story source constants kept next to the director that decides them. */
    static final class NarrativeHealthRowSource {
        static final String AI = "ai";
        static final String TEMPLATE = "template";
        static final String NONE = "none";

        private NarrativeHealthRowSource() {
        }
    }
}
