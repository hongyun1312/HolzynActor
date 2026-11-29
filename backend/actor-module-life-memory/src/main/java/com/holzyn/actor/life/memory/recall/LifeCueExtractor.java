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

import com.holzyn.actor.life.memory.entity.LifeEntityRef;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 线索抽取：把一段情境文本变成"提到了谁、在哪、什么时候"。
 *
 * <p><b>为什么用实体字典而不是分词</b>：中文人名/地名没有空格边界，通用分词在本项目里既重又不准；
 * 而记忆写入时已经把出现过的人、地、物登记成实体，直接拿字典做包含匹配，准确率足够且完全可复现。</p>
 *
 * <p><b>匹配口径</b>：实体名与别名都参与；名字长度 ≥2 才允许匹配，避免单字名（"安"）在任意句子里
 * 误命中。命中的实体按显著度取前若干个，防止一段长文本把整本字典都勾出来。</p>
 */
public final class LifeCueExtractor {

    /** 单次线索最多携带的实体数。 */
    private static final int MAX_ENTITIES = 8;

    /** 允许参与匹配的最短名字长度。 */
    private static final int MIN_NAME_LENGTH = 2;

    private LifeCueExtractor() {
        // 纯静态工具
    }

    /**
     * 抽取线索。
     *
     * @param text       情境文本（可空）
     *
     * @param placeName  当前地点（可空）
     *
     * @param gameSecond 当前游戏秒
     *
     * @param entities   该项目的实体字典（按显著度倒序，调用方排好）
     *
     * @return 线索包（永不为 {@code null}）
     */
    public static LifeCue extract(String text, String placeName, long gameSecond, List<LifeEntityRef> entities) {
        if (text == null || text.isBlank() || entities == null || entities.isEmpty()) {
            return new LifeCue(text, Set.of(), Set.of(), placeName, gameSecond);
        }
        Set<Long> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (LifeEntityRef entity : entities) {
            if (entity == null || entity.getId() == null) {
                continue;
            }
            String matched = matchedName(text, entity);
            if (matched == null) {
                continue;
            }
            ids.add(entity.getId());
            names.add(matched);
            if (ids.size() >= MAX_ENTITIES) {
                break;
            }
        }
        return new LifeCue(text, Set.copyOf(ids), Set.copyOf(names), placeName, gameSecond);
    }

    /**
     * 找出实体在文本中命中的名字（主名优先，其次别名）。
     *
     * @param text   文本
     *
     * @param entity 实体
     *
     * @return 命中的名字；未命中返回 {@code null}
     */
    static String matchedName(String text, LifeEntityRef entity) {
        String name = entity.getName();
        if (isMatchable(name) && text.contains(name)) {
            return name;
        }
        String aliases = entity.getAliasesText();
        if (aliases == null || aliases.isBlank()) {
            return null;
        }
        for (String alias : aliases.split("[\\n,，、;；|]")) {
            String candidate = alias.trim();
            if (isMatchable(candidate) && text.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isMatchable(String name) {
        return name != null && name.trim().length() >= MIN_NAME_LENGTH;
    }
}
