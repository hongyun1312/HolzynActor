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
import com.holzyn.actor.life.memory.entity.LifeIdentity;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import com.holzyn.actor.life.memory.service.LifeMemoryRenderer;
import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.life.memory.service.LifeRecallService;
import com.holzyn.actor.shared.dto.CoreMemoryView;
import com.holzyn.actor.shared.dto.MemoryEntryView;
import com.holzyn.actor.shared.dto.MemoryEvidenceView;
import com.holzyn.actor.shared.port.MemoryQueryPort;

import java.util.ArrayList;
import java.util.List;

/**
 * 生活记忆的读面实现。
 *
 * <p><b>为什么把"注入文本"也放在这里</b>：注入要按本轮消息做情境召回、按预算裁剪、按确信度
 * 换措辞，这三件事都是记忆域的策略。让调用方拿列表自己拼，同一批记忆会在对话、决策、主动搭话
 * 三条链路里长出三种口吻。</p>
 *
 * <p><b>历史口径</b>：{@code memoriesOfCharacter} / {@code projectMemories} 按时间倒序、
 * {@code coreMemoriesOf} 按重要度倒序——这三条顺序是既有调用方依赖的语义，本实现照旧。</p>
 */
public class LifeMemoryQueryAdapter implements MemoryQueryPort {

    /** 读面默认返回条数。 */
    private static final int DEFAULT_LIMIT = 50;

    private final LifeMemoryWriter writer;

    private final LifeRecallService recallService;

    private final LifeMemoryRenderer renderer;

    private final LifeEpisodeRepository episodeRepository;

    private final LifeIdentityRepository identityRepository;

    public LifeMemoryQueryAdapter(LifeMemoryWriter writer, LifeRecallService recallService,
                                  LifeMemoryRenderer renderer, LifeEpisodeRepository episodeRepository,
                                  LifeIdentityRepository identityRepository) {
        this.writer = writer;
        this.recallService = recallService;
        this.renderer = renderer;
        this.episodeRepository = episodeRepository;
        this.identityRepository = identityRepository;
    }

    @Override
    public List<MemoryEntryView> memoriesOfCharacter(long projectId, String characterRef) {
        List<MemoryEntryView> entries = new ArrayList<>();
        for (LifeEpisode episode : episodeRepository
                .findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
                        projectId, characterRef, false)) {
            entries.add(toEntry(episode));
        }
        return List.copyOf(entries);
    }

    @Override
    public List<MemoryEntryView> projectMemories(long projectId) {
        List<MemoryEntryView> entries = new ArrayList<>();
        for (LifeEpisode episode : episodeRepository
                .findTop200ByProjectIdAndCharacterRefIsNullAndDeletedOrderByGameSecondStartDesc(projectId, false)) {
            entries.add(toEntry(episode));
        }
        return List.copyOf(entries);
    }

    @Override
    public List<CoreMemoryView> coreMemoriesOf(long projectId, String characterRef) {
        List<CoreMemoryView> blocks = new ArrayList<>();
        for (LifeIdentity identity : identityRepository
                .findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(projectId, characterRef, false)) {
            blocks.add(new CoreMemoryView(identity.getId(), identity.getCharacterRef(), identity.getBlockKey(),
                    identity.getBlockName(), identity.getContent(), identity.getImportance()));
        }
        return List.copyOf(blocks);
    }

    @Override
    public List<MemoryEntryView> retrieve(long projectId, String characterRef, String query, int topK) {
        int limit = topK <= 0 ? DEFAULT_LIMIT : topK;
        List<MemoryEntryView> entries = new ArrayList<>();
        for (ScoredEpisode scored : recallService.recall(projectId, characterRef, query, null).episodes()) {
            if (entries.size() >= limit) {
                break;
            }
            entries.add(toEntry(scored.episode()));
        }
        return List.copyOf(entries);
    }

    @Override
    public String promptContextOf(Long userId, Long projectId, Long characterId, String query,
                                  List<String> excludeTexts) {
        if (projectId == null || characterId == null) {
            return "";
        }
        return stripExcluded(renderer.promptSegment(projectId, "npc:" + characterId, query, null), excludeTexts);
    }

    @Override
    public String promptContextByRef(Long userId, Long projectId, String characterRef, String query,
                                     List<String> excludeTexts) {
        if (projectId == null || characterRef == null) {
            return "";
        }
        return stripExcluded(renderer.promptSegment(projectId, characterRef, query, null), excludeTexts);
    }

    @Override
    public String coreSegmentOf(long projectId, String characterRef) {
        return renderer.coreSegment(projectId, characterRef);
    }

    @Override
    public String conversationSummaryOf(long projectId, long characterId) {
        return renderer.diaryContext(projectId, "npc:" + characterId);
    }

    @Override
    public long countOfType(long projectId, long characterId, String type) {
        String characterRef = "npc:" + characterId;
        if (type == null || type.isBlank()) {
            return episodeRepository.countByProjectIdAndCharacterRefAndDeleted(projectId, characterRef, false);
        }
        return episodeRepository.countByProjectIdAndCharacterRefAndEventKindAndDeleted(
                projectId, characterRef, type, false);
    }

    @Override
    public List<MemoryEvidenceView> memoriesOf(long projectId, String characterRef, String type, int limit) {
        List<MemoryEvidenceView> evidence = new ArrayList<>();
        int max = limit <= 0 ? DEFAULT_LIMIT : limit;
        for (LifeEpisode episode : episodeRepository
                .findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
                        projectId, characterRef, false)) {
            if (type != null && !type.isBlank() && !type.equals(episode.getEventKind())) {
                continue;
            }
            if (evidence.size() >= max) {
                break;
            }
            evidence.add(new MemoryEvidenceView(episode.getId(), episode.getEventKind(), episode.getSummary(),
                    episode.getImportance(), episode.getCreatedAt(), episode.getLastRecallAt(),
                    episode.getSourceType()));
        }
        return List.copyOf(evidence);
    }

    /**
     * 当前游戏秒（诊断用）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏秒
     */
    public long gameSecondOf(long projectId) {
        return writer.gameSecondOf(projectId);
    }

    private MemoryEntryView toEntry(LifeEpisode episode) {
        return new MemoryEntryView(episode.getId(), characterIdOf(episode.getCharacterRef()),
                episode.getCharacterRef(), episode.getEventKind(), episode.getSummary(),
                episode.getImportance(), episode.getAccessCount());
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

    private String stripExcluded(String text, List<String> excludeTexts) {
        if (text == null || text.isEmpty() || excludeTexts == null || excludeTexts.isEmpty()) {
            return text == null ? "" : text;
        }
        StringBuilder kept = new StringBuilder();
        for (String line : text.split("\n")) {
            if (isExcluded(line, excludeTexts)) {
                continue;
            }
            if (kept.length() > 0) {
                kept.append('\n');
            }
            kept.append(line);
        }
        return kept.toString();
    }

    private boolean isExcluded(String line, List<String> excludeTexts) {
        for (String exclude : excludeTexts) {
            if (exclude != null && !exclude.isBlank() && line.contains(exclude.trim())) {
                return true;
            }
        }
        return false;
    }
}
