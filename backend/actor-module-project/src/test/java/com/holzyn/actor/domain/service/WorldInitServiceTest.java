package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.dto.WorldSettingView;
import com.holzyn.actor.shared.error.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * WorldInitService 纯逻辑单元测试（2026-08-19 世界初始化）。
 * <p>职责：验证 AI 世界时间推断输出解析（正确取字段 / 越界夹取 / 非法 JSON 抛错），
 * 以及推断失败后的确定性兜底起点推导（年代文本解析 / 汉字序数换算 / 无年代时回退世界历元年）。</p>
 */
class WorldInitServiceTest {

    /** 世界时间推断解析：完整 JSON 正确取 [年,月,日,时,分,秒]。 */
    @Test
    void parseWorldTimeParsesValid() {
        String json = "{\"year\":1050,\"month\":3,\"day\":12,\"hour\":8,\"minute\":30,\"second\":15}";
        assertArrayEquals(new int[]{1050, 3, 12, 8, 30, 15}, WorldInitService.parseWorldTime(json));
    }

    /** 世界时间推断解析：字段缺失回退默认值（year=1，其余=1/1/0/0/0）。 */
    @Test
    void parseWorldTimeMissingFieldsFallback() {
        String json = "{\"year\":1200}";
        assertArrayEquals(new int[]{1200, 1, 1, 0, 0, 0}, WorldInitService.parseWorldTime(json));
    }

    /** 世界时间推断解析：越界值自动夹取（month/day/hour/min/sec 上下限）。 */
    @Test
    void parseWorldTimeClampsBounds() {
        String json = "{\"year\":0,\"month\":20,\"day\":99,\"hour\":25,\"minute\":-5,\"second\":999}";
        assertArrayEquals(new int[]{1, 12, 30, 23, 0, 59}, WorldInitService.parseWorldTime(json));
    }

    /** 世界时间推断解析：非法 JSON 抛 BizException（供外层重试/跳过）。 */
    @Test
    void parseWorldTimeInvalidJsonThrows() {
        assertThrows(BizException.class, () -> WorldInitService.parseWorldTime("不是 JSON"));
        assertThrows(BizException.class, () -> WorldInitService.parseWorldTime("```json {broken}"));
    }

    // ==================== 推断失败后的兜底起点 ====================

    /** 兜底：年代文本里的阿拉伯数字年份优先，月日时取固定值（开局落在白天）。 */
    @Test
    void guessWorldTimeUsesYearFromEraText() {
        assertArrayEquals(new int[]{1024, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting("公元 1024 年", null, null)));
        assertArrayEquals(new int[]{300, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting(null, "公元前 300 年，海族退潮", null)));
    }

    /** 兜底：年代区没有数字时继续看历史脉络与自由文本，而不是直接回退元年。 */
    @Test
    void guessWorldTimeFallsThroughToHistoryAndFreeText() {
        assertArrayEquals(new int[]{742, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting("古老年代", "距今 742 年的大火", null)));
        assertArrayEquals(new int[]{88, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting(null, null, "纪元 88 年起航海")));
    }

    /** 兜底：文本里完全没有年代时回退世界历元年，且一定是合法时间（不会因为解析失败留空）。 */
    @Test
    void guessWorldTimeFallsBackToEpoch() {
        assertArrayEquals(new int[]{1, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting("远古", "众神之战后重建", "岛屿与城镇")));
        assertArrayEquals(new int[]{1, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting(null, null, null)));
    }

    /** 兜底：汉字序数写法（「第三纪元」）也能换算成年代。 */
    @Test
    void guessWorldTimeSupportsChineseEraOrdinal() {
        assertArrayEquals(new int[]{3, 1, 1, 8, 0, 0},
                WorldInitService.guessWorldTime(setting("第三纪元", null, null)));
    }

    /** 汉字数字换算：逐位写法（一〇二四）与带单位写法（三百二十三）都要正确。 */
    @Test
    void chineseNumberParsesBothNotations() {
        assertEquals(3, WorldInitService.chineseNumber("三"));
        assertEquals(12, WorldInitService.chineseNumber("十二"));
        assertEquals(23, WorldInitService.chineseNumber("二十三"));
        assertEquals(323, WorldInitService.chineseNumber("三百二十三"));
        assertEquals(1024, WorldInitService.chineseNumber("一〇二四"));
        assertNull(WorldInitService.chineseNumber("甲"), "非数字字符无法换算");
    }

    /** 构造一个只带年代相关文本的世界观设定（其余字段留空）。 */
    private static WorldSettingView setting(String era, String history, String freeText) {
        return new WorldSettingView(1L, 1L, 1, "测试世界", "仙侠", "standard", era,
                null, null, null, null, history, freeText, null, null, 1, null, null, null);
    }
}
