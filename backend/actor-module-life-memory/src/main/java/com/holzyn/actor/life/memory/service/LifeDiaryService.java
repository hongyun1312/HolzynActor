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

import com.holzyn.actor.life.memory.entity.LifeDiary;
import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.recall.LifeTexts;
import com.holzyn.actor.life.memory.repository.LifeDiaryRepository;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 日记：一天结束时，用第一人称把这一天收束成一段话。
 *
 * <p><b>为什么日记不是"摘要"</b>：摘要给检索用，日记给"自我叙述"用。角色翻看自己的日记时，
 * 看到的是"我今天在茶馆等了一下午，他没来"这种带情绪、带未完成的话，而不是三条要点。
 * 因此日记只取当天最重要的两三件事，末尾一定要提"还搁着的事"——那是第二天行为的种子。</p>
 *
 * <p><b>单一写入口</b>：{@code life_diary} 只由本类写。写入幂等：同一天重复触发只保留第一篇，
 * 由唯一键与 {@link #writeForDay} 的存在性检查共同保证。</p>
 */
@Service
public class LifeDiaryService {

    /** 日记里最多回顾的事件数。 */
    private static final int MAX_EVENTS = 3;

    private final LifeDiaryRepository diaryRepository;

    private final LifeEpisodeRepository episodeRepository;

    private final LifeOpenLoopService openLoopService;

    public LifeDiaryService(LifeDiaryRepository diaryRepository,
                            LifeEpisodeRepository episodeRepository,
                            LifeOpenLoopService openLoopService) {
        this.diaryRepository = diaryRepository;
        this.episodeRepository = episodeRepository;
        this.openLoopService = openLoopService;
    }

    /**
     * 为某游戏日写日记（已存在则直接返回）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameDay      游戏日（自纪元起）
     *
     * @return 日记
     */
    public LifeDiary writeForDay(long projectId, String characterRef, long gameDay) {
        Optional<LifeDiary> existing = diaryRepository
                .findByProjectIdAndCharacterRefAndGameDay(projectId, characterRef, gameDay);
        if (existing.isPresent()) {
            return existing.get();
        }
        List<LifeEpisode> episodes = episodeRepository
                .findByProjectIdAndCharacterRefAndGameDayAndDeletedOrderByGameSecondStartAsc(
                        projectId, characterRef, gameDay, false);
        List<LifeOpenLoop> loops = openLoopService.openOf(projectId, characterRef);
        LifeDiary diary = new LifeDiary();
        diary.setProjectId(projectId);
        diary.setCharacterRef(characterRef);
        diary.setGameDay(gameDay);
        diary.setGameSecond(gameDay * 86400L + 86399L);
        diary.setMood(moodOf(episodes));
        diary.setUnresolvedCount(loops.size());
        diary.setText(composeText(episodes, loops));
        diary.setSourceEpisodeIds(joinIds(episodes));
        return diaryRepository.save(diary);
    }

    /**
     * 最近几篇日记（倒序）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 日记列表（无则空列表）
     */
    public List<LifeDiary> recent(long projectId, String characterRef) {
        return diaryRepository.findTop7ByProjectIdAndCharacterRefOrderByGameDayDesc(projectId, characterRef);
    }

    /**
     * 最近一篇日记。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 日记；没有返回空
     */
    public Optional<LifeDiary> latest(long projectId, String characterRef) {
        List<LifeDiary> recent = recent(projectId, characterRef);
        return recent.isEmpty() ? Optional.empty() : Optional.of(recent.get(0));
    }

    private String composeText(List<LifeEpisode> episodes, List<LifeOpenLoop> loops) {
        if (episodes.isEmpty() && loops.isEmpty()) {
            return "今天没什么特别的，日子照旧。";
        }
        StringBuilder text = new StringBuilder();
        List<LifeEpisode> picked = new ArrayList<>(episodes);
        picked.sort(Comparator.comparingInt((LifeEpisode episode) ->
                episode.getImportance() == null ? 0 : episode.getImportance()).reversed());
        int count = 0;
        for (LifeEpisode episode : picked) {
            if (count >= MAX_EVENTS) {
                break;
            }
            String summary = LifeTexts.brief(episode.getSummary());
            if (summary.isEmpty()) {
                continue;
            }
            if (count == 0) {
                text.append("今天");
                boolean placeInSummary = episode.getPlaceName() != null
                        && !episode.getPlaceName().isBlank()
                        && summary.startsWith("在" + episode.getPlaceName());
                if (episode.getPlaceName() != null && !episode.getPlaceName().isBlank() && !placeInSummary) {
                    text.append("在").append(episode.getPlaceName());
                }
                text.append('，').append(summary).append('。');
            } else {
                text.append(summary).append('。');
            }
            count++;
        }
        text.append(closingLine(episodes));
        if (!loops.isEmpty()) {
            text.append("还有").append(loops.size()).append("件事没放下，");
            text.append(LifeTexts.truncate(loops.get(0).getWhat(), 40)).append("。");
        }
        return LifeTexts.truncate(text.toString(), 400);
    }

    private String closingLine(List<LifeEpisode> episodes) {
        int totalAffect = 0;
        int counted = 0;
        for (LifeEpisode episode : episodes) {
            if (episode.getAffect() != null) {
                totalAffect += episode.getAffect();
                counted++;
            }
        }
        if (counted == 0) {
            return "";
        }
        double average = totalAffect / (double) counted;
        if (average >= 1) {
            return "心里是松快的。";
        }
        if (average <= -1) {
            return "心里堵着一口气。";
        }
        return "说不上好坏，就这么过去了。";
    }

    private String moodOf(List<LifeEpisode> episodes) {
        int totalAffect = 0;
        int counted = 0;
        for (LifeEpisode episode : episodes) {
            if (episode.getAffect() != null) {
                totalAffect += episode.getAffect();
                counted++;
            }
        }
        if (counted == 0) {
            return "plain";
        }
        double average = totalAffect / (double) counted;
        if (average >= 1) {
            return "light";
        }
        if (average <= -1) {
            return "heavy";
        }
        return "plain";
    }

    private String joinIds(List<LifeEpisode> episodes) {
        StringBuilder ids = new StringBuilder();
        for (LifeEpisode episode : episodes) {
            if (episode.getId() == null) {
                continue;
            }
            if (ids.length() > 0) {
                ids.append(',');
            }
            ids.append(episode.getId());
        }
        return ids.toString();
    }
}
