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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 地点类型归一单元测试。
 *
 * <p>锁定三件事：① 已经是类型词的短文本原样保留；② 地形描述句按关键词收敛成类型词
 * （实跑数据：半月港/中央山脉/西岸盐田/北麓粮仓）；③ 识别不出时回退「地区」，
 * 绝不把整句写回类型列。</p>
 */
class LocationTypesTest {

    @Test
    @DisplayName("短类型词原样保留（人工填写/已归一行不被改写）")
    void keepsTypeWord() {
        assertEquals("渔村", LocationTypes.normalize("半月港", "渔村"));
        assertEquals("港口", LocationTypes.normalize("某个地方", "港口"));
        assertTrue(LocationTypes.isTypeWord("盐田"));
        assertFalse(LocationTypes.isTypeWord("南岸深水湾，三面环山"));
    }

    @Test
    @DisplayName("地形描述句 → 类型词（实跑四地点的原始 terrain 文本）")
    void derivesFromTerrainSentence() {
        assertEquals("港口", LocationTypes.normalize("半月港",
                "南岸深水湾，三面环山，港内水浅处有珊瑚礁"));
        assertEquals("山脉", LocationTypes.normalize("中央山脉",
                "南北走向的火山岩山脉，山脊多裸岩，东坡有温泉带"));
        assertEquals("盐田", LocationTypes.normalize("西岸盐田",
                "低洼盐碱湿地，潮汐涨落形成天然盐池"));
        assertEquals("粮仓", LocationTypes.normalize("北麓粮仓",
                "缓坡平原，土壤肥沃，有两条淡水河交汇"));
    }

    @Test
    @DisplayName("识别不出 → 回退「地区」，绝不返回整句")
    void fallsBackInsteadOfReturningSentence() {
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize("无名之地",
                "一片荒无人烟的坡地，风很大"));
        assertEquals(LocationTypes.FALLBACK, LocationTypes.normalize(null, null));
    }

    @Test
    @DisplayName("归一幂等：结果再归一不变")
    void idempotent() {
        String once = LocationTypes.normalize("半月港", "南岸深水湾，三面环山，港内水浅处有珊瑚礁");
        assertEquals(once, LocationTypes.normalize("半月港", once));
    }
}
