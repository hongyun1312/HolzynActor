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

package com.holzyn.actor.domain.mapgen.plugin;

import com.holzyn.actor.domain.mapnav.entity.ActorNpcPath;
import com.holzyn.actor.domain.mapnav.service.NpcSpatialView;
import com.holzyn.actor.domain.mapnav.vo.SpatialFix;
import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.dto.map.SpatialCandidateView;
import com.holzyn.actor.shared.dto.map.SpatialFixView;

/**
 * map 侧「实体/VO → 契约 record」的唯一投影口径。
 *
 * <p><b>为什么单独一个包内工具类</b>：{@code MapPathView} / {@code SpatialFixView} 分别被
 * {@code MapRuntimePortAdapter}（P55）、{@code SpatialQueryPortAdapter}（P70）、
 * {@code NpcMovementPortAdapter}（P78）用到。三个适配器各写一份映射，迟早出现「同一个坐标行
 * 在 P55 里有 {@code status}、在 P70 里没有」这类漂移——而它们指向的是同一行数据。</p>
 *
 * <p><b>空值口径</b>：实体列可空（{@code null}）时按契约的默认值降级（坐标 0、状态 {@code static}），
 * 与写入口 {@code NpcPositionService} 的落库默认值一致；「没有这一行」才返回 {@code null}/empty，
 * 由调用方决定语义。</p>
 */
final class MapViews {

    /** 工具类禁止实例化。 */
    private MapViews() {
    }

    /**
     * 权威路径行 → 契约投影。
     *
     * @param row 路径行（可空）
     *
     * @return 契约投影；{@code row} 为空时返回 {@code null}
     */
    static MapPathView pathView(ActorNpcPath row) {
        if (row == null) {
            return null;
        }
        return new MapPathView(row.getId(), row.getProjectId(), row.getMapId(), row.getNpcRef(),
                row.getPointsJson(), row.getLengthM(), row.getDepartGameSecond(),
                row.getArriveGameSecond(), row.getFromRef(), row.getToRef(), row.getReason(),
                row.getStatus(), row.getVersion());
    }

    /**
     * 空间定值 → 契约投影。
     *
     * @param fix 空间定值（可空）
     *
     * @return 契约投影；{@code fix} 为空时返回 {@code null}
     */
    static SpatialFixView fixView(SpatialFix fix) {
        if (fix == null) {
            return null;
        }
        return new SpatialFixView(fix.getNpcRef(), fix.getNpcName(), fix.getX(), fix.getZ(),
                fix.getHeading(), fix.getFeatureCode(), fix.getGameSecond(),
                fix.getLastChangedGameSecond(), fix.getStatus(), fix.getActivity(),
                fix.isIndoor(), fix.getSource());
    }

    /**
     * 空间候选 → 契约投影。
     *
     * @param candidate 候选（可空）
     *
     * @return 契约投影；{@code candidate} 为空时返回 {@code null}
     */
    static SpatialCandidateView candidateView(NpcSpatialView.Candidate candidate) {
        if (candidate == null) {
            return null;
        }
        return new SpatialCandidateView(candidate.getRef(), candidate.getName(), candidate.getKind(),
                candidate.getX(), candidate.getZ(), candidate.getDistanceM(), candidate.getBearing(),
                candidate.isStraightLine());
    }
}
