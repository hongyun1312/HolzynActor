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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.recall.LifeCertainty;
import com.holzyn.actor.life.memory.recall.LifeRecallResult;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.service.LifeEntityIndexer;
import com.holzyn.actor.life.memory.service.LifeImpressionService;
import com.holzyn.actor.life.memory.service.LifeOpenLoopService;
import com.holzyn.actor.life.memory.service.LifeRecallService;
import com.holzyn.actor.shared.dto.LifeImpressionView;
import com.holzyn.actor.shared.dto.LifeMemorySignal;
import com.holzyn.actor.shared.dto.LifeOpenLoopView;
import com.holzyn.actor.shared.port.LifeMemorySignalPort;

import java.util.ArrayList;
import java.util.List;

/**
 * 记忆信号面：把一次回忆折算成"情绪有多重、还欠几件、谁最该在意"。
 *
 * <p><b>为什么不让消费方自己从文本里算</b>：那等于要求语气模块理解记忆的内部结构。
 * 信号是记忆域对外的"读数"，口径（确信度分档、唤醒度、未完成计数）只能有一处定义。</p>
 *
 * <p><b>空情境返回什么</b>：返回零信号而不是伪造一条"最近的事"。没有可回忆的东西时，
 * 角色就该表现得平常——这也是评测里区分"有记忆"和"编记忆"的关键。</p>
 */
public class LifeMemorySignalAdapter implements LifeMemorySignalPort {

    private final LifeRecallService recallService;

    private final LifeEntityIndexer entityIndexer;

    private final LifeImpressionService impressionService;

    private final LifeOpenLoopService openLoopService;

    public LifeMemorySignalAdapter(LifeRecallService recallService,
                                   LifeEntityIndexer entityIndexer,
                                   LifeImpressionService impressionService,
                                   LifeOpenLoopService openLoopService) {
        this.recallService = recallService;
        this.entityIndexer = entityIndexer;
        this.impressionService = impressionService;
        this.openLoopService = openLoopService;
    }

    @Override
    public LifeMemorySignal signals(long projectId, String characterRef, String situation) {
        if (characterRef == null) {
            return LifeMemorySignal.empty();
        }
        LifeRecallResult result = recallService.recall(projectId, characterRef, situation, null);
        if (result.isEmpty()) {
            return LifeMemorySignal.empty();
        }
        int clear = 0;
        int vague = 0;
        int barely = 0;
        double arousalSum = 0;
        double valenceSum = 0;
        List<Long> episodeIds = new ArrayList<>();
        for (ScoredEpisode scored : result.episodes()) {
            int certainty = scored.episode().getCertainty() == null ? 70 : scored.episode().getCertainty();
            int tier = LifeCertainty.tier(certainty);
            if (tier == 0) {
                clear++;
            } else if (tier == 1) {
                vague++;
            } else {
                barely++;
            }
            arousalSum += scored.episode().getArousal() == null ? 0 : scored.episode().getArousal();
            double affect = scored.episode().getAffect() == null ? 0 : scored.episode().getAffect();
            valenceSum += affect / 2.0;
            if (scored.episode().getId() != null) {
                episodeIds.add(scored.episode().getId());
            }
        }
        int counted = result.episodes().size();
        double arousal = counted == 0 ? 0 : arousalSum / counted;
        double valence = counted == 0 ? 0 : valenceSum / counted;
        String topOpenLoop = result.openLoops().isEmpty() ? null : result.openLoops().get(0).getWhat();
        List<String> people = new ArrayList<>(result.cue().entityNames());
        return new LifeMemorySignal(arousal, valence, result.openLoops().size(), topOpenLoop,
                List.copyOf(people), List.copyOf(episodeIds), clear, vague, barely);
    }

    @Override
    public List<LifeOpenLoopView> openLoops(long projectId, String characterRef) {
        List<LifeOpenLoopView> views = new ArrayList<>();
        for (LifeOpenLoop loop : openLoopService.openOf(projectId, characterRef)) {
            views.add(new LifeOpenLoopView(loop.getId(), loop.getKind(), loop.getWithRef(), loop.getWithName(),
                    loop.getWhat(), loop.getDueGameSecond(), loop.getStatus(),
                    loop.getSalience() == null ? 0.5 : loop.getSalience()));
        }
        return List.copyOf(views);
    }

    @Override
    public LifeImpressionView impressionOf(long projectId, String subjectRef, String targetRef) {
        return impressionService.of(projectId, subjectRef, targetRef)
                .map(this::toView)
                .orElse(null);
    }

    private LifeImpressionView toView(LifeImpression impression) {
        return new LifeImpressionView(impression.getSubjectRef(), impression.getTargetRef(), impression.getMood(),
                impression.getImpact(), impression.getEventText(), impression.getOutcomeText(),
                impression.getCarriedText(), impression.getCertainty() == null ? 70 : impression.getCertainty());
    }

    /**
     * 解析角色引用的名字（调试/信号展示用）。
     *
     * @param projectId 项目 ID
     *
     * @param entityRef 实体引用
     *
     * @return 名字；未登记返回空串
     */
    public String nameOf(long projectId, String entityRef) {
        return entityIndexer.find(projectId, entityRef).map(entity -> entity.getName()).orElse("");
    }
}
