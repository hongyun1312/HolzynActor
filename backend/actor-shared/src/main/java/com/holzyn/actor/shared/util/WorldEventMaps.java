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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 世界事件视图 → 界面/调试载荷的映射（剩余次批：从 {@code agent.event.WorldEventViews} 上收）。
 *
 * <p><b>为什么在 {@code shared.util} 而不是 {@code shared.dto}</b>：契约层只放 port 接口与 dto 记录
 * （{@code ContractGuardTest} 逐包断言），「把记录摊成展示 Map」是工具，不是契约。放在 util 让
 * 三个消费方（world 的 SSE/查询端点、legacy 的调试事件流）共用同一份字段口径。</p>
 *
 * <p><b>为什么返回 {@code Map} 而不是再定义一个展示记录</b>：这份 Map 是<b>线上载荷</b>——
 * 前端按 {@code world-event} 事件名直接消费它，字段（{@code id}/{@code eventId} 双写、
 * {@code characterIds} 逗号串、{@code gameTimeText}）是与既有前端约定的形状。改成 record 会
 * 让「加一个展示字段」变成契约变更，而它的唯一约束就是「前端读得懂」。{@code Map} 在
 * <b>契约签名</b>里被禁（§5.2），这里是工具方法的返回值，不构成跨模块契约面。</p>
 */
public final class WorldEventMaps {

    private WorldEventMaps() {
    }

    /**
     * 事件视图 → 统一载荷 Map（SSE 广播、查询端点、调试事件流共用）。
     *
     * @param e 事件视图（可空，空返回空 Map）
     *
     * @param worldClockService 世界时钟（解析 {@code gameTimeText}，可空则跳过该项）
     *
     * @return 载荷 Map（{@code id} 与 {@code eventId} 同值双字段，兼容新旧消费方）
     */
    public static Map<String, Object> toMap(WorldEventView e, WorldClockReadPort worldClockService) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (e == null) {
            return m;
        }
        m.put("id", e.id());
        m.put("eventId", e.id());
        m.put("projectId", e.projectId());
        m.put("kind", e.kind());
        m.put("source", e.source());
        m.put("title", e.title());
        m.put("content", e.content());
        m.put("characterId", e.characterId());
        m.put("characterIds", e.getCharacterIds());
        m.put("sceneId", e.sceneId());
        m.put("evolutionId", e.evolutionId());
        m.put("locationId", e.locationId());
        m.put("locationName", e.locationName());
        m.put("visibility", e.visibility());
        m.put("payloadJson", e.payloadJson());
        m.put("sourceKey", e.sourceKey());
        m.put("importance", e.importance());
        // V1.2 因果抽屉/实时浮层：前端按 causeEventId 懒加载父链，按 depth 控制缩进
        m.put("causeEventId", e.causeEventId());
        m.put("correlationId", e.correlationId());
        m.put("depth", e.depth());
        m.put("gameHour", e.gameHour());
        if (worldClockService != null) {
            m.put("gameTimeText", worldClockService.gameTimeTextOf(e.projectId(), e.gameHour()));
        }
        m.put("createdAt", e.createdAt());
        return m;
    }
}
