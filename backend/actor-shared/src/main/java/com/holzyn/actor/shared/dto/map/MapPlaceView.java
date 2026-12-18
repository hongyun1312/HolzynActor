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
import com.holzyn.actor.shared.dto.item.ItemView;


/**
 * 角色此刻所在的地点（P70 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code NpcPlaceView.Place}）。<b>谁消费</b>：growth（成长空间生成、
 * 空间动作池）、agent（感知的空间段）、npc（状态的空间判定）。</p>
 *
 * <p><b>为什么下沉成 record</b>：{@code NpcPlaceView.Place} 是 map 内部的 {@code @Data} 类，被 growth 的
 * 纯函数（{@code ProgrammaticSpaceFactory}）当作参数类型直接使用——值对象住在提供方模块里，
 * 消费方的签名就永远钉在 map 的包路径上。 的 item 批次对 {@code ItemView} 做过同样的下沉，
 * 判据一致：<b>跨模块当参数传的值对象，必须住 shared</b>。</p>
 *
 * <p><b>为什么保留 {@code known()/atOwnHome()/atOthersHome()}</b>：这三个判定是「地点可辨认 / 在自己家 /
 * 在别人家」，消费方（成长空间、感知口语）已经按这套语义写了分支。把判定留在 dto 里，
 * 与把「地点是否已知」变成调用方各自的字符串比较相比，只有一份口径。</p>
 *
 * @param featureCode 要素编码（地图要素的唯一业务键；未知地点为空串）
 *
 * @param name 地点名（未知地点为空串）
 *
 * @param category 要素类别（可空）
 *
 * @param indoor 是否室内
 *
 * @param hasHome 该要素是否登记了住处
 *
 * @param mine 是否是「我」的住处
 */
public record MapPlaceView(
        String featureCode,
        String name,
        String category,
        boolean indoor,
        boolean hasHome,
        boolean mine
) {

    /**
     * 地点是否可辨认（有名字才算）。
     *
     * @return true=有名字
     */
    public boolean known() {
        return name != null && !name.isBlank();
    }

    /**
     * 是否在自己的住处。
     *
     * @return true=自己的家
     */
    public boolean atOwnHome() {
        return mine;
    }

    /**
     * 是否在别人的住处。
     *
     * @return true=别人家
     */
    public boolean atOthersHome() {
        return hasHome && !mine;
    }
}
