package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.error.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WorldInitService 纯逻辑单元测试（世界初始化）。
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

    // ==================== 起始历法的世界间差异 ====================

    /** 同一世界必须永远同值，且偏移量不越界——偏移是确定性事实，不是随机数。 */
    @Test
    void startOffsetDaysIsStableAndBounded() {
        int first = WorldInitService.startOffsetDays(42L, "青岩镇");
        assertEquals(first, WorldInitService.startOffsetDays(42L, "青岩镇"), "同一世界重复推断必须同值");
        assertTrue(Math.abs(first) <= WorldInitService.MAX_START_OFFSET_DAYS, "偏移量不得越过上限：" + first);
        for (long projectId = 1L; projectId <= 30L; projectId++) {
            int offset = WorldInitService.startOffsetDays(projectId, "青岩镇");
            assertTrue(Math.abs(offset) <= WorldInitService.MAX_START_OFFSET_DAYS, "越界：" + offset);
        }
    }

    /** 连续新建的同类世界必须落在不同日期：这是「所有世界都从第 377712 天开始」的直接反例。 */
    @Test
    void startOffsetDaysDiffersBetweenWorlds() {
        java.util.Set<Integer> offsets = new java.util.HashSet<>();
        for (long projectId = 1L; projectId <= 5L; projectId++) {
            offsets.add(WorldInitService.startOffsetDays(projectId, "青岩镇"));
        }
        assertEquals(5, offsets.size(), "5 个连续新建的世界应得到 5 个不同偏移");
    }

    /** 平移只动月/日（跨年时顺延），时分秒原样保留。 */
    @Test
    void shiftCalendarMovesDaysAndKeepsTimeOfDay() {
        int[] base = {1050, 3, 12, 8, 30, 15};
        assertArrayEquals(new int[]{1050, 4, 12, 8, 30, 15}, WorldInitService.shiftCalendar(base, 30),
                "世界历每月固定 30 日：+30 天仍是同一日号、下一个月");
        assertArrayEquals(new int[]{1050, 3, 1, 8, 30, 15}, WorldInitService.shiftCalendar(base, -11));
        assertArrayEquals(new int[]{1050, 2, 30, 8, 30, 15}, WorldInitService.shiftCalendar(base, -12));
        assertArrayEquals(new int[]{1051, 1, 1, 8, 30, 15},
                WorldInitService.shiftCalendar(new int[]{1050, 12, 30, 8, 30, 15}, 1), "跨年顺延");
        assertArrayEquals(base, WorldInitService.shiftCalendar(base, 0), "零偏移不改任何字段");
    }

    /** 向前平移越过元年时停在元年元旦，不产出「第 0 年」。 */
    @Test
    void shiftCalendarClampsAtEpoch() {
        assertArrayEquals(new int[]{1, 1, 1, 8, 0, 0},
                WorldInitService.shiftCalendar(new int[]{1, 1, 1, 8, 0, 0}, -40));
    }

    /**
     * 同一份世界观的五个世界必须落在五个不同日期，且不再出现旧的固定组合 1050-03-12。
     *
     * <p>这是「所有新世界都从第 377712 天开始」的验收级反例：兜底路径（AI 不可用时）同样走这条链路，
     * 所以即使模型完全照抄模板，世界之间也不会重合。</p>
     */
    @Test
    void startDatesDifferBetweenWorlds() {
        WorldSettingView ws = setting("第三纪元", null, null);
        int[] base = WorldInitService.guessWorldTime(ws);
        java.util.Set<String> dates = new java.util.HashSet<>();
        for (long projectId = 1L; projectId <= 5L; projectId++) {
            int[] t = WorldInitService.shiftCalendar(base,
                    WorldInitService.startOffsetDays(projectId, ws.getName()));
            dates.add(t[0] + "-" + t[1] + "-" + t[2]);
        }
        assertEquals(5, dates.size(), "5 个世界必须得到 5 个不同起始日期，实际=" + dates);
        assertFalse(dates.contains("1050-3-12"), "旧的固定日期组合不能再出现");
    }

    // ==================== 地点提取输入 / 角色档案补地点 ====================

    /**
     * 提取输入必须带全部分节与本地常识——场所名常只写在势力/历史里。
     *
     * <p>实测依据：世界里「开药铺的陈家」写在势力分节，旧实现只喂地理，AI 就只吐出 9 处地点，
     * 「陈家药铺」永远不存在，角色回自家铺子连续失败。</p>
     *
 * <p> 起该文本改由 {@code WorldSettingDigest} 统一渲染：分节是否送达不再由本方法
     * 逐段拼装保证，而是由共享渲染器保证（任何预算档都不会丢弃时代档案）。本用例因此断言
     * 「每个分节都在」，并把「本地常识」作为渲染器之外的附加段单独覆盖。</p>
     */
    @Test
    void locationSourceTextCoversAllSections() {
        WorldSettingView full = new WorldSettingView(1L, 1L, 1, "渡口镇", "日常", "standard", "清末·江南",
                "镇子沿河而建。", "开药铺的陈家掌着全镇的药。", "借米要立字据。", "梅雨季长。",
                "三十年前发过大水。", "", "樟树底下见。", null, 1, null, null, null);
        String text = WorldInitService.locationSourceText(full);
        assertTrue(text.startsWith("name: 渡口镇"), "身份行在最前：" + text);
        assertTrue(text.contains("era: 清末·江南"), "时代必须随身份行送达");
        assertTrue(text.contains("【Geography】"), "地理分节必须进提取输入");
        assertTrue(text.contains("【Factions】"), "势力分节必须进提取输入");
        assertTrue(text.contains("开药铺的陈家"), "势力里的场所线索不能丢");
        assertTrue(text.contains("【Rules】") && text.contains("【History】"), "规则与历史分节同样不能丢");
        assertTrue(text.contains("【Local knowledge】"), "本地常识必须进提取输入");
        assertEquals("", WorldInitService.locationSourceText(null), "无设定返回空串");
    }

    /** 角色档案里「身份/出身」点名的场所要被识别出来（这是补地点的唯一判据）。 */
    @Test
    void venueNamesOfReadsIdentityAnchors() {
        String detail = """
                【角色档案锚定】陈景安（药铺掌柜，陈家第三代传人）

                身份：陈家药铺掌柜
                出身：渡口镇陈家药铺，三代祖传
                背景：从小在药柜间长大，十五岁随父坐堂。
                说话风格：说话慢，句短。
                """;
        assertEquals(java.util.List.of("陈家药铺"), java.util.List.copyOf(WorldInitService.venueNamesOf(detail)),
                "同一场所只保留一条");
    }

    /** 动作描写行不参与抽取：否则「他走进铺子」会被当成一个叫「他走进」的地点。 */
    @Test
    void venueNamesOfIgnoresActionNarration() {
        assertEquals(0, WorldInitService.venueNamesOf("他往铺子里走，顺手关了门。").size());
        assertEquals(0, WorldInitService.venueNamesOf(null).size());
    }

    /**
     * 锚点写的是句子时不能拼出假地名：实测「出身：家里是开豆腐坊的」被抽成
     * 「家是开豆腐坊」，于是镇上凭空多出一处根本不存在的去处。
     */
    @Test
    void venueNamesOfRejectsSentenceFragments() {
        assertEquals(0, WorldInitService.venueNamesOf("出身：家里是开豆腐坊的").size(),
                "整句不是字号：三个字里全是句子成分");
        assertEquals(0, WorldInitService.venueNamesOf("身份：他以前在镇上的药铺帮工").size());
        assertEquals(java.util.List.of("陈家药铺"),
                java.util.List.copyOf(WorldInitService.venueNamesOf("身份：在陈家药铺当学徒")),
                "虚词之后剩下的才是字号");
    }

    /** 场所后缀 → 地点类型（粗分类即可，名字后缀已经说明它是什么）。 */
    @Test
    void venueTypeOfClassifiesBySuffix() {
        assertEquals("商业场所", WorldInitService.venueTypeOf("陈家药铺"));
        assertEquals("港口", WorldInitService.venueTypeOf("周家渡口"));
        assertEquals("宗祠", WorldInitService.venueTypeOf("陈氏祠堂"));
        assertEquals("书院", WorldInitService.venueTypeOf("青溪书院"));
    }
}
