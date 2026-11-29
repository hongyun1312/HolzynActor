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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.recall.LifeLexicon;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.life.memory.service.LifeRecallService;
import com.holzyn.actor.shared.dto.ConsolidateCommand;
import com.holzyn.actor.shared.dto.MemoryBriefView;
import com.holzyn.actor.shared.dto.MemoryHit;
import com.holzyn.actor.shared.dto.MemoryQuery;
import com.holzyn.actor.shared.dto.MemoryWrite;
import com.holzyn.actor.shared.port.MemoryPort;

import java.util.ArrayList;
import java.util.List;

/**
 * 生活记忆的写面实现。
 *
 * <p><b>契约到领域的翻译</b>：契约里的"观察"在生活记忆里是一段经历加若干时刻；"里程碑"
 * 是不参与淡出的长期事实；"工作项/计划/反思"各有自己的生命周期。因此每个契约方法都直接落到
 * 对应领域写入，而不是塞进同一张表用类型字段区分。</p>
 *
 * <p><b>刻意留空的方法</b>：对话沉淀、回合后抽取、空闲补抽、证据降级——这几件事在旧实现里是
 * 为了把"对话流水"加工成记忆；生活记忆在观察写入时就已经完成了同样的加工（分情节、抽未完成、
 * 记印象），因此这些入口不再重复劳动。留空不是未实现，而是这条实现里没有第二个加工阶段。</p>
 */
public class LifeMemoryPortAdapter implements MemoryPort {

    private final LifeMemoryWriter writer;

    private final LifeRecallService recallService;

    private final LifeEpisodeRepository episodeRepository;

    public LifeMemoryPortAdapter(LifeMemoryWriter writer, LifeRecallService recallService,
                                 LifeEpisodeRepository episodeRepository) {
        this.writer = writer;
        this.recallService = recallService;
        this.episodeRepository = episodeRepository;
    }

    @Override
    public void recordObservation(MemoryWrite write) {
        writer.recordObservation(write);
    }

    @Override
    public List<MemoryHit> retrieve(MemoryQuery query) {
        if (query == null) {
            return List.of();
        }
        int topK = query.topK() <= 0 ? 5 : query.topK();
        List<MemoryHit> hits = new ArrayList<>();
        for (ScoredEpisode scored : recallService
                .recall(query.projectId(), query.characterRef(), query.text(), null).episodes()) {
            if (hits.size() >= topK) {
                break;
            }
            LifeEpisode episode = scored.episode();
            if (episode.getId() == null) {
                continue;
            }
            hits.add(new MemoryHit(episode.getId(), episode.getSummary(),
                    episode.getImportance() == null ? 3 : episode.getImportance(),
                    episode.getEventKind(), scored.score()));
        }
        return List.copyOf(hits);
    }

    @Override
    public void consolidate(ConsolidateCommand command) {
        // 观察写入时已按情节聚合，这里没有第二个加工阶段；保留入口以维持契约形状。
    }

    @Override
    public void recordMilestone(long projectId, long characterId, String content, int importance) {
        writer.recordMilestone(projectId, characterId, content, importance);
    }

    @Override
    public List<MemoryBriefView> summariesOf(long projectId) {
        List<MemoryBriefView> summaries = new ArrayList<>();
        for (LifeEpisode episode : episodeRepository
                .findTop200ByProjectIdAndEventKindInAndDeletedOrderByGameSecondStartDesc(
                        projectId, List.of("milestone", "diary"), false)) {
            summaries.add(new MemoryBriefView(episode.getId() == null ? 0 : episode.getId(),
                    characterIdOf(episode.getCharacterRef()), episode.getSummary(), episode.getCreatedAt()));
        }
        return List.copyOf(summaries);
    }

    @Override
    public boolean isSleepAction(String actionText) {
        return LifeLexicon.isSleepAction(actionText);
    }

    @Override
    public boolean onSleepAction(long projectId, String characterRef, Long gameSecond) {
        long now = gameSecond == null ? writer.gameSecondOf(projectId) : gameSecond;
        return writer.onSleep(projectId, characterRef, now);
    }

    @Override
    public void recordWorkingTask(long projectId, String characterRef, String content, Integer importanceHint) {
        writer.recordWorking(projectId, characterRef, "intention", content, importanceHint, "task", null);
    }

    @Override
    public void recordPlan(long projectId, String characterRef, String content, Integer importance) {
        writer.recordPlan(projectId, characterRef, content, importance);
    }

    @Override
    public void recordReflection(long projectId, String characterRef, String content, Integer importance,
                                 List<Long> evidenceIds) {
        writer.recordReflection(projectId, characterRef, content, importance, evidenceIds);
    }

    @Override
    public void recheckMemories(long projectId, List<Long> memoryIds) {
        writer.recheck(projectId, memoryIds);
    }

    @Override
    public void selfEditFromReflection(Long userId, Long projectId, String characterRef, String reflectionContext) {
        writer.recordReflection(projectId, characterRef, reflectionContext, 4, List.of());
    }

    @Override
    public void consolidateConversation(long conversationId, Long userId, boolean forceSummary) {
        // 对话内容在每一轮以观察写入时已进入情节，无需再次沉淀。
    }

    @Override
    public void extractAfterRound(long conversationId, Long userId) {
        // 同上：抽取发生在观察写入路径，不依赖会话回扫。
    }

    @Override
    public void maybeExtractAfterIdle(long conversationId, Long userId) {
        // 同上。
    }

    @Override
    public void downgradeEvidence(long projectId, String characterRef, List<Long> memoryIds) {
        // 生活记忆用"淡出状态"表达遗忘，不做归档表搬运；证据 ID 的降级由淡出规则统一处理。
    }

    @Override
    public int batchConsolidate(Long projectId, Long gameHour) {
        if (projectId == null || gameHour == null) {
            return 0;
        }
        return writer.batchConsolidate(projectId, gameHour);
    }

    private Long characterIdOf(String characterRef) {
        if (characterRef == null || !characterRef.startsWith("npc:")) {
            return null;
        }
        try {
            return Long.parseLong(characterRef.substring(4));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
