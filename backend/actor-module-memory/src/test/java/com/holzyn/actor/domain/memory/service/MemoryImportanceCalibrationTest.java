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

package com.holzyn.actor.domain.memory.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 经历记忆的重要度校准规则。
 *
 * <p><b>守的是什么</b>：模型给的分档长期挤在 2/3/5 三档，检索排序因此退化成按时间排序。
 * 校准只做三件事——无信息量的寒暄压到 1、交代处境变化的抬到 4、没有利害的 5 降到 4；
 * 其余保持模型原判。任何一条判据反过来（把大事压小、把小事抬大）都会让角色的回忆失真。</p>
 */
class MemoryImportanceCalibrationTest {

    @Test
    @DisplayName("寒暄/应答：压到最低档")
    void trivialSmallTalkDropsToLowest() {
        assertEquals(1, AgentMemoryService.calibrateImportanceOf("嗯，知道了", 3));
        assertEquals(1, AgentMemoryService.calibrateImportanceOf("随便看看", 5));
    }

    @Test
    @DisplayName("利害内容：被低估的抬到 4 档")
    void stakeContentRaisedToFour() {
        assertEquals(4, AgentMemoryService.calibrateImportanceOf("在码头听说有人落水", 2));
        assertEquals(4, AgentMemoryService.calibrateImportanceOf("邻居家办丧事", 3));
    }

    @Test
    @DisplayName("利害内容：模型给 5 时保持 5")
    void stakeContentKeepsTopScore() {
        assertEquals(5, AgentMemoryService.calibrateImportanceOf("孩子病得厉害，家里没钱请郎中", 5));
    }

    @Test
    @DisplayName("无利害的长内容：5 档降为 4 档（避免满屏「最重要」）")
    void ordinaryContentCappedBelowTop() {
        assertEquals(4, AgentMemoryService.calibrateImportanceOf("在集市买了一把镰刀，顺手磨了磨刃口", 5));
    }

    @Test
    @DisplayName("普通内容：保持模型原判")
    void ordinaryContentKeepsModelScore() {
        assertEquals(3, AgentMemoryService.calibrateImportanceOf("在集市买了一把镰刀，顺手磨了磨刃口", 3));
        assertEquals(2, AgentMemoryService.calibrateImportanceOf("蹲在墙根晒太阳", 2));
    }

    @Test
    @DisplayName("空重要度按最低档；正文为空时不参与校准")
    void nullImportanceAndBlankContent() {
        assertEquals(1, AgentMemoryService.calibrateImportanceOf("在集市买了一把镰刀", null));
        assertEquals(4, AgentMemoryService.calibrateImportanceOf("", 4));
        assertEquals(4, AgentMemoryService.calibrateImportanceOf(null, 4));
    }
}
