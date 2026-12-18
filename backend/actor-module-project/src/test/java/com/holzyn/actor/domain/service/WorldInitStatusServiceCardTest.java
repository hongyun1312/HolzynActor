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

package com.holzyn.actor.domain.service;

import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.service.WorldInitStatusService;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Satisfaction of the "character cards" step: archives ({@code persona_json}) decide it, not rows.
 *
 * <p>Worth its own test because the step once asked only "does the project have characters", which the
 * previous step always satisfies, so it was skipped as done in every run — 7 of 12 characters ended up
 * without an archive.</p>
 *
 * <p>The second thing pinned here is the population: only cast characters count. Counting ordinary
 * residents let a <b>later</b> step un-finish this one, and every step behind it then failed its gate
 * with "finish step 4 first" while retrying that step changed nothing.</p>
 */
@ExtendWith(MockitoExtension.class)
class WorldInitStatusServiceCardTest {

    @Mock
    private WorldSeedPort worldSeedPort;
    @Mock
    private LocationQueryPort worldLocationRepository;
    @Mock
    private CharacterQueryPort characterRepository;
    @Mock
    private WorldRuntimePort worldRuntimePort;

    private WorldInitStatusService service;

    private static final long PROJECT = 7L;

    @BeforeEach
    void setUp() {
        service = new WorldInitStatusService(worldSeedPort, worldLocationRepository, characterRepository,
                worldRuntimePort, null);
    }

    /** A view carrying only the fields this judgement reads. */
    private static CharacterProfileView view(long id, String persona, String type) {
        return new CharacterProfileView(id, "角色" + id, null, null, null, null, null, null, 1, false,
                persona, null, type, null, null, null, null, null, false, false, PROJECT, null, false);
    }

    private static CharacterProfileView cast(long id, String persona) {
        return view(id, persona, "special");
    }

    private static CharacterProfileView resident(long id, String persona) {
        return view(id, persona, "common");
    }

    /** The player avatar: typed special, no archive of its own. */
    private static CharacterProfileView player(long id) {
        return new CharacterProfileView(id, "玩家", null, null, null, null, null, null, 5, false,
                null, null, "special", null, null, null, null, null, false, true, PROJECT, null, false);
    }

    private void castMembers(CharacterProfileView... views) {
        when(characterRepository.profilesOfProject(PROJECT, null, "special"))
                .thenReturn(List.of(views));
    }

    @Test
    @DisplayName("Every cast member archived -> the step is satisfied")
    void allArchivedSatisfies() {
        castMembers(cast(1L, "{\"dims\":{}}"), cast(2L, "{\"dims\":{}}"));
        assertTrue(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("Characters but no archive at all -> not satisfied (a row count cannot decide this)")
    void noneArchivedNotSatisfied() {
        castMembers(cast(1L, null), cast(2L, "  "));
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("Partially archived -> not satisfied (the step reruns and fills only the gaps)")
    void partiallyArchivedNotSatisfied() {
        castMembers(cast(1L, "{\"dims\":{}}"), cast(2L, null));
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("No character at all -> not satisfied (upstream step has not run, nothing to archive)")
    void noCharacterNotSatisfied() {
        castMembers();
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("A resident without an archive does not un-finish the cast step")
    void residentsDoNotAffectTheCastStep() {
        castMembers(cast(1L, "{\"dims\":{}}"), cast(2L, "{\"dims\":{}}"), cast(3L, "{\"dims\":{}}"));
        // The unfiltered read also returns residents whose archives are missing; the judgement must
        // not look at them, because the resident step owns those.
        lenient().when(characterRepository.profilesOfProject(PROJECT))
                .thenReturn(List.of(cast(1L, "{\"dims\":{}}"), cast(2L, "{\"dims\":{}}"),
                        cast(3L, "{\"dims\":{}}"), resident(4L, null), resident(5L, " ")));
        assertTrue(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("A player avatar without an archive does not block the cast step")
    void playerAvatarIsNotACastCard() {
        castMembers(cast(1L, "{\"dims\":{}}"), cast(2L, "{\"dims\":{}}"), player(9L));
        assertTrue(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS),
                "the player has no archive by design and must not hold this step open");
    }
}
