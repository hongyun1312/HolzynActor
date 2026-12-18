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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 位置归一服务（统一位置模型，domain/world/service）。
 * <p>职责：把「自由文本位置」归一为 {@code actor_world_location} 地点表引用——修 位置/场景四处不一致
 * （角色 location / 居民 location / 对话 location / 地点表互不校验）：
 * ① 角色/居民/对话写入位置时按名称匹配地点表，命中则落 {@code location_id} + 规范名称快照；
 * ② 未命中保留自由文本兜底（不自动补入地点表，避免脏数据）；
 * ③ 名称匹配粒度：精确（trim 全等）优先 → 包含（名称含于串或串含于名称，取最长名更具体）→ 未命中。
 * 对齐系统框架 §5.5「位置 = actor_world_location（单一事实来源）；自由文本位置经感知组件归一」。</p>
 * <p>归一后的 location_id 是 事件按地点路由 / 感知「在场可见事件」的匹配基准
 * （城西事件只路由/感知到城西在场角色）。</p>
 * <p>纯逻辑（名称匹配）抽为静态方法便于单元测试。</p>
 * <p>；被 character/crowd/conversation/agent 域单向引用）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocationNormalizationService {

    private final WorldLocationRepository locationRepository;

    /** 解析结果：命中的地点引用（未命中 locationId=null，名称=自由文本原样）。 */
    public record LocationRef(Long locationId, String name) {
        /** 是否命中地点表 */
        public boolean matched() {
            return locationId != null;
        }
    }

    /**
     * 按项目地点表归一自由文本位置（精确→包含→未命中兜底）。
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空/空=返回 null，无地点可归一）
     *
     * @return 归一结果：命中地点表返回 {locationId, 规范名}；未命中返回 {locationId=null, name=freeText}；
     * 入参空返回 null
     */
    public LocationRef normalize(Long projectId, String freeText) {
        if (projectId == null || freeText == null || freeText.isBlank()) {
            return null;
        }
        String text = freeText.trim();
        try {
            List<ActorWorldLocation> locations =
                    locationRepository.findByProjectIdOrderBySortOrderAscIdAsc(projectId);
            ActorWorldLocation hit = matchLocation(text, locations);
            if (hit != null) {
                return new LocationRef(hit.getId(), hit.getName());
            }
            return new LocationRef(null, text);
        } catch (Exception e) {
            // 归一失败不阻断写入（保留自由文本兜底）
            log.warn("[位置归一] 失败（保留自由文本）: project={} : {}", projectId, e.getMessage());
            return new LocationRef(null, text);
        }
    }

    /**
     * 严格归一：<b>只接受能落到地点表的位置</b>（未命中返回 {@code null}）。
     *
 * <p><b>为什么需要「严格」这一档（整世界长跑实测）</b>：运行期的位置写入方
     * 拿到的是模型写的 {@code target} 或从动作文本里剥出来的目的地，实测出现
     * 「椅背」「肩上拉了拉」「灶上烧水」「院子翻晒笋」——这些都不是地点，而是动作片段。
     * 一旦写进 {@code actor_character.location}，所有<b>按地名比对</b>的联动都会静默落空：
     * 事实可见性（{@code FactPerceptionSubscriber}）、同地点自主对话
     * （{@code AutonomousChatService}）、交易柜台（{@code ActionAdjudicationService}）、
     * 制作设施（{@code CraftService}）。而且它不会报错，只会让世界「看起来正常但什么都没发生」。</p>
     *
     * <p>所以运行期改写位置必须走这一档：命中地点表 → 返回规范名；归不上 → 调用方
     * <b>保持原位置不变</b>（绝不把动作片段当地名写库）。创建期的 {@link #normalize} 仍保留
     * 自由文本兜底，避免把人工录入的旧世界数据判成脏数据。</p>
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空）
     *
     * @return 命中地点表的归一结果；未命中/入参空返回 null
     */
    public LocationRef canonical(Long projectId, String freeText) {
        LocationRef ref = normalize(projectId, freeText);
        return ref == null || !ref.matched() ? null : ref;
    }

    /**
     * 归一后应持久化的位置名称（命中=地点表规范名；未命中=自由文本原样；入参空=null）。
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空）
     *
     * @return 持久化名称
     */
    public String normalizedName(Long projectId, String freeText) {
        LocationRef ref = normalize(projectId, freeText);
        return ref == null ? null : ref.name();
    }

    /**
     * 归一后应持久化的地点 ID（命中=地点表 id；未命中=null；入参空=null）。
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空）
     *
     * @return 地点 ID 或 null
     */
    public Long normalizedId(Long projectId, String freeText) {
        LocationRef ref = normalize(projectId, freeText);
        return ref == null ? null : ref.locationId();
    }

    // ==================== 纯逻辑（可单测） ====================

    /**
     * 名称匹配核心（静态）：精确（trim 全等）优先 → 包含（名称含于串或串含于名称）→ 未命中。
     * <p>包含匹配取「最长名称」命中（更具体的子地点优先，如「城东市场」优于「城东」）。</p>
     *
     * <p><b>为什么是 public</b>：这是「自由文本位置能不能落到地点表」的<b>唯一判据</b>，
     * 运行期写入（本类 {@link #canonical}）与裁决期的目标解析（{@code ActionAdjudicationService}
     * 判「这个去处存不存在」）必须同一口径。裁决器原先只做精确全等，于是模型写
     * 「陈家药铺后宅」而表里是「陈家药铺」时被判成「镇上并没有这个去处」，同一件事连失败五次；
     * 两处各写一份匹配规则，迟早出现「写入认得、裁决不认得」。</p>
     *
     * @param freeText 自由文本位置（非空）
     *
     * @param locations 项目地点表（可空/空）
     *
     * @return 命中的地点实体；未命中返回 null
     */
    public static ActorWorldLocation matchLocation(String freeText, List<ActorWorldLocation> locations) {
        if (freeText == null || freeText.isBlank() || locations == null || locations.isEmpty()) {
            return null;
        }
        String text = freeText.trim();
        // ① 精确匹配（trim 全等）
        for (ActorWorldLocation loc : locations) {
            if (loc != null && loc.getName() != null && loc.getName().trim().equals(text)) {
                return loc;
            }
        }
        // ② 包含匹配：名称含于串 或 串含于名称（取最长名称更具体）
        ActorWorldLocation best = null;
        for (ActorWorldLocation loc : locations) {
            if (loc == null || loc.getName() == null || loc.getName().isBlank()) {
                continue;
            }
            String name = loc.getName().trim();
            if (name.contains(text) || text.contains(name)) {
                if (best == null || name.length() > best.getName().length()) {
                    best = loc;
                }
            }
        }
        if (best != null) {
            return best;
        }
        // ③ 同类匹配：模型写了表里没有、但明显是同一类场所的名字（「河滩」「河湾」而表里是「河埠头」）。
        // 旧口径在这里直接判「镇上并没有这个地方」，行动标（未成）——实测日常 39 条 / 正常 20 条。
        // 只按「场所类别 + 最长公共子串」选一个最像的，宁可选近的一个，也不让角色寸步难行。
        return matchByPlaceKind(text, locations);
    }

    /**
     * 场所类别词表：一组同义/近义的场所用字，同一组内视为「同类场所」。
     */
    private static final String[][] PLACE_KIND_GROUPS = {
            {"河", "滩", "湾", "岸", "埠", "渡", "港", "码头", "溪", "湖", "塘", "井", "沟"},
            {"市", "集", "铺", "店", "行", "栈", "摊", "坊", "馆", "楼"},
            {"庙", "祠", "寺", "观", "坛", "庵"},
            {"桥", "街", "巷", "路", "门", "口", "道", "弄"},
            {"田", "地", "场", "窑", "炉", "磨", "仓", "院", "屋", "房"}
    };

    /**
     * 同类场所匹配（{@link #matchLocation} 的第③档）：按「共属哪一类场所」+「最长公共子串」挑。
     *
     * <p>判据刻意保守：只有<b>类别唯一命中</b>时才返回，多个同类候选按最长公共子串择优；
     * 一个同类都没有时返回 {@code null}（保持「不认识就是不认识」），不会把任意词硬塞成地名。</p>
     *
     * @param text      自由文本位置（非空）
     *
     * @param locations 项目地点表（非空）
     *
     * @return 同类中最像的地点；无同类返回 null
     */
    static ActorWorldLocation matchByPlaceKind(String text, List<ActorWorldLocation> locations) {
        if (!looksLikePlaceName(text)) {
            return null;
        }
        int group = kindGroupOf(text);
        if (group < 0) {
            return null;
        }
        ActorWorldLocation best = null;
        int bestScore = -1;
        for (ActorWorldLocation loc : locations) {
            if (loc == null || loc.getName() == null || loc.getName().isBlank()) {
                continue;
            }
            if (kindGroupOf(loc.getName()) != group) {
                continue;
            }
            int score = longestCommonSubstring(text, loc.getName().trim());
            if (score > bestScore) {
                bestScore = score;
                best = loc;
            }
        }
        return best;
    }

    /**
     * 是否「像地名」（同类匹配前的准入判据）。
     *
     * <p>第③档是按「场所类别」猜，猜错就会把动作片段写成位置（「卖吃食的摊」→ 集市）。
     * 所以先要求它像一个专名：2~8 个字、不含动词与助词。判据宁可窄——
     * 漏猜的代价是行动标「（未成）」，猜错的代价是角色的位置变成一句动作描述。</p>
     *
     * @param text 文本（可空）
     *
     * @return true=像一个地名
     */
    static boolean looksLikePlaceName(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.length() < 2 || t.length() > 8) {
            return false;
        }
        for (String bad : ACTION_FRAGMENT_CHARS) {
            if (t.contains(bad)) {
                return false;
            }
        }
        return true;
    }

    /** 动作片段常见字（动词/助词/方位词）：出现即说明这是「在做的事」而不是地名。 */
    private static final String[] ACTION_FRAGMENT_CHARS = {
            "的", "了", "着", "在", "去", "来", "上", "下", "里", "把", "被", "给", "要", "想",
            "见", "听", "说", "买", "卖", "吃", "喝", "洗", "晒", "烧", "拉", "推", "打", "走",
            "坐", "站", "拿", "放", "看", "找", "等", "回", "进", "出"
    };

    /**
     * 文本属于哪一类场所（返回 {@link #PLACE_KIND_GROUPS} 下标；不属于任何一类返回 -1）。
     *
     * @param text 文本（可空）
     *
     * @return 类别下标，或 -1
     */
    static int kindGroupOf(String text) {
        if (text == null || text.isBlank()) {
            return -1;
        }
        for (int i = 0; i < PLACE_KIND_GROUPS.length; i++) {
            for (String word : PLACE_KIND_GROUPS[i]) {
                if (text.contains(word)) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * 最长公共子串长度（仅用于同类场所择优；两串都很短，O(n·m) 足够）。
     *
     * @param a 文本
     *
     * @param b 文本
     *
     * @return 最长公共子串长度
     */
    static int longestCommonSubstring(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int best = 0;
        int[] prev = new int[b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            int[] cur = new int[b.length() + 1];
            for (int j = 1; j <= b.length(); j++) {
                if (a.charAt(i - 1) == b.charAt(j - 1)) {
                    cur[j] = prev[j - 1] + 1;
                    if (cur[j] > best) {
                        best = cur[j];
                    }
                }
            }
            prev = cur;
        }
        return best;
    }
}
