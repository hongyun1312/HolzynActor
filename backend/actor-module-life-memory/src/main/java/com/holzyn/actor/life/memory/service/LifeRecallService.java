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
import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.entity.LifeLink;
import com.holzyn.actor.life.memory.entity.LifeMoment;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.entity.LifeWorking;
import com.holzyn.actor.life.memory.recall.LifeCue;
import com.holzyn.actor.life.memory.recall.LifeCueExtractor;
import com.holzyn.actor.life.memory.recall.LifeRecallResult;
import com.holzyn.actor.life.memory.recall.LifeRecallScorer;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.repository.LifeLinkRepository;
import com.holzyn.actor.life.memory.repository.LifeMomentRepository;
import com.holzyn.actor.life.memory.repository.LifeWorkingRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 线索召回：从"最近的日子"里挑出此刻该被想起的几段。
 *
 * <p><b>四路线索</b>：情境文本里提到的人/地（{@code cue}）、时间上的接近（{@code recent}）、
 * 还挂着的未完成事项（{@code open_loop}）、以及本身足够重要的事（{@code important}）。
 * 四路不是并列打分后再合并，而是共用一套线性权重——这样"提到某人"永远比"只是最近"更优先，
 * 但没有任何线索时也仍能想起重要的事。</p>
 *
 * <p><b>为什么限制候选池</b>：召回发生在每次对话/决策前，不能全表扫描。取最近 200 段情节做候选，
 * 已经覆盖绝大多数"会被想起"的记忆；更久远的事由重要度与未完成事项把它们留在池子里。</p>
 *
 * <p><b>为什么把工作记忆也一起取</b>：它与长期记忆的读取时机完全相同，分两次查会让调用方
 * 在"先取哪一层"上做无意义的判断。</p>
 */
@Service
public class LifeRecallService {

    /** 候选情节池大小。 */
    private static final int CANDIDATE_POOL = 200;

    /** 工作记忆最多取几条。 */
    private static final int WORKING_LIMIT = 5;

    /** 印象最多取几条。 */
    private static final int IMPRESSION_LIMIT = 3;

    private final LifeEpisodeRepository episodeRepository;

    private final LifeMomentRepository momentRepository;

    private final LifeLinkRepository linkRepository;

    private final LifeWorkingRepository workingRepository;

    private final LifeOpenLoopService openLoopService;

    private final LifeImpressionService impressionService;

    private final LifeEntityIndexer entityIndexer;

    private final LifeMemoryWriter writer;

    /** 每次召回返回的情节条数。 */
    @Value("${holzyn.actor.life-memory.recall.budget:6}")
    private int budget = 6;

    public LifeRecallService(LifeEpisodeRepository episodeRepository,
                             LifeMomentRepository momentRepository,
                             LifeLinkRepository linkRepository,
                             LifeWorkingRepository workingRepository,
                             LifeOpenLoopService openLoopService,
                             LifeImpressionService impressionService,
                             LifeEntityIndexer entityIndexer,
                             LifeMemoryWriter writer) {
        this.episodeRepository = episodeRepository;
        this.momentRepository = momentRepository;
        this.linkRepository = linkRepository;
        this.workingRepository = workingRepository;
        this.openLoopService = openLoopService;
        this.impressionService = impressionService;
        this.entityIndexer = entityIndexer;
        this.writer = writer;
    }

    /**
     * 按线索召回。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param query        情境文本（可空）
     *
     * @param placeName    当前地点（可空）
     *
     * @return 召回结果（永不为 {@code null}）
     */
    public LifeRecallResult recall(long projectId, String characterRef, String query, String placeName) {
        long now = writer.gameSecondOf(projectId);
        entityIndexer.ensureSynced(projectId, now);
        List<LifeEntityRef> dictionary = entityIndexer.dictionaryOf(projectId);
        LifeCue cue = LifeCueExtractor.extract(query, placeName, now, dictionary);

        List<LifeEpisode> candidates = episodeRepository
                .findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
                        projectId, characterRef, false);
        List<LifeOpenLoop> openLoops = openLoopService.openOf(projectId, characterRef);
        List<LifeWorking> working = activeWorking(projectId, characterRef, now);
        if (candidates.isEmpty() && openLoops.isEmpty() && working.isEmpty()) {
            return LifeRecallResult.empty(cue);
        }

        Map<Long, Set<Long>> linkedEntities = linksOf(candidates);
        Map<Long, LifeOpenLoop> loopsByEpisode = loopsByEpisode(openLoops);
        List<ScoredEpisode> scored = new ArrayList<>();
        for (LifeEpisode episode : candidates) {
            Set<Long> linked = linkedEntities.getOrDefault(episode.getId(), Set.of());
            int matched = countMatched(linked, cue.entityIds());
            boolean placeMatched = placeMatched(cue.placeName(), episode.getPlaceName());
            boolean hasLoop = episode.getId() != null && loopsByEpisode.containsKey(episode.getId());
            double score = LifeRecallScorer.score(episode, matched, placeMatched, hasLoop, now);
            scored.add(new ScoredEpisode(episode, List.of(), score, matched,
                    reasonOf(matched, placeMatched, hasLoop, episode, now)));
        }
        scored.sort(Comparator.comparingDouble(ScoredEpisode::score).reversed());
        List<ScoredEpisode> picked = new ArrayList<>(scored.subList(0, Math.min(budget, scored.size())));
        attachMoments(picked);

        return new LifeRecallResult(cue, List.copyOf(picked), openLoops, impressionsOf(projectId, characterRef, cue),
                working);
    }

    /**
     * 召回并在需要时刷新"最近被想起"。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param query        情境文本（可空）
     *
     * @param placeName    当前地点（可空）
     *
     * @return 召回结果
     */
    public LifeRecallResult recallAndTouch(long projectId, String characterRef, String query, String placeName) {
        LifeRecallResult result = recall(projectId, characterRef, query, placeName);
        List<Long> ids = new ArrayList<>();
        for (ScoredEpisode scored : result.episodes()) {
            if (scored.episode().getId() != null) {
                ids.add(scored.episode().getId());
            }
        }
        writer.recheck(projectId, ids);
        return result;
    }

    private Map<Long, Set<Long>> linksOf(List<LifeEpisode> candidates) {
        List<Long> ids = new ArrayList<>();
        for (LifeEpisode episode : candidates) {
            if (episode.getId() != null) {
                ids.add(episode.getId());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Set<Long>> linked = new HashMap<>();
        for (LifeLink link : linkRepository.findByOwnerTypeAndOwnerIdIn("episode", ids)) {
            linked.computeIfAbsent(link.getOwnerId(), key -> new HashSet<>()).add(link.getEntityId());
        }
        return linked;
    }

    private Map<Long, LifeOpenLoop> loopsByEpisode(List<LifeOpenLoop> loops) {
        Map<Long, LifeOpenLoop> byEpisode = new HashMap<>();
        for (LifeOpenLoop loop : loops) {
            if (loop.getEvidenceEpisodeId() != null) {
                byEpisode.put(loop.getEvidenceEpisodeId(), loop);
            }
        }
        return byEpisode;
    }

    private int countMatched(Set<Long> linked, Set<Long> cueEntities) {
        if (linked.isEmpty() || cueEntities.isEmpty()) {
            return 0;
        }
        int matched = 0;
        for (Long entityId : cueEntities) {
            if (linked.contains(entityId)) {
                matched++;
            }
        }
        return matched;
    }

    private boolean placeMatched(String cuePlace, String episodePlace) {
        return cuePlace != null && episodePlace != null && !cuePlace.isBlank()
                && (cuePlace.contains(episodePlace) || episodePlace.contains(cuePlace));
    }

    private String reasonOf(int matched, boolean placeMatched, boolean hasLoop, LifeEpisode episode, long now) {
        if (matched > 0 || placeMatched) {
            return "cue";
        }
        if (hasLoop) {
            return "open_loop";
        }
        double recency = LifeRecallScorer.recency(episode.getGameSecondEnd() == null ? 0 : episode.getGameSecondEnd(), now);
        return recency >= 0.5 ? "recent" : "important";
    }

    private void attachMoments(List<ScoredEpisode> picked) {
        List<Long> ids = new ArrayList<>();
        for (ScoredEpisode scored : picked) {
            if (scored.episode().getId() != null) {
                ids.add(scored.episode().getId());
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, List<LifeMoment>> byEpisode = new HashMap<>();
        for (LifeMoment moment : momentRepository.findByEpisodeIdInOrderByEpisodeIdAscSeqAsc(ids)) {
            byEpisode.computeIfAbsent(moment.getEpisodeId(), key -> new ArrayList<>()).add(moment);
        }
        for (int i = 0; i < picked.size(); i++) {
            ScoredEpisode scored = picked.get(i);
            List<LifeMoment> moments = byEpisode.getOrDefault(scored.episode().getId(), List.of());
            picked.set(i, new ScoredEpisode(scored.episode(), List.copyOf(moments), scored.score(),
                    scored.matchedEntities(), scored.reason()));
        }
    }

    private List<LifeImpression> impressionsOf(long projectId, String characterRef, LifeCue cue) {
        List<LifeImpression> impressions = new ArrayList<>();
        Set<Long> cueIds = cue.entityIds();
        for (LifeEntityRef entity : entityIndexer.dictionaryOf(projectId)) {
            if (impressions.size() >= IMPRESSION_LIMIT) {
                break;
            }
            if (!"npc".equals(entity.getEntityType()) || entity.getId() == null || !cueIds.contains(entity.getId())) {
                continue;
            }
            impressionService.of(projectId, characterRef, entity.getEntityRef())
                    .ifPresent(impressions::add);
        }
        if (impressions.isEmpty() && cue.text() != null && cue.text().contains("你")) {
            impressionService.of(projectId, characterRef, LifeEntityIndexer.PLAYER_REF)
                    .ifPresent(impressions::add);
        }
        return List.copyOf(impressions);
    }

    private List<LifeWorking> activeWorking(long projectId, String characterRef, long now) {
        List<LifeWorking> active = new ArrayList<>();
        for (LifeWorking item : workingRepository
                .findByProjectIdAndCharacterRefAndStatusOrderByImportanceDescCreatedAtDesc(
                        projectId, characterRef, "active")) {
            if (item.getExpiresGameSecond() != null && item.getExpiresGameSecond() <= now) {
                continue;
            }
            active.add(item);
            if (active.size() >= WORKING_LIMIT) {
                break;
            }
        }
        return List.copyOf(active);
    }
}
