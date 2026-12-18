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

package com.holzyn.actor.domain.character.api;

import com.holzyn.actor.domain.character.dto.RelationGenerateDTO;
import com.holzyn.actor.domain.character.service.CharacterCardService;
import com.holzyn.actor.domain.character.service.CharacterRelationService;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.support.task.TaskRuntime;
import com.holzyn.actor.support.task.TaskSnapshot;
import com.holzyn.actor.support.task.TaskSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task-backed character card and relation generation operations.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CharacterOperationRunController {

    private final CharacterCardService characterCardService;
    private final CharacterRelationService characterRelationService;
    private final TaskRuntime taskRuntime;
    private final IdentityPort identityPort;

    @PostMapping("/worlds/{projectId}/generate-cards/runs")
    public R<TaskSnapshot> generateCards(@PathVariable Long projectId) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("character-cards", userId,
                "project:" + projectId + ":characters", "character-cards:" + projectId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(characterCardService.generateAllCards(projectId))).snapshot());
    }

    @PostMapping("/worlds/{projectId}/character-relations/generate/runs")
    public R<TaskSnapshot> generateRelations(@PathVariable Long projectId,
                                             @RequestBody(required = false) RelationGenerateDTO dto) {
        Long userId = identityPort.currentUserId();
        RelationGenerateDTO request = dto == null
                ? new RelationGenerateDTO("character", null, null, "supplement") : dto;
        TaskSpec spec = TaskSpec.of("character-relations-generate", userId,
                "project:" + projectId + ":character-relations", "character-relations-generate:" + projectId);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(characterRelationService.generate(projectId, request))).snapshot());
    }

    @PostMapping("/worlds/{projectId}/character-relations/{id}/ai-refine/runs")
    public R<TaskSnapshot> refineRelation(@PathVariable Long projectId, @PathVariable Long id) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("character-relation-refine", userId,
                "character-relation:" + id, "character-relation-refine:" + id);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(characterRelationService.aiRefine(projectId, id))).snapshot());
    }

    @PostMapping("/characters/{id}/generate-card/runs")
    public R<TaskSnapshot> generateCard(@PathVariable Long id) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("character-card", userId, "character:" + id, "character-card:" + id);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(characterCardService.generateCard(id))).snapshot());
    }

    @PostMapping("/characters/{id}/card/complete/runs")
    public R<TaskSnapshot> completeCard(@PathVariable Long id) {
        Long userId = identityPort.currentUserId();
        TaskSpec spec = TaskSpec.of("character-card-complete", userId,
                "character:" + id, "character-card-complete:" + id);
        return R.ok(taskRuntime.submit(spec,
                task -> task.complete(characterCardService.completeMissingDims(id))).snapshot());
    }
}
