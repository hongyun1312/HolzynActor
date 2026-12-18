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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.FamilyGenesisService;
import com.holzyn.actor.shared.dto.growth.FamilyGenesisView;
import com.holzyn.actor.shared.dto.growth.LineageEdgeView;
import com.holzyn.actor.shared.port.growth.GrowthLineagePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * Read side of the lineage edges, transitional shape (closes it with the growth artifact).
 *
 * A failed read degrades to an empty list. The consumer (the family dimension of the relation topology) has
 * already defined "lineage unreadable" as "that dimension is empty": one character graph must not answer 500
 * because a lineage query failed. This matches the legacy behaviour of returning an empty map from a catch
 * block.
 */
public class GrowthLineagePortAdapter implements GrowthLineagePort {

    private final ObjectProvider<ActorGrowthLineageRepository> repositoryProvider;

    /** Archive service, may be absent: a trimmed assembly degrades the pass to an empty result. */
    private final ObjectProvider<FamilyGenesisService> familyGenesisProvider;

    /**
     * Constructor.
     *
     * @param repositoryProvider lineage repository, may be absent
     *
     * @param familyGenesisProvider archive service, may be absent
     */
    public GrowthLineagePortAdapter(ObjectProvider<ActorGrowthLineageRepository> repositoryProvider,
                                    ObjectProvider<FamilyGenesisService> familyGenesisProvider) {
        this.repositoryProvider = repositoryProvider;
        this.familyGenesisProvider = familyGenesisProvider;
    }

    @Override
    public List<LineageEdgeView> edgesOfProject(long projectId) {
        ActorGrowthLineageRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null) {
            return List.of();
        }
        List<ActorGrowthLineage> rows;
        try {
            rows = repository.findByProjectIdOrderByIdAsc(projectId);
        } catch (Exception e) {
            return List.of();
        }
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<LineageEdgeView> out = new ArrayList<>(rows.size());
        for (ActorGrowthLineage row : rows) {
            if (row == null) {
                continue;
            }
            out.add(new LineageEdgeView(row.getFromRef(), row.getToRef(), row.getActive()));
        }
        return out;
    }

    @Override
    public FamilyGenesisView ensureFamilyArchive(Long userId, long projectId, Long gameSecond) {
        FamilyGenesisService service = familyGenesisProvider.getIfAvailable();
        if (service == null) {
            return FamilyGenesisView.EMPTY;
        }
        try {
            FamilyGenesisService.Result r = service.ensureProfileAndGenome(userId, projectId, gameSecond);
            if (r == null) {
                return FamilyGenesisView.EMPTY;
            }
            return new FamilyGenesisView(r.profilesFixed(), r.families(), r.marriages(),
                    r.parentEdges(), r.genomes());
        } catch (Exception e) {
            // The initialisation flow defines a failed archive as "this step degrades", not as a failed world
            return FamilyGenesisView.EMPTY;
        }
    }
}
