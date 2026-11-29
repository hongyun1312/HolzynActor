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

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.holzyn.actor.life.memory.entity.LifeDiary;
import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeIdentity;
import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.entity.LifeWorking;
import com.holzyn.actor.life.memory.repository.LifeDiaryRepository;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import com.holzyn.actor.life.memory.repository.LifeImpressionRepository;
import com.holzyn.actor.life.memory.repository.LifeMomentRepository;
import com.holzyn.actor.life.memory.repository.LifeOpenLoopRepository;
import com.holzyn.actor.life.memory.repository.LifeWorkingRepository;
import com.holzyn.actor.life.memory.service.LifeOpenLoopService;
import com.holzyn.actor.shared.dto.MemoryEvidenceView;
import com.holzyn.actor.shared.port.MemoryInspectionPort;

import java.util.ArrayList;
import java.util.List;

/**
 * 生活记忆的自省面：给调试台一份"这个角色记住了什么"的原始视图。
 *
 * <p><b>为什么返回 JSON</b>：健康度、核心块、分页列表都是"报表"，字段由治理口径决定，
 * 而调试前端整块渲染。逐字段钉进契约会把"治理指标怎么算"变成公共 API。</p>
 *
 * <p><b>为什么不在这里做渲染</b>：自省要的是完整性（连模糊的、淡出的、没兑现的都要看到），
 * 而注入要的是取舍。两者混在一起，调试台就再也查不出"为什么这句话没被想起来"。</p>
 */
public class LifeMemoryInspectionAdapter implements MemoryInspectionPort {

    private final LifeEpisodeRepository episodeRepository;

    private final LifeMomentRepository momentRepository;

    private final LifeOpenLoopRepository openLoopRepository;

    private final LifeImpressionRepository impressionRepository;

    private final LifeDiaryRepository diaryRepository;

    private final LifeWorkingRepository workingRepository;

    private final LifeIdentityRepository identityRepository;

    private final LifeOpenLoopService openLoopService;

    private final ObjectMapper mapper;

    public LifeMemoryInspectionAdapter(LifeEpisodeRepository episodeRepository,
                                       LifeMomentRepository momentRepository,
                                       LifeOpenLoopRepository openLoopRepository,
                                       LifeImpressionRepository impressionRepository,
                                       LifeDiaryRepository diaryRepository,
                                       LifeWorkingRepository workingRepository,
                                       LifeIdentityRepository identityRepository,
                                       LifeOpenLoopService openLoopService,
                                       ObjectMapper mapper) {
        this.episodeRepository = episodeRepository;
        this.momentRepository = momentRepository;
        this.openLoopRepository = openLoopRepository;
        this.impressionRepository = impressionRepository;
        this.diaryRepository = diaryRepository;
        this.workingRepository = workingRepository;
        this.identityRepository = identityRepository;
        this.openLoopService = openLoopService;
        this.mapper = mapper;
    }

    @Override
    public String healthJson(Long projectId, Long characterId) {
        ObjectNode root = mapper.createObjectNode();
        if (projectId == null) {
            root.put("scope", "global");
            root.put("note", "生活记忆按项目统计；未选项目时只给出口径说明");
            return root.toString();
        }
        String characterRef = characterId == null ? null : "npc:" + characterId;
        root.put("scope", characterId == null ? "project" : "character");
        root.put("projectId", projectId);
        if (characterRef != null) {
            root.put("characterRef", characterRef);
        }
        ObjectNode counts = root.putObject("counts");
        counts.put("episodes", characterRef == null
                ? episodeRepository.countByProjectIdAndDeleted(projectId, false)
                : episodeRepository.countByProjectIdAndCharacterRefAndDeleted(projectId, characterRef, false));
        counts.put("moments", momentRepository.countByProjectId(projectId));
        counts.put("openLoops", characterRef == null
                ? openLoopRepository.countByProjectIdAndStatus(projectId, "open")
                : openLoopRepository.countByProjectIdAndCharacterRefAndStatus(projectId, characterRef, "open"));
        counts.put("impressions", impressionRepository.countByProjectId(projectId));
        counts.put("diaries", diaryRepository.countByProjectId(projectId));
        counts.put("working", characterRef == null
                ? workingRepository.countByProjectIdAndStatus(projectId, "active")
                : workingRepository.countByProjectIdAndCharacterRefAndStatus(projectId, characterRef, "active"));
        return root.toString();
    }

    @Override
    public List<MemoryEvidenceView> memoriesOfType(Long projectId, Long characterId, String type) {
        if (projectId == null) {
            return List.of();
        }
        List<LifeEpisode> episodes = characterId == null
                ? episodeRepository.findTop200ByProjectIdAndDeletedOrderByGameSecondStartDesc(projectId, false)
                : episodeRepository.findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
                        projectId, "npc:" + characterId, false);
        List<MemoryEvidenceView> rows = new ArrayList<>();
        for (LifeEpisode episode : episodes) {
            if (type != null && !type.isBlank() && !type.equals(episode.getEventKind())) {
                continue;
            }
            rows.add(toEvidence(episode));
        }
        return List.copyOf(rows);
    }

    @Override
    public List<MemoryEvidenceView> projectMemories(long projectId, int limit) {
        int max = limit <= 0 ? 100 : limit;
        List<MemoryEvidenceView> rows = new ArrayList<>();
        for (LifeEpisode episode : episodeRepository
                .findTop200ByProjectIdAndDeletedOrderByGameSecondStartDesc(projectId, false)) {
            if (rows.size() >= max) {
                break;
            }
            rows.add(toEvidence(episode));
        }
        return List.copyOf(rows);
    }

    @Override
    public String coreDetailJson(long projectId, String characterRef) {
        ArrayNode blocks = mapper.createArrayNode();
        for (LifeIdentity identity : identityRepository
                .findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(projectId, characterRef, false)) {
            ObjectNode block = blocks.addObject();
            block.put("blockKey", identity.getBlockKey());
            block.put("blockName", identity.getBlockName());
            block.put("content", identity.getContent());
            block.put("importance", identity.getImportance());
            block.put("version", identity.getVersion());
            block.put("editable", identity.getEditable());
            block.put("updatedAt", identity.getUpdatedAt() == null ? null : identity.getUpdatedAt().toString());
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("characterRef", characterRef);
        root.set("blocks", blocks);
        return root.toString();
    }

    @Override
    public String longTermPageJson(long projectId, String characterRef, int page, int size) {
        List<LifeEpisode> episodes = episodeRepository
                .findTop200ByProjectIdAndCharacterRefAndDeletedOrderByGameSecondStartDesc(
                        projectId, characterRef, false);
        int pageSize = size <= 0 ? 20 : size;
        int pageNo = Math.max(1, page);
        int from = Math.min(episodes.size(), (pageNo - 1) * pageSize);
        int to = Math.min(episodes.size(), from + pageSize);
        ArrayNode list = mapper.createArrayNode();
        for (LifeEpisode episode : episodes.subList(from, to)) {
            ObjectNode row = list.addObject();
            row.put("id", episode.getId());
            row.put("title", episode.getTitle());
            row.put("summary", episode.getSummary());
            row.put("eventKind", episode.getEventKind());
            row.put("placeName", episode.getPlaceName());
            row.put("gameSecondStart", episode.getGameSecondStart());
            row.put("gameDay", episode.getGameDay());
            row.put("importance", episode.getImportance());
            row.put("certainty", episode.getCertainty());
            row.put("status", episode.getStatus());
            row.put("accessCount", episode.getAccessCount());
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("total", episodes.size());
        root.put("page", pageNo);
        root.put("size", pageSize);
        root.set("list", list);
        return root.toString();
    }

    @Override
    public String workingJson(long projectId, String characterRef, int limit) {
        int max = limit <= 0 ? 20 : limit;
        ArrayNode items = mapper.createArrayNode();
        List<LifeWorking> working = workingRepository
                .findByProjectIdAndCharacterRefAndStatusOrderByImportanceDescCreatedAtDesc(
                        projectId, characterRef, "active");
        for (LifeWorking item : working) {
            if (items.size() >= max) {
                break;
            }
            ObjectNode row = items.addObject();
            row.put("id", item.getId());
            row.put("itemType", item.getItemType());
            row.put("content", item.getContent());
            row.put("importance", item.getImportance());
            row.put("source", item.getSource());
            row.put("expiresGameSecond", item.getExpiresGameSecond());
        }
        return items.toString();
    }

    /**
     * 未完成事项的调试视图（自省页"还欠着什么"）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return JSON 数组
     */
    public String openLoopJson(long projectId, String characterRef) {
        ArrayNode items = mapper.createArrayNode();
        for (LifeOpenLoop loop : openLoopService.openOf(projectId, characterRef)) {
            ObjectNode row = items.addObject();
            row.put("id", loop.getId());
            row.put("kind", loop.getKind());
            row.put("withName", loop.getWithName());
            row.put("what", loop.getWhat());
            row.put("dueGameSecond", loop.getDueGameSecond());
            row.put("salience", loop.getSalience());
        }
        return items.toString();
    }

    /**
     * 有向印象的调试视图。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return JSON 数组
     */
    public String impressionJson(long projectId, String characterRef) {
        ArrayNode items = mapper.createArrayNode();
        for (LifeImpression impression : impressionRepository
                .findByProjectIdAndSubjectRefOrderByGameSecondDesc(projectId, characterRef)) {
            ObjectNode row = items.addObject();
            row.put("targetRef", impression.getTargetRef());
            row.put("mood", impression.getMood());
            row.put("impact", impression.getImpact());
            row.put("eventText", impression.getEventText());
            row.put("carriedText", impression.getCarriedText());
            row.put("certainty", impression.getCertainty());
        }
        return items.toString();
    }

    /**
     * 日记的调试视图。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return JSON 数组
     */
    public String diaryJson(long projectId, String characterRef) {
        ArrayNode items = mapper.createArrayNode();
        for (LifeDiary diary : diaryRepository
                .findTop7ByProjectIdAndCharacterRefOrderByGameDayDesc(projectId, characterRef)) {
            ObjectNode row = items.addObject();
            row.put("gameDay", diary.getGameDay());
            row.put("mood", diary.getMood());
            row.put("unresolvedCount", diary.getUnresolvedCount());
            row.put("text", diary.getText());
        }
        return items.toString();
    }

    private MemoryEvidenceView toEvidence(LifeEpisode episode) {
        return new MemoryEvidenceView(episode.getId(), episode.getEventKind(), episode.getSummary(),
                episode.getImportance(), episode.getCreatedAt(), episode.getLastRecallAt(),
                episode.getSourceType());
    }
}
