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

import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DailyNarrativeFilter} 单元测试（纯静态）。
 *
 * <p>守的是日常模式的口径：宏观层文本整条删掉，价格投机降级为氛围，
 * 而真正过日子的句子一个字都不能改。</p>
 */
class DailyNarrativeFilterTest {

    @Test
    @DisplayName("宏观文本整条删除：势力/战争/朝廷不进日常世界")
    void dropsMacroText() {
        assertTrue(DailyNarrativeFilter.isMacro("村东两股势力为了水渠吵了起来"));
        assertTrue(DailyNarrativeFilter.isMacro("朝廷下旨加征赋税"));
        assertNull(DailyNarrativeFilter.keepOrSoften("两股势力在镇口对峙"));
        assertFalse(DailyNarrativeFilter.isMacro("赵秀娘去集市买了两尺布"));
    }

    @Test
    @DisplayName("价格投机降级为氛围：保留「有人在议论」，去掉可据以囤货的判断")
    void softensSpeculation() {
        String raw = "盐价要涨，得赶紧囤多少粮合算";
        assertTrue(DailyNarrativeFilter.isSpeculation(raw));
        String kept = DailyNarrativeFilter.keepOrSoften(raw);
        assertEquals(DailyNarrativeFilter.AMBIENCE, kept);
        assertFalse(kept.contains("囤"));
        assertFalse(kept.contains("涨"));
    }

    @Test
    @DisplayName("普通市井句子原样保留（不误伤日常叙事）")
    void keepsOrdinaryLife() {
        String raw = "米行门口有人排着队，掌柜在算今天的账。";
        assertEquals(raw, DailyNarrativeFilter.keepOrSoften(raw));
        // 只有「价钱」没有投机动作 → 不算投机
        assertFalse(DailyNarrativeFilter.isSpeculation("他问了问布价，觉得贵，走了"));
    }

    @Test
    @DisplayName("整帧收口：宏观事件清空、宏观信息包删除、投机信息包降级")
    void sanitizesWholeFrame() {
        WorldFrameSnapshot frame = new WorldFrameSnapshot(3L, Map.of(),
                List.of(new WorldFrameSnapshot.MacroEvent("m1", "war", "镇外", 5, "两军对垒", 3L, 2L, List.of())),
                List.of(
                        new WorldFrameSnapshot.InfoPackage("i1", "传闻", "朝廷要征兵", 0.5, List.of(), 1.0, 9L,
                                List.of(), null),
                        new WorldFrameSnapshot.InfoPackage("i2", "市井", "粮价要涨，趁早囤些", 0.6, List.of(), 1.0, 9L,
                                List.of(), null),
                        new WorldFrameSnapshot.InfoPackage("i3", "市井", "陈婆的豆腐今天卖完了", 0.8, List.of(), 1.0, 9L,
                                List.of(), null)),
                List.of(),
                "昨日无事。",
                List.of(new WorldFrameSnapshot.OngoingEvent("gossip", "集市", "有人在传盐价", 2L)));

        WorldFrameSnapshot out = DailyNarrativeFilter.sanitize(frame);

        assertTrue(out.macroEvents().isEmpty(), "日常帧不保留宏观事件");
        assertEquals(2, out.infoPackages().size(), "征兵信息包被删，其余保留");
        assertEquals("i2", out.infoPackages().get(0).infoId());
        assertEquals(DailyNarrativeFilter.AMBIENCE, out.infoPackages().get(0).content(), "投机信息包降级");
        assertEquals("陈婆的豆腐今天卖完了", out.infoPackages().get(1).content(), "日常句子原样");
        assertEquals(1, out.ongoingEvents().size());
        assertEquals("昨日无事。", out.previousDaySummary());
    }

    @Test
    @DisplayName("空帧/空句子安全（零阻断）")
    void toleratesEmpty() {
        assertNull(DailyNarrativeFilter.sanitize(null));
        assertNull(DailyNarrativeFilter.keepOrSoften(null));
        assertEquals("", DailyNarrativeFilter.keepOrSoften(""));
        assertTrue(DailyNarrativeFilter.macroWords().length > 0);
    }
}
