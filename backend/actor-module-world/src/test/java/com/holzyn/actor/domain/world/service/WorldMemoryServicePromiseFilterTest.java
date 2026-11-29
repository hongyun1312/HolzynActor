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

package com.holzyn.actor.domain.world.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WorldMemoryService#isPrivatePromise(String)} 单元测试（D29）。
 *
 * <p>缺陷现场：编年史 #20 的正文是「明日头一板豆腐给旅行者留着，点上卤水。」——
 * 一句私下承诺被写进了世界史。承诺本身已经是 {@code world_fact}（contract）里的
 * 一条事实，会在到期/履行时变更，不需要再抄一份到编年史；抄进去的结果是读者在
 * 「那天世界发生了什么」里读到一个人的悄悄话。</p>
 *
 * <p>判据刻意取得窄：必须同时有「面向某个人的交付」和「将来时间词」。
 * 误杀一条真事件（「镇上明日开仓放粮」）比漏放一条悄悄话更糟。</p>
 */
class WorldMemoryServicePromiseFilterTest {

    @Test
    @DisplayName("实测原句：私下承诺 → 不进编年史")
    void observedPromiseIsFiltered() {
        assertTrue(WorldMemoryService.isPrivatePromise("明日头一板豆腐给旅行者留着，点上卤水。"));
    }

    @Test
    @DisplayName("将来时间 + 交付动词的常见变体同样识别")
    void commonVariantsAreFiltered() {
        assertTrue(WorldMemoryService.isPrivatePromise("回头给你留两斤腊肉"));
        assertTrue(WorldMemoryService.isPrivatePromise("明早给你捎一篮鸡蛋过去"));
        assertTrue(WorldMemoryService.isPrivatePromise("后日给你送药"));
        assertTrue(WorldMemoryService.isPrivatePromise("今晚这里替你留个铺位"));
    }

    @Test
    @DisplayName("真·世界事件照常成条（公众性 + 无第二人交付）")
    void publicEventsAreKept() {
        assertFalse(WorldMemoryService.isPrivatePromise("县里明日开仓放粮"));
        assertFalse(WorldMemoryService.isPrivatePromise("村口大树被雷劈了"));
        assertFalse(WorldMemoryService.isPrivatePromise("镇上明日办庙会，四乡的人都来"));
        assertFalse(WorldMemoryService.isPrivatePromise("麦子还剩 5 件"));
    }

    @Test
    @DisplayName("只有交付动词、没有将来时间 → 已发生的事，不进过滤")
    void pastDeliveryIsKept() {
        assertFalse(WorldMemoryService.isPrivatePromise("陈三娘把豆腐给旅行者留着了"));
        assertFalse(WorldMemoryService.isPrivatePromise("他昨日给你送了一担柴"));
    }

    @Test
    @DisplayName("空值/空白 → 不判为承诺")
    void blankIsNotPromise() {
        assertFalse(WorldMemoryService.isPrivatePromise(null));
        assertFalse(WorldMemoryService.isPrivatePromise("   "));
    }
}
