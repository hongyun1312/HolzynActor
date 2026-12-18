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

package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.project.service.WorkflowLog;
import com.holzyn.actor.domain.project.service.WorldInitService;
import com.holzyn.actor.domain.project.vo.WorldInitResultVO;
import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import com.holzyn.actor.shared.dto.project.WorldInitResult;
import com.holzyn.actor.shared.port.world.WorkflowProgress;
import com.holzyn.actor.shared.port.project.WorldLifecyclePort;
import com.holzyn.actor.shared.view.ContentLanguage;
import com.holzyn.actor.shared.view.WorldCategory;

/**
 * Transitional implementation of the world lifecycle contract (folded away with the rest of
 * the project module).
 *
 * Progress is a translated callback rather than {@code WorkflowLog}: that type is project-internal
 * (project import and parsing use it too), and exporting it through the contract would leak a
 * project shape. The translation is one-to-one and thin enough to check line by line, so the
 * worldgen progress bar and the project import progress bar can diverge later without touching it.
 *
 * A null progress is accepted: manual re-runs (ops, tests) push nothing, and checking for null at the
 * boundary once beats doing it at every call inside the implementation.
 */
public class WorldLifecyclePortAdapter implements WorldLifecyclePort {

    /** World initialization service (the six-step pipeline). */
    private final WorldInitService worldInitService;

    /** Registry index writer; the only write entry for the gallery classification snapshot. */
    private final WorldIndexDao indexDao;

    public WorldLifecyclePortAdapter(WorldInitService worldInitService, WorldIndexDao indexDao) {
        this.worldInitService = worldInitService;
        this.indexDao = indexDao;
    }

    @Override
    public WorldInitResult runInit(long userId, long projectId, boolean rebuild, WorkflowProgress progress) {
        WorldInitResultVO vo = worldInitService.runInit(userId, projectId, rebuild, adapt(progress));
        return new WorldInitResult(vo.projectId(), vo.locations(), vo.cast(), vo.cards(), vo.npcs(),
                vo.relations(), vo.gameTimeText(), vo.vectorized());
    }

    @Override
    public void recordClassification(long projectId, String genre, String worldMode) {
        // The index column keeps the Chinese label, and coalesce treats null as "leave it alone";
        // an empty string would wipe the column, so null must stay null.
        String label = genre == null ? null : WorldCategory.labelOf(genre, ContentLanguage.DEFAULT);
        indexDao.updateClassification(projectId, label, worldMode);
    }

    /**
     * Contract callback to domain callback; a null progress becomes a no-op implementation.
     *
     * @param progress contract progress callback, may be null
     *
     * @return domain callback, never null
     */
    private static WorkflowLog adapt(WorkflowProgress progress) {
        if (progress == null) {
            return new WorkflowLog() {
                @Override
                public void info(String message) {
                    // Nothing to push: a manual re-run only writes the backend log, done by WorldInitService.
                }

                @Override
                public void stage(String name, int index, int total) {
                    // Same as above.
                }
            };
        }
        return new WorkflowLog() {
            @Override
            public void info(String message) {
                progress.info(message);
            }

            @Override
            public void stage(String name, int index, int total) {
                progress.stage(name, index, total);
            }
        };
    }
}
