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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeIdentity;
import com.holzyn.actor.life.memory.entity.LifeLink;
import com.holzyn.actor.life.memory.entity.LifeMoment;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.entity.LifeState;
import com.holzyn.actor.life.memory.entity.LifeWorking;
import com.holzyn.actor.life.memory.recall.LifeCertainty;
import com.holzyn.actor.life.memory.recall.LifeCue;
import com.holzyn.actor.life.memory.recall.LifeCueExtractor;
import com.holzyn.actor.life.memory.recall.LifeLexicon;
import com.holzyn.actor.life.memory.recall.LifeTexts;
import com.holzyn.actor.life.memory.repository.LifeEntityRefRepository;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import com.holzyn.actor.life.memory.repository.LifeLinkRepository;
import com.holzyn.actor.life.memory.repository.LifeMomentRepository;
import com.holzyn.actor.life.memory.repository.LifeStateRepository;
import com.holzyn.actor.life.memory.repository.LifeWorkingRepository;
import com.holzyn.actor.shared.dto.MemoryWrite;
import com.holzyn.actor.shared.kernel.SimClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生活记忆写入：把"发生了什么事"变成可召回的经历。
 *
 * <p><b>写什么</b>：一次观察先尝试并入上一段经历（同一场戏里连着说的几句话不该被切成十条记忆），
 * 并进去就只加一个"时刻"；并不过去才开一段新经历。随后统一处理四件事——
 * 把出现的人/地登记成线索、把"答应/欠着"抽成未完成事项、更新对当事人的有向印象、
 * 把值得惦记的事放进工作记忆。</p>
 *
 * <p><b>为什么不在这里开事务</b>：契约层的写操作与调用方同事务（§5.4 T3），端口实现自己开事务
 * 会把调用方已经开启的事务边界切断。本类只做领域写入，事务边界属于调用方。</p>
 *
 * <p><b>为什么不调 AI</b>：这是每条观察都会走的路径，必须零成本、可复现。抽取与分类全部是
 * 规则判定；需要模型参与的日记润色、深度反思属于可关闭的增强路径，不在这里。</p>
 */
@Service
public class LifeMemoryWriter {

    private static final Logger log = LoggerFactory.getLogger(LifeMemoryWriter.class);

    /** 一次写入的正文长度上限。 */
    private static final int CONTENT_LIMIT = 600;

    /** 情节摘要长度上限。 */
    private static final int EPISODE_SUMMARY_LIMIT = 400;

    /** 工作记忆条数上限。 */
    private static final int WORKING_CAP = 12;

    /** 工作记忆默认存活时长（游戏秒，默认 2 游戏日）。 */
    private static final long WORKING_TTL_SECONDS = 2 * 86400L;

    /** 可与上一段经历合并的事件类型。 */
    private static final Set<String> MERGEABLE = Set.of(
            "observation", "dialogue", "action", "meeting", "help", "conflict", "promise");

    private final LifeEpisodeRepository episodeRepository;

    private final LifeMomentRepository momentRepository;

    private final LifeLinkRepository linkRepository;

    private final LifeEntityRefRepository entityRepository;

    private final LifeWorkingRepository workingRepository;

    private final LifeStateRepository stateRepository;

    private final LifeIdentityRepository identityRepository;

    private final LifeEntityIndexer entityIndexer;

    private final LifeOpenLoopService openLoopService;

    private final LifeImpressionService impressionService;

    private final LifeDiaryService diaryService;

    private final ObjectProvider<SimClock> simClock;

    /** 已告警过的项目（时钟读不到只提醒一次，避免刷日志）。 */
    private final Set<Long> clockWarned = ConcurrentHashMap.newKeySet();

    /** 总开关（关闭时不写任何生活记忆）。 */
    @Value("${holzyn.actor.life-memory.enabled:true}")
    private boolean enabled = true;

    /** 同一段经历的合并窗口（游戏秒，默认 600=10 游戏分）。 */
    @Value("${holzyn.actor.life-memory.episode.merge-window-seconds:600}")
    private long mergeWindowSeconds = 600L;

    /** 低重要度情节的淡出年龄（游戏日）。 */
    @Value("${holzyn.actor.life-memory.episode.fade-after-days:14}")
    private long fadeAfterDays = 14L;

    public LifeMemoryWriter(LifeEpisodeRepository episodeRepository,
                            LifeMomentRepository momentRepository,
                            LifeLinkRepository linkRepository,
                            LifeEntityRefRepository entityRepository,
                            LifeWorkingRepository workingRepository,
                            LifeStateRepository stateRepository,
                            LifeIdentityRepository identityRepository,
                            LifeEntityIndexer entityIndexer,
                            LifeOpenLoopService openLoopService,
                            LifeImpressionService impressionService,
                            LifeDiaryService diaryService,
                            ObjectProvider<SimClock> simClock) {
        this.episodeRepository = episodeRepository;
        this.momentRepository = momentRepository;
        this.linkRepository = linkRepository;
        this.entityRepository = entityRepository;
        this.workingRepository = workingRepository;
        this.stateRepository = stateRepository;
        this.identityRepository = identityRepository;
        this.entityIndexer = entityIndexer;
        this.openLoopService = openLoopService;
        this.impressionService = impressionService;
        this.diaryService = diaryService;
        this.simClock = simClock;
    }

    /**
     * 记录一条观察。
     *
     * @param write 写入请求（{@code characterRef=null} 表示项目级大事记）
     */
    public void recordObservation(MemoryWrite write) {
        if (!enabled || write == null || write.content() == null || write.content().isBlank()) {
            return;
        }
        long projectId = write.projectId();
        String characterRef = write.characterRef() == null || write.characterRef().isBlank()
                ? null : write.characterRef();
        if (characterRef != null && entityIndexer.isPlayerCharacter(projectId, characterRef)) {
            // 玩家同构角色不单独记账：玩家侧记忆统一由 player:local 表示，由 NPC 的印象反向引用。
            return;
        }
        String raw = write.content();
        if (LifeTexts.isDialogueTransport(raw)) {
            // 对话事件的旧包装只剩玩家首行；完整双方台词由 LifeDialogueListener 另写一份。
            return;
        }
        String content = LifeTexts.stripTransport(raw);
        if (content.isBlank()) {
            return;
        }
        int importance = clampImportance(write.importance());
        long now = gameSecondOf(projectId);
        entityIndexer.ensureSynced(projectId, now);

        int affect = LifeLexicon.affectOf(content);
        double arousal = LifeLexicon.arousalOf(content, affect);
        String eventKind = LifeLexicon.eventKindOf(content, importance);
        boolean thirdParty = LifeTexts.isThirdPartySummary(content);

        Optional<LifeEpisode> merged = findMergeable(projectId, characterRef, eventKind, now);
        if (merged.isPresent() && isDuplicateMoment(merged.get(), content)) {
            return;
        }
        LifeEpisode episode;
        if (merged.isPresent()) {
            episode = appendToEpisode(merged.get(), content, importance, affect, arousal, now);
            appendSummary(episode, LifeTexts.brief(content));
        } else {
            episode = createEpisode(projectId, characterRef, content, importance, affect, arousal,
                    eventKind, write.source(), now);
        }
        episode = episodeRepository.save(episode);

        LifeMoment moment = saveMoment(projectId, characterRef, episode, content, importance, affect, now, eventKind);
        List<LifeEntityRef> matched = linkEntities(projectId, episode, moment, content, now);
        updatePlaceFromEntities(episode, matched);
        if (characterRef == null) {
            // 项目级记忆是世界大事记：它不属于任何角色的"生活"，不抽承诺、不建印象、不占工作记忆。
            return;
        }
        List<LifeOpenLoop> loops = thirdParty ? List.of()
                : openLoopService.openFromText(projectId, characterRef, content, episode.getId(), now);
        if (!loops.isEmpty() && (episode.getImportance() == null || episode.getImportance() < 4)) {
            episode.setImportance(4);
            episode.setSalience(salienceOf(eventKind, 4, affect, true));
            episodeRepository.save(episode);
        }
        if (!thirdParty) {
            recordImpressions(projectId, characterRef, episode, matched, content, now);
        }
        if (!loops.isEmpty() || importance >= 4 || "conflict".equals(eventKind)) {
            addWorking(projectId, characterRef, "carry", LifeTexts.brief(content), importance, "observation", now);
        }
        touchState(projectId, characterRef, now, !merged.isPresent(), true);
    }

    /**
     * 记录一轮对话（事件订阅路径，含玩家与角色的双方台词）。
     *
     * <p><b>为什么不用事件记忆那条通道</b>：旧通道为事件记忆只取正文首行，对话里那正好是
     * "玩家：…"——角色自己的回答永远进不了记忆，"答应过什么"只能从玩家的请求反推，
     * 于是出现"玩家请你送药，你记成自己答应过"的错位。这里按事件正文逐行落时刻，
     * 承诺只从本人台词里抽，印象只在对玩家开口时更新。</p>
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 记忆持有者（{@code npc:{id}}）
     *
     * @param eventText    对话事件正文（{@code 玩家：…\n角色：…}）
     *
     * @param placeName    对话地点（可空）
     *
     * @param importance   事件重要度（可空）
     */
    public void recordDialogue(long projectId, String characterRef, String eventText, String placeName,
                               Integer importance) {
        if (!enabled || characterRef == null || eventText == null || eventText.isBlank()) {
            return;
        }
        if (entityIndexer.isPlayerCharacter(projectId, characterRef)) {
            return;
        }
        long now = gameSecondOf(projectId);
        entityIndexer.ensureSynced(projectId, now);
        String ownerName = entityIndexer.nameOf(projectId, characterRef);
        List<LifeTexts.DialogueLine> lines = LifeTexts.parseDialogue(eventText);
        if (lines.isEmpty()) {
            return;
        }
        List<String> display = new ArrayList<>();
        List<String> ownerLines = new ArrayList<>();
        List<String> playerLines = new ArrayList<>();
        boolean playerSpoke = false;
        for (LifeTexts.DialogueLine line : lines) {
            String text = line.text() == null ? "" : line.text().trim();
            if (text.isEmpty()) {
                continue;
            }
            boolean player = LifeTexts.PLAYER_SPEAKER.equals(line.speaker());
            boolean owner = ownerName != null && ownerName.equals(line.speaker());
            if (player) {
                playerSpoke = true;
                playerLines.add(text);
                display.add("你对我说：「" + text + "」");
            } else if (owner) {
                ownerLines.add(text);
                display.add("我说：「" + text + "」");
            } else if (line.speaker().isBlank()) {
                display.add(text);
            } else {
                display.add(line.speaker() + "说：「" + text + "」");
            }
        }
        if (display.isEmpty()) {
            return;
        }
        String content = LifeTexts.truncate(String.join("\n", display), CONTENT_LIMIT);
        String roundSummary = dialogueSummary(playerLines, ownerLines);
        int level = clampImportance(importance == null ? 2 : importance);
        int affect = LifeLexicon.affectOf(content);
        double arousal = LifeLexicon.arousalOf(content, affect);

        Optional<LifeEpisode> merged = findMergeable(projectId, characterRef, "dialogue", now);
        if (merged.isPresent() && isDuplicateMoment(merged.get(), content)) {
            return;
        }
        LifeEpisode episode;
        if (merged.isPresent()) {
            episode = appendToEpisode(merged.get(), content, level, affect, arousal, now);
            appendSummary(episode, roundSummary);
        } else {
            episode = createEpisode(projectId, characterRef, content, level, affect, arousal,
                    "dialogue", "dialogue", now);
            episode.setSummary(LifeTexts.truncate(roundSummary, EPISODE_SUMMARY_LIMIT));
        }
        if (placeName != null && !placeName.isBlank()) {
            episode.setPlaceName(placeName);
        }
        episode = episodeRepository.save(episode);

        int seq = momentRepository.findByEpisodeIdOrderBySeqAsc(episode.getId()).size();
        for (LifeTexts.DialogueLine line : lines) {
            String text = line.text() == null ? "" : line.text().trim();
            if (text.isEmpty()) {
                continue;
            }
            saveDialogueMoment(projectId, characterRef, episode, line, ownerName, level, affect, now, seq++);
        }
        List<LifeEntityRef> matched = linkEntities(projectId, episode, null, content, now);
        updatePlaceFromEntities(episode, matched);
        List<LifeOpenLoop> loops = ownerLines.isEmpty() ? List.of()
                : openLoopService.openFromText(projectId, characterRef, String.join("。", ownerLines),
                        episode.getId(), now);
        if (!loops.isEmpty() && (episode.getImportance() == null || episode.getImportance() < 4)) {
            episode.setImportance(4);
            episode.setSalience(salienceOf("dialogue", 4, affect, true));
            episodeRepository.save(episode);
        }
        if (playerSpoke && !ownerLines.isEmpty()) {
            impressionService.observe(projectId, characterRef, LifeEntityIndexer.PLAYER_REF, episode, now);
        }
        if (!loops.isEmpty()) {
            addWorking(projectId, characterRef, "carry", LifeTexts.brief(ownerLines.get(0)), level,
                    "dialogue", now);
        }
        touchState(projectId, characterRef, now, !merged.isPresent(), true);
    }

    /**
     * 写一条里程碑记忆（长期事实，不参与经历淡出）。
     *
     * @param projectId   项目 ID
     *
     * @param characterId 角色 ID（{@code <=0} 表示项目级）
     *
     * @param content     正文
     *
     * @param importance  重要度
     */
    public void recordMilestone(long projectId, long characterId, String content, int importance) {
        if (!enabled || content == null || content.isBlank()) {
            return;
        }
        long now = gameSecondOf(projectId);
        String characterRef = characterId > 0 ? LifeEntityIndexer.NPC_PREFIX + characterId : null;
        LifeEpisode episode = createEpisode(projectId, characterRef, content, clampImportance(importance),
                LifeLexicon.affectOf(content), 0.3, "milestone", "milestone", now);
        episode.setStatus("active");
        episode.setSalience(0.8);
        episode = episodeRepository.save(episode);
        saveMoment(projectId, characterRef, episode, content, clampImportance(importance),
                LifeLexicon.affectOf(content), now, "milestone");
        touchState(projectId, characterRef, now, true, true);
    }

    /**
     * 写一条日计划（回读用，不参与淡出）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content      计划正文
     *
     * @param importance   重要度（可空）
     */
    public void recordPlan(long projectId, String characterRef, String content, Integer importance) {
        if (!enabled || content == null || content.isBlank()) {
            return;
        }
        long now = gameSecondOf(projectId);
        int level = clampImportance(importance == null ? 3 : importance);
        LifeEpisode episode = createEpisode(projectId, characterRef, content, level, 0, 0.2, "plan", "plan", now);
        episode.setSalience(0.55);
        episodeRepository.save(episode);
        saveMoment(projectId, characterRef, episode, content, level, 0, now, "plan");
        addWorking(projectId, characterRef, "intention", LifeTexts.brief(content), level, "plan", now);
        touchState(projectId, characterRef, now, true, true);
    }

    /**
     * 写一条反思：既是一段经历，也是自我叙事的一次改写。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content      反思正文
     *
     * @param importance   重要度（可空）
     *
     * @param evidenceIds  证据记忆 ID（当前版本只记录，不回溯）
     */
    public void recordReflection(long projectId, String characterRef, String content, Integer importance,
                                 List<Long> evidenceIds) {
        if (!enabled || content == null || content.isBlank()) {
            return;
        }
        long now = gameSecondOf(projectId);
        int level = clampImportance(importance == null ? 4 : importance);
        LifeEpisode episode = createEpisode(projectId, characterRef, content, level,
                LifeLexicon.affectOf(content), 0.3, "reflection", "reflection", now);
        episode.setSalience(0.7);
        episodeRepository.save(episode);
        saveMoment(projectId, characterRef, episode, content, level, episode.getAffect(), now, "reflection");
        rewriteIdentity(projectId, characterRef, content, level, episode.getId(), now);
        touchState(projectId, characterRef, now, true, true);
    }

    /**
     * 写一条工作记忆（此刻惦记的事）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param itemType     类型（intention/perception/context/carry/emotion）
     *
     * @param content      正文
     *
     * @param importance   重要度（可空）
     *
     * @param source       来源（可空）
     *
     * @param ttlSeconds   存活时长（可空=默认 2 游戏日）
     *
     * @return 写入的工作项；参数非法返回空
     */
    public Optional<LifeWorking> recordWorking(long projectId, String characterRef, String itemType,
                                               String content, Integer importance, String source, Long ttlSeconds) {
        if (!enabled || characterRef == null || content == null || content.isBlank()) {
            return Optional.empty();
        }
        long now = gameSecondOf(projectId);
        LifeWorking working = addWorking(projectId, characterRef, itemType, LifeTexts.brief(content),
                clampImportance(importance == null ? 2 : importance), source == null ? "manual" : source, now,
                ttlSeconds == null ? WORKING_TTL_SECONDS : ttlSeconds);
        return Optional.ofNullable(working);
    }

    /**
     * 把一批情节标记为"刚被想起"（访问计数与最近回想时刻）。
     *
     * @param projectId 项目 ID
     *
     * @param episodeIds 情节 ID（可空=no-op）
     */
    public void recheck(long projectId, List<Long> episodeIds) {
        if (episodeIds == null || episodeIds.isEmpty()) {
            return;
        }
        for (Long id : episodeIds) {
            if (id == null) {
                continue;
            }
            episodeRepository.findById(id)
                    .filter(episode -> episode.getProjectId() != null && episode.getProjectId() == projectId)
                    .ifPresent(episode -> {
                        episode.setAccessCount((episode.getAccessCount() == null ? 0 : episode.getAccessCount()) + 1);
                        episode.setLastRecallAt(java.time.LocalDateTime.now());
                        episodeRepository.save(episode);
                    });
        }
    }

    /**
     * 睡眠动作触发的日结：给前一天写日记，并把该淡出的低重要度经历淡出。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameSecond   当前游戏秒
     *
     * @return 本次是否真的执行了日结（false=未启用/无内容）
     */
    public boolean onSleep(long projectId, String characterRef, long gameSecond) {
        if (!enabled || characterRef == null) {
            return false;
        }
        long today = Math.floorDiv(gameSecond, 86400L);
        long targetDay = today - 1;
        if (targetDay < 0) {
            return false;
        }
        LifeState state = stateOf(projectId, characterRef);
        if (state.getLastDiaryGameDay() != null && state.getLastDiaryGameDay() >= targetDay) {
            return false;
        }
        diaryService.writeForDay(projectId, characterRef, targetDay);
        state.setLastDiaryGameDay(targetDay);
        state.setLastConsolidateGameSecond(gameSecond);
        stateRepository.save(state);
        fadeOldEpisodes(projectId, characterRef, gameSecond);
        return true;
    }

    /**
     * 游戏日边界的批量收束：给项目内每个角色补齐前一天日记，并淡出该淡出的经历。
     *
     * @param projectId 项目 ID
     *
     * @param gameHour  当前游戏小时（纪元起算）
     *
     * @return 本次实际处理的角色数
     */
    public int batchConsolidate(long projectId, long gameHour) {
        if (!enabled || gameHour <= 0) {
            return 0;
        }
        long now = gameHour * 3600L;
        long targetDay = Math.floorDiv(now, 86400L) - 1;
        if (targetDay < 0) {
            return 0;
        }
        int processed = 0;
        for (LifeState state : stateRepository.findByProjectId(projectId)) {
            String characterRef = state.getCharacterRef();
            if (characterRef == null) {
                continue;
            }
            if (state.getLastDiaryGameDay() != null && state.getLastDiaryGameDay() >= targetDay) {
                continue;
            }
            diaryService.writeForDay(projectId, characterRef, targetDay);
            state.setLastDiaryGameDay(targetDay);
            state.setLastConsolidateGameSecond(now);
            stateRepository.save(state);
            fadeOldEpisodes(projectId, characterRef, now);
            processed++;
        }
        return processed;
    }

    /**
     * 关闭一条未完成事项。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param loopId       条目 ID
     *
     * @param status       结果（kept/broken/voided）
     *
     * @param closedBy     关闭人引用（可空）
     *
     * @return true=确实关闭了
     */
    public boolean closeOpenLoop(long projectId, String characterRef, long loopId, String status,
                                 String closedBy) {
        return openLoopService.close(projectId, characterRef, loopId, status, closedBy, gameSecondOf(projectId));
    }

    /**
     * 当前游戏秒（时钟不可用时退回 0，并按项目只告警一次）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏秒
     */
    public long gameSecondOf(long projectId) {
        SimClock clock = simClock.getIfAvailable();
        if (clock == null) {
            return 0L;
        }
        try {
            return clock.gameSecond(projectId);
        } catch (RuntimeException ex) {
            if (clockWarned.add(projectId)) {
                log.warn("[life-memory] 世界时钟不可用，生活记忆暂按 0 记时：projectId={}，原因={}",
                        projectId, ex.toString());
            }
            return 0L;
        }
    }

    private Optional<LifeEpisode> findMergeable(long projectId, String characterRef, String eventKind, long now) {
        if (!MERGEABLE.contains(eventKind)) {
            return Optional.empty();
        }
        LifeEpisode last = episodeRepository
                .findTop1ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDescIdDesc(
                        projectId, characterRef, false);
        if (last == null || last.getGameSecondEnd() == null) {
            return Optional.empty();
        }
        if (last.getStatus() != null && !"active".equals(last.getStatus())) {
            return Optional.empty();
        }
        long gap = now - last.getGameSecondEnd();
        if (gap < 0 || gap > mergeWindowSeconds) {
            return Optional.empty();
        }
        return Optional.of(last);
    }

    private boolean isDuplicateMoment(LifeEpisode episode, String content) {
        List<LifeMoment> moments = momentRepository.findByEpisodeIdOrderBySeqAsc(episode.getId());
        if (moments.isEmpty()) {
            return false;
        }
        String last = moments.get(moments.size() - 1).getContent();
        return last != null && last.trim().equals(content.trim());
    }

    private LifeEpisode appendToEpisode(LifeEpisode episode, String content, int importance, int affect,
                                        double arousal, long now) {
        episode.setGameSecond(now);
        episode.setGameSecondEnd(Math.max(episode.getGameSecondEnd() == null ? now : episode.getGameSecondEnd(), now));
        episode.setImportance(Math.max(episode.getImportance() == null ? 1 : episode.getImportance(), importance));
        episode.setAffect(blendAffect(episode.getAffect(), affect));
        episode.setArousal(Math.max(episode.getArousal() == null ? 0 : episode.getArousal(), arousal));
        boolean hasLoop = episode.getSalience() != null && episode.getSalience() >= 0.7;
        episode.setSalience(salienceOf(episode.getEventKind(), episode.getImportance(), episode.getAffect(), hasLoop));
        episode.setCertainty(LifeCertainty.decay(baseCertainty(episode.getSourceType()), 0,
                episode.getImportance(), Math.abs(episode.getAffect() == null ? 0 : episode.getAffect())));
        return episode;
    }

    private void appendSummary(LifeEpisode episode, String addition) {
        if (addition == null || addition.isBlank()) {
            return;
        }
        String existing = episode.getSummary() == null ? "" : episode.getSummary();
        episode.setSummary(LifeTexts.truncate(
                existing.isBlank() ? addition : existing + "。" + addition, EPISODE_SUMMARY_LIMIT));
    }

    /**
     * 一轮对话的摘要：玩家的请求与本人的回应各留一句。
     *
     * <p>只写玩家那半句会让"我"从摘要里消失——模型只看到"你对我说了什么"，就会把对方
     * 的打算当成自己说过的话（实测把"我明日要去镇上"理解成自己的行程）。</p>
     *
     * @param playerLines 玩家台词
     *
     * @param ownerLines  本人台词
     *
     * @return 摘要（永不为空）
     */
    private String dialogueSummary(List<String> playerLines, List<String> ownerLines) {
        String player = playerLines.isEmpty() ? "" : "你对我说：" + LifeTexts.brief(playerLines.get(0));
        String owner = ownerLines.isEmpty() ? "" : "我说：" + LifeTexts.brief(ownerLines.get(0));
        if (!player.isEmpty() && !owner.isEmpty()) {
            return LifeTexts.truncate(player + "；" + owner, EPISODE_SUMMARY_LIMIT);
        }
        return LifeTexts.truncate(player + owner, EPISODE_SUMMARY_LIMIT);
    }

    private LifeEpisode createEpisode(long projectId, String characterRef, String content, int importance,
                                      int affect, double arousal, String eventKind, String sourceType,
                                      long now) {
        LifeEpisode episode = new LifeEpisode();
        episode.setProjectId(projectId);
        episode.setCharacterRef(characterRef);
        episode.setGameSecondStart(now);
        episode.setGameSecondEnd(now);
        episode.setGameDay(Math.floorDiv(now, 86400L));
        episode.setGameSecond(now);
        episode.setTitle(titleOf(eventKind));
        episode.setSummary(LifeTexts.brief(content));
        episode.setEventKind(eventKind);
        episode.setAffect(affect);
        episode.setArousal(arousal);
        episode.setImportance(importance);
        episode.setSalience(salienceOf(eventKind, importance, affect, false));
        episode.setSourceType(sourceType == null ? "observation" : sourceType);
        episode.setCertainty(LifeCertainty.decay(baseCertainty(sourceType), 0, importance, Math.abs(affect)));
        episode.setStatus("active");
        return episode;
    }

    private LifeMoment saveMoment(long projectId, String characterRef, LifeEpisode episode, String content,
                                  int importance, int affect, long now, String eventKind) {
        LifeMoment moment = new LifeMoment();
        moment.setEpisodeId(episode.getId());
        moment.setProjectId(projectId);
        moment.setCharacterRef(characterRef);
        moment.setGameSecond(now);
        moment.setSeq(momentRepository.findByEpisodeIdOrderBySeqAsc(episode.getId()).size());
        moment.setKind(eventKind);
        moment.setContent(LifeTexts.truncate(content, 240));
        moment.setQuote(quoteOf(content));
        moment.setAffect(affect);
        moment.setImportance(importance);
        moment.setCertainty(episode.getCertainty());
        moment.setSourceType(episode.getSourceType());
        moment.setObserved(!"hearsay".equals(episode.getSourceType()));
        return momentRepository.save(moment);
    }

    private LifeMoment saveDialogueMoment(long projectId, String characterRef, LifeEpisode episode,
                                          LifeTexts.DialogueLine line, String ownerName, int importance,
                                          int affect, long now, int seq) {
        boolean player = LifeTexts.PLAYER_SPEAKER.equals(line.speaker());
        boolean owner = ownerName != null && ownerName.equals(line.speaker());
        LifeMoment moment = new LifeMoment();
        moment.setEpisodeId(episode.getId());
        moment.setProjectId(projectId);
        moment.setCharacterRef(characterRef);
        moment.setGameSecond(now);
        moment.setSeq(seq);
        moment.setKind(LifeLexicon.eventKindOf(line.text(), importance));
        moment.setContent(LifeTexts.truncate(line.text(), 240));
        moment.setQuote(LifeTexts.truncate(line.text(), 120));
        moment.setWhoName(player ? LifeTexts.PLAYER_SPEAKER : line.speaker());
        moment.setWhoRef(player ? LifeEntityIndexer.PLAYER_REF
                : (owner ? characterRef : refByName(projectId, line.speaker())));
        moment.setAffect(affect);
        moment.setImportance(importance);
        moment.setCertainty(episode.getCertainty());
        moment.setSourceType(episode.getSourceType());
        moment.setObserved(!"hearsay".equals(episode.getSourceType()));
        return momentRepository.save(moment);
    }

    private String refByName(long projectId, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return entityIndexer.findByName(projectId, name)
                .map(entity -> LifeEntityIndexer.NPC_PREFIX + entity.getId())
                .orElse(null);
    }

    private List<LifeEntityRef> linkEntities(long projectId, LifeEpisode episode, LifeMoment moment,
                                             String content, long now) {
        List<LifeEntityRef> dictionary = entityIndexer.dictionaryOf(projectId);
        if (dictionary.isEmpty()) {
            return List.of();
        }
        LifeCue cue = LifeCueExtractor.extract(content, null, now, dictionary);
        if (cue.entityIds().isEmpty()) {
            return List.of();
        }
        List<LifeEntityRef> matched = new java.util.ArrayList<>();
        for (Long entityId : cue.entityIds()) {
            LifeEntityRef entity = dictionary.stream()
                    .filter(item -> entityId.equals(item.getId()))
                    .findFirst()
                    .orElse(null);
            if (entity == null) {
                continue;
            }
            matched.add(entity);
            saveLink(projectId, "episode", episode.getId(), entity, now);
            if (moment != null) {
                saveLink(projectId, "moment", moment.getId(), entity, now);
            }
            entityIndexer.touch(projectId, entity.getEntityRef(), now);
        }
        return List.copyOf(matched);
    }

    private void saveLink(long projectId, String ownerType, Long ownerId, LifeEntityRef entity, long now) {
        if (ownerId == null) {
            return;
        }
        if (linkRepository.existsByOwnerTypeAndOwnerIdAndEntityId(ownerType, ownerId, entity.getId())) {
            return;
        }
        LifeLink link = new LifeLink();
        link.setProjectId(projectId);
        link.setOwnerType(ownerType);
        link.setOwnerId(ownerId);
        link.setEntityId(entity.getId());
        link.setRole("place".equals(entity.getEntityType()) ? "place" : "actor");
        link.setWeight(1.0);
        link.setGameSecond(now);
        linkRepository.save(link);
    }

    private void updatePlaceFromEntities(LifeEpisode episode, List<LifeEntityRef> matched) {
        if (episode.getPlaceName() != null && !episode.getPlaceName().isBlank()) {
            return;
        }
        for (LifeEntityRef entity : matched) {
            if ("place".equals(entity.getEntityType())) {
                episode.setPlaceName(entity.getName());
                episode.setPlaceRef(entity.getEntityRef());
                episodeRepository.save(episode);
                return;
            }
        }
    }

    private void recordImpressions(long projectId, String characterRef, LifeEpisode episode,
                                   List<LifeEntityRef> matched, String content, long now) {
        if (characterRef == null) {
            return;
        }
        boolean recorded = false;
        for (LifeEntityRef entity : matched) {
            if (!"npc".equals(entity.getEntityType())) {
                continue;
            }
            String targetRef = entity.getEntityRef();
            if (targetRef == null || targetRef.equals(characterRef)) {
                continue;
            }
            impressionService.observe(projectId, characterRef, targetRef, episode, now);
            recorded = true;
        }
        if (!recorded && LifeTexts.mentionsSecondPerson(content)) {
            impressionService.observe(projectId, characterRef, LifeEntityIndexer.PLAYER_REF, episode, now);
        }
    }

    private LifeWorking addWorking(long projectId, String characterRef, String itemType, String content,
                                   int importance, String source, long now) {
        return addWorking(projectId, characterRef, itemType, content, importance, source, now, WORKING_TTL_SECONDS);
    }

    private LifeWorking addWorking(long projectId, String characterRef, String itemType, String content,
                                   int importance, String source, long now, long ttlSeconds) {
        List<LifeWorking> active = workingRepository
                .findByProjectIdAndCharacterRefAndStatusOrderByImportanceDescCreatedAtDesc(
                        projectId, characterRef, "active");
        for (LifeWorking item : active) {
            if (item.getContent() != null && item.getContent().equals(content)) {
                item.setImportance(Math.max(item.getImportance() == null ? 1 : item.getImportance(), importance));
                item.setExpiresGameSecond(Math.max(item.getExpiresGameSecond() == null ? 0 : item.getExpiresGameSecond(),
                        now + ttlSeconds));
                return workingRepository.save(item);
            }
        }
        if (active.size() >= WORKING_CAP) {
            active.sort(java.util.Comparator.comparingInt(
                    (LifeWorking item) -> item.getImportance() == null ? 0 : item.getImportance()));
            LifeWorking oldest = active.get(0);
            oldest.setStatus("expired");
            workingRepository.save(oldest);
        }
        LifeWorking working = new LifeWorking();
        working.setProjectId(projectId);
        working.setCharacterRef(characterRef);
        working.setItemType(itemType);
        working.setGameSecond(now);
        working.setContent(LifeTexts.truncate(content, 160));
        working.setImportance(importance);
        working.setSource(source);
        working.setStatus("active");
        working.setExpiresGameSecond(now + ttlSeconds);
        return workingRepository.save(working);
    }

    private void rewriteIdentity(long projectId, String characterRef, String content, int importance,
                                 Long episodeId, long now) {
        LifeIdentity identity = identityRepository
                .findByProjectIdAndCharacterRefAndBlockKeyAndDeleted(projectId, characterRef, "reflection", false)
                .orElseGet(() -> {
                    LifeIdentity created = new LifeIdentity();
                    created.setProjectId(projectId);
                    created.setCharacterRef(characterRef);
                    created.setBlockKey("reflection");
                    created.setBlockName("心里话");
                    created.setImportance(importance);
                    created.setVersion(1);
                    return created;
                });
        String merged = identity.getContent() == null || identity.getContent().isBlank()
                ? content
                : identity.getContent() + "；" + LifeTexts.brief(content);
        identity.setContent(LifeTexts.truncate(merged, 600));
        identity.setGameSecond(now);
        identity.setImportance(Math.max(identity.getImportance() == null ? 1 : identity.getImportance(), importance));
        identity.setVersion((identity.getVersion() == null ? 1 : identity.getVersion()) + 1);
        identity.setSourceEpisodeId(episodeId);
        identityRepository.save(identity);
    }

    private void touchState(long projectId, String characterRef, long now, boolean newEpisode, boolean newMoment) {
        if (characterRef == null) {
            return;
        }
        LifeState state = stateOf(projectId, characterRef);
        state.setGameSecond(now);
        state.setLastEpisodeGameSecond(Math.max(state.getLastEpisodeGameSecond() == null ? 0
                : state.getLastEpisodeGameSecond(), now));
        if (newEpisode) {
            state.setTotalEpisodes((state.getTotalEpisodes() == null ? 0 : state.getTotalEpisodes()) + 1);
        }
        if (newMoment) {
            state.setTotalMoments((state.getTotalMoments() == null ? 0 : state.getTotalMoments()) + 1);
        }
        stateRepository.save(state);
    }

    private LifeState stateOf(long projectId, String characterRef) {
        return stateRepository.findByProjectIdAndCharacterRef(projectId, characterRef)
                .orElseGet(() -> {
                    LifeState created = new LifeState();
                    created.setProjectId(projectId);
                    created.setCharacterRef(characterRef);
                    return created;
                });
    }

    private void fadeOldEpisodes(long projectId, String characterRef, long now) {
        List<LifeEpisode> candidates = episodeRepository
                .findTop200ByProjectIdAndCharacterRefAndStatusAndDeletedOrderByLastRecallAtAsc(
                        projectId, characterRef, "active", false);
        long threshold = now - fadeAfterDays * 86400L;
        for (LifeEpisode episode : candidates) {
            boolean unimportant = episode.getImportance() == null || episode.getImportance() <= 2;
            boolean neverRecalled = episode.getAccessCount() == null || episode.getAccessCount() == 0;
            boolean oldEnough = episode.getGameSecondEnd() != null && episode.getGameSecondEnd() < threshold;
            if (unimportant && neverRecalled && oldEnough) {
                episode.setStatus("faded");
                episodeRepository.save(episode);
            }
        }
    }

    private int baseCertainty(String sourceType) {
        if (sourceType == null) {
            return 85;
        }
        return switch (sourceType) {
            case "hearsay" -> 55;
            case "inference" -> 50;
            case "dialog" -> 70;
            case "plan" -> 65;
            case "reflection" -> 80;
            default -> 85;
        };
    }

    private double salienceOf(String eventKind, int importance, int affect, boolean hasOpenLoop) {
        double value = 0.2 + importance * 0.1 + Math.abs(affect) * 0.08;
        if (hasOpenLoop) {
            value += 0.18;
        }
        if ("conflict".equals(eventKind) || "promise".equals(eventKind)) {
            value += 0.08;
        }
        return Math.max(0, Math.min(1, value));
    }

    private int blendAffect(Integer existing, int incoming) {
        if (existing == null) {
            return incoming;
        }
        if (Math.abs(incoming) > Math.abs(existing)) {
            return incoming;
        }
        return existing;
    }

    private String titleOf(String eventKind) {
        return switch (eventKind == null ? "" : eventKind) {
            case "promise" -> "答应的事";
            case "conflict" -> "起了争执";
            case "help" -> "受了照应";
            case "meeting" -> "碰了面";
            case "dialogue" -> "说过的话";
            case "plan" -> "打算";
            case "reflection" -> "心里话";
            case "milestone" -> "大事";
            default -> "日常";
        };
    }

    private String quoteOf(String content) {
        if (content == null) {
            return null;
        }
        int start = content.indexOf('“');
        int end = content.indexOf('”', start + 1);
        if (start >= 0 && end > start) {
            return LifeTexts.truncate(content.substring(start + 1, end), 120);
        }
        start = content.indexOf('「');
        end = content.indexOf('」', start + 1);
        if (start >= 0 && end > start) {
            return LifeTexts.truncate(content.substring(start + 1, end), 120);
        }
        return null;
    }

    private int clampImportance(int importance) {
        return Math.max(1, Math.min(5, importance));
    }
}
