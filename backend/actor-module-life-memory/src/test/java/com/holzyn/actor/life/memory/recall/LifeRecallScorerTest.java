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

package com.holzyn.actor.life.memory.recall;

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 召回打分：线索优先、无线索也能靠重要度想起、旧事不会瞬间归零。
 */
class LifeRecallScorerTest {

    private static final long NOW = 30 * 86400L;

    private static LifeEpisode episode(int importance, long endSecond, double salience) {
        LifeEpisode episode = new LifeEpisode();
        episode.setImportance(importance);
        episode.setGameSecondEnd(endSecond);
        episode.setSalience(salience);
        return episode;
    }

    @Test
    @DisplayName("提到某人时，与他有关的情节排在最近但无关的情节前面")
    void cueBeatsRecency() {
        LifeEpisode recent = episode(3, NOW - 3600, 0.2);
        LifeEpisode linked = episode(3, NOW - 20 * 86400, 0.4);
        double recentScore = LifeRecallScorer.score(recent, 0, false, false, NOW);
        double linkedScore = LifeRecallScorer.score(linked, 1, false, false, NOW);
        assertTrue(linkedScore > recentScore, "线索相关度应压过新鲜度");
    }

    @Test
    @DisplayName("没有线索时，重要的事仍能被想起")
    void importantSurvivesWithoutCue() {
        LifeEpisode oldImportant = episode(5, NOW - 60 * 86400, 0.8);
        double score = LifeRecallScorer.score(oldImportant, 0, false, false, NOW);
        assertTrue(score > 0.2, "旧但重要的事不应归零，实际=" + score);
    }

    @Test
    @DisplayName("地点命中提供额外相关度；两个实体以上相关度封顶 1")
    void placeAndEntityRelevance() {
        assertEquals(0.3, LifeRecallScorer.relevance(0, true), 1e-9);
        assertEquals(1.0, LifeRecallScorer.relevance(3, true), 1e-9);
        assertEquals(0.5, LifeRecallScorer.relevance(1, false), 1e-9);
    }

    @Test
    @DisplayName("新鲜度以 7 游戏日半衰：7 天后约 0.5")
    void recencyHalfLife() {
        assertEquals(1.0, LifeRecallScorer.recency(NOW, NOW), 1e-9);
        assertEquals(0.5, LifeRecallScorer.recency(NOW - 7 * 86400, NOW), 1e-6);
        assertEquals(0.25, LifeRecallScorer.recency(NOW - 14 * 86400, NOW), 1e-6);
    }

    @Test
    @DisplayName("分数落在 0~1，且挂未完成事项会加分")
    void scoreStaysNormalizedAndOpenLoopAdds() {
        LifeEpisode episode = episode(3, NOW - 86400, 0.5);
        double plain = LifeRecallScorer.score(episode, 1, true, false, NOW);
        double withLoop = LifeRecallScorer.score(episode, 1, true, true, NOW);
        assertTrue(plain >= 0 && plain <= 1, "分数越界：" + plain);
        assertTrue(withLoop > plain, "未完成事项应加分");
    }
}
