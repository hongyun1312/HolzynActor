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
import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeIdentity;
import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.entity.LifeWorking;
import com.holzyn.actor.life.memory.recall.LifeCertainty;
import com.holzyn.actor.life.memory.recall.LifeRecallResult;
import com.holzyn.actor.life.memory.recall.LifeTexts;
import com.holzyn.actor.life.memory.recall.ScoredEpisode;
import com.holzyn.actor.life.memory.repository.LifeIdentityRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;

/**
 * 记忆渲染：把召回结果写成"这个人自己会说的话"。
 *
 * <p><b>与旧实现的区别</b>：旧注入段是"以下是你的记忆，不得遗忘或前后矛盾"——那是给数据库写
 * 约束，不是给角色写记忆。本类只写四段第一人称的短句：最近的日子、此刻想起的事、还搁着的事、
 * 对某人的印象；确信度低时自然地说"我印象里""我好像记得"，而不是把不确定硬说成事实。</p>
 *
 * <p><b>为什么渲染放在记忆域</b>：同一批记忆在对话、决策、主动搭话里被用到，如果各拼一份，
 * 同一件事会以三种口吻出现。渲染口径只能有一处。</p>
 *
 * <p><b>预算</b>：段落按优先级拼接（此刻想起 &gt; 还搁着的事 &gt; 最近的日子 &gt; 印象），
 * 超出字符预算就停，宁可少说也不截断成半句。</p>
 */
@Service
public class LifeMemoryRenderer {

    private final LifeRecallService recallService;

    private final LifeEntityIndexer entityIndexer;

    private final LifeIdentityRepository identityRepository;

    private final LifeDiaryService diaryService;

    /** 记忆段头：先说清楚"本段之外就是想不起来"，再列记得的事。 */
    private static final String HEADER =
            "【记忆边界】下面是你确实记得的事；没写到的就是想不起来——不要编共同经历、旧交情或具体日期地点，"
                    + "拿不准就照实说记不清。";

    /** 段尾短提醒（长提示词里重复一次，模型更容易照做）。 */
    private static final String FOOTER = "（没写到的就是想不起来，别硬编。）";

    /** 完全没有可召回内容时的最短记忆段：仍然要交代"想不起来别编"。 */
    private static final String EMPTY_SEGMENT =
            "【记忆边界】这会儿没想起什么相关的事；不要编共同经历、旧交情或具体日期地点，拿不准就照实说记不清。";

    /** 注入段的字符预算。 */
    @Value("${holzyn.actor.life-memory.render.max-chars:900}")
    private int maxChars = 900;

    public LifeMemoryRenderer(LifeRecallService recallService,
                              LifeEntityIndexer entityIndexer,
                              LifeIdentityRepository identityRepository,
                              LifeDiaryService diaryService) {
        this.recallService = recallService;
        this.entityIndexer = entityIndexer;
        this.identityRepository = identityRepository;
        this.diaryService = diaryService;
    }

    /**
     * 对话/决策注入用的记忆段。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param query        情境文本（可空）
     *
     * @param placeName    当前地点（可空）
     *
     * @return 已渲染的文本（无记忆时为空串）
     */
    public String promptSegment(long projectId, String characterRef, String query, String placeName) {
        return render(recallService.recall(projectId, characterRef, query, placeName), projectId, characterRef);
    }

    /**
     * 渲染一个召回结果（纯函数，便于单测）。
     *
     * @param result       召回结果
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 已渲染的文本（无内容时为空串）
     */
    public String render(LifeRecallResult result, long projectId, String characterRef) {
        if (characterRef == null || characterRef.isBlank()) {
            return "";
        }
        if (result == null || result.isEmpty()) {
            // 没有记忆时也要给边界：问起"第一次见面"这类从未发生的事，缺了这句话模型就会顺着编。
            return EMPTY_SEGMENT;
        }
        long now = result.cue() == null ? 0 : result.cue().gameSecond();
        List<String> blocks = new ArrayList<>();
        blocks.add(HEADER);
        String current = renderEpisodes(result.episodes(), now);
        if (!current.isEmpty()) {
            blocks.add("【此刻想起】\n" + current);
        }
        String loops = renderOpenLoops(result.openLoops());
        if (!loops.isEmpty()) {
            blocks.add("【还搁着的事】\n" + loops);
        }
        String recent = renderRecent(result.episodes(), now);
        if (!recent.isEmpty()) {
            blocks.add("【你最近的日子】\n" + recent);
        }
        String impressions = renderImpressions(result.impressions(), projectId);
        if (!impressions.isEmpty()) {
            blocks.add(impressions);
        }
        blocks.add(FOOTER);
        return joinWithinBudget(blocks);
    }

    /**
     * L1 工作记忆注入段。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 已渲染的文本（无内容时为空串）
     */
    public String workingSegment(long projectId, String characterRef) {
        List<LifeWorking> items = recallService.recall(projectId, characterRef, null, null).working();
        if (items.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner("\n");
        for (LifeWorking item : items) {
            if (item.getContent() == null || item.getContent().isBlank()) {
                continue;
            }
            joiner.add("- " + prefixOf(item.getItemType()) + LifeTexts.truncate(item.getContent(), 80));
        }
        return joiner.length() == 0 ? "" : "【心里正惦记】\n" + joiner;
    }

    /**
     * 自我叙事段（身份/信念/心里话）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 已渲染的文本（无内容时为空串）
     */
    public String coreSegment(long projectId, String characterRef) {
        List<LifeIdentity> blocks = identityRepository
                .findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(projectId, characterRef, false);
        if (blocks.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner("\n");
        for (LifeIdentity block : blocks) {
            if (block.getContent() == null || block.getContent().isBlank()) {
                continue;
            }
            String name = block.getBlockName() == null ? "我心里" : block.getBlockName();
            joiner.add("- " + name + "：" + LifeTexts.truncate(block.getContent(), 120));
        }
        return joiner.length() == 0 ? "" : "【我心里的事】\n" + joiner;
    }

    /**
     * 最近一篇日记（当作长期的自我叙述参考）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 日记正文；没有返回空串
     */
    public String diaryContext(long projectId, String characterRef) {
        Optional<LifeDiary> diary = diaryService.latest(projectId, characterRef);
        return diary.map(value -> "【我最近写的】\n" + LifeTexts.truncate(value.getText(), 200)).orElse("");
    }

    /**
     * 一条情节的一句话（用于检索命中/时间线）。
     *
     * @param episode       情节
     *
     * @param nowGameSecond 当前游戏秒
     *
     * @return 第一人称短句（永不为空）
     */
    public String episodeLine(LifeEpisode episode, long nowGameSecond) {
        if (episode == null) {
            return "";
        }
        long currentDay = Math.floorDiv(Math.max(0, nowGameSecond), 86400L);
        String when = relativeDay(episode.getGameDay(), currentDay);
        StringBuilder line = new StringBuilder();
        int certainty = episode.getCertainty() == null ? 70 : episode.getCertainty();
        if (certainty < LifeCertainty.CLEAR) {
            line.append(LifeCertainty.wording(certainty)).append('，');
        }
        if (!when.isEmpty()) {
            line.append(when);
        }
        String summary = LifeTexts.brief(LifeTexts.stripTransport(episode.getSummary()));
        boolean placeInSummary = episode.getPlaceName() != null && !episode.getPlaceName().isBlank()
                && summary.startsWith("在" + episode.getPlaceName());
        if (episode.getPlaceName() != null && !episode.getPlaceName().isBlank() && !placeInSummary) {
            line.append("在").append(episode.getPlaceName());
        }
        if (summary.isEmpty()) {
            return line.toString();
        }
        if (line.length() > 0) {
            line.append('，');
        }
        line.append(summary);
        if (certainty < LifeCertainty.VAGUE) {
            line.append("（记不太清了）");
        }
        return line.toString();
    }

    private String renderEpisodes(List<ScoredEpisode> episodes, long now) {
        StringJoiner joiner = new StringJoiner("\n");
        for (ScoredEpisode scored : episodes) {
            if (!"cue".equals(scored.reason())) {
                continue;
            }
            String line = episodeLine(scored.episode(), now);
            if (!line.isEmpty()) {
                joiner.add("- " + line);
            }
        }
        return joiner.length() == 0 ? "" : joiner.toString();
    }

    private String renderRecent(List<ScoredEpisode> episodes, long now) {
        StringJoiner joiner = new StringJoiner("\n");
        for (ScoredEpisode scored : episodes) {
            if ("cue".equals(scored.reason())) {
                continue;
            }
            String line = episodeLine(scored.episode(), now);
            if (!line.isEmpty()) {
                joiner.add("- " + line);
            }
        }
        return joiner.length() == 0 ? "" : joiner.toString();
    }

    private String renderOpenLoops(List<LifeOpenLoop> loops) {
        StringJoiner joiner = new StringJoiner("\n");
        for (LifeOpenLoop loop : loops) {
            String what = LifeTexts.truncate(loop.getWhat(), 80);
            if (what.isEmpty()) {
                continue;
            }
            if ("promise".equals(loop.getKind())) {
                what = LifeTexts.stripSelfCommitment(what);
            }
            String who = loop.getWithName() == null || loop.getWithName().isBlank() ? "" : loop.getWithName();
            joiner.add("- " + switch (loop.getKind() == null ? "" : loop.getKind()) {
                case "promise" -> (who.isEmpty() ? "我答应过一件事：" : "我答应过" + who + "：") + what;
                case "debt" -> (who.isEmpty() ? "我还欠着一笔：" : "我还欠着" + who + "：") + what;
                case "invitation" -> (who.isEmpty() ? "我约了人：" : "我约了" + who + "：") + what;
                case "secret" -> "有件事我没跟别人说：" + what;
                case "grudge" -> "这笔账我还记着：" + what;
                default -> "有件事还没完：" + what;
            });
        }
        return joiner.length() == 0 ? "" : joiner.toString();
    }

    private String renderImpressions(List<LifeImpression> impressions, long projectId) {
        StringJoiner joiner = new StringJoiner("\n");
        for (LifeImpression impression : impressions) {
            String name = displayNameOf(projectId, impression.getTargetRef());
            if (name == null) {
                continue;
            }
            StringBuilder line = new StringBuilder("【对").append(name).append("的印象】\n- ");
            line.append(moodWordFor(name, impression.getMood()));
            if (impression.getEventText() != null && !impression.getEventText().isBlank()) {
                line.append("：").append(LifeTexts.truncate(impression.getEventText(), 80));
            }
            if (impression.getCarriedText() != null && !impression.getCarriedText().isBlank()) {
                line.append("。这事我一直背着");
            }
            joiner.add(line.toString());
        }
        return joiner.length() == 0 ? "" : joiner.toString();
    }

    private String displayNameOf(long projectId, String targetRef) {
        if (targetRef == null) {
            return null;
        }
        if (LifeEntityIndexer.PLAYER_REF.equals(targetRef)) {
            return "你";
        }
        return entityIndexer.find(projectId, targetRef)
                .map(LifeEntityRef::getName)
                .orElse(null);
    }

    private String moodWordFor(String name, String mood) {
        boolean toPlayer = "你".equals(name);
        if (mood == null) {
            return toPlayer ? "我记着你" : "我记着这个人";
        }
        return switch (mood) {
            case "warm" -> toPlayer ? "你待我不错" : "这个人待我不错";
            case "cold" -> toPlayer ? "你让我心里发凉" : "这个人让我心里发凉";
            case "wary" -> toPlayer ? "我对你还留着心眼" : "这个人我得留个心眼";
            case "guilty" -> toPlayer ? "我有点对不住你" : "这个人我有点对不住";
            default -> toPlayer ? "我记着你" : "这个人我记着";
        };
    }

    private String prefixOf(String itemType) {
        if (itemType == null) {
            return "";
        }
        return switch (itemType) {
            case "intention" -> "我打算：";
            case "carry" -> "我心里搁着：";
            case "perception" -> "我刚看到：";
            case "context" -> "我知道：";
            case "emotion" -> "我心里：";
            default -> "";
        };
    }

    private String relativeDay(Long episodeDay, long currentDay) {
        if (episodeDay == null) {
            return "";
        }
        long days = currentDay - episodeDay;
        if (days <= 0) {
            return "今天";
        }
        if (days == 1) {
            return "昨天";
        }
        if (days == 2) {
            return "前天";
        }
        return days + "天前";
    }

    private String joinWithinBudget(List<String> blocks) {
        StringBuilder text = new StringBuilder();
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            if (text.length() >= maxChars) {
                break;
            }
            int remaining = maxChars - text.length();
            if (remaining < 20) {
                break;
            }
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(LifeTexts.truncate(block, remaining));
        }
        return text.toString();
    }
}
