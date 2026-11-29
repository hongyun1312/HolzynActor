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
import com.holzyn.actor.life.memory.entity.LifeMoment;

import java.util.List;

/**
 * 一条被召回的情节及其证据。
 *
 * @param episode        情节
 *
 * @param moments        时刻（按发生顺序）
 *
 * @param score          召回分
 *
 * @param matchedEntities 线索命中的实体数
 *
 * @param reason         召回原因（cue/recent/open_loop/important；调试与评测用）
 */
public record ScoredEpisode(
        LifeEpisode episode,
        List<LifeMoment> moments,
        double score,
        int matchedEntities,
        String reason) {
}
