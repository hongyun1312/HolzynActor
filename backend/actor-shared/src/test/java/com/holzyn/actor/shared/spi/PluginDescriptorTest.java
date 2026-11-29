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

package com.holzyn.actor.shared.spi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 插件描述符的归一化与包归属（R4a）。
 *
 * <p><b>为什么这段逻辑值得单测</b>：{@link PluginDescriptor#owns(String)} 是「这个 Bean 属于哪个模块」
 * 的唯一判定，而它最容易错的地方是<b>包边界</b>：{@code com.a.map} 与 {@code com.a.mapgen}
 * 在字符串 {@code startsWith} 下是「前缀关系」，在包语义下毫无关系。这类错误不会抛异常，
 * 只会让端点上的 beanCount 悄悄算错——正是那种「看起来一切正常」的错误。</p>
 */
class PluginDescriptorTest {

    private static PluginDescriptor descriptor(String... basePackages) {
        return new PluginDescriptor("map", "", 0, List.of(), List.of(basePackages), List.of(),
                "actor-module-map", "1.1.4-beta.1");
    }

    @Test
    @DisplayName("id 为空直接拒绝（模块自述的唯一标识不能缺）")
    void blankIdIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new PluginDescriptor("  ", "name", 1, List.of(), List.of(), List.of(), "", "v"));
    }

    @Test
    @DisplayName("默认值：name 回落 id、artifact 回落 actor-module-<id>、version 回落 dev、order 不为负")
    void defaultsAreFilled() {
        PluginDescriptor descriptor = new PluginDescriptor("npc", "", -5, List.of(), List.of(), List.of(), "", null);
        assertEquals("npc", descriptor.name());
        assertEquals("actor-module-npc", descriptor.artifact());
        assertEquals("dev", descriptor.version());
        assertEquals(0, descriptor.order());
        assertTrue(descriptor.requires().isEmpty());
        assertTrue(descriptor.basePackages().isEmpty());
    }

    @Test
    @DisplayName("列表去空白、去重且保留首次出现顺序（顺序即诊断信息）")
    void listsAreNormalizedButOrdered() {
        PluginDescriptor descriptor = new PluginDescriptor("x", "X", 1,
                List.of("world", " ", "world", "map"), List.of(), List.of(), "a", "v");
        assertEquals(List.of("world", "map"), descriptor.requires());
    }

    @Test
    @DisplayName("包归属按 . 对齐：domain.map 认领 domain.map.* 但不认领 domain.mapgen")
    void packageBoundaryIsRespected() {
        PluginDescriptor map = descriptor("com.holzyn.actor.domain.map");

        assertTrue(map.owns("com.holzyn.actor.domain.map"), "同包必须认领");
        assertTrue(map.owns("com.holzyn.actor.domain.map.module"), "子包必须认领");
        assertFalse(map.owns("com.holzyn.actor.domain.mapgen"), "同前缀不同模块不得认领");
        assertFalse(map.owns("com.holzyn.actor.domain.mapgen.service"), "同前缀不同模块的子包也不得认领");
        assertFalse(map.owns(""), "空包名不得认领");
        assertFalse(map.owns(null), "null 包名不得认领");
    }

    @Test
    @DisplayName("过渡包与业务包同等参与归属判定")
    void transitionPackagesAreOwnedToo() {
        PluginDescriptor world = new PluginDescriptor("world", "世界", 10, List.of(),
                List.of("com.holzyn.actor.domain.world"), List.of("com.holzyn.actor.app.plugin.clock"),
                "actor-module-world", "v");
        assertTrue(world.owns("com.holzyn.actor.app.plugin.clock"));
        assertFalse(world.owns("com.holzyn.actor.app.plugin.clockwork"));
    }
}
