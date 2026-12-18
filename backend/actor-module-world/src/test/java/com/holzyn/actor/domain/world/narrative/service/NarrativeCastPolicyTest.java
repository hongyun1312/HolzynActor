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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeCastPolicyTest {

    @Test
    void rewritesFourthNamedCharacterToRoleNoun() {
        String story = "苏问雪守在炉前，说柳三娘拒收了灵石。陈算派人捎话，苏问雪让周明远添了一把炭。";
        List<CharacterProfileView> roster = List.of(
                member(1L, "苏问雪", "峰主"), member(2L, "柳三娘", "坊正"),
                member(3L, "陈算", "执事"), member(4L, "周明远", "内门炼丹学徒"));

        String limited = NarrativeCastPolicy.limit(story, "峰主苏问雪守着丹炉", roster);

        assertTrue(limited.contains("苏问雪"));
        assertTrue(limited.contains("柳三娘"));
        assertTrue(limited.contains("陈算"));
        assertFalse(limited.contains("周明远"));
        assertTrue(limited.contains("内门炼丹学徒"));
        assertEquals(3, roster.stream().filter(p -> limited.contains(p.name())).count());
    }

    @Test
    void keepsLeadFromHintsEvenWhenAnotherNameAppearsFirstInStory() {
        String story = "柳三娘先开了口，苏问雪没有答话。陈算在旁记账，周明远添炭。";
        List<CharacterProfileView> roster = List.of(
                member(1L, "苏问雪", "峰主"), member(2L, "柳三娘", "坊正"),
                member(3L, "陈算", "执事"), member(4L, "周明远", "学徒"));

        String limited = NarrativeCastPolicy.limit(story, "峰主苏问雪与坊市账目", roster);

        assertTrue(limited.contains("苏问雪"));
        assertTrue(limited.contains("柳三娘"));
        assertTrue(limited.contains("陈算"));
        assertFalse(limited.contains("周明远"));
    }

    @Test
    void leavesStoryUntouchedWhenCastAlreadyFits() {
        String story = "苏问雪守在炉前，柳三娘拒收了灵石，陈算在旁记账。";
        List<CharacterProfileView> roster = List.of(
                member(1L, "苏问雪", "峰主"), member(2L, "柳三娘", "坊正"),
                member(3L, "陈算", "执事"), member(4L, "周明远", "学徒"));
        assertEquals(story, NarrativeCastPolicy.limit(story, "苏问雪", roster));
    }

    private static CharacterProfileView member(long id, String name, String occupation) {
        return new CharacterProfileView(id, name, null, null, null, null, null, occupation, null,
                false, null, null, "special", null, null, null, null, null, false, false, 36L);
    }
}
