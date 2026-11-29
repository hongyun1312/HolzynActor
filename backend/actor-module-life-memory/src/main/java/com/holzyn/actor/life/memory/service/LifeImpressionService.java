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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.recall.LifeCertainty;
import com.holzyn.actor.life.memory.recall.LifeLexicon;
import com.holzyn.actor.life.memory.recall.LifeTexts;
import com.holzyn.actor.life.memory.repository.LifeImpressionRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * 有向印象：我对某人的记忆。
 *
 * <p><b>为什么有向</b>：同一件事对双方的意义不同。A 记得"他救了我"，B 记得"我欠他一次"；
 * 做成无向关系会把这两种记忆压成一条，人物立刻就假了。</p>
 *
 * <p><b>单一写入口</b>：{@code life_impression} 只由本类写。写入方给"发生了什么事"，
 * 由本类决定印象的底色、分量、以及要不要记成"会背一辈子"。</p>
 */
@Service
public class LifeImpressionService {

    private final LifeImpressionRepository repository;

    public LifeImpressionService(LifeImpressionRepository repository) {
        this.repository = repository;
    }

    /**
     * 根据一段经历更新"我对他/她"的印象。
     *
     * @param projectId  项目 ID
     *
     * @param subjectRef 记忆持有者
     *
     * @param targetRef  被记住的人
     *
     * @param episode    触发印象的情节
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 更新后的印象；无法判断（同一人/缺参数）返回空
     */
    public Optional<LifeImpression> observe(long projectId, String subjectRef, String targetRef,
                                            LifeEpisode episode, long gameSecond) {
        if (subjectRef == null || targetRef == null || subjectRef.equals(targetRef) || episode == null) {
            return Optional.empty();
        }
        int affect = episode.getAffect() == null ? 0 : episode.getAffect();
        int importance = episode.getImportance() == null ? 3 : episode.getImportance();
        String impactKind = LifeLexicon.impactKindOf(episode.getEventKind(), affect);
        if ("none".equals(impactKind) && importance < 3) {
            // 寒暄里提到名字不算"留下印象"：否则一次闲谈就会把多年印象覆盖成"这个人我记着"。
            return Optional.empty();
        }
        String impact = LifeLexicon.impactOf(importance, Math.abs(affect));

        LifeImpression impression = repository
                .findByProjectIdAndSubjectRefAndTargetRef(projectId, subjectRef, targetRef)
                .orElseGet(() -> {
                    LifeImpression created = new LifeImpression();
                    created.setProjectId(projectId);
                    created.setSubjectRef(subjectRef);
                    created.setTargetRef(targetRef);
                    return created;
                });
        impression.setMood(LifeLexicon.moodOf(affect, impactKind));
        impression.setImpact(impact);
        impression.setEventText(LifeTexts.brief(episode.getSummary()));
        impression.setOutcomeText(outcomeOf(impactKind));
        if ("formative".equals(impact) || "carried".equals(impact)) {
            impression.setCarriedText(LifeTexts.truncate(episode.getSummary(), 60));
        }
        impression.setLastEpisodeId(episode.getId());
        impression.setGameSecond(gameSecond);
        impression.setCertainty(LifeCertainty.decay(85, 0, importance, Math.abs(affect)));
        return Optional.of(repository.save(impression));
    }

    /**
     * 取一对有向关系的印象。
     *
     * @param projectId  项目 ID
     *
     * @param subjectRef 记忆持有者
     *
     * @param targetRef  被记住的人
     *
     * @return 印象；没有记录返回空
     */
    public Optional<LifeImpression> of(long projectId, String subjectRef, String targetRef) {
        if (subjectRef == null || targetRef == null) {
            return Optional.empty();
        }
        return repository.findByProjectIdAndSubjectRefAndTargetRef(projectId, subjectRef, targetRef);
    }

    /**
     * 某人对所有人的印象（按最近更新倒序）。
     *
     * @param projectId  项目 ID
     *
     * @param subjectRef 记忆持有者
     *
     * @return 印象列表（无则空列表）
     */
    public List<LifeImpression> ofSubject(long projectId, String subjectRef) {
        return repository.findByProjectIdAndSubjectRefOrderByGameSecondDesc(projectId, subjectRef);
    }

    private String outcomeOf(String impactKind) {
        return switch (impactKind) {
            case "hurt" -> "我没有当场翻脸";
            case "helped" -> "我记下了这份好";
            case "owed" -> "我还欠着";
            case "owed_by" -> "对方还欠着我";
            default -> "";
        };
    }
}
