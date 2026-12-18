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

package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Character-side prompt resolution for single and group dialogue.
 *
 * Special characters render the 11-dimension persona shards out of {@code actor_profile.persona_json};
 * ordinary residents render profile columns, the same shards and a world excerpt, so a resident speaks
 * as a person rather than as scenery. The excerpt is capped at {@link #WORLD_SNIPPET} characters: enough
 * to keep the character in-world, short enough not to dominate the prompt.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleplayContextService {

    /** Length cap of the world excerpt taken from the project summary. */
    static final int WORLD_SNIPPET = 200;

    /**
     * Persona scene code for resident dialogue.
     *
     * Shares the shard renderer with {@code dialog_system} minus the appearance shard: residents have
     * no appearance dimension, and an empty shard both wastes tokens and leaves a dangling heading.
     */
    static final String SCENE_CROWD_DIALOG = "crowd_dialog_system";

    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    /** Character repository; both historical fields pointed at the same {@code actor_profile} table. */
    private final com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort;
    private final ProjectPort projectPort;

    /**
     * Resolve the character system prompt for a dialogue member.
     *
     * @param projectId project id (source of the world excerpt)
     *
     * @param memberType {@code common} (historical {@code crowd}) renders the resident profile,
     *                   {@code special} renders the 11-dimension persona shards
     *
     * @param memberId member object id
     *
     * @return character system prompt; a generic world prompt when the member cannot be resolved
     */
    public String resolveCharacterPrompt(Long projectId, String memberType, Long memberId) {
        return resolveCharacterPrompt(projectId, memberType, memberId, 0L, List.of());
    }

    /**
     * Group-scene character prompt with the per-day catchphrase quota and used-phrase hiding.
     *
     * @param projectId project id
     * @param memberType member type
     * @param memberId member id
     * @param gameDay current game day for deterministic selection
     * @param sceneTurns current scene turns used to detect an already-spoken catchphrase
     * @return character prompt
     */
    public String resolveCharacterPrompt(Long projectId, String memberType, Long memberId,
                                         long gameDay, List<ConversationTurnView> sceneTurns) {
        if (memberId == null) {
            return fallback();
        }
        // npc:{id} carries no type and member_type is stored as common, though old rows may still say
        // crowd; normalize before branching so a resident is never rendered as a special character.
        if (com.holzyn.actor.shared.util.NpcRefs.isCommonType(memberType)) {
            CharacterProfileView npc = characterQueryPort.profileOf(memberId);
            if (npc == null) {
                return fallback();
            }
            // Residents carry the same 11-dimension profile as special characters; ignoring its shards
            // (voice, persona, history) flattened most group-chat speakers into the fallback range.
            // A blank profile (never built, or build failed) degrades to the structural version.
            String personaShards = personaService.renderShardsForScene(memberId, SCENE_CROWD_DIALOG);
            return applyCatchphraseQuota(renderCrowdPrompt(npc, worldSnippet(projectId), personaShards),
                    memberId, gameDay, sceneTurns);
        }
        // The character-card system_prompt column is gone; render the 11-dimension shards for the
        // single-chat scene instead. A blank profile falls back to the generic text (missing data,
        // not a compatibility layer).
        String personaShards = personaService.renderShardsForScene(memberId, "dialog_system");
        if (personaShards == null || personaShards.isBlank()) {
            return fallback();
        }
        // Open with the character anchor (SYSTEM layer), then the persona shards (ROLE_PROFILE layer),
        // matching renderCrowdPrompt and the tool-style requests. Both parts are byte-stable across
        // calls, so the prefix cache is untouched.
        String name = characterQueryPort.nameOf(memberId);
        String anchor = (name == null || name.isBlank())
                ? "You are a character in this world. Never break character.\n"
                : com.holzyn.actor.shared.util.PromptPhrases.stayInCharacter(name) + "\n";
        return applyCatchphraseQuota(anchor + personaShards, memberId, gameDay, sceneTurns);
    }

    private String applyCatchphraseQuota(String prompt, Long memberId, long gameDay,
                                         List<ConversationTurnView> sceneTurns) {
        if (prompt == null || memberId == null || personaService == null) {
            return prompt;
        }
        List<String> raw;
        try {
            raw = personaService.textsOf(memberId, "dims", "voice", "catchphrases");
        } catch (Exception e) {
            raw = List.of();
        }
        String cleaned = CatchphrasePromptSanitizer.sanitize(prompt).stripTrailing();
        Set<String> phrases = new LinkedHashSet<>();
        if (raw != null) {
            for (String phrase : raw) {
                if (phrase != null && !phrase.isBlank()) {
                    phrases.add(phrase.trim());
                }
            }
        }
        if (phrases.isEmpty()) {
            return cleaned;
        }
        List<String> options = new ArrayList<>(phrases);
        int index = Math.floorMod(Long.hashCode(memberId) * 31 + Long.hashCode(gameDay), options.size());
        String chosen = options.get(index);
        boolean used = false;
        if (sceneTurns != null) {
            for (ConversationTurnView turn : sceneTurns) {
                if (turn != null && "assistant".equals(turn.role())
                        && memberId.equals(turn.characterId())
                        && GroupChatContext.containsIgnoreCase(turn.content(), chosen)) {
                    used = true;
                    break;
                }
            }
        }
        if (used) {
            return cleaned + "\n[Catchphrase used] \"" + chosen
                    + "\" has already been used in this scene; do not repeat it or its wording.";
        }
        return cleaned + "\n[Catchphrase] Occasional catchphrase (use it only when it fits naturally,"
                + " not in every reply): \"" + chosen + "\"";
    }

    /**
     * Member display name (typed member), or null when it cannot be resolved.
     *
     * @param memberType member type
     *
     * @param memberId member object id (always {@code actor_profile.id})
     *
     * @return member name, or null when unresolvable
     */
    public String characterName(String memberType, Long memberId) {
        if (memberId == null) {
            return null;
        }
        // ：单表后 special 与 common 的名称同源，无需再按类型分叉取数（原两分支实为同一张表）。
        return characterQueryPort.nameOf(memberId);
    }

    /**
     * Resident profile renderer: name, gender, race, sub-race, age, affiliation, occupation, location,
     * detail, plus an optional world excerpt.
     *
     * @param npc resident profile
     *
     * @param worldSnippet world excerpt (nullable, omitted when blank)
     *
     * @return rendered character system prompt
     */
    public static String renderCrowdPrompt(CharacterProfileView npc, String worldSnippet) {
        return renderCrowdPrompt(npc, worldSnippet, null);
    }

    /**
     * Resident profile renderer with persona shards.
     *
     * Profile columns answer "who he is"; the shards answer "how he talks, what he cares about, what he
     * has lived through". Both sit in the same system message: columns first (short, byte-stable
     * anchor), shards second, world snippet and behaviour constraint last.
     *
     * @param npc resident profile
     *
     * @param worldSnippet world excerpt (nullable, omitted when blank)
     *
     * @param personaShards persona shard text (nullable; falls back to the structural version)
     *
     * @return rendered character system prompt
     */
    public static String renderCrowdPrompt(CharacterProfileView npc, String worldSnippet, String personaShards) {
        if (npc == null) {
            return "You are an ordinary resident of this world. Stay in character and consistent with"
                    + " the world setting.";
        }
        StringBuilder sb = new StringBuilder("You are ").append(nameOf(npc)).append(" - ");
        // Identity facts: gender, race (with sub-race), age, affiliation, occupation, location. Only
        // present fields are joined, so a half-built profile never renders as a row of empty labels.
        List<String> bits = identityBits(npc);
        sb.append(String.join(", ", bits)).append('.');
        // Persona shards: identity, persona values, voice fingerprint, history, mask.
        if (personaShards != null && !personaShards.isBlank()) {
            sb.append("\n").append(personaShards.trim());
        }
        // Profile detail: background, temperament, how this person makes a living.
        if (npc.detail() != null && !npc.detail().isBlank()) {
            sb.append("\nAbout you: ").append(npc.detail().trim());
        }
        // World excerpt: background constraint against going off-character.
        if (worldSnippet != null && !worldSnippet.isBlank()) {
            sb.append("\nWorld background: ").append(worldSnippet.trim());
        }
        sb.append("\nSpeak with the other person naturally, as this ordinary resident: say what fits"
                + " your identity, temperament and situation. Small talk, questions, complaints and"
                + " local news are all fine; never invent setting beyond who you are or what you have"
                + " lived through.");
        return sb.toString();
    }

    /**
     * Identity facts in render order: gender, race, age, affiliation, occupation, location.
     */
    private static List<String> identityBits(CharacterProfileView npc) {
        List<String> bits = new ArrayList<>();
        if (npc.gender() != null && !npc.gender().isBlank()) {
            bits.add(npc.gender().trim());
        }
        String race = raceOf(npc);
        if (race != null) {
            bits.add(race);
        }
        if (npc.age() != null) {
            bits.add(npc.age() + " years old");
        }
        if (npc.affiliation() != null && !npc.affiliation().isBlank()) {
            bits.add("affiliated with " + npc.affiliation().trim());
        }
        if (npc.occupation() != null && !npc.occupation().isBlank()) {
            bits.add("works as " + npc.occupation().trim());
        }
        if (npc.location() != null && !npc.location().isBlank()) {
            bits.add("lives in " + npc.location().trim());
        }
        if (bits.isEmpty()) {
            bits.add("an ordinary resident");
        }
        return bits;
    }

    /**
     * World excerpt: the first {@link #WORLD_SNIPPET} characters of the project summary.
     *
     * @param projectId project id
     *
     * @return excerpt, or null when the project has no summary
     */
    String worldSnippet(Long projectId) {
        if (projectId == null) {
            return null;
        }
        String summary = projectPort.summaryOf(projectId);
        if (summary == null || summary.isBlank()) {
            return null;
        }
        String s = summary.trim();
        return s.length() <= WORLD_SNIPPET ? s : s.substring(0, WORLD_SNIPPET) + "…";
    }

    /**
     * Full race name: sub-race wins when it differs from the race (human -> Han reads as Han).
     */
    private static String raceOf(CharacterProfileView npc) {
        String race = npc.race() == null ? null : npc.race().trim();
        String sub = npc.subRace() == null ? null : npc.subRace().trim();
        if (sub != null && !sub.isEmpty() && !sub.equals(race)) {
            return sub;
        }
        return race == null || race.isEmpty() ? null : race;
    }

    /**
     * Name fallback for a profile without one.
     */
    private static String nameOf(CharacterProfileView npc) {
        return npc.name() == null || npc.name().isBlank() ? "a resident" : npc.name().trim();
    }

    /**
     * Fallback prompt used when the member cannot be resolved.
     */
    private static String fallback() {
        return "You are a character in this world. Stay in character and consistent with the world"
                + " setting.";
    }
}
