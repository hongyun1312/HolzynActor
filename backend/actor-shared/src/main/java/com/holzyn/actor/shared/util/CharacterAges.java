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

/**
 * 角色年龄的合理性守卫。
 *
 * <p><b>为什么需要它</b>：年龄是 AI 生成字段，模型偶尔会把「纪年数字」当成年龄返回
 * （世界历 1126 年 → 返回 1167、1172 这类值）。这类数值一旦落库，会同时污染三处：
 * 角色页与人群页把它当岁数展示；决策/对话 prompt 里写成「某某，女，1172岁」；
 * 人生阶段推断按天文年龄判成 ANCIENT。三处都不会报错，只会安静地失真。</p>
 *
 * <p><b>口径</b>：只拦明显不可能的值，不做「美化」——超出区间的年龄按「未知」处理（返回
 * {@code null}），由下游按阶段推断兜底；不把 1167 截成 120，因为截断会得到一个看起来
 * 正确、实际是编造的数字。上限取 {@value #MAX_REASONABLE_AGE}，覆盖到长寿种族的合理范围。</p>
 */
public final class CharacterAges {

    /** 可接受的年龄上限（岁）。超过即视为纪年/编号误填，不采用。 */
    public static final int MAX_REASONABLE_AGE = 200;

    private CharacterAges() {
    }

    /**
     * 归一化年龄：区间内原样返回，区间外返回 {@code null}（=未知，由下游按阶段推断）。
     *
     * @param age 原始年龄（可空）
     *
     * @return 可采用的年龄或 {@code null}
     */
    public static Integer normalize(Integer age) {
        if (age == null || age < 0 || age > MAX_REASONABLE_AGE) {
            return null;
        }
        return age;
    }
}
