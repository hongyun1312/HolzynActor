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

package com.holzyn.actor.domain.mapgen.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 地图环境快照的天气对齐测试（{@link MapAmbient}）。
 *
 * <p>本层的天气原本只由「日序号 + 地图种子」抽取，世界帧的天气却来自 AI/规则，两套事实并存时
 * 首页与地图页会各说各的（实测同一屏出现「晴·18°C」和「雾·潮·退潮·-4°C」）。
 * {@code withWeather} 存在的唯一目的就是把世界帧的天气与气温盖到本层之上，
 * 所以这里断言两件事：<b>盖的必须是天气/气温</b>，<b>不能顺手改掉潮汐/季节/日照</b>。</p>
 */
class MapAmbientTest {

    @Test
    void withWeatherReplacesWeatherAndTemperatureOnly() {
        MapAmbient base = MapAmbient.of(12345L, 7L);
        MapAmbient merged = base.withWeather("rain", "雨", 12.5);

        assertEquals("rain", merged.weather(), "天气编码以世界帧为准");
        assertEquals("雨", merged.weatherName(), "中文名同步替换");
        assertEquals(12.5, merged.temperatureC(), 1e-9, "气温以世界帧为准");

        // 本层独有的量必须原样保留，否则潮汐/光照会跟着天气一起漂走
        assertEquals(base.season(), merged.season());
        assertEquals(base.dayOfYear(), merged.dayOfYear());
        assertEquals(base.minuteOfDay(), merged.minuteOfDay());
        assertEquals(base.isNight(), merged.isNight());
        assertEquals(base.tide(), merged.tide(), 1e-9);
        assertEquals(base.tideName(), merged.tideName());
        assertEquals(base.sunElevationDeg(), merged.sunElevationDeg(), 1e-9);
    }

    @Test
    void withWeatherFallsBackToDerivedValuesWhenInputBlank() {
        MapAmbient base = MapAmbient.of(12345L, 7L);
        MapAmbient merged = base.withWeather("  ", null, null);

        assertEquals(base.weather(), merged.weather(), "空白天气编码 → 沿用派生值");
        assertEquals(base.weatherName(), merged.weatherName(), "空中文名 → 沿用派生值");
        assertEquals(base.temperatureC(), merged.temperatureC(), 1e-9, "null 气温 → 沿用派生值");
    }

    @Test
    void codeOfMapsChineseWeatherNames() {
        assertEquals("rain", MapAmbient.codeOf("小雨"));
        assertEquals("snow", MapAmbient.codeOf("大雪"));
        assertEquals("fog", MapAmbient.codeOf("薄雾"));
        assertEquals("fog", MapAmbient.codeOf("雾霾"));
        assertEquals("cloudy", MapAmbient.codeOf("阴天"));
        assertEquals("wind", MapAmbient.codeOf("大风"));
        assertEquals("clear", MapAmbient.codeOf("晴"), "晴无对应编码 → clear");
        assertEquals("clear", MapAmbient.codeOf(null), "null → clear（不抛异常）");
        assertEquals("clear", MapAmbient.codeOf("说不清的天气"), "未知文案 → clear");
    }

    @Test
    void ofIsDeterministicForSameDay() {
        // 同一天刷新两次必须看到同一种天气：种子与日序号是唯一输入，不允许掺入墙上时钟
        MapAmbient a = MapAmbient.of(3 * 86400L + 43200L, 42L);
        MapAmbient b = MapAmbient.of(3 * 86400L + 43200L, 42L);
        assertEquals(a, b, "同输入必须得到同快照");
        assertNotNull(a.weather());
    }
}
