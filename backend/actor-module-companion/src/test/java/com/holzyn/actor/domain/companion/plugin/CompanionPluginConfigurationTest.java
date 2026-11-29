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

package com.holzyn.actor.domain.companion.plugin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 插件开关与装配的用例（不加载 Spring 上下文，直接调装配方法）。
 *
 * <p><b>为什么这两条值得测</b>：空模板与越界换日时刻的后果都不是"报错"，而是"看起来正常、
 * 用起来不对"——新角色没有骨架会退化成通用助手，换日时刻为 24 会让"今天"算不出来。
 * 启动期拒绝是唯一能在用户看见之前暴露它们的地方，所以这里锁的是<b>拒绝行为本身</b>。</p>
 */
class CompanionPluginConfigurationTest {

    private final CompanionPluginConfiguration configuration = new CompanionPluginConfiguration();

    @Test
    @DisplayName("默认模板为空直接拒绝启动（空骨架会让角色退化成通用助手，且不报错）")
    void blankTemplateIsRejectedAtStartup() {
        assertThrows(IllegalStateException.class,
                () -> configuration.companionPluginSettings(true, "   "),
                "只剩空白的模板键必须被拒绝");
        assertThrows(IllegalStateException.class,
                () -> configuration.companionPluginSettings(true, null),
                "缺省的模板键必须被拒绝，不能当作空串放过去");
    }

    @Test
    @DisplayName("关闭插件不报错：设置照常产出，模板键去空白后保留")
    void disabledPluginStillYieldsSettings() {
        CompanionPluginSettings settings = configuration.companionPluginSettings(false, " jingjing ");

        assertFalse(settings.enabled(), "关闭状态必须能被读到（入口要据此隐藏，而不是靠 Bean 缺失反推）");
        assertEquals("jingjing", settings.defaultTemplate(), "模板键必须去掉首尾空白");
    }

    @Test
    @DisplayName("启用时默认模板随设置返回")
    void enabledPluginKeepsDefaultTemplate() {
        CompanionPluginSettings settings = configuration.companionPluginSettings(true, "jingjing");

        assertTrue(settings.enabled());
        assertEquals(CompanionPluginConfiguration.TEMPLATE_JINGJING, settings.defaultTemplate(),
                "内置默认模板键必须与装配常量一致（两处各写一份就会出现「新角色套不到默认人设」）");
    }

    @Test
    @DisplayName("换日时刻越界在装配期失败，正常值进实现")
    void clockBeanValidatesRotateHour() {
        assertThrows(IllegalArgumentException.class, () -> configuration.presenceClockPort(24, 0L),
                "换日时刻 24 会让「今天」永远算不出来，必须装配期失败");
        assertEquals(CompanionPluginConfiguration.DEFAULT_DAY_ROTATE_HOUR,
                ((PresenceClockAdapter) configuration.presenceClockPort(
                        CompanionPluginConfiguration.DEFAULT_DAY_ROTATE_HOUR, 0L)).dayRotateHour());
    }

    @Test
    @DisplayName("时间偏移原样进实现：回放测试靠它把整个陪伴域搬到同一天")
    void clockBeanCarriesOffset() {
        PresenceClockAdapter clock = (PresenceClockAdapter) configuration.presenceClockPort(5, 86_400_000L);
        assertEquals(86_400_000L, clock.offsetMillis());
    }
}
