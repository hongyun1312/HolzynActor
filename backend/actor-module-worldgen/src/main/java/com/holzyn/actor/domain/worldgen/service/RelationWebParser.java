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

import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.RelationCodes;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns a relation web output into edges and attached-person slots the store can hold.
 *
 * Parsing is where a web stops being prose and becomes data: unknown names, codes outside the
 * catalog, per-person caps, kin pairs that break the sibling rule and attached people whose age
 * cannot exist are all resolved here, so nothing downstream has to defend itself again.
 *
 * Every rejection is counted rather than raised. The web is a design document written by a model:
 * one invented cousin should cost that cousin, not the eight characters who are fine, and a world
 * without a relation web is still playable (the fill step then simply has nothing to fill).
 *
 * Ages of attached people are never read from the output. They come from
 * {@link AgeDemography#attachedBand} and {@link AgeDemography#attachedAge}, which turn "the anchor's
 * parent" into an age that can exist; that is the only way a twenty year old character never ends up
 * with a fourteen year old child.
 */
@Slf4j
final class RelationWebParser {

    /** Entries one core character may hold, edges and attached people together. */
    static final int MAX_ENTRIES_PER_ANCHOR = 4;

    /** Entries the prompt asks for; going below it is reported, not repaired. */
    static final int MIN_ENTRIES_PER_ANCHOR = 2;

    /** Free text widths of the slot table, so one long sentence cannot fail the insert. */
    static final int DISPLAY_ROLE_MAX = 50;
    static final int HINT_GENDER_MAX = 20;
    static final int HINT_TEXT_MAX = 100;
    static final int NOTE_MAX = 500;

    /** Display label width of a relation edge, matching the relation table column. */
    static final int EDGE_LABEL_MAX = 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RelationWebParser() {
    }

    /**
     * One core character as the roster declared them.
     *
     * Only what the rules need: names match the endpoints, ages decide the sibling and kin gaps, and
     * genders decide whether a sibling pair really is one brother and one sister.
     */
    record CastMember(String name, int age, String gender) {
    }

    /**
     * One attached person about to be stored, still addressed by the anchor's name.
     *
     * The anchor is resolved to a character id by the caller, because that lookup belongs to the
     * character table and not to the parser.
     */
    record ParsedSlot(
            String anchorName,
            String relationCode,
            int slotIndex,
            boolean required,
            String displayRole,
            String hintGender,
            int ageMin,
            int ageMax,
            String hintOccupation,
            String hintAffiliation,
            String hintLocation,
            String note,
            boolean cohabit
    ) {
    }

    /**
     * Everything one output yields: accepted edges, accepted slots, and what was thrown away.
     *
     * The counters exist for the acceptance record: "eight people, six edges, five slots, twelve
     * dropped" answers whether the model followed the catalog far better than a log line per entry.
     */
    record Parsed(List<RelationEdgeView> edges, List<ParsedSlot> slots, int droppedEdges,
                  int droppedSlots, int thinAnchors) {
    }

    /**
     * Parses one normalized web against the cast it was designed for.
     *
     * A null, blank or unparsable payload yields an empty result rather than an exception: by this
     * point the world has already been generated, and losing the web must not lose the world.
     */
    static Parsed parse(String webJson, List<CastMember> cast) {
        List<RelationEdgeView> edges = new ArrayList<>();
        List<ParsedSlot> slots = new ArrayList<>();
        if (cast == null || cast.isEmpty()) {
            return new Parsed(List.of(), List.of(), 0, 0, 0);
        }
        Map<String, CastMember> byName = new LinkedHashMap<>();
        Map<String, CastMember> byLowerName = new HashMap<>();
        for (CastMember member : cast) {
            if (member == null || member.name() == null || member.name().isBlank()) {
                continue;
            }
            String name = member.name().trim();
            byName.putIfAbsent(name, member);
            byLowerName.putIfAbsent(name.toLowerCase(Locale.ROOT), member);
        }
        JsonNode root = readTree(webJson);
        if (root == null) {
            return new Parsed(List.of(), List.of(), 0, 0, byName.size());
        }

        Map<String, Integer> entries = new HashMap<>();
        Map<String, Integer> perCode = new HashMap<>();
        Map<String, Integer> nextSlot = new HashMap<>();
        Set<String> seenEdges = new HashSet<>();
        boolean cohabitTaken = false;
        int droppedEdges = 0;
        int droppedSlots = 0;

        for (JsonNode item : root.path(WorldGenSchemaValidator.RELATION_WEB_EDGES_KEY)) {
            if (!item.isObject()) {
                droppedEdges++;
                continue;
            }
            CastMember from = resolve(item.path("from").asText(""), byName, byLowerName);
            CastMember to = resolve(item.path("to").asText(""), byName, byLowerName);
            String code = RelationCodes.normalize(item.path("type").asText(""));
            if (from == null || to == null || code == null || from.name().equals(to.name())) {
                droppedEdges++;
                continue;
            }
            if (RelationCodes.isForbiddenAmongCast(code)) {
                log.warn("[relation-web] 核心角色之间不允许 {}：{} -> {}（该关系应属于附属角色）",
                        code, from.name(), to.name());
                droppedEdges++;
                continue;
            }
            String violation = kinViolation(code, from, to);
            if (violation != null) {
                log.warn("[relation-web] 亲缘对不符合规则：{} -> {}（{}）：{}",
                        from.name(), to.name(), code, violation);
                droppedEdges++;
                continue;
            }
            String key = RelationCodes.isSymmetric(code)
                    ? symmetricKey(from.name(), to.name(), code)
                    : from.name() + "\u0000" + to.name() + "\u0000" + code;
            if (!seenEdges.add(key)) {
                droppedEdges++;
                continue;
            }
            if (used(entries, from.name()) >= MAX_ENTRIES_PER_ANCHOR
                    || used(entries, to.name()) >= MAX_ENTRIES_PER_ANCHOR) {
                droppedEdges++;
                continue;
            }
            int cap = RelationCodes.maxPerPerson(code);
            if (used(perCode, codeKey(from.name(), code)) >= cap
                    || used(perCode, codeKey(to.name(), code)) >= cap) {
                droppedEdges++;
                continue;
            }
            boolean cohabit = item.path("cohabit").asBoolean(false);
            if (cohabit) {
                if (cohabitTaken) {
                    cohabit = false;
                } else {
                    cohabitTaken = true;
                }
            }
            String label = truncate(item.path("label").asText(""), EDGE_LABEL_MAX);
            String note = truncate(item.path("note").asText(""), NOTE_MAX);
            edges.add(new RelationEdgeView(from.name(), to.name(), code, label, note, cohabit));
            count(entries, from.name());
            count(entries, to.name());
            count(perCode, codeKey(from.name(), code));
            count(perCode, codeKey(to.name(), code));
        }

        for (JsonNode item : root.path(WorldGenSchemaValidator.RELATION_WEB_SLOTS_KEY)) {
            if (!item.isObject()) {
                droppedSlots++;
                continue;
            }
            CastMember anchor = resolve(item.path("anchor").asText(""), byName, byLowerName);
            String code = RelationCodes.normalize(item.path("type").asText(""));
            if (anchor == null || code == null) {
                droppedSlots++;
                continue;
            }
            if (used(entries, anchor.name()) >= MAX_ENTRIES_PER_ANCHOR
                    || used(perCode, codeKey(anchor.name(), code)) >= RelationCodes.maxPerPerson(code)) {
                droppedSlots++;
                continue;
            }
            AgeDemography.Span band = AgeDemography.attachedBand(code, anchor.age());
            if (band.isEmpty()) {
                log.warn("[relation-web] 关系码与锚点年龄不相容，丢弃槽位：anchor={}（{} 岁），code={}",
                        anchor.name(), anchor.age(), code);
                droppedSlots++;
                continue;
            }
            int slotIndex = used(nextSlot, codeKey(anchor.name(), code));
            boolean cohabit = item.path("cohabit").asBoolean(false);
            if (cohabit) {
                if (cohabitTaken) {
                    cohabit = false;
                } else {
                    cohabitTaken = true;
                }
            }
            slots.add(new ParsedSlot(
                    anchor.name(),
                    code,
                    slotIndex,
                    item.path("required").asBoolean(false),
                    truncate(item.path("role").asText(""), DISPLAY_ROLE_MAX),
                    truncate(item.path("gender").asText(""), HINT_GENDER_MAX),
                    band.min(),
                    band.max(),
                    truncate(item.path("occupation").asText(""), HINT_TEXT_MAX),
                    truncate(item.path("affiliation").asText(""), HINT_TEXT_MAX),
                    truncate(item.path("location").asText(""), HINT_TEXT_MAX),
                    truncate(item.path("note").asText(""), NOTE_MAX),
                    cohabit));
            count(entries, anchor.name());
            count(perCode, codeKey(anchor.name(), code));
            count(nextSlot, codeKey(anchor.name(), code));
        }

        int thin = 0;
        for (String name : byName.keySet()) {
            if (used(entries, name) < MIN_ENTRIES_PER_ANCHOR) {
                thin++;
            }
        }
        return new Parsed(List.copyOf(edges), List.copyOf(slots), droppedEdges, droppedSlots, thin);
    }

    /**
     * Why a kin pair is illegal, or null when it is fine.
     *
     * Only the two blood codes need extra rules: a sibling pair is one brother and one sister of one
     * generation, and collateral kin stay within the wider generation gap. A missing gender word is
     * treated as "cannot tell" and accepted, because a world with one gender has no pair to check.
     */
    private static String kinViolation(String code, CastMember first, CastMember second) {
        int gap = Math.abs(first.age() - second.age());
        if (RelationCodes.SIBLING.equals(code)) {
            if (gap > AgeDemography.SIBLING_AGE_GAP) {
                return "年龄差 " + gap + " 超过 " + AgeDemography.SIBLING_AGE_GAP;
            }
            String a = first.gender() == null ? "" : first.gender().trim();
            String b = second.gender() == null ? "" : second.gender().trim();
            if (!a.isEmpty() && !b.isEmpty() && a.equalsIgnoreCase(b)) {
                return "兄妹对必须一男一女";
            }
            return sameFamilyName(first.name(), second.name()) ? null : "兄妹不同姓";
        }
        if (RelationCodes.KIN_COLLATERAL.equals(code) && gap > AgeDemography.COLLATERAL_AGE_GAP) {
            return "年龄差 " + gap + " 超过 " + AgeDemography.COLLATERAL_AGE_GAP;
        }
        return null;
    }

    /**
     * Whether two names visibly carry the same family name.
     *
     * The sibling rule is checked against the names the roster already wrote: a sibling pair that
     * does not share a family name reads as a contradiction on screen, and the cast guard would never
     * have produced such a pair. An empty side (a single-token non Han name) is treated as "cannot
     * tell" and accepted.
     */
    private static boolean sameFamilyName(String first, String second) {
        String a = WorldGenCastPlanGuard.familyNameOf(first);
        String b = WorldGenCastPlanGuard.familyNameOf(second);
        return a.isEmpty() || b.isEmpty() || a.equals(b);
    }

    private static CastMember resolve(String raw, Map<String, CastMember> byName,
                                      Map<String, CastMember> byLowerName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String name = raw.trim();
        CastMember exact = byName.get(name);
        if (exact != null) {
            return exact;
        }
        return byLowerName.get(name.toLowerCase(Locale.ROOT));
    }

    private static String symmetricKey(String first, String second, String code) {
        return first.compareTo(second) <= 0
                ? first + "\u0000" + second + "\u0000" + code
                : second + "\u0000" + first + "\u0000" + code;
    }

    private static String codeKey(String name, String code) {
        return name + "\u0000" + code;
    }

    private static int used(Map<String, Integer> counters, String key) {
        return counters.getOrDefault(key, 0);
    }

    private static void count(Map<String, Integer> counters, String key) {
        counters.merge(key, 1, Integer::sum);
    }

    private static JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (RuntimeException e) {
            log.warn("[relation-web] 关系网 JSON 无法解析，按空关系网处理：{}", e.getMessage());
            return null;
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() > max ? text.substring(0, max) : text;
    }
}
