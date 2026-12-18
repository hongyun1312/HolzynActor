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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.dto.world.WorldSettingView;

/**
 * The single renderer that turns a world setting into the text a prompt receives.
 *
 * Every stage used to assemble its own digest by hand: the character generator picked nine sections,
 * the map picked four, the dialogue injector picked a different four, and the persona bootstrap sent
 * only the free-form remainder. Each one compiled and each one looked reasonable, and together they
 * let a world declare one age and be built as another - the map dropped the rules section, which is
 * where the technology profile lives, so a modern seaside town was drawn as a pre-industrial village
 * and its residents did not know what a telephone was.
 *
 * The fix is not "add the missing section to the map". It is this class: one section order, one set
 * of headers, one place where the declared profile is hoisted into the head so no budget tier can
 * drop it. Consumers choose how much text they need through {@link Budget}; they no longer choose
 * which facts exist.
 *
 * Two invariants the tests pin down, because they are what keeps the bug from coming back. The
 * identity lines and the declared {@link WorldProfile} sit in the head, and no budget clips the head,
 * so a world that declared {@code tech_level: modern} cannot reach a prompt without it. Section order
 * follows how load-bearing a section is rather than who is calling, so two stages reading the same
 * world agree on what the world is.
 *
 * Module: shared (pure text assembly)
 */
public final class WorldSettingDigest {

    /**
     * How much of the setting a consumer needs.
     *
     * Named by the job rather than by a character count, so a new call site picks a role instead of
     * inventing a truncation length. The numbers are a ceiling on prompt growth, not a target:
     * sections that do not exist cost nothing.
     */
    public enum Budget {

        /** One screen: identity, profile, and the rules that decide what the world has. */
        COMPACT(900, 700),

        /** A dialogue, a scene or a character anchor: adds the place and the customs. */
        SCENE(1600, 900),

        /** A planner or narrator prompt: the whole setting except the long free-form remainder. */
        NARRATIVE(6000, 2000),

        /** A map or world-building prompt: every section, including the free-form remainder. */
        FULL(8000, 2400);

        private final int totalChars;

        private final int sectionChars;

        Budget(int totalChars, int sectionChars) {
            this.totalChars = totalChars;
            this.sectionChars = sectionChars;
        }

        /** Total characters this tier may spend, headers included. */
        public int totalChars() {
            return totalChars;
        }

        /** Characters one section may spend before the total ceiling also bites. */
        public int sectionChars() {
            return sectionChars;
        }
    }

    /** Longest identity value rendered; the columns are short, but a legacy row may not be. */
    private static final int IDENTITY_MAX = 200;

    /** Section headers in reading order: what the world allows, where, how, who, then history. */
    private static final String[] HEADERS = {
            PromptSections.RULES,
            PromptSections.GEOGRAPHY,
            PromptSections.CULTURE,
            PromptSections.FACTIONS,
            PromptSections.HISTORY,
            PromptSections.FULL_WORLD
    };

    private WorldSettingDigest() {
    }

    /**
     * Renders only the identity lines and the declared profile.
     *
     * Used where the body is replaced by a distilled text - the world common knowledge block, for
     * example - but the declared age must still reach the prompt verbatim. The profile stays
     * machine-readable here on purpose: a distilled paragraph cannot be parsed back into a level.
     * Returns an empty string for a null setting, never null.
     */
    public static String head(WorldSettingView ws) {
        if (ws == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendIdentity(sb, "name", ws.name());
        // The stored genre is the Chinese label; an English world must not hand the model Chinese here
        appendIdentity(sb, "genre", com.holzyn.actor.shared.view.WorldCategory.labelOf(ws.genre(), ws.language()));
        appendIdentity(sb, "era", ws.era());
        String profile = WorldProfile.blockOf(ws.magicSystem());
        if (!profile.isEmpty()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(profile);
        }
        return sb.toString().trim();
    }

    /**
     * Renders the setting under a budget tier; returns an empty string for a null setting or budget.
     *
     * Sections are appended until the tier's ceiling is reached, so a caller never receives a text
     * longer than the budget it asked for and never receives one that dropped the profile.
     */
    public static String render(WorldSettingView ws, Budget budget) {
        if (ws == null || budget == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(head(ws));
        String[] bodies = {
                WorldProfile.stripBlock(ws.magicSystem()),
                ws.geography(),
                ws.culture(),
                ws.factions(),
                ws.history(),
                ws.freeText()
        };
        for (int i = 0; i < HEADERS.length; i++) {
            String body = bodies[i] == null ? "" : bodies[i].trim();
            if (body.isEmpty()) {
                continue;
            }
            int separator = sb.length() > 0 ? 2 : 0;
            int room = budget.totalChars() - sb.length() - separator - HEADERS[i].length() - 1;
            if (room <= 0) {
                break;
            }
            int keep = Math.min(body.length(), Math.min(budget.sectionChars(), room));
            if (separator > 0) {
                sb.append("\n\n");
            }
            sb.append(HEADERS[i]).append('\n').append(clip(body, keep));
        }
        return sb.toString().trim();
    }

    /** Appends one identity line, collapsing newlines so the field stays a single labelled row. */
    private static void appendIdentity(StringBuilder sb, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        String flat = value.replace('\n', ' ').replace('\r', ' ').trim();
        sb.append(label).append(": ").append(clip(flat, IDENTITY_MAX)).append('\n');
    }

    /** Cuts a text at a character boundary, so a sliced surrogate pair never reaches a prompt. */
    private static String clip(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int at = Math.max(1, max);
        if (Character.isHighSurrogate(text.charAt(at - 1))) {
            at--;
        }
        return text.substring(0, Math.max(1, at));
    }
}
