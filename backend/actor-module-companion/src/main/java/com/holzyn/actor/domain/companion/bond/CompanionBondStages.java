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

package com.holzyn.actor.domain.companion.bond;

import java.util.List;

/**
 * 关系阶段阶梯：把亲密度换成一句「你们现在像什么」。
 *
 * <p><b>为什么阶段由阈值推、不让模型判</b>：让模型决定"该不该升级"，它会顺着对话的情绪起伏
 * 一天升两级，第二天又因为一句冷场降回去——那不是养成，是过山车。阈值是死的，模型只负责
 * 判断"这一轮让关系往哪边动了多少"。</p>
 *
 * <p><b>为什么阶段行为写成"能做什么/不该做什么"</b>：把"亲近"翻译成"会管他吃饭、会撒娇但不缠"
 * 是可执行的行为约束；写成"关系很亲近"只会被模型复述一遍，回复里反而多一句解释关系的废话。</p>
 *
 * <p><b>为什么与 {@code actor-module-growth} 的阶段不同名</b>：那边的阶段是生命阶段（婴幼→耄耋），
 * 由年龄推、不可逆；这里的阶段是关系阶段，由互动推、可长期停在某一级。同名会让两个模块的
 * 日志、面板、测试全部对不上号。</p>
 */
public final class CompanionBondStages {

    /** 初识（0–19）。 */
    public static final String ACQUAINTED = "初识";

    /** 熟络（20–44）。 */
    public static final String FAMILIAR = "熟络";

    /** 亲近（45–69）。 */
    public static final String CLOSE = "亲近";

    /** 亲密（70–89）。 */
    public static final String INTIMATE = "亲密";

    /** 知己（90–100）。 */
    public static final String CONFIDANT = "知己";

    /** 由低到高的全部阶段（下标即高低）。 */
    public static final List<String> ALL = List.of(ACQUAINTED, FAMILIAR, CLOSE, INTIMATE, CONFIDANT);

    /** 各阶段起始亲密度（与 {@link #ALL} 一一对应）。 */
    private static final int[] THRESHOLDS = {0, 20, 45, 70, 90};

    private CompanionBondStages() {
    }

    /**
     * 按亲密度推导阶段。
     *
     * @param intimacy 亲密度 0–100（越界按边界处理）
     *
     * @return 阶段名（非空）
     */
    public static String of(int intimacy) {
        int value = Math.max(0, Math.min(100, intimacy));
        int stage = 0;
        for (int i = 0; i < THRESHOLDS.length; i++) {
            if (value >= THRESHOLDS[i]) {
                stage = i;
            }
        }
        return ALL.get(stage);
    }

    /**
     * 下一阶段的名字。
     *
     * @param intimacy 当前亲密度
     *
     * @return 下一阶段；已在最高阶时返回空串
     */
    public static String nextOf(int intimacy) {
        int index = indexOf(of(intimacy));
        return index < 0 || index >= ALL.size() - 1 ? "" : ALL.get(index + 1);
    }

    /**
     * 下一阶段的起始亲密度。
     *
     * @param intimacy 当前亲密度
     *
     * @return 阈值（已是最高阶时返回 100）
     */
    public static int nextThreshold(int intimacy) {
        int index = indexOf(of(intimacy));
        return index < 0 || index >= ALL.size() - 1 ? 100 : THRESHOLDS[index + 1];
    }

    /**
     * 阶段在阶梯上的位置（越高越近）。
     *
     * @param stage 阶段名（可空）
     *
     * @return 下标；未知阶段按初识（0）算
     */
    public static int indexOf(String stage) {
        int index = stage == null ? -1 : ALL.indexOf(stage.trim());
        return index < 0 ? 0 : index;
    }

    /**
     * 某阶段的关系是否已到（用于里程碑前置条件）。
     *
     * @param stage   当前阶段
     *
     * @param minStage 要求的最低阶段（空串表示不限）
     *
     * @return true = 已满足
     */
    public static boolean atLeast(String stage, String minStage) {
        if (minStage == null || minStage.isBlank()) {
            return true;
        }
        return indexOf(stage) >= indexOf(minStage);
    }

    /**
     * 阶段对应的行为约束（写进提示词的那一句）。
     *
     * @param stage 阶段名
     *
     * @return 行为句（非空）
     */
    public static String behavior(String stage) {
        return switch (stage == null ? ACQUAINTED : stage) {
            case FAMILIAR -> "你们熟了：会接梗、会轻轻损他一句；他提过的小事可以顺口带一句。";
            case CLOSE -> "你们亲近了：你会管他吃饭睡觉，会撒娇但不缠；不高兴会直接说，不憋着。";
            case INTIMATE -> "你们很亲密了：你会吃醋、会说想他；不想回可以不回，也会主动讲自己的事。";
            case CONFIDANT -> "你们是知己：不用解释也懂；可以损他、可以拆穿他，吵了架也不走。";
            default -> "你们刚认识：客气、有分寸；不打听私事，被夸会岔开，还不用昵称。";
        };
    }

    /**
     * 阶段对「主动找你」频率的倍率。
     *
     * @param stage 阶段名
     *
     * @return 倍率（1.0–1.3）
     */
    public static double proactiveMultiplier(String stage) {
        return switch (stage == null ? ACQUAINTED : stage) {
            case FAMILIAR -> 1.05;
            case CLOSE -> 1.1;
            case INTIMATE -> 1.2;
            case CONFIDANT -> 1.3;
            default -> 1.0;
        };
    }
}
