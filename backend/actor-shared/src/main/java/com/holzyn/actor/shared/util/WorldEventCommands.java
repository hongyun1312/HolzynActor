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

import com.holzyn.actor.shared.dto.world.WorldEventCommand;

import java.util.List;

/**
 * {@link WorldEventCommand} 的构造器工厂。
 *
 * <p><b>为什么需要它</b>：命令有 16 个字段，位置构造在调用点读不出「哪个是哪个」——尤其 8 个扩展字段
 * 全是可空时，调用点会写成 8 个连续的 {@code null}。但 {@code shared.dto} 被
 * {@code ContractGuardTest} 约束为「只能是 record」，record 又拿不到 Lombok 的 {@code @Builder}
 * （它要的是全参构造器 + setter），所以链式构造器只能以独立工具类的形态住在 {@code shared.util}。</p>
 *
 * <p><b>为什么放在 util 而不是 dto 的嵌套类</b>：嵌套类仍会被包扫描当成 {@code shared.dto} 里的类型，
 * 守卫会把它判成「非 record」。放 util 是唯一既不违反包形状、又保住调用点可读性的位置。</p>
 *
 * <p><b>用法</b>：{@code WorldEventCommands.builder().kind("world").source("engine")…build()}。
 * 未设置的字段一律为 {@code null} 或空，语义同 {@link WorldEventCommand#WorldEventCommand} 的重载说明：
 * {@code null} 表示「调用方没表达」，由事件总线取自己的缺省值。</p>
 */
public final class WorldEventCommands {

    private WorldEventCommands() {
    }

    /**
     * 新建一个链式构造器。
     *
     * @return 空构造器（非空实例）
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * {@link WorldEventCommand} 的链式构造器。
     *
     * <p>字段与命令一一对应，{@code build()} 之前任何字段都可缺省。</p>
     */
    public static final class Builder {

        /** 事件类别 */
        private String kind;

        /** 来源 */
        private String source;

        /** 可见性 */
        private String visibility;

        /** 标题 */
        private String title;

        /** 正文 */
        private String content;

        /** 重要度 */
        private Integer importance;

        /** 游戏小时 */
        private Long gameHour;

        /** 幂等键 */
        private String sourceKey;

        /** 主角色 ID */
        private Long characterId;

        /** 参与角色 ref 列表 */
        private List<String> characterRefs;

        /** 关联场景 ID */
        private Long sceneId;

        /** 关联演化会话 ID */
        private Long evolutionId;

        /** 发生地点 ID */
        private Long locationId;

        /** 地点名快照 */
        private String locationName;

        /** 结构化载荷 JSON */
        private String payloadJson;

        /** 因果父事件 ID */
        private Long causeEventId;

        /** 决策来源枚举名（可空；行动事件透传 AI/兜底来源） */
        private String decisionSource;

        /**
         * 设置事件类别。
         *
         * @param value 事件类别
         *
         * @return 本构造器
         */
        public Builder kind(String value) {
            this.kind = value;
            return this;
        }

        /**
         * 设置来源。
         *
         * @param value 来源
         *
         * @return 本构造器
         */
        public Builder source(String value) {
            this.source = value;
            return this;
        }

        /**
         * 设置可见性。
         *
         * @param value 可见性
         *
         * @return 本构造器
         */
        public Builder visibility(String value) {
            this.visibility = value;
            return this;
        }

        /**
         * 设置标题。
         *
         * @param value 标题
         *
         * @return 本构造器
         */
        public Builder title(String value) {
            this.title = value;
            return this;
        }

        /**
         * 设置正文。
         *
         * @param value 正文
         *
         * @return 本构造器
         */
        public Builder content(String value) {
            this.content = value;
            return this;
        }

        /**
         * 设置重要度。
         *
         * @param value 重要度 1~5
         *
         * @return 本构造器
         */
        public Builder importance(Integer value) {
            this.importance = value;
            return this;
        }

        /**
         * 设置游戏小时。
         *
         * @param value 游戏小时
         *
         * @return 本构造器
         */
        public Builder gameHour(Long value) {
            this.gameHour = value;
            return this;
        }

        /**
         * 设置幂等键。
         *
         * @param value 幂等键
         *
         * @return 本构造器
         */
        public Builder sourceKey(String value) {
            this.sourceKey = value;
            return this;
        }

        /**
         * 设置主角色 ID。
         *
         * @param value 角色 ID
         *
         * @return 本构造器
         */
        public Builder characterId(Long value) {
            this.characterId = value;
            return this;
        }

        /**
         * 设置参与角色 ref 列表。
         *
         * @param value 角色 ref 列表
         *
         * @return 本构造器
         */
        public Builder characterRefs(List<String> value) {
            this.characterRefs = value;
            return this;
        }

        /**
         * 设置关联场景 ID。
         *
         * @param value 场景 ID
         *
         * @return 本构造器
         */
        public Builder sceneId(Long value) {
            this.sceneId = value;
            return this;
        }

        /**
         * 设置关联演化会话 ID。
         *
         * @param value 演化会话 ID
         *
         * @return 本构造器
         */
        public Builder evolutionId(Long value) {
            this.evolutionId = value;
            return this;
        }

        /**
         * 设置发生地点 ID。
         *
         * @param value 地点 ID
         *
         * @return 本构造器
         */
        public Builder locationId(Long value) {
            this.locationId = value;
            return this;
        }

        /**
         * 设置地点名快照。
         *
         * @param value 地点名
         *
         * @return 本构造器
         */
        public Builder locationName(String value) {
            this.locationName = value;
            return this;
        }

        /**
         * 设置结构化载荷 JSON。
         *
         * @param value 载荷 JSON 文本
         *
         * @return 本构造器
         */
        public Builder payloadJson(String value) {
            this.payloadJson = value;
            return this;
        }

        /**
         * 设置因果父事件 ID。
         *
         * @param value 父事件 ID
         *
         * @return 本构造器
         */
        public Builder causeEventId(Long value) {
            this.causeEventId = value;
            return this;
        }

        /**
         * 设置决策来源枚举名（可空；行动事件透传 AI/兜底来源）。
         *
         * @param value 决策来源名
         *
         * @return 本构造器
         */
        public Builder decisionSource(String value) {
            this.decisionSource = value;
            return this;
        }

        /**
         * 构造命令。
         *
         * @return 事件命令（非空实例）
         */
        public WorldEventCommand build() {
            return new WorldEventCommand(kind, source, visibility, title, content, importance, gameHour,
                    sourceKey, characterId, characterRefs, sceneId, evolutionId, locationId, locationName,
                    payloadJson, causeEventId, decisionSource);
        }
    }
}
