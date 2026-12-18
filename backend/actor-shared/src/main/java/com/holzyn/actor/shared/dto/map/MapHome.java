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

package com.holzyn.actor.shared.dto.map;

import java.util.List;

/**
 * 角色住所（{@link com.holzyn.actor.shared.port.map.MapQueryPort#homeOf}）。
 *
 * <p>字段对应现状 {@code WorldMapVO.HomeVO} 与 {@code ActorHomeMember}，但只保留「别人需要知道的」：
 * 家在哪、在哪个地点、谁住这里、是不是户主。装饰等级/备注这类**只给前端看**的字段留在 map 模块的 VO，
 * 不进契约——契约每多一个字段，就有 4 个模块要跟着改。</p>
 *
 * @param homeId 住所 ID
 * @param name 住所名（如「澄江镇 12 号」）
 * @param locationId 所属地点 ID（可为 null：尚未落位）
 * @param locationName 所属地点名（可为 null）
 * @param x 沙盘 X（格）
 * @param z 沙盘 Z（格）
 * @param region 所在区域名（可为 null）
 * @param roomLabel 该角色住的房间标签（如「东厢」，可为 null）
 * @param owner 是否户主
 * @param memberRefs 全部住户的角色引用（含本人；边界稳定、按登记顺序）
 */
public record MapHome(
        long homeId,
        String name,
        Long locationId,
        String locationName,
        double x,
        double z,
        String region,
        String roomLabel,
        boolean owner,
        List<String> memberRefs) {
}
