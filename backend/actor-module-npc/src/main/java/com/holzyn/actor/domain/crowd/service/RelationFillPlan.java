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

package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Splits one resident request into the people the relation web is still missing and the people who
 * only exist to give each other company.
 *
 * The first batch is mostly fill: a world that starts with an empty cast needs the parents, teachers
 * and rivals the web asked for far more than it needs a few extra strangers, so four out of five
 * seats go to open slots. Later batches fill whatever is left and only then invent new people.
 *
 * New people are not generated one by one. A group of two or three shares a place and already knows
 * each other before the world starts, and one of them is linked outward to an existing character;
 * a stranger with no ties at all is a resident the simulation can never place in a scene.
 *
 * The plan is a pure function of the request, the slot order and the existing cast, so the same
 * world generates the same split twice and a retried batch does not drift. Slots arrive already
 * ordered by the provider (required first, then creation order) and the plan keeps that order: the
 * required people are exactly the ones a first batch must not skip.
 */
final class RelationFillPlan {

    /** Share of the first batch spent on open slots; the rest invents new people. */
    static final double FIRST_BATCH_FILL_SHARE = 0.8;

    /** Smallest circle of people who already know each other. */
    static final int CIRCLE_MIN = 2;

    /** Largest circle, so one prompt line group stays a scene rather than a crowd. */
    static final int CIRCLE_MAX = 3;

    /** Marks a unit that fills a slot instead of belonging to a circle. */
    static final int NO_CIRCLE = -1;

    private RelationFillPlan() {
    }

    /**
     * One person already in the world, used to pick the character a circle links to.
     *
     * Only the name and the place matter here: the link is a "we know each other from before" edge,
     * and the same place is what makes it credible.
     */
    record CastCandidate(String name, String location) {
    }

    /**
     * Two or three new people who share a place and know each other, plus the character they link to.
     *
     * {@code linkName} may be null when the world has no cast yet, in which case the circle is still
     * generated but has no outward edge to write.
     */
    record Circle(int size, String location, String linkName, String linkLocation) {

        boolean linked() {
            return linkName != null && !linkName.isBlank();
        }
    }

    /**
     * One seat in the batch: either an open slot or one member of a circle.
     *
     * Exactly one of the two is meaningful, and the pair is kept together rather than as two lists
     * because the reply is positional: line i of the answer is seat i of this list.
     */
    record Unit(RelationSlotView slot, int circle) {

        boolean fills() {
            return slot != null;
        }
    }

    /** The whole split of one request. */
    record Plan(int requested, int fill, int fresh, List<Unit> units, List<Circle> circles) {

        int size() {
            return units.size();
        }

        boolean isEmpty() {
            return units.isEmpty();
        }

        /** Seats {@code [from, from + count)} of the batch, clamped to what the plan holds. */
        List<Unit> slice(int from, int count) {
            if (from < 0 || from >= units.size() || count <= 0) {
                return List.of();
            }
            return units.subList(from, Math.min(units.size(), from + count));
        }

        /** Slots of these seats, in seat order. */
        List<RelationSlotView> slotsOf(List<Unit> seats) {
            List<RelationSlotView> out = new ArrayList<>();
            for (Unit unit : seats) {
                if (unit.fills()) {
                    out.add(unit.slot());
                }
            }
            return out;
        }

        /** Circles these seats touch, in seat order and without repeats. */
        List<Circle> circlesOf(List<Unit> seats) {
            Set<Integer> seen = new LinkedHashSet<>();
            for (Unit unit : seats) {
                if (unit.circle() >= 0 && unit.circle() < circles.size()) {
                    seen.add(unit.circle());
                }
            }
            List<Circle> out = new ArrayList<>(seen.size());
            for (Integer index : seen) {
                out.add(circles.get(index));
            }
            return out;
        }

        /** One log line: how the request was split. */
        String summary() {
            return "目标 " + requested + " 位 = 补位 " + fill + " + 新关系 " + fresh
                    + "（小圈 " + circles.size() + " 组）";
        }
    }

    /**
     * Builds the split of one resident request.
     *
     * {@code firstBatch} is true when the project has no ordinary resident yet, which is the only
     * case where the 80/20 share applies: once the world has people, every open slot is filled
     * before another stranger is invented.
     */
    static Plan plan(int requested, boolean firstBatch, List<RelationSlotView> pending,
                     List<CastCandidate> cast, List<String> places) {
        int total = Math.max(0, requested);
        if (total == 0) {
            return new Plan(0, 0, 0, List.of(), List.of());
        }
        List<RelationSlotView> slots = pending == null ? List.of() : pending;
        int seatsForSlots = firstBatch ? (int) Math.round(total * FIRST_BATCH_FILL_SHARE) : total;
        int fill = Math.min(Math.max(0, seatsForSlots), slots.size());
        int fresh = total - fill;

        List<Circle> circles = circles(fresh, cast, places);
        List<Unit> units = new ArrayList<>(total);
        for (int i = 0; i < fill; i++) {
            units.add(new Unit(slots.get(i), NO_CIRCLE));
        }
        for (int c = 0; c < circles.size(); c++) {
            for (int member = 0; member < circles.get(c).size(); member++) {
                units.add(new Unit(null, c));
            }
        }
        return new Plan(total, fill, fresh, List.copyOf(units), List.copyOf(circles));
    }

    /** Splits the new people into circles of two or three, each with a place and an outward link. */
    private static List<Circle> circles(int fresh, List<CastCandidate> cast, List<String> places) {
        if (fresh <= 0) {
            return List.of();
        }
        int groups = Math.max(1, (fresh + CIRCLE_MAX - 1) / CIRCLE_MAX);
        int base = fresh / groups;
        int remainder = fresh % groups;
        List<CastCandidate> known = cast == null ? List.of() : cast;
        List<String> where = places == null ? List.of() : places;
        List<Circle> out = new ArrayList<>(groups);
        for (int i = 0; i < groups; i++) {
            int size = base + (i < remainder ? 1 : 0);
            String place = where.isEmpty() ? null : where.get(i % where.size());
            CastCandidate link = linkTo(known, place, i);
            out.add(new Circle(size, place,
                    link == null ? null : link.name(), link == null ? null : link.location()));
        }
        return out;
    }

    /** Picks the character a circle links to: same place first, then round robin over the cast. */
    private static CastCandidate linkTo(List<CastCandidate> cast, String place, int index) {
        if (cast.isEmpty()) {
            return null;
        }
        if (place != null) {
            for (CastCandidate candidate : cast) {
                if (place.equals(candidate.location()) && candidate.name() != null) {
                    return candidate;
                }
            }
        }
        for (int step = 0; step < cast.size(); step++) {
            CastCandidate candidate = cast.get((index + step) % cast.size());
            if (candidate.name() != null && !candidate.name().isBlank()) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Prompt block that tells the model which new people already know each other.
     *
     * Naming the group in the prompt is what makes the reply read as one shared life (the same
     * workshop, the same lane) instead of two strangers who happen to share a place value; the
     * edges are still written by code afterwards, because the model's own claims are not data.
     */
    static String promptBlockForCircles(List<Circle> circles) {
        if (circles == null || circles.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[Old circles] The people of one circle already know each other before the world starts:")
                .append(" write each circle as one shared slice of life (the same workshop, the same lane, the")
                .append(" same market stall), let them name each other in their detail, and never write them as")
                .append(" strangers who meet for the first time.\n");
        int index = 1;
        for (Circle circle : circles) {
            sb.append("  ").append(index++).append(". ").append(circle.size()).append(" people");
            if (circle.location() != null && !circle.location().isBlank()) {
                sb.append(" at ").append(circle.location());
            }
            if (circle.linked()) {
                sb.append(", old acquaintances of ").append(circle.linkName());
                if (circle.linkLocation() != null && !circle.linkLocation().isBlank()
                        && !circle.linkLocation().equals(circle.location())) {
                    sb.append(" (").append(circle.linkLocation()).append(")");
                }
            }
            sb.append('\n');
        }
        sb.append("Rules: everybody inside a circle knows everybody else by name; the first person of a")
                .append(" circle is the one who also knows the named character from before, and their detail")
                .append(" says how; each of them still keeps their own home and their own trade.");
        return sb.toString();
    }
}
