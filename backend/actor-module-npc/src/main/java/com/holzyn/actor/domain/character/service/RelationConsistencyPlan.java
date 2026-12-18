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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.shared.dto.worldgen.FilledSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.util.AgeDemography;
import com.holzyn.actor.shared.util.GenderTexts;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.util.RelationCodes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides what one consistency pass over a world's relations has to change.
 *
 * <p>The pass exists because the topology is written from three directions at once: the web
 * contributes cast-to-cast edges, the resident step contributes one edge per filled slot plus the
 * circles, and the relation table itself already holds whatever earlier runs left behind. Each of
 * those is reasonable on its own; together they can produce a person who is their own sibling, the
 * same pair written twice, a teacher younger than the student, or a resident nobody can reach.</p>
 *
 * <p>This class is pure: it takes a snapshot of the rows, the design and the people, and returns
 * the edits. Nothing here reads a repository, so every rule below is testable by constructing the
 * four lists directly, and the same snapshot always yields the same plan.</p>
 *
 * <p>Repair policy follows what can be corrected without inventing facts. A row that contradicts
 * itself (self-loop, missing endpoint, duplicate) is deleted; a cast member's forbidden tie is
 * deleted, except a spouse tie which is downgraded to friendship so the two people stay connected;
 * a resident's age is moved into the band their relation requires, because the band is the
 * contract and the number is a detail; a cast member's age is never moved, since the cast plan owns
 * it, so a cast edge that the ages cannot support is deleted instead. Anything that cannot be
 * repaired is reported and left in place: a world that opens with one odd relation beats a world
 * that refuses to open.</p>
 */
final class RelationConsistencyPlan {

    /** Cap on the number of issue lines a summary carries; the log does not need hundreds. */
    static final int MAX_ISSUES = 20;

    /** Character type of a core cast member, the only type whose age the cast plan owns. */
    private static final String SPECIAL = NpcRefs.TYPE_SPECIAL;

    private RelationConsistencyPlan() {
    }

    /** One character the pass may check; only age and gender take part in the catalog rules. */
    record Person(long id, String name, String type, Integer age, String gender) {

        /** Whether this person is an ordinary resident rather than a core cast member. */
        boolean resident() {
            return NpcRefs.TYPE_COMMON.equals(type) || NpcRefs.TYPE_COMMON_LEGACY.equals(type);
        }
    }

    /** One stored relation row; endpoint names are kept as the fallback for id-less legacy rows. */
    record Row(long id, long fromId, long toId, String fromName, String toName, String type) {
    }

    /** Everything the pass reads, gathered once by the service. */
    record Snapshot(List<Person> people, List<Row> rows, List<RelationEdgeView> edges,
                    List<FilledSlotView> slots) {
    }

    /** One relation row the pass wants to exist. */
    record NewEdge(long fromId, long toId, String type, String note) {
    }

    /** What the pass decided to change, with the reasons, so the caller can log them. */
    record Plan(List<Long> removeRows, Map<Long, String> retypeRows, Map<Long, Integer> ages,
                List<NewEdge> addRows, List<String> fixes, List<String> issues) {

        /** Whether the pass found nothing to write. */
        boolean isEmpty() {
            return removeRows.isEmpty() && retypeRows.isEmpty() && ages.isEmpty() && addRows.isEmpty();
        }
    }

    /** One relation the design asks for, with both sides resolved to ids. */
    private record Link(long fromId, long toId, long bandAnchorId, long bandOtherId,
                        String code, String type, String note, boolean cast, boolean cohabit) {
    }

    /** One directed row an expected relation has to produce. */
    private record Expected(long fromId, long toId, String type) {

        String key() {
            return fromId + "|" + toId + "|" + type;
        }
    }

    /** A stored row whose two endpoints are both known. */
    private record Resolved(Row row, long fromId, long toId) {

        String key() {
            return fromId + "|" + toId + "|" + row.type();
        }
    }

    /**
     * Plans one pass.
     *
     * @param snapshot stored rows, designed relations and the people they point at
     *
     * @return edits plus the reasons behind them, never null
     */
    static Plan plan(Snapshot snapshot) {
        List<Person> people = snapshot.people() == null ? List.of() : snapshot.people();
        Map<Long, Person> byId = new LinkedHashMap<>();
        Map<String, Person> byName = new LinkedHashMap<>();
        for (Person person : people) {
            if (person == null || person.id() <= 0) {
                continue;
            }
            byId.put(person.id(), person);
            String name = trim(person.name());
            if (!name.isEmpty()) {
                byName.putIfAbsent(name, person);
            }
        }
        List<String> fixes = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        List<Link> links = links(snapshot, byId, byName, issues);

        // Stored rows first: a row that cannot name two different people is not a relation, and an
        // exact repeat of an earlier row is the same fact written twice.
        Set<Long> remove = new LinkedHashSet<>();
        List<Resolved> kept = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<Row> rows = snapshot.rows() == null ? List.of() : snapshot.rows();
        for (Row row : rows) {
            if (row == null) {
                continue;
            }
            Person from = person(row.fromId(), row.fromName(), byId, byName);
            Person to = person(row.toId(), row.toName(), byId, byName);
            if (from == null || to == null) {
                remove.add(row.id());
                fixes.add("删除端点不存在的旧关系：" + label(row.fromName()) + " → " + label(row.toName()));
                continue;
            }
            if (from.id() == to.id()) {
                remove.add(row.id());
                fixes.add("删除自环关系：" + from.name());
                continue;
            }
            Resolved resolved = new Resolved(row, from.id(), to.id());
            if (!seen.add(resolved.key())) {
                remove.add(row.id());
                fixes.add("删除重复关系：" + from.name() + " → " + to.name() + "（" + row.type() + "）");
                continue;
            }
            kept.add(resolved);
        }
        Map<String, Resolved> byKey = new LinkedHashMap<>();
        for (Resolved row : kept) {
            byKey.putIfAbsent(row.key(), row);
        }

        boolean[] dropped = new boolean[links.size()];
        boolean[] retyped = new boolean[links.size()];
        Map<Long, String> retype = new LinkedHashMap<>();

        // The cast is dispersed by design: no cast member may be another's parent, child or spouse.
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            if (!link.cast() || !RelationCodes.isForbiddenAmongCast(link.code())) {
                continue;
            }
            String pair = name(byId, link.fromId()) + " ↔ " + name(byId, link.toId());
            if (RelationCodes.SPOUSE.equals(link.code())) {
                retyped[i] = true;
                String friend = RelationCodes.edgeType(RelationCodes.FRIEND, null);
                for (Expected expected : expected(link)) {
                    Resolved row = byKey.get(expected.key());
                    if (row != null && friend != null) {
                        retype.put(row.row().id(), friend);
                    }
                }
                fixes.add("核心角色不得互为配偶，降级为挚友：" + pair);
            } else {
                dropped[i] = true;
                delete(remove, byKey, link);
                fixes.add("核心角色不得互为" + link.code() + "，删除：" + pair);
            }
        }

        // Per-person limits, counted on the code each side holds rather than on the edge's name.
        Map<Long, Map<String, List<Integer>>> holdings = new LinkedHashMap<>();
        for (int i = 0; i < links.size(); i++) {
            if (dropped[i]) {
                continue;
            }
            Link link = links.get(i);
            holdings.computeIfAbsent(link.bandAnchorId(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(link.code(), key -> new ArrayList<>()).add(i);
            holdings.computeIfAbsent(link.bandOtherId(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(RelationCodes.inverse(link.code()), key -> new ArrayList<>()).add(i);
        }
        for (Map.Entry<Long, Map<String, List<Integer>>> person : holdings.entrySet()) {
            for (Map.Entry<String, List<Integer>> holding : person.getValue().entrySet()) {
                int cap = RelationCodes.maxPerPerson(holding.getKey());
                if (cap <= 0) {
                    continue;
                }
                Map<Long, Integer> firstPerOther = new LinkedHashMap<>();
                for (int index : holding.getValue()) {
                    if (dropped[index]) {
                        continue;
                    }
                    Link link = links.get(index);
                    long other = link.bandAnchorId() == person.getKey()
                            ? link.bandOtherId() : link.bandAnchorId();
                    firstPerOther.putIfAbsent(other, index);
                }
                if (firstPerOther.size() <= cap) {
                    continue;
                }
                int seat = 0;
                for (Map.Entry<Long, Integer> entry : firstPerOther.entrySet()) {
                    seat++;
                    if (seat <= cap || dropped[entry.getValue()]) {
                        continue;
                    }
                    dropped[entry.getValue()] = true;
                    delete(remove, byKey, links.get(entry.getValue()));
                    fixes.add("每人" + holding.getKey() + "上限 " + cap + " 条，删除："
                            + name(byId, person.getKey()) + " 与 " + name(byId, entry.getKey()));
                }
            }
        }

        // At most one sibling pair and one collateral pair among the cast, per world.
        for (String code : List.of(RelationCodes.SIBLING, RelationCodes.KIN_COLLATERAL)) {
            Map<String, Integer> pairs = new LinkedHashMap<>();
            for (int i = 0; i < links.size(); i++) {
                Link link = links.get(i);
                if (dropped[i] || !link.cast() || !code.equals(link.code())) {
                    continue;
                }
                String pair = Math.min(link.fromId(), link.toId()) + "|" + Math.max(link.fromId(), link.toId());
                pairs.putIfAbsent(pair, i);
            }
            int seat = 0;
            for (Map.Entry<String, Integer> entry : pairs.entrySet()) {
                seat++;
                if (seat <= 1 || dropped[entry.getValue()]) {
                    continue;
                }
                dropped[entry.getValue()] = true;
                delete(remove, byKey, links.get(entry.getValue()));
                fixes.add("核心角色最多 1 对 " + code + "，删除第 " + seat + " 对");
            }
        }

        // A sibling pair is one brother and one sister; the parser already rejects the rest, so a
        // same-gender pair here means the data was edited afterwards and is reported, not rewritten.
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            if (dropped[i] || !RelationCodes.SIBLING.equals(link.code())) {
                continue;
            }
            Person first = byId.get(link.bandAnchorId());
            Person second = byId.get(link.bandOtherId());
            if (first == null || second == null) {
                continue;
            }
            String one = GenderTexts.normalize(first.gender());
            String two = GenderTexts.normalize(second.gender());
            if (one == null || two == null || one.isEmpty() || two.isEmpty() || !one.equals(two)) {
                continue;
            }
            issues.add("兄妹对同性别：" + first.name() + " / " + second.name());
        }

        // Ages: the band is derived from the code and the anchor's age, exactly as the slot was.
        Map<Long, Integer> ages = new LinkedHashMap<>();
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            if (dropped[i] || retyped[i]) {
                continue;
            }
            Person anchor = byId.get(link.bandAnchorId());
            Person other = byId.get(link.bandOtherId());
            if (anchor == null || other == null) {
                continue;
            }
            Integer anchorAge = positive(anchor.age());
            Integer otherAge = positive(other.age());
            if (anchorAge == null || otherAge == null) {
                continue;
            }
            AgeDemography.Span band = AgeDemography.attachedBand(link.code(), anchorAge);
            String pair = anchor.name() + " / " + other.name() + "（" + link.code() + "）";
            // The cast plan owns the ages of the core cast, so an edge their ages cannot support is
            // dropped; a resident's age is a detail the band outranks, so it is moved into the band.
            boolean otherIsCast = SPECIAL.equals(other.type());
            if (band.isEmpty()) {
                if (otherIsCast) {
                    dropped[i] = true;
                    delete(remove, byKey, link);
                    fixes.add("核心角色年龄不支持该关系，删除：" + pair);
                } else {
                    issues.add("补位关系在该年龄下不成立：" + pair);
                }
                continue;
            }
            if (band.contains(otherAge)) {
                continue;
            }
            if (otherIsCast) {
                dropped[i] = true;
                delete(remove, byKey, link);
                fixes.add("核心角色年龄与关系不符，删除：" + anchor.name() + " " + anchorAge + " 岁 / "
                        + other.name() + " " + otherAge + " 岁（" + link.code() + "）");
                continue;
            }
            int target = Math.max(band.min(), Math.min(band.max(), otherAge));
            Integer planned = ages.get(other.id());
            if (planned != null && planned != target) {
                issues.add("同一人落在两个年龄带，无法同时满足：" + other.name());
                continue;
            }
            ages.put(other.id(), target);
            fixes.add("年龄越界改龄：" + other.name() + " " + otherAge + " → " + target
                    + "（" + link.code() + " 带 " + band.min() + "–" + band.max() + "）");
        }

        // Sharing one dwelling is a design flag rather than a column, so this is reported only: the
        // address itself is settled by the map step, which is the only place that knows a house.
        int cohabitPairs = 0;
        for (int i = 0; i < links.size(); i++) {
            if (!dropped[i] && links.get(i).cohabit()) {
                cohabitPairs++;
            }
        }
        if (cohabitPairs > 1) {
            issues.add("同住对 " + cohabitPairs + " 组，超过每批 1 组");
        }

        // Coverage: every relation the design asks for has to exist in the table.
        List<NewEdge> addRows = new ArrayList<>();
        Set<String> planned = new HashSet<>();
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            if (dropped[i] || retyped[i]) {
                continue;
            }
            for (Expected expected : expected(link)) {
                if (present(byKey, remove, expected) || !planned.add(expected.key())) {
                    continue;
                }
                addRows.add(new NewEdge(expected.fromId(), expected.toId(), expected.type(), link.note()));
                fixes.add("补边：" + name(byId, expected.fromId()) + " → "
                        + name(byId, expected.toId()) + "（" + expected.type() + "）");
            }
        }

        // A resident nobody can reach is invisible to every reader of the topology.
        Set<Long> linked = new HashSet<>();
        for (Resolved row : kept) {
            if (!remove.contains(row.row().id())) {
                linked.add(row.fromId());
                linked.add(row.toId());
            }
        }
        for (NewEdge edge : addRows) {
            linked.add(edge.fromId());
            linked.add(edge.toId());
        }
        for (Person person : people) {
            if (person == null || !person.resident() || linked.contains(person.id())) {
                continue;
            }
            issues.add("居民没有任何关系边：" + person.name());
        }

        return new Plan(List.copyOf(remove), Collections.unmodifiableMap(retype),
                Collections.unmodifiableMap(ages), List.copyOf(addRows),
                List.copyOf(fixes), List.copyOf(issues));
    }

    /** Resolves the designed relations of a world into links, reporting the ones that cannot land. */
    private static List<Link> links(Snapshot snapshot, Map<Long, Person> byId, Map<String, Person> byName,
                                    List<String> issues) {
        List<Link> links = new ArrayList<>();
        List<RelationEdgeView> edges = snapshot.edges() == null ? List.of() : snapshot.edges();
        for (RelationEdgeView edge : edges) {
            if (edge == null) {
                continue;
            }
            Person from = byName.get(trim(edge.fromName()));
            Person to = byName.get(trim(edge.toName()));
            String code = RelationCodes.normalize(edge.relationCode());
            String type = RelationCodes.edgeType(code, edge.displayLabel());
            if (from == null || to == null || from.id() == to.id() || type == null) {
                issues.add("核心角色关系无法落地：" + label(edge.fromName()) + " → " + label(edge.toName()));
                continue;
            }
            links.add(new Link(from.id(), to.id(), from.id(), to.id(), code, type,
                    edge.note(), true, edge.cohabit()));
        }
        List<FilledSlotView> slots = snapshot.slots() == null ? List.of() : snapshot.slots();
        for (FilledSlotView slot : slots) {
            if (slot == null) {
                continue;
            }
            Person anchor = byId.get(slot.anchorCharacterId());
            Person other = byId.get(slot.characterId());
            String code = RelationCodes.normalize(slot.relationCode());
            String type = RelationCodes.edgeType(code, slot.displayRole());
            if (anchor == null || other == null || anchor.id() == other.id() || type == null) {
                issues.add("补位槽位无法落地：slot=" + slot.seedId());
                continue;
            }
            boolean anchorSource = RelationCodes.anchorIsSource(code);
            long fromId = anchorSource ? anchor.id() : other.id();
            long toId = anchorSource ? other.id() : anchor.id();
            links.add(new Link(fromId, toId, anchor.id(), other.id(), code, type, null, false, false));
        }
        return links;
    }

    /** The directed rows a link has to produce: both directions for symmetric codes, one otherwise. */
    private static List<Expected> expected(Link link) {
        List<Expected> out = new ArrayList<>(2);
        out.add(new Expected(link.fromId(), link.toId(), link.type()));
        if (RelationCodes.isSymmetric(link.code())) {
            out.add(new Expected(link.toId(), link.fromId(), link.type()));
        }
        return out;
    }

    /** Marks the rows of a link for deletion. */
    private static void delete(Set<Long> remove, Map<String, Resolved> byKey, Link link) {
        for (Expected expected : expected(link)) {
            Resolved row = byKey.get(expected.key());
            if (row != null) {
                remove.add(row.row().id());
            }
        }
    }

    /** Whether a row for this expected edge exists and is not already marked for deletion. */
    private static boolean present(Map<String, Resolved> byKey, Set<Long> remove, Expected expected) {
        Resolved row = byKey.get(expected.key());
        return row != null && !remove.contains(row.row().id());
    }

    /** Resolves one stored endpoint: by id when it has one, by name for legacy id-less rows. */
    private static Person person(long id, String name, Map<Long, Person> byId, Map<String, Person> byName) {
        if (id > 0) {
            return byId.get(id);
        }
        return byName.get(trim(name));
    }

    private static String name(Map<Long, Person> byId, long id) {
        Person person = byId.get(id);
        return person == null || person.name() == null ? String.valueOf(id) : person.name();
    }

    private static String label(String name) {
        return name == null || name.isBlank() ? "（未命名）" : name.trim();
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }

    /** A usable age, or null when the column is missing or still zero. */
    private static Integer positive(Integer age) {
        return age == null || age <= 0 ? null : age;
    }
}
