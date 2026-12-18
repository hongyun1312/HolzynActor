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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.dto.RelationSlotDraft;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores the relation web a character task produced, resolving its anchors to characters.
 *
 * The step is deliberately soft. A world without a relation web is still a world: the resident
 * fill step simply finds no slots and generates ordinary people instead of missing relatives. So a
 * web that cannot be read, or an anchor whose character was never created, is reported in the node
 * output and does not fail the task that has already paid for the whole cast.
 *
 * Names are resolved through the character contract rather than by reading the character table:
 * world generation does not own that table, and the lookup already answers "is there a live
 * character with this name in this project".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationWebPersistService {

    /** Output variable of the relation web agent node. */
    public static final String VAR_RELATION_WEB_OUTPUT = "agent_relation_web_output";

    /** Median adult age used when the roster failed to state one, so a band can still be derived. */
    static final int AGE_FALLBACK = 30;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ActorWorldgenTaskRepository taskRepository;

    private final WorldGenCharacterService characterService;

    private final CharacterQueryPort characterQueryPort;

    private final RelationWebStoreService store;

    /**
     * Reads the web output of a task, resolves its anchors and stores edges plus slots.
     *
     * Edges keep names, because the relation table is filled later by the consistency step; slots
     * need the anchor's character id, which is why this step runs after the cast has been persisted.
     */
    @Transactional
    public Map<String, Object> persistRelationWeb(Long taskId) {
        ActorWorldgenTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BizException(404, "任务不存在：" + taskId));
        long projectId = task.getProjectId();
        String rosterJson = characterService.latestOutput(task, WorldGenCharacterService.VAR_ROSTER_OUTPUT);
        if (rosterJson == null || rosterJson.isBlank()) {
            return soft("角色阵容还没有成功产物，本世界没有关系网");
        }
        String webJson = characterService.latestOutput(task, VAR_RELATION_WEB_OUTPUT);
        if (webJson == null || webJson.isBlank()) {
            return soft("关系网节点没有成功产物，本世界没有关系网");
        }
        List<RelationWebParser.CastMember> cast = castOf(rosterJson);
        RelationWebParser.Parsed parsed = RelationWebParser.parse(webJson, cast);

        List<RelationSlotDraft> drafts = new ArrayList<>(parsed.slots().size());
        int unresolved = 0;
        for (RelationWebParser.ParsedSlot slot : parsed.slots()) {
            CharacterProfileView anchor = characterQueryPort.profileByName(projectId, slot.anchorName());
            if (anchor == null || anchor.characterId() == null) {
                unresolved++;
                log.warn("[relation-web] 锚点角色不存在，槽位跳过：project={}，anchor={}，code={}",
                        projectId, slot.anchorName(), slot.relationCode());
                continue;
            }
            drafts.add(new RelationSlotDraft(
                    anchor.characterId(),
                    slot.relationCode(),
                    slot.slotIndex(),
                    slot.required(),
                    slot.displayRole(),
                    slot.hintGender(),
                    slot.ageMin(),
                    slot.ageMax(),
                    slot.hintOccupation(),
                    slot.hintAffiliation(),
                    slot.hintLocation(),
                    slot.note(),
                    slot.cohabit()));
        }

        int storable = store.saveWeb(projectId, taskId, RelationWebStoreService.SOURCE_WORKFLOW,
                parsed.edges(), drafts);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("persisted", true);
        out.put("edges", parsed.edges().size());
        out.put("slots", storable);
        out.put("droppedEdges", parsed.droppedEdges());
        out.put("droppedSlots", parsed.droppedSlots());
        out.put("thinAnchors", parsed.thinAnchors());
        out.put("unresolvedAnchors", unresolved);
        log.info("[relation-web] 关系网落库：task={}，project={}，边 {} 条，槽位 {} 个（丢弃边 {} / 槽位 {}，"
                        + "锚点缺失 {}，薄锚点 {}）",
                taskId, projectId, parsed.edges().size(), storable, parsed.droppedEdges(),
                parsed.droppedSlots(), unresolved, parsed.thinAnchors());
        return out;
    }

    /**
     * Cast list read from the roster output: names, ages and genders, the three fields the rules use.
     *
     * Package private because the agent node needs the same cast to decide whether the web left a
     * character with too few ties, and two cast readers would eventually disagree about an age.
     */
    static List<RelationWebParser.CastMember> castOf(String rosterJson) {
        List<RelationWebParser.CastMember> cast = new ArrayList<>();
        JsonNode root;
        try {
            root = MAPPER.readTree(rosterJson);
        } catch (RuntimeException e) {
            log.warn("[relation-web] 阵容产物无法解析，关系网按空处理：{}", e.getMessage());
            return cast;
        }
        for (JsonNode item : root.path(WorldGenSchemaValidator.ROSTER_KEY)) {
            String name = item.path("name").asText("").trim();
            if (name.isEmpty()) {
                continue;
            }
            int age = parseAge(item.path("age").asText(""));
            if (age < 0) {
                log.warn("[relation-web] 阵容未写年龄，按 {} 岁推导关系年龄：project cast={}", AGE_FALLBACK, name);
                age = AGE_FALLBACK;
            }
            cast.add(new RelationWebParser.CastMember(name, age, item.path("gender").asText("").trim()));
        }
        return cast;
    }

    /** First number in the age text ("25", "40~50", "35 岁"), or -1 when it carries none. */
    static int parseAge(String text) {
        if (text == null || text.isBlank()) {
            return -1;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\d+").matcher(text);
        if (!matcher.find()) {
            return -1;
        }
        String digits = matcher.group();
        try {
            return Integer.parseInt(digits.substring(0, Math.min(3, digits.length())));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Map<String, Object> soft(String reason) {
        log.warn("[relation-web] 关系网未落库：{}", reason);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("persisted", false);
        out.put("reason", reason);
        return out;
    }
}
