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
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.model.NarrativeCandidate;
import com.holzyn.actor.domain.world.narrative.model.ScoredCandidate;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeThreadRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The line state machine: pick today's line, keep its status current, close it when it pays off.
 *
 * <p>No model calls live here. Selection is deterministic given the candidates, which is what
 * lets a test assert "these five things existed, therefore this line won".</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeThreadService {

    private static final Pattern TITLE_PREFIX = Pattern.compile(
            "^(?:(?:[-*·•—–]+|\\d+[.、)）]|[\\u2460-\\u2473]|\\([0-9一二三四五六七八九十百]+\\)"
                    + "|（[0-9一二三四五六七八九十百]+）|\\[[0-9一二三四五六七八九十百]+\\]"
                    + "|【[0-9一二三四五六七八九十百]+】|[一二三四五六七八九十]+[、.]"
                    + "|第[0-9一二三四五六七八九十百千]+[章节卷回部篇]|Chapter\\s+\\d+|Part\\s+\\d+)\\s*)+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SECTION_PREFIX = Pattern.compile(
            "^(?:时空地理|核心法则|世界设定|历史脉络|风土人情|力量体系|存在法则|信息流通)\\s*[:：]\\s*");
    private static final String FALLBACK_TITLE = "镇上的暗流";

    private final NarrativeThreadRepository threadRepository;
    private final NarrativeBeatRepository beatRepository;
    private final NarrativeCandidateSources candidateSources;
    private final NarrativeProperties properties;

    /**
     * Result of one selection round.
     *
     * @param thread the chosen line (always non-null)
     * @param ranked every candidate with its score, highest first
     * @param created true when the chosen line was created in this round
     */
    public record Selection(NarrativeThread thread, List<ScoredCandidate> ranked, boolean created) {
    }

    /**
     * Threads still eligible for selection.
     *
     * @param projectId project id
     * @return live threads
     */
    @Transactional(readOnly = true)
    public List<NarrativeThread> liveThreads(long projectId) {
        return threadRepository.findByProjectIdAndStatusInOrderBySalienceDesc(projectId, liveStatuses());
    }

    /**
     * Today's main line, if one was already selected.
     *
     * @param projectId project id
     * @return thread or null
     */
    @Transactional(readOnly = true)
    public NarrativeThread mainThread(long projectId) {
        return threadRepository
                .findFirstByProjectIdAndMainFlagAndStatusInOrderBySalienceDesc(projectId, 1, liveStatuses())
                .orElse(null);
    }

    /**
     * All threads of a project, newest first.
     *
     * @param projectId project id
     * @return threads
     */
    @Transactional(readOnly = true)
    public List<NarrativeThread> threads(long projectId) {
        return threadRepository.findByProjectIdOrderByStartDayDescIdDesc(projectId);
    }

    /**
     * Threads in one status, newest first.
     *
     * @param projectId project id
     * @param status status filter (blank = all)
     * @return threads
     */
    @Transactional(readOnly = true)
    public List<NarrativeThread> threads(long projectId, String status) {
        if (status == null || status.isBlank()) {
            return threads(projectId);
        }
        return threadRepository.findByProjectIdAndStatusOrderByStartDayDescIdDesc(projectId, status.trim());
    }

    /**
     * Threads whose target day has passed but which are still open (overdue hooks).
     *
     * @param projectId project id
     * @param day current day
     * @return threads
     */
    @Transactional(readOnly = true)
    public List<NarrativeThread> overdueThreads(long projectId, long day) {
        return threadRepository.findByProjectIdAndTargetDayLessThanEqualAndStatusIn(projectId, day, liveStatuses());
    }

    /**
     * Picks today's line: scores every candidate, keeps the best one as main.
     *
     * <p>Idempotent for a given day: if the project already has a main line selected today,
     * that same line is returned instead of creating a second one.</p>
     *
     * @param projectId project id
     * @param day game day being planned
     * @return selection (never null)
     */
    @Transactional
    public Selection selectOrCreate(long projectId, long day) {
        List<NarrativeThread> live = threadRepository.findByProjectIdAndStatusInOrderBySalienceDesc(
                projectId, liveStatuses());
        for (NarrativeThread thread : live) {
            if (thread.getMainFlag() != null && thread.getMainFlag() != 0
                    && thread.getStartDay() != null && thread.getStartDay() <= day
                    && hasBeatForDay(projectId, thread.getId(), day)) {
                // A beat was already planned today: keep the same line, do not re-plan.
                clearOtherMainThreads(projectId, thread.getId(), live);
                return new Selection(thread, List.of(), false);
            }
        }

        Set<Long> currentMainIds = new HashSet<>();
        for (NarrativeThread thread : live) {
            if (thread.getId() != null && thread.getMainFlag() != null && thread.getMainFlag() != 0
                    && thread.isLive()) {
                currentMainIds.add(thread.getId());
            }
        }
        List<NarrativeCandidate> candidates = candidateSources.gather(
                projectId, day, live, properties.getRecentEventDays());
        List<ScoredCandidate> ranked = withoutRecentTitles(projectId, day,
                score(candidates, day, currentMainIds));
        NarrativeThread chosen;
        if (ranked.isEmpty()) {
            chosen = fallbackThread(projectId, day);
        } else {
            ScoredCandidate best = ranked.get(0);
            NarrativeCandidate candidate = best.candidate();
            if (candidate.threadId() != null) {
                chosen = live.stream().filter(t -> candidate.threadId().equals(t.getId())).findFirst()
                        .orElseGet(() -> createFrom(projectId, day, candidate, best.score()));
            } else {
                chosen = createFrom(projectId, day, candidate, best.score());
            }
        }
        boolean created = chosen.getId() == null;

        clearOtherMainThreads(projectId, chosen.getId(), live);
        chosen.setMainFlag(1);
        if (chosen.getSalience() == null || chosen.getSalience() <= 0) {
            chosen.setSalience(ranked.isEmpty() ? 40.0d : ranked.get(0).score());
        }
        NarrativeThread saved = threadRepository.save(chosen);
        log.info("[叙事] 选线完成: project={} day={} 线={}({}) 候选={} 新建={} 打分={}",
                projectId, day, saved.getTitle(), saved.getId(), ranked.size(), created,
                ranked.isEmpty() ? List.of() : ranked.get(0).reason());
        return new Selection(saved, ranked, created);
    }

    /**
     * Clears every competing main flag in the project, including stalled and archived rows.
     *
     * @param projectId project id
     * @param chosenId selected thread id, or null before a new thread is saved
     * @param live live threads already loaded by the caller
     */
    private void clearOtherMainThreads(long projectId, Long chosenId, List<NarrativeThread> live) {
        List<NarrativeThread> all = new ArrayList<>();
        if (live != null) {
            all.addAll(live);
        }
        List<NarrativeThread> stored = threadRepository.findByProjectIdOrderByStartDayDescIdDesc(projectId);
        if (stored != null) {
            all.addAll(stored);
        }
        for (NarrativeThread thread : all) {
            if (thread == null || (chosenId != null && chosenId.equals(thread.getId()))) {
                continue;
            }
            if (thread.getMainFlag() != null && thread.getMainFlag() != 0) {
                thread.setMainFlag(0);
            }
        }
    }

    /**
     * Scores candidates: base score, plus three per participant, minus a stall penalty.
     *
     * @param candidates candidates
     * @param day current day
     * @return scored candidates, highest first
     */
    List<ScoredCandidate> score(List<NarrativeCandidate> candidates, long day) {
        return score(candidates, day, Set.of());
    }

    /**
     * Scores candidates, adding the configured continuation bonus to today's live main line.
     *
     * @param candidates candidates
     * @param day current day
     * @param currentMainIds ids of live, non-stalled main threads
     * @return scored candidates, highest first
     */
    List<ScoredCandidate> score(List<NarrativeCandidate> candidates, long day, Set<Long> currentMainIds) {
        List<ScoredCandidate> scored = new ArrayList<>();
        for (NarrativeCandidate candidate : candidates) {
            int base = candidate.baseScore();
            int participants = candidate.participantRefs().size() * 3;
            int penalty = 0;
            Long last = candidate.lastEvidenceDay();
            if (candidate.threadId() != null
                    && (last == null || day - last >= Math.max(1, properties.getStallDays()))) {
                penalty = 15;
            }
            int continuity = candidate.threadId() != null && currentMainIds.contains(candidate.threadId())
                    ? Math.max(0, properties.getMainContinuityBonus()) : 0;
            int total = base + participants - penalty + continuity;
            String reason = "基础" + base + (participants > 0 ? "+参与" + participants : "")
                    + (penalty > 0 ? "-停滞" + penalty : "")
                    + (continuity > 0 ? "+延续" + continuity : "") + "=" + total;
            scored.add(new ScoredCandidate(candidate, total, reason));
        }
        scored.sort(Comparator.comparingInt(ScoredCandidate::score).reversed());
        return scored;
    }

    /**
     * Drops candidates whose line already ran inside the recent window.
     *
     * <p>Ranking put the same setting bullet on top every day, so a town with one water dispute in
     * its seeds read the same line two days running. Order is preserved; when the filter empties the
     * list the original ranking is kept, because repeating a line beats having no line.</p>
     *
     * @param projectId project id
     * @param day day being planned
     * @param ranked candidates, highest first
     * @return candidates without a recently used title
     */
    private List<ScoredCandidate> withoutRecentTitles(long projectId, long day, List<ScoredCandidate> ranked) {
        if (ranked == null || ranked.size() < 2) {
            return ranked;
        }
        int window = Math.max(2, properties.getRecentEventDays());
        java.util.Set<String> recent = new java.util.HashSet<>();
        for (NarrativeThread thread : threadRepository.findByProjectIdOrderByStartDayDescIdDesc(projectId)) {
            if (thread.getStartDay() != null && day - thread.getStartDay() <= window) {
                recent.add(titleKey(thread.getTitle()));
            }
        }
        if (recent.isEmpty()) {
            return ranked;
        }
        List<ScoredCandidate> fresh = new ArrayList<>();
        for (ScoredCandidate scored : ranked) {
            if (scored == null || scored.candidate() == null) {
                continue;
            }
            NarrativeCandidate candidate = scored.candidate();
            if (candidate.threadId() != null || !recent.contains(titleKey(candidate.title()))) {
                fresh.add(scored);
            }
        }
        return fresh.isEmpty() ? ranked : fresh;
    }

    /**
     * Applies the status rules for one day boundary: stall silent lines, archive old stalls.
     *
     * @param projectId project id
     * @param day the day that just ended
     * @return number of threads whose status changed
     */
    @Transactional
    public int settle(long projectId, long day) {
        int changed = 0;
        List<NarrativeThread> live = threadRepository.findByProjectIdAndStatusInOrderBySalienceDesc(
                projectId, liveStatuses());
        for (NarrativeThread thread : live) {
            Long last = thread.getLastEvidenceDay() == null ? thread.getStartDay() : thread.getLastEvidenceDay();
            if (last == null) {
                continue;
            }
            if (day - last >= Math.max(1, properties.getStallDays())) {
                thread.setStatus(NarrativeThread.STATUS_STALLED);
                thread.setMainFlag(0);
                changed++;
                log.info("[叙事] 线停滞: project={} 线={} 最后证据日={} 当日={}",
                        projectId, thread.getTitle(), last, day);
            }
        }
        List<NarrativeThread> stalled = threadRepository.findByProjectIdAndStatusOrderByStartDayDescIdDesc(
                projectId, NarrativeThread.STATUS_STALLED);
        for (NarrativeThread thread : stalled) {
            Long last = thread.getLastEvidenceDay() == null ? thread.getStartDay() : thread.getLastEvidenceDay();
            if (last != null && day - last >= Math.max(1, properties.getStallDays()) + properties.getArchiveDays()) {
                thread.setStatus(NarrativeThread.STATUS_ARCHIVED);
                thread.setMainFlag(0);
                changed++;
            }
        }
        return changed;
    }

    /**
     * Records that evidence arrived for a thread today.
     *
     * @param threadId thread id
     * @param day evidence day
     */
    @Transactional
    public void recordEvidence(long threadId, long day) {
        threadRepository.findById(threadId).ifPresent(thread -> {
            thread.setLastEvidenceDay(day);
            if (NarrativeThread.STATUS_OPEN.equals(thread.getStatus())) {
                thread.setStatus(NarrativeThread.STATUS_ESCALATING);
            }
            threadRepository.save(thread);
        });
    }

    /**
     * Marks a thread as turned: a turn beat landed on it.
     *
     * @param threadId thread id
     * @param day day of the turn
     */
    @Transactional
    public void markTurning(long threadId, long day) {
        threadRepository.findById(threadId).ifPresent(thread -> {
            if (!liveStatuses().contains(thread.getStatus())) {
                thread.setMainFlag(0);
            }
            thread.setStatus(NarrativeThread.STATUS_TURNING);
            thread.setLastEvidenceDay(day);
            threadRepository.save(thread);
        });
    }

    /**
     * Closes a thread: the payoff condition was met.
     *
     * @param threadId thread id
     * @param day day of the payoff
     * @return true when a thread was actually closed
     */
    @Transactional
    public boolean close(long threadId, long day) {
        Optional<NarrativeThread> found = threadRepository.findById(threadId);
        if (found.isEmpty()) {
            return false;
        }
        NarrativeThread thread = found.get();
        if (NarrativeThread.STATUS_CLOSED.equals(thread.getStatus())) {
            return false;
        }
        thread.setStatus(NarrativeThread.STATUS_CLOSED);
        thread.setTargetDay(day);
        thread.setLastEvidenceDay(day);
        thread.setMainFlag(0);
        threadRepository.save(thread);
        log.info("[叙事] 线收束: project={} 线={} 当日={}", thread.getProjectId(), thread.getTitle(), day);
        return true;
    }

    /**
     * Threads closed on a given day (health metric).
     *
     * @param projectId project id
     * @param day day
     * @return count
     */
    @Transactional(readOnly = true)
    public long closedCount(long projectId, long day) {
        return threadRepository.findByProjectIdAndStatusOrderByStartDayDescIdDesc(projectId,
                        NarrativeThread.STATUS_CLOSED).stream()
                .filter(t -> t.getTargetDay() != null && t.getTargetDay() == day)
                .count();
    }

    /**
     * Loads a thread by id within its project.
     *
     * @param projectId project id
     * @param threadId thread id
     * @return thread or null
     */
    @Transactional(readOnly = true)
    public NarrativeThread thread(long projectId, long threadId) {
        return threadRepository.findById(threadId)
                .filter(t -> t.getProjectId() != null && t.getProjectId() == projectId)
                .orElse(null);
    }

    /**
     * All beats of a thread, oldest first.
     *
     * @param projectId project id
     * @param threadId thread id
     * @return beats
     */
    @Transactional(readOnly = true)
    public List<com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat> beatsOf(long projectId, long threadId) {
        return beatRepository.findByProjectIdAndThreadIdOrderByGameDayAscIdAsc(projectId, threadId);
    }

    /**
     * Creates the line from a candidate, reusing the row if this day already has one.
     */
    private NarrativeThread createFrom(long projectId, long day, NarrativeCandidate candidate, int score) {
        String title = cleanTitle(candidate.title());
        String premise = cleanPremise(candidate.premise(), title);
        if (premise.isEmpty()) {
            premise = title;
        }
        String storedPremise = premise;
        return threadRepository.findFirstByProjectIdAndStartDayAndTitle(projectId, day, title)
                .orElseGet(() -> {
                    NarrativeThread thread = new NarrativeThread();
                    thread.setProjectId(projectId);
                    thread.setTitle(title);
                    thread.setPremise(storedPremise);
                    thread.setStakes(candidate.stakes());
                    thread.setOrigin(candidate.origin());
                    thread.setStartDay(day);
                    thread.setTargetDay(candidate.dueDay());
                    thread.setStatus(NarrativeThread.STATUS_OPEN);
                    thread.setMainFlag(1);
                    thread.setSalience((double) score);
                    return thread;
                });
    }

    /**
     * Deterministic line for a world with nothing to draw on yet.
     */
    private NarrativeThread fallbackThread(long projectId, long day) {
        String title = FALLBACK_TITLE;
        return threadRepository.findFirstByProjectIdAndStartDayAndTitle(projectId, day, title)
                .orElseGet(() -> {
                    NarrativeThread thread = new NarrativeThread();
                    thread.setProjectId(projectId);
                    thread.setTitle(title);
                    thread.setPremise("镇上没有出大事，但旧账还在：谁欠谁的人情、谁家占了谁家的水，都在等一个由头。");
                    thread.setStakes("若不推动，这一天只是流水账");
                    thread.setOrigin(NarrativeThread.ORIGIN_SEED);
                    thread.setStartDay(day);
                    thread.setStatus(NarrativeThread.STATUS_OPEN);
                    thread.setMainFlag(1);
                    thread.setSalience(40.0d);
                    return thread;
                });
    }

    private boolean hasBeatForDay(long projectId, Long threadId, long day) {
        return beatRepository.findFirstByProjectIdAndGameDayAndThreadId(projectId, day, threadId).isPresent();
    }

    /**
     * Turns a raw candidate label into a line title a reader would accept.
     *
     * <p>A seed candidate is a bullet of the world setting, so it arrives as
     * {@code "- 时空地理：春汛迟来…"}: the list marker and the section name are structure, not
     * story. The default is the raw text, so nothing is invented when no rule matches.</p>
     *
     * @param raw candidate title
     * @return title without list markers or section prefixes
     */
    static String cleanTitle(String raw) {
        String text = raw == null ? "" : raw.trim();
        text = TITLE_PREFIX.matcher(text).replaceFirst("").trim();
        text = SECTION_PREFIX.matcher(text).replaceFirst("").trim();
        int colon = firstColon(text);
        if (colon > 0 && colon <= 24) {
            text = text.substring(0, colon).trim();
        }
        text = text.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            return "镇上的一桩旧事";
        }
        return text.length() > 60 ? text.substring(0, 60) : text;
    }

    /**
     * Normalises a premise for display and persistence. Candidate generators sometimes echo the
     * formatted section heading, so structural markers are removed before a repeated title and its
     * separator are stripped; the remaining text is the description under the line title.
     */
    static String cleanPremise(String raw, String title) {
        String text = raw == null ? "" : raw.trim();
        text = TITLE_PREFIX.matcher(text).replaceFirst("").trim();
        text = SECTION_PREFIX.matcher(text).replaceFirst("").trim();
        text = text.replaceAll("\\s+", " ").trim();
        String cleanTitle = title == null ? "" : title.trim();
        if (!text.isEmpty() && !cleanTitle.isEmpty() && text.startsWith(cleanTitle)) {
            String rest = text.substring(cleanTitle.length()).trim();
            if (rest.startsWith("：") || rest.startsWith(":")) {
                text = rest.substring(1).trim();
            } else if (rest.isEmpty()) {
                text = "";
            }
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    /**
     * Read-side title for an existing thread; old rows are normalised without rewriting them.
     *
     * @param thread thread or null
     * @return display title
     */
    public String displayTitle(NarrativeThread thread) {
        return thread == null ? "" : cleanTitle(thread.getTitle());
    }

    /**
     * Read-side normalisation for any raw title.
     *
     * @param raw title
     * @return display title
     */
    public String displayTitle(String raw) {
        return cleanTitle(raw);
    }

    private static String titleKey(String raw) {
        return cleanTitle(raw).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static int firstColon(String text) {
        int zh = text.indexOf('：');
        int en = text.indexOf(':');
        if (zh < 0) {
            return en;
        }
        return en < 0 ? zh : Math.min(zh, en);
    }

    private static List<String> liveStatuses() {
        return List.of(NarrativeThread.STATUS_OPEN, NarrativeThread.STATUS_ESCALATING, NarrativeThread.STATUS_TURNING);
    }
}
