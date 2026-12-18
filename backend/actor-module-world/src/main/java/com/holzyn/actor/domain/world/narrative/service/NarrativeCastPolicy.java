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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps a day story focused on one lead and at most two supporting names.
 *
 * <p>The prompt asks for this limit, but a model can still mention the whole room. Known roster
 * names beyond the cap are replaced by their role nouns, so the final prose cannot overrun it.</p>
 */
final class NarrativeCastPolicy {

    static final int MAX_SUPPORTING = 2;

    private NarrativeCastPolicy() {
    }

    /**
     * Rewrites extra named participants to role nouns and leaves every other character intact.
     *
     * @param story generated story
     * @param leadHints title, premise and beat text that identify the lead by first mention
     * @param profiles roster profiles
     * @return story with at most one lead plus two supporting names
     */
    static String limit(String story, String leadHints, List<CharacterProfileView> profiles) {
        if (story == null || story.isBlank() || profiles == null || profiles.isEmpty()) {
            return story;
        }
        List<NamedRole> mentioned = new ArrayList<>();
        for (CharacterProfileView profile : profiles) {
            if (profile == null || profile.name() == null || profile.name().isBlank()) {
                continue;
            }
            String name = profile.name().trim();
            int at = story.indexOf(name);
            if (at >= 0) {
                mentioned.add(new NamedRole(profile, name, at, roleNoun(profile)));
            }
        }
        if (mentioned.size() <= 1 + MAX_SUPPORTING) {
            return story;
        }
        mentioned.sort(Comparator.comparingInt(NamedRole::firstAt));
        String lead = pickLead(leadHints, mentioned);
        List<String> kept = new ArrayList<>();
        kept.add(lead == null ? mentioned.get(0).name() : lead);
        for (NamedRole candidate : mentioned) {
            if (kept.size() >= 1 + MAX_SUPPORTING) {
                break;
            }
            if (!kept.contains(candidate.name())) {
                kept.add(candidate.name());
            }
        }
        String result = story;
        for (NamedRole candidate : mentioned) {
            if (!kept.contains(candidate.name()) && !candidate.role().equals(candidate.name())) {
                result = result.replace(candidate.name(), candidate.role());
            }
        }
        return result;
    }

    private static String pickLead(String hints, List<NamedRole> mentioned) {
        if (hints != null && !hints.isBlank()) {
            NamedRole earliest = null;
            for (NamedRole candidate : mentioned) {
                int at = hints.indexOf(candidate.name());
                if (at >= 0 && (earliest == null || at < hints.indexOf(earliest.name()))) {
                    earliest = candidate;
                }
            }
            if (earliest != null) {
                return earliest.name();
            }
        }
        return mentioned.get(0).name();
    }

    private static String roleNoun(CharacterProfileView profile) {
        if (profile.occupation() != null && !profile.occupation().isBlank()) {
            return profile.occupation().trim();
        }
        if (profile.title() != null && !profile.title().isBlank()) {
            return profile.title().trim();
        }
        return profile.name();
    }

    private record NamedRole(CharacterProfileView profile, String name, int firstAt, String role) {
    }
}
