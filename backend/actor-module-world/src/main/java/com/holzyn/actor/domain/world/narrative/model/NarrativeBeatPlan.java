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

package com.holzyn.actor.domain.world.narrative.model;

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The plan for one day's push on one line.
 *
 * <p>This is the only place where the director decides <em>what should happen</em>. Everything
 * downstream (the event, the stimuli, the goal) is a mechanical rendering of these fields, which
 * is why they are validated strictly and why the model is asked for keywords instead of prose.</p>
 *
 * @param beatType setup / escalate / turn / payoff
 * @param intent who wants what
 * @param obstacle who or what is in the way
 * @param turnHint an unexpected but explainable new fact or cost
 * @param stakes what is lost if nothing happens
 * @param targetRefs cast members the situation is addressed to
 * @param sceneName preferred location name, may be null
 * @param payoffCondition comma separated keywords that mark the payoff
 */
public record NarrativeBeatPlan(
        String beatType,
        String intent,
        String obstacle,
        String turnHint,
        String stakes,
        List<String> targetRefs,
        String sceneName,
        String payoffCondition
) {

    /**
     * Normalises nullable fields.
     */
    public NarrativeBeatPlan {
        if (targetRefs == null) {
            targetRefs = List.of();
        }
        if (beatType == null || beatType.isBlank()) {
            beatType = NarrativeBeat.TYPE_ESCALATE;
        }
    }

    /**
     * Rule-based plan used when the model is unavailable, disabled or over budget.
     *
     * @param thread the line being pushed
     * @return plan that needs no model
     */
    public static NarrativeBeatPlan template(NarrativeThread thread) {
        String title = thread == null || thread.getTitle() == null ? "镇上的旧事" : thread.getTitle();
        String premise = thread == null || thread.getPremise() == null ? title : thread.getPremise();
        return new NarrativeBeatPlan(NarrativeBeat.TYPE_ESCALATE,
                truncate(premise, 120),
                "相关的人各有盘算，谁也不肯先开口",
                null,
                thread == null || thread.getStakes() == null ? "再拖下去，这件事就没人记得了" : thread.getStakes(),
                List.of(),
                null,
                keywordsOf(title));
    }

    /**
     * Payoff keywords, split on the punctuation the prompt asks for.
     *
     * @return up to four non-blank keywords
     */
    public List<String> payoffKeywords() {
        if (payoffCondition == null || payoffCondition.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : payoffCondition.split("[,，、;；|]")) {
            String keyword = part.trim();
            if (keyword.length() >= 2 && out.size() < 4) {
                out.add(keyword);
            }
        }
        return out;
    }

    /**
     * Text injected into the world event and the stimulus. Written as a situation only: it
     * states what is happening and what is at stake, never what a character should do.
     *
     * @return one paragraph
     */
    public String situationText() {
        StringBuilder sb = new StringBuilder();
        sb.append(intent == null ? "" : intent.trim());
        if (obstacle != null && !obstacle.isBlank()) {
            sb.append("。").append(obstacle.trim());
        }
        if (turnHint != null && !turnHint.isBlank()) {
            sb.append("。").append(turnHint.trim());
        }
        if (stakes != null && !stakes.isBlank()) {
            sb.append("。").append(stakes.trim());
        }
        return sb.toString();
    }

    /** Two keywords from a title, used by the template plan. */
    private static String keywordsOf(String title) {
        String trimmed = title == null ? "" : title.trim();
        if (trimmed.length() > 8) {
            trimmed = trimmed.substring(0, 8);
        }
        return trimmed;
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /** Lower-cased beat type for comparisons. */
    public String normalizedBeatType() {
        return beatType == null ? NarrativeBeat.TYPE_ESCALATE : beatType.trim().toLowerCase(Locale.ROOT);
    }
}
