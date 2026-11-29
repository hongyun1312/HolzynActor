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
import java.util.Optional;

/**
 * 陪伴关系的里程碑清单（一次性，解锁后不再重复）。
 *
 * <p><b>为什么要白名单而不是让模型自由命名</b>：模型很擅长现编一个"第一次一起看星星"，
 * 但它第二天会编出另一个名字，于是里程碑墙变成一串同义条目，用户看不出哪些是真的发生过。
 * 白名单保证"同一个节点只有一把钥匙"，模型只负责判断这一轮有没有发生。</p>
 *
 * <p><b>为什么门槛是「事件发生即解锁」</b>：里程碑记的是"第一次发生的那件事"，不是"关系到了哪一级"。
 * 初版把门槛挂在关系阶段上（例如「第一次和好」要求亲近 45），可和好这件事恰恰发生在关系还很薄的
 * 时候——实测 7 天里它出现在亲密度 4~6，门槛却写着 45，于是事件发生了也被静默丢掉，七个格子只亮了
 * 一个。现在只有真正与阶段绑定的节点（熬夜聊天）保留阶段要求，其余一律以事件为准；
 * 阶段只用来决定"这件事说出来合不合时宜"，由提示词处理，不该拿来否决历史。</p>
 *
 * <p><b>为什么每个节点都要有「判据」文案</b>：面板上只显示"已解锁/未解锁"，用户不知道
 * 还差什么；把判据写出来，未解锁的那些才不是黑箱。</p>
 */
public final class CompanionBondMilestones {

    /** 模型表示"这轮没有里程碑"时的取值。 */
    public static final String NONE = "none";

    /**
     * 一个里程碑定义。
     *
     * @param key      稳定键（落库与接口都用它）
     *
     * @param label    中文名（面板显示）
     *
     * @param minStage 最低阶段（空串表示不限）
     *
     * @param hint     解锁判据（未解锁时展示）
     */
    public record Milestone(String key, String label, String minStage, String hint) {
    }

    /** 全部里程碑（顺序即面板展示顺序）。 */
    private static final List<Milestone> ALL = List.of(
            new Milestone("first_meet", "第一次见面", CompanionBondStages.ACQUAINTED,
                    "她来到你身边的那天"),
            new Milestone("first_praise", "第一次被夸", CompanionBondStages.ACQUAINTED,
                    "你第一次认真夸她"),
            new Milestone("first_remembered", "第一次被记住", CompanionBondStages.ACQUAINTED,
                    "她说过的细节，被你主动复述"),
            new Milestone("first_late_night", "第一次熬夜", CompanionBondStages.FAMILIAR,
                    "凌晨还没睡，你们还聊着"),
            new Milestone("first_make_up", "第一次和好", CompanionBondStages.ACQUAINTED,
                    "闹过别扭之后，又主动跟对方说话"),
            new Milestone("first_miss", "第一次说想你", CompanionBondStages.ACQUAINTED,
                    "她第一次主动说想你"),
            new Milestone("first_secret", "第一次收到秘密", CompanionBondStages.ACQUAINTED,
                    "你说了一件没跟别人说过的事"));

    private CompanionBondMilestones() {
    }

    /**
     * 全部里程碑定义。
     *
     * @return 不可变列表
     */
    public static List<Milestone> all() {
        return ALL;
    }

    /**
     * 按键查定义。
     *
     * @param key 键（可空）
     *
     * @return 定义；未知键或 {@code none} 时为空
     */
    public static Optional<Milestone> find(String key) {
        if (key == null || key.isBlank() || NONE.equalsIgnoreCase(key.trim())) {
            return Optional.empty();
        }
        return ALL.stream().filter(m -> m.key().equalsIgnoreCase(key.trim())).findFirst();
    }

    /**
     * 这个键在当前阶段是否可解锁。
     *
     * @param key   键
     *
     * @param stage 当前阶段
     *
     * @return true = 键存在且阶段足够
     */
    public static boolean acceptable(String key, String stage) {
        return find(key).map(m -> CompanionBondStages.atLeast(stage, m.minStage())).orElse(false);
    }

    /**
     * 中文名。
     *
     * @param key 键
     *
     * @return 中文名；未知键原样返回
     */
    public static String labelOf(String key) {
        return find(key).map(Milestone::label).orElse(key);
    }
}
