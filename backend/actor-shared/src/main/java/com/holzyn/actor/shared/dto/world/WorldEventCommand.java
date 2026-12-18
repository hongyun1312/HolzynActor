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

package com.holzyn.actor.shared.dto.world;

import java.util.List;

/**
 * 世界事件写入命令（P42 的入参）。
 *
 * <p><b>谁组装</b>：外部通道（unity 环境上报）与 world 引擎内部的派生事件（事实/宏观/天气/世界帧/编年史/演化归档）。
 * <b>谁消费</b>：{@code world} 插件（{@code WorldEventBus.publish}）。</p>
 *
 * <p><b>为什么是「8 个主干 + 8 个扩展」两段</b>：前 8 个（kind/source/visibility/title/content/importance/
 * gameHour/sourceKey）是任何一条事件都必须表达的，外部通道只需要这一段——所以保留了 8 参构造器，
 * unity 的上报点一个字都不用改；后 8 个（角色 ref 列表、场景/演化追踪、地点、结构化载荷、因果父事件）
 * 只有引擎内部派生事件才填，外部通道填不了也不该填。分成两段而不是「一个 16 参构造器」，是为了让
 * 外部通道的调用点读起来仍然是 8 个参数，扩展字段只在真正需要的地方出现。</p>
 *
 * <p><b>{@code characterRefs} 与 {@code characterId} 并存</b>：{@code characterId} 是
 * {@code actor_event.character_id} 这一列的兼容字段（历史查询与前端按单角色筛选用），
 * {@code characterRefs} 是 {@code character_ids} 的统一 ref 形态（{@code special:{id}} / {@code crowd:{id}}）。
 * 两者可同时给，总线去重后一起落库——不要因为有了 ref 列表就删单列，前端「按角色查事件」还在用它。</p>
 *
 * <p><b>{@code sourceKey} 的用途</b>：幂等键。同一帧天气因为重连/重试被上报两次时，
 * 事件总线按这个键去重；缺省 {@code null} 表示不去重（每次都写一条）。</p>
 *
 * <p><b>{@code causeEventId} 的用途</b>：因果链父事件。非空时总线读父事件推导
 * {@code correlationId} 与 {@code depth}（子事件不手填这两项，填了也会被父事件覆盖）。</p>
 *
 * @param kind 事件类别（{@code world} / {@code dialogue} / {@code item} / {@code fact} / {@code world_frame} …）
 *
 * @param source 来源（{@code unity} / {@code engine} / {@code ai} / {@code manual} / {@code fact} …）
 *
 * @param visibility 可见性（{@code global} / {@code location} / {@code private}；{@code null}=location）
 *
 * @param title 标题（可空）
 *
 * @param content 正文（可空）
 *
 * @param importance 重要度 1~5（{@code null}=未评级；≥3 会触发感知通道，外部通道一般用 2）
 *
 * @param gameHour 事件发生的游戏小时（{@code null}=0）
 *
 * @param sourceKey 幂等键（可空）
 *
 * @param characterId 主角色 ID（可空；落 {@code character_id} 兼容列）
 *
 * @param characterRefs 参与角色 ref 列表（可空；落 {@code character_ids}）
 *
 * @param sceneId 关联场景 ID（可空）
 *
 * @param evolutionId 关联演化会话 ID（可空）
 *
 * @param locationId 发生地点 ID（可空）
 *
 * @param locationName 地点名快照（可空）
 *
 * @param payloadJson 结构化载荷 JSON（可空；本契约不引 Jackson，调用方自行序列化）
 *
 * @param causeEventId 因果父事件 ID（可空）
 *
 * @param decisionSource 决策来源枚举名（可空； 剩余次批补，行动事件透传「这条行动是 AI 决策
 *     还是程序化兜底」）。<b>合法性由调用方保证</b>：枚举白名单（{@code DecisionSource}）住在 agent
 *     决策域，shared 不引它；实现只做长度截断，不做白名单校验——把白名单抄进 shared 就是第二份口径。
 */
public record WorldEventCommand(
        String kind,
        String source,
        String visibility,
        String title,
        String content,
        Integer importance,
        Long gameHour,
        String sourceKey,
        Long characterId,
        List<String> characterRefs,
        Long sceneId,
        Long evolutionId,
        Long locationId,
        String locationName,
        String payloadJson,
        Long causeEventId,
        String decisionSource
) {

    /**
     * 8 字段紧凑构造器：外部通道（unity 环境上报）的历史形状，扩展字段全部留空。
     *
     * @param kind 事件类别
     *
     * @param source 来源
     *
     * @param visibility 可见性（{@code null}=总线缺省）
     *
     * @param title 标题
     *
     * @param content 正文
     *
     * @param importance 重要度
     *
     * @param gameHour 游戏小时
     *
     * @param sourceKey 幂等键
     */
    public WorldEventCommand(String kind, String source, String visibility, String title, String content,
                             Integer importance, Long gameHour, String sourceKey) {
        this(kind, source, visibility, title, content, importance, gameHour, sourceKey,
                null, null, null, null, null, null, null, null, null);
    }

    /**
 * 10 字段构造器：带主角色 + 参与 ref 的事件（补：growth 侧 7 个事件发布点）。
     *
     * <p><b>为什么单独开一个而不是让调用方写 17 参</b>：growth 的事件（婴儿啼哭、继承遗物、
     * 演化归档）都只填这 10 项，其余 7 项恒为 {@code null}。17 参全量传会逼调用方数 7 个
     * {@code null}，数错一位就是把场景 id 当成演化 id 落库——这种错误编译期查不出来。</p>
     *
     * @param kind 事件类别
     *
     * @param source 来源
     *
     * @param visibility 可见性（{@code null}=总线缺省）
     *
     * @param title 标题
     *
     * @param content 正文
     *
     * @param importance 重要度
     *
     * @param gameHour 游戏小时
     *
     * @param sourceKey 幂等键
     *
     * @param characterId 主角色 ID（落 {@code character_id} 兼容列）
     *
     * @param characterRefs 参与角色 ref 列表（落 {@code character_ids}）
     */
    public WorldEventCommand(String kind, String source, String visibility, String title, String content,
                             Integer importance, Long gameHour, String sourceKey,
                             Long characterId, List<String> characterRefs) {
        this(kind, source, visibility, title, content, importance, gameHour, sourceKey,
                characterId, characterRefs, null, null, null, null, null, null, null);
    }
}
