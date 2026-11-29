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

import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.entity.LifeWorking;

import java.util.List;

/**
 * 一次回忆的全部结果。
 *
 * <p>把"想起了哪些经历""还欠着哪些事""对谁是什么印象""此刻惦记什么"分成四组，
 * 是因为它们参与表达的方式不同：经历进叙述，未完成进追问，印象进语气，工作项进当下动作。
 *
 * @param cue          线索
 *
 * @param episodes     召回的情节（按分数倒序）
 *
 * @param openLoops    开着的未完成事项（按显著度倒序）
 *
 * @param impressions  与线索相关人物的有向印象
 *
 * @param working      此刻有效的工作项
 */
public record LifeRecallResult(
        LifeCue cue,
        List<ScoredEpisode> episodes,
        List<LifeOpenLoop> openLoops,
        List<LifeImpression> impressions,
        List<LifeWorking> working) {

    /**
     * 空结果（无记忆时使用）。
     *
     * @param cue 线索
     *
     * @return 空结果
     */
    public static LifeRecallResult empty(LifeCue cue) {
        return new LifeRecallResult(cue, List.of(), List.of(), List.of(), List.of());
    }

    /**
     * 是否什么都没想起来。
     *
     * @return true=四组都为空
     */
    public boolean isEmpty() {
        return episodes.isEmpty() && openLoops.isEmpty() && impressions.isEmpty() && working.isEmpty();
    }
}
