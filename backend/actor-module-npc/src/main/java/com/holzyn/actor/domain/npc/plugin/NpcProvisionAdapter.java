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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.character.dto.RelationBatchDTO;
import com.holzyn.actor.domain.character.dto.RelationGenerateDTO;
import com.holzyn.actor.domain.character.service.CharacterRelationService;
import com.holzyn.actor.domain.character.service.RelationConsistencyService;
import com.holzyn.actor.domain.character.vo.RelationDraftVO;
import com.holzyn.actor.domain.crowd.dto.OrdinaryNpcDTO;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import com.holzyn.actor.domain.crowd.vo.FieldDictPreviewVO;
import com.holzyn.actor.domain.crowd.vo.FieldDictVO;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcDraftVO;
import com.holzyn.actor.shared.dto.character.FieldDictSummary;
import com.holzyn.actor.shared.dto.character.OrdinaryNpcDraft;
import com.holzyn.actor.shared.dto.character.RelationConsistencySummary;
import com.holzyn.actor.shared.dto.character.RelationGenerationSummary;
import com.holzyn.actor.shared.port.character.NpcProvisionPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link NpcProvisionPort}: translates the four world-init seeding steps into the
 * crowd and relation services, and keeps the internal VOs inside the module.
 *
 * The draft path collects what the provider streams: {@code generateStream} delivers drafts only
 * through a callback, so the adapter forwards each one to the caller and accumulates them at the
 * same time. Both outputs matter -- the caller logs per draft and decides whether to save at all on
 * the batch.
 *
 * Drafts are translated twice on purpose: {@code OrdinaryNpcDraftVO} is the render shape and
 * {@code OrdinaryNpcDTO} the write shape, and the contract record between them is neither. Sharing
 * one type would make a field rename on either side break the other.
 *
 * The relation step chains {@code generate} and {@code batchSave} because the world-init caller
 * consumes no drafts: it only wants "how many inferred, how many inserted". An empty draft list
 * returns (0, 0) without calling {@code batchSave}, since scoring zero relations must not clear the
 * project's relation table.
 */
public class NpcProvisionAdapter implements NpcProvisionPort {

    private static final String FIELD_RACE = OrdinaryNpcService.FIELD_RACE;

    private static final String FIELD_AFFILIATION = OrdinaryNpcService.FIELD_AFFILIATION;

    private static final String FIELD_OCCUPATION = OrdinaryNpcService.FIELD_OCCUPATION;

    private static final String MODE_REBUILD = "rebuild";

    private static final String MODE_SUPPLEMENT = "supplement";

    private static final String SCOPE_PROJECT = "project";

    private final OrdinaryNpcService ordinaryNpcService;

    private final CharacterRelationService relationService;

    private final RelationConsistencyService consistencyService;

    public NpcProvisionAdapter(OrdinaryNpcService ordinaryNpcService, CharacterRelationService relationService,
                               RelationConsistencyService consistencyService) {
        this.ordinaryNpcService = ordinaryNpcService;
        this.relationService = relationService;
        this.consistencyService = consistencyService;
    }

    @Override
    public boolean hasFieldDict(long projectId) {
        Map<String, List<FieldDictVO>> dict = ordinaryNpcService.fieldDict(projectId);
        if (dict == null) {
            return false;
        }
        return !dict.getOrDefault(FIELD_RACE, List.of()).isEmpty()
                && !dict.getOrDefault(FIELD_AFFILIATION, List.of()).isEmpty();
    }

    @Override
    public FieldDictSummary generateAndSaveFieldDict(long projectId) {
        FieldDictPreviewVO preview = ordinaryNpcService.generateFieldDict(projectId);
        ordinaryNpcService.saveFieldDict(projectId, preview);
        Map<String, List<FieldDictVO>> fields = preview.fields() == null ? Map.of() : preview.fields();
        return new FieldDictSummary(
                sizeOf(fields, FIELD_RACE),
                sizeOf(fields, FIELD_AFFILIATION),
                sizeOf(fields, FIELD_OCCUPATION),
                preview.primaryField(),
                preview.secondaryField());
    }

    @Override
    public List<OrdinaryNpcDraft> generateDrafts(long projectId, int count, ProgressListener listener) {
        List<OrdinaryNpcDraft> collected = new ArrayList<>();
        ordinaryNpcService.generateStream(projectId, count, new OrdinaryNpcService.GenerateProgress() {
            @Override
            public void onStart(int total, int batchSize) {
                if (listener != null) {
                    listener.onStart(total, batchSize);
                }
            }

            @Override
            public void onNpc(OrdinaryNpcDraftVO draft, int index) {
                OrdinaryNpcDraft translated = toDraft(draft);
                collected.add(translated);
                if (listener != null) {
                    listener.onDraft(translated, index);
                }
            }

            @Override
            public void onDone(int total, int generated, int failedBatches) {
                if (listener != null) {
                    listener.onDone(total, generated, failedBatches);
                }
            }
        });
        return collected;
    }

    @Override
    public int saveDrafts(long projectId, List<OrdinaryNpcDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) {
            return 0;
        }
        List<OrdinaryNpcDTO> dtos = new ArrayList<>(drafts.size());
        for (OrdinaryNpcDraft d : drafts) {
            dtos.add(new OrdinaryNpcDTO(d.name(), d.gender(), d.race(), d.subRace(), d.age(),
                    d.affiliation(), d.location(), d.occupation(), d.detail()));
        }
        return ordinaryNpcService.batchSave(projectId, dtos);
    }

    @Override
    public RelationGenerationSummary generateProjectRelations(long projectId, boolean rebuild) {
        String mode = rebuild ? MODE_REBUILD : MODE_SUPPLEMENT;
        List<RelationDraftVO> drafts = relationService.generate(projectId,
                new RelationGenerateDTO(SCOPE_PROJECT, null, null, mode));
        if (drafts == null || drafts.isEmpty()) {
            return new RelationGenerationSummary(0, 0);
        }
        Map<String, Object> saved = relationService.batchSave(projectId,
                new RelationBatchDTO(mode, null, null, drafts));
        int added = 0;
        if (saved != null) {
            Object value = saved.get("added");
            if (value instanceof Number number) {
                added = number.intValue();
            }
        }
        return new RelationGenerationSummary(drafts.size(), added);
    }

    @Override
    public RelationConsistencySummary reconcileRelations(long projectId) {
        return consistencyService.reconcile(projectId);
    }

    private static OrdinaryNpcDraft toDraft(OrdinaryNpcDraftVO d) {
        return new OrdinaryNpcDraft(d.name(), d.gender(), d.race(), d.subRace(), d.age(),
                d.affiliation(), d.location(), d.occupation(), d.detail());
    }

    private static int sizeOf(Map<String, List<FieldDictVO>> fields, String key) {
        List<FieldDictVO> list = fields.get(key);
        return list == null ? 0 : list.size();
    }
}
