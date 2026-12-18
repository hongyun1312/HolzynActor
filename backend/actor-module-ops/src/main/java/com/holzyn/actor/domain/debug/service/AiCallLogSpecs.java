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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Query filter for the AI call log table, shared by every debug page that lists calls.
 *
 * The filter semantics used to exist twice, once in the controller and once in the trace
 * service, and had already drifted: only the service supported `characterId`. Two pages over
 * one table returning different result sets for the same keyword is a defect, not a choice.
 *
 * Every argument is optional. A null or blank value contributes no predicate, so the caller
 * never has to special-case "no filter".
 */
public final class AiCallLogSpecs {

    private AiCallLogSpecs() {
    }

    /**
     * Build the filter.
     *
     * @param projectId project scope (null = all projects)
     *
     * @param characterId character scope (null = all characters)
     *
     * @param scene prompt scene code (null/blank = all scenes)
     *
     * @param status call status (null/blank = all statuses)
     *
     * @param keyword case-insensitive substring over system prompt, user prompt, response and
     *                error message (null/blank = no keyword)
     *
     * @param startDate inclusive lower bound as yyyy-MM-dd (null/blank/unparsable = unbounded)
     *
     * @param endDate inclusive upper bound as yyyy-MM-dd (null/blank/unparsable = unbounded)
     *
     * @return specification with the predicates that apply
     */
    public static Specification<ActorAiCallLog> filter(Long projectId, Long characterId, String scene,
                                                       String status, String keyword,
                                                       String startDate, String endDate) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (projectId != null) {
                ps.add(cb.equal(root.get("projectId"), projectId));
            }
            if (characterId != null) {
                ps.add(cb.equal(root.get("characterId"), characterId));
            }
            if (scene != null && !scene.isBlank()) {
                ps.add(cb.equal(root.get("scene"), scene));
            }
            if (status != null && !status.isBlank()) {
                ps.add(cb.equal(root.get("status"), status));
            }
            if (keyword != null && !keyword.isBlank()) {
                String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("systemPrompt")), like),
                        cb.like(cb.lower(root.get("userPrompt")), like),
                        cb.like(cb.lower(root.get("response")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("errorMessage"), "")), like)
                ));
            }
            if (startDate != null && !startDate.isBlank()) {
                LocalDateTime start = parseDateStart(startDate);
                if (start != null) {
                    ps.add(cb.greaterThanOrEqualTo(root.get("createdAt"), start));
                }
            }
            if (endDate != null && !endDate.isBlank()) {
                LocalDateTime end = parseDateEnd(endDate);
                if (end != null) {
                    ps.add(cb.lessThanOrEqualTo(root.get("createdAt"), end));
                }
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
    }

    /**
     * Parse a yyyy-MM-dd date into the first instant of that day.
     *
     * @param raw date text (null/blank tolerated)
     *
     * @return start of day, or null when the text is absent or unparsable
     */
    public static LocalDateTime parseDateStart(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim()).atStartOfDay();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Parse a yyyy-MM-dd date into the last instant of that day, so an inclusive upper bound
     * does not drop rows recorded later the same day.
     *
     * @param raw date text (null/blank tolerated)
     *
     * @return end of day, or null when the text is absent or unparsable
     */
    public static LocalDateTime parseDateEnd(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim()).atStartOfDay().plusDays(1).minusNanos(1);
        } catch (Exception e) {
            return null;
        }
    }
}
