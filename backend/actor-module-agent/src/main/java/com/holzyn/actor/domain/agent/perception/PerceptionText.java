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

package com.holzyn.actor.domain.agent.perception;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the perception context injected into prompts (perception component).
 *
 * <p>Turns a {@link PerceptionVO} into the {@code 【What you see】} block. Pure static logic so the
 * layout can be unit tested. Empty sections are skipped; when nothing is injectable the method
 * returns an empty string and the caller keeps its previous behaviour.</p>
 *
 * <pre>
 * 【What you see】{world time}，{place}，{state}。
 * 最近你知晓的世界动态：
 * - {event}
 * ...
 * </pre>
 */
public final class PerceptionText {

    private PerceptionText() {
    }

    /**
     * Render the perception text (injectable as a system message).
     *
     * @param vo perception view (nullable)
     *
     * @return text; empty when nothing is worth injecting
     */
    public static String render(PerceptionVO vo) {
        if (vo == null) {
            return "";
        }
        List<String> bits = new ArrayList<>();
        if (notBlank(vo.gameTimeText())) {
            bits.add("现在是" + vo.gameTimeText());
        }
        boolean hasLocation = notBlank(vo.locationName());
        boolean hasState = notBlank(vo.ownState());
        if (hasLocation && hasState) {
            bits.add("你在" + vo.locationName() + "，正在" + vo.ownState());
        } else if (hasLocation) {
            bits.add("你身处" + vo.locationName());
        } else if (hasState) {
            bits.add("你正在" + vo.ownState());
        }
        List<String> events = vo.visibleEvents() == null ? List.of() : vo.visibleEvents();
        List<String> relations = vo.relationSummary() == null ? List.of() : vo.relationSummary();
        List<String> knowledge = vo.knowledgeHints() == null ? List.of() : vo.knowledgeHints();
        boolean hasGoals = notBlank(vo.goalsSummary());
        boolean hasPlan = notBlank(vo.planSummary());
        if (bits.isEmpty() && events.isEmpty() && relations.isEmpty() && knowledge.isEmpty()
                && !hasGoals && !hasPlan) {
            return "";
        }
        StringBuilder sb = new StringBuilder("【What you see】");
        sb.append(String.join("，", bits)).append("。");
        if (!events.isEmpty()) {
            sb.append("\n最近你知晓的世界动态：");
            for (String e : events) {
                sb.append("\n- ").append(e);
            }
        }
        if (!relations.isEmpty()) {
            sb.append("\n你的人际关系：");
            for (String r : relations) {
                sb.append("\n- ").append(r);
            }
        }
        if (hasGoals) {
            sb.append("\n").append(vo.goalsSummary());
        }
        if (hasPlan) {
            sb.append("\n").append(vo.planSummary());
        }
        // Knowledge snippets: they keep a decision from breaking the world's rules. Skipped when nothing matched.
        if (!knowledge.isEmpty()) {
            sb.append("\n你知晓的相关世界知识：");
            for (String k : knowledge) {
                sb.append("\n- ").append(k);
            }
        }
        return sb.toString();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
