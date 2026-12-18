package com.holzyn.actor.shared.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Genre rendering across the three values the world actually carries.
 *
 * <p>The stored genre is a Chinese label, the contract value is a code and the prompt needs a label in
 * the world's own language. These tests pin all three conversions so an English world cannot fall back
 * to Chinese and a Chinese world cannot change by a single byte.</p>
 */
class WorldCategoryLanguageTest {

    @Test
    void labelFollowsTheLanguage() {
        assertEquals("奇幻", WorldCategory.FANTASY.label(ContentLanguage.ZH_CN));
        assertEquals("Fantasy", WorldCategory.FANTASY.label(ContentLanguage.EN_US));
        assertEquals("奇幻", WorldCategory.FANTASY.label(null), "无语言按默认（中文）");
        assertEquals("Science fiction", WorldCategory.SCI_FI.label(ContentLanguage.EN_US));
        assertEquals("Slice of life", WorldCategory.SLICE_OF_LIFE.label(ContentLanguage.EN_US));
        assertEquals("Post-apocalyptic", WorldCategory.POST_APOCALYPTIC.label(ContentLanguage.EN_US));
    }

    @Test
    void everyCategoryHasAnEnglishLabel() {
        for (WorldCategory c : WorldCategory.values()) {
            String english = c.label(ContentLanguage.EN_US);
            assertEquals(c.englishLabel(), english);
            assertEquals(false, english.isBlank(), "英文标签不得为空：" + c.code());
            assertEquals(false, english.chars().anyMatch(ch -> ch >= 0x2E80), "英文标签不得含 CJK：" + english);
        }
    }

    @Test
    void codeIsTheStableContractValue() {
        assertEquals("qihuan", WorldCategory.codeOf("奇幻"));
        assertEquals("qihuan", WorldCategory.codeOf("qihuan"));
        assertEquals("qihuan", WorldCategory.codeOf("Fantasy"));
        assertEquals("qihuan", WorldCategory.codeOf(" 奇幻 "), "首尾空白忽略");
        assertNull(WorldCategory.codeOf(null));
        assertEquals("", WorldCategory.codeOf(""));
        assertEquals("东方修仙", WorldCategory.codeOf("东方修仙"),
                "非固定八类的历史自由文本原样透传，不改写");
    }

    @Test
    void labelOfRendersInTheRequestedLanguage() {
        assertEquals("奇幻", WorldCategory.labelOf("qihuan", ContentLanguage.ZH_CN));
        assertEquals("Fantasy", WorldCategory.labelOf("qihuan", ContentLanguage.EN_US));
        assertEquals("Fantasy", WorldCategory.labelOf("奇幻", ContentLanguage.EN_US));
        assertEquals("末世", WorldCategory.labelOf("Post-apocalyptic", ContentLanguage.ZH_CN));
        assertEquals("", WorldCategory.labelOf(null, ContentLanguage.EN_US));
        assertEquals("科幻末世", WorldCategory.labelOf("科幻末世", ContentLanguage.EN_US),
                "无法精确匹配的自由文本不改写（避免把测试数据/导入数据归错类）");
    }

    @Test
    void englishLabelsRoundTripThroughNormalize() {
        for (WorldCategory c : WorldCategory.values()) {
            assertEquals(c.label(), WorldCategory.normalize(c.englishLabel()),
                    "英文标签必须能被归一回固定八类：" + c.englishLabel());
            assertEquals(c.label(), WorldCategory.normalize(c.code()));
            assertEquals(c.label(), WorldCategory.normalize(c.label()));
        }
    }
}
