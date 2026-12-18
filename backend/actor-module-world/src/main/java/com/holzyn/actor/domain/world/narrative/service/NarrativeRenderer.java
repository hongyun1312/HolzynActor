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

import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.vo.NarrativeStoryVO;
import com.holzyn.actor.domain.world.service.WorldMemoryService;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.i18n.LocalizedText;
import com.holzyn.actor.shared.port.world.WorldSettingPort;
import com.holzyn.actor.shared.view.ContentLanguage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Renders and stores the day's story.
 *
 * <p>The model call itself belongs to the director; what lives here is the story that has to
 * exist when the model does not answer, and the single write into the world chronicle. Keeping
 * both in one class means "a day always has a story" is a property of this file, not a promise
 * spread over two call sites.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NarrativeRenderer {

    private final WorldMemoryService worldMemoryService;
    private final WorldSettingPort worldSettingPort;

    /**
     * Writes the day's story into the chronicle (one row per day, replaced on re-run).
     *
     * @param projectId project id
     * @param day the day the story is about
     * @param story story text
     */
    public void persist(long projectId, long day, String story) {
        if (story == null || story.isBlank()) {
            return;
        }
        ContentLanguage language = ContentLanguage.DEFAULT;
        try {
            if (worldSettingPort != null) {
                ContentLanguage resolved = worldSettingPort.contentLanguage(projectId);
                if (resolved != null) {
                    language = resolved;
                }
            }
        } catch (Exception e) {
            log.debug("[叙事] 故事标题语言读取失败，使用默认语言: project={} : {}", projectId, e.getMessage());
        }
        worldMemoryService.appendNarrativeChronicle(projectId, day, day * 24L + 23L,
                LocalizedText.of(language, "最近一天的故事", "The latest day's story"), story);
    }

    /**
     * Story already written for the most recent day, null when none exists yet.
     *
     * <p>Used to reject a verbatim repeat of yesterday: the output guard already turns such a
     * repeat into a failed call, so the director has to know what it must not repeat.</p>
     *
     * @param projectId project id
     * @return story text of the newest day, or null
     */
    public String previousStory(long projectId) {
        NarrativeStoryVO story = worldMemoryService.latestNarrativeStory(projectId);
        return story == null || story.content() == null || story.content().isBlank() ? null : story.content();
    }

    /**
     * Deterministic story used when the model is unavailable or disabled.
     *
     * <p>It is built from the beat and the evidence only: today's intent, the obstacle, the turn
     * and one thing that actually happened. That is still a story with a shape, and it never
     * invents a fact the world did not have.</p>
     *
     * @param thread today's line (may be null)
     * @param beat today's beat
     * @param evidence what really happened, most important first
     * @return three to five sentences
     */
    public String templateStory(NarrativeThread thread, NarrativeBeat beat, List<WorldEventView> evidence) {
        StringBuilder sb = new StringBuilder();
        String subject = thread == null || thread.getTitle() == null ? "镇上的旧事" : thread.getTitle();
        sb.append("这一天，").append(subject).append("又往前走了一步。");
        if (beat.getIntent() != null && !beat.getIntent().isBlank()) {
            sb.append(beat.getIntent().trim()).append("。");
        }
        if (beat.getObstacle() != null && !beat.getObstacle().isBlank()) {
            sb.append(beat.getObstacle().trim()).append("。");
        }
        if (beat.getTurnHint() != null && !beat.getTurnHint().isBlank()) {
            sb.append("没想到的是，").append(beat.getTurnHint().trim()).append("。");
        }
        if (evidence != null && !evidence.isEmpty()) {
            sb.append("到了傍晚，人们还在说：").append(abbreviate(evidence.get(0).title(), 40)).append("。");
        }
        sb.append("事情还没有结果，明天怕是还有后续。");
        return sb.toString();
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
