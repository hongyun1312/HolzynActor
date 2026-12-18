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
 * 世界事件只读视图（{@code WorldEventPublishPort} 的返回体与订阅入参）。
 *
 * <p><b>谁产出</b>：事件总线实现（落库后的 {@code ActorEvent} 快照）。
 * <b>谁消费</b>：{@code WorldEventListener} 订阅方（事实感知、演绎触发、世界帧紧急更新、项目记忆即时提炼），
 * 以及需要事件 ID 的发布方。</p>
 *
 * <p><b>为什么是快照而不是实体</b>：订阅方跨模块分布（world 内部四家 + 后续 growth/memory），
 * 传实体等于把 {@code actor_event} 的 JPA 映射、懒加载与可写字段一起交给消费方——消费方一旦
 * {@code setXxx} 就会在别的事务里被 flush，这是「一个事件被下游改名」这类事故的入口。</p>
 *
 * <p><b>为什么只有 14 个字段</b>：实体有 23 个。{@code sceneId}/{@code evolutionId}/
 * {@code decisionSource}/{@code causeEventId}/{@code correlationId}/{@code depth}/{@code createdAt}
 * 只服务于「前端因果链抽屉」与「决策源追溯」的读侧，订阅方一个都没用到——按真实消费裁剪，
 * 契约不替未来预留字段（预留的字段没人填，比没有更糟）。</p>
 *
 * <p><b> 补进 7 列（上面的判断被实测推翻）</b>：沙盘的 {@code scene:event} 广播是<b>转发型</b>订阅方——
 * 它不判断事件内容，只把「与查询端点同源的那份载荷」原样推给前端。少了 {@code characterId}/
 * {@code sceneId}/{@code evolutionId}/{@code causeEventId}/{@code correlationId}/{@code depth}/
 * {@code createdAt}，沙盘流的事件浮层就与 {@code /api/events} 的字段口径分叉（同一个事件在两个入口
 * 长得不一样），这比「多带几列」更糟。裁定：转发型订阅方的字段需求算真实消费，补进视图；
 * {@code decisionSource} 仍不进（它只有决策源追溯读，无转发方）。</p>
 *
 * @param id 事件 ID（落库主键）
 *
 * @param projectId 项目 ID
 *
 * @param kind 事件类别（{@code action} / {@code world} / {@code fact} / {@code world_frame} …）
 *
 * @param source 来源（{@code unity} / {@code engine} / {@code ai} / {@code manual} …）
 *
 * @param visibility 可见性（{@code global} / {@code location} / {@code private}）
 *
 * @param title 标题（可空）
 *
 * @param content 正文（可空）
 *
 * @param payloadJson 结构化载荷 JSON（可空；订阅方按需自解析，契约不引 Jackson）
 *
 * @param characterRefs 参与角色 ref 列表（{@code special:{id}} / {@code crowd:{id}}，可为空列表）
 *
 * @param locationId 地点 ID（可空）
 *
 * @param locationName 地点名快照（可空）
 *
 * @param importance 重要度 1~5（可空=未评级）
 *
 * @param gameHour 游戏小时（可空）
 *
 * @param sourceKey 幂等键（可空）
 *
 * @param characterId 主角色 ID（可空；与 {@code characterRefs} 并存是历史口径，转发方两个都要）
 *
 * @param sceneId 沙盘场景 ID（可空）
 *
 * @param evolutionId 演化任务 ID（可空）
 *
 * @param causeEventId 因果父事件 ID（可空）
 *
 * @param correlationId 关联链路 ID（可空）
 *
 * @param depth 因果深度（可空=0）
 *
 * @param createdAt 创建时间文本（可空；{@code LocalDateTime.toString()} 口径，转发方原样下发）
 */
public record WorldEventView(
        Long id,
        Long projectId,
        String kind,
        String source,
        String visibility,
        String title,
        String content,
        String payloadJson,
        List<String> characterRefs,
        Long locationId,
        String locationName,
        Integer importance,
        Long gameHour,
        String sourceKey,
        Long characterId,
        Long sceneId,
        Long evolutionId,
        Long causeEventId,
        String correlationId,
        Integer depth,
        String createdAt
) {

    /**
     * 紧凑构造器：角色 ref 列表归一为不可变空列表，避免订阅方各写一遍 null 判断。
     */
    public WorldEventView {
        characterRefs = characterRefs == null ? List.of() : List.copyOf(characterRefs);
    }

    // ==================== 实体/VO 兼容 getter（剩余次批） ====================
    // 事件视图的前身是 {@code ActorEvent} 实体：legacy 里 24 个订阅方/转发方按 JavaBean 口径
    // 读它（{@code getKind()} / {@code getTitle()} …）。收口时若逐个改写成 record 访问器，
    // 每个消费方都要重排十几处字段读取，diff 里全是噪声，真正的语义变化反而看不见。
    // 因此这里给出一组与实体同名的只读 getter——**只读、无 setter**，语义与 record 访问器完全一致。
    // 两个例外必须说明：
    //   · {@link #getCharacterIds()} 返回逗号分隔的存储形态（实体的列形态），供调试事件流与
    //     前端事件浮层原样透出；需要结构化 ref 列表的消费方用 {@link #characterRefs()}。
    //   · {@link #getCreatedAt()} 返回 {@code LocalDateTime.toString()} 口径的文本（契约里没有
    //     时间类型，避免 shared 引 java.time 之外的序列化约定）；转发方原样下发。

    /**
     * 事件 ID（{@link #id()} 的 JavaBean 别名）。
     *
     * @return 事件 ID
     */
    public Long getId() {
        return id;
    }

    /**
     * 项目 ID（{@link #projectId()} 的 JavaBean 别名）。
     *
     * @return 项目 ID
     */
    public Long getProjectId() {
        return projectId;
    }

    /**
     * 事件类别（{@link #kind()} 的 JavaBean 别名）。
     *
     * @return 事件类别
     */
    public String getKind() {
        return kind;
    }

    /**
     * 来源（{@link #source()} 的 JavaBean 别名）。
     *
     * @return 来源
     */
    public String getSource() {
        return source;
    }

    /**
     * 可见性（{@link #visibility()} 的 JavaBean 别名）。
     *
     * @return 可见性
     */
    public String getVisibility() {
        return visibility;
    }

    /**
     * 标题（{@link #title()} 的 JavaBean 别名）。
     *
     * @return 标题
     */
    public String getTitle() {
        return title;
    }

    /**
     * 正文（{@link #content()} 的 JavaBean 别名）。
     *
     * @return 正文
     */
    public String getContent() {
        return content;
    }

    /**
     * 结构化载荷（{@link #payloadJson()} 的 JavaBean 别名）。
     *
     * @return 载荷 JSON 文本
     */
    public String getPayloadJson() {
        return payloadJson;
    }

    /**
     * 参与角色 ref 的<b>存储形态</b>（逗号分隔；无参与角色返回 {@code null}）。
     *
     * <p>与实体列 {@code actor_event.character_ids} 同形态——调试事件流与前端事件浮层按这个串
     * 原样透出；要结构化列表请用 {@link #characterRefs()}。</p>
     *
     * @return 逗号分隔的 ref 串；无参与角色返回 {@code null}
     */
    public String getCharacterIds() {
        return characterRefs.isEmpty() ? null : String.join(",", characterRefs);
    }

    /**
     * 地点 ID（{@link #locationId()} 的 JavaBean 别名）。
     *
     * @return 地点 ID
     */
    public Long getLocationId() {
        return locationId;
    }

    /**
     * 地点名快照（{@link #locationName()} 的 JavaBean 别名）。
     *
     * @return 地点名
     */
    public String getLocationName() {
        return locationName;
    }

    /**
     * 重要度（{@link #importance()} 的 JavaBean 别名）。
     *
     * @return 重要度 1~5
     */
    public Integer getImportance() {
        return importance;
    }

    /**
     * 游戏小时（{@link #gameHour()} 的 JavaBean 别名）。
     *
     * @return 游戏小时
     */
    public Long getGameHour() {
        return gameHour;
    }

    /**
     * 幂等键（{@link #sourceKey()} 的 JavaBean 别名）。
     *
     * @return 幂等键
     */
    public String getSourceKey() {
        return sourceKey;
    }

    /**
     * 主角色 ID（{@link #characterId()} 的 JavaBean 别名）。
     *
     * @return 主角色 ID
     */
    public Long getCharacterId() {
        return characterId;
    }

    /**
     * 场景 ID（{@link #sceneId()} 的 JavaBean 别名）。
     *
     * @return 场景 ID
     */
    public Long getSceneId() {
        return sceneId;
    }

    /**
     * 演化会话 ID（{@link #evolutionId()} 的 JavaBean 别名）。
     *
     * @return 演化会话 ID
     */
    public Long getEvolutionId() {
        return evolutionId;
    }

    /**
     * 因果父事件 ID（{@link #causeEventId()} 的 JavaBean 别名）。
     *
     * @return 父事件 ID
     */
    public Long getCauseEventId() {
        return causeEventId;
    }

    /**
     * 因果链标识（{@link #correlationId()} 的 JavaBean 别名）。
     *
     * @return 因果链标识
     */
    public String getCorrelationId() {
        return correlationId;
    }

    /**
     * 因果深度（{@link #depth()} 的 JavaBean 别名）。
     *
     * @return 因果深度
     */
    public Integer getDepth() {
        return depth;
    }

    /**
     * 创建时间文本（{@link #createdAt()} 的 JavaBean 别名）。
     *
     * @return 创建时间文本
     */
    public String getCreatedAt() {
        return createdAt;
    }
}
