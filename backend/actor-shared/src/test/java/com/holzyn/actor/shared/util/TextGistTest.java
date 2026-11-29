package com.holzyn.actor.shared.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 台词大意抽取单元测试（V1.3 修 D35）。
 *
 * <p>背景：事件表与记忆里的摘要只写「说了什么事」，旧实现一律取第一个分句，
 * 于是「忙些啥？晨起在河埠码头蹲了半个时辰」被抽成「忙些啥」，「哎呀，今儿可没闲着」被抽成「哎呀」。
 * 本测试锁定：跳过开头碎句、累计到有信息量、上限截断、空输入返回空串。</p>
 */
class TextGistTest {

    /** 以短疑问句开头时，跳过疑问句取后面有信息量的部分。 */
    @Test
    void skipsLeadingInterrogativeFragment() {
        String gist = TextGist.of("忙些啥？晨起在河埠码头蹲了半个时辰，看船吃水深浅。");
        assertFalse(gist.startsWith("忙些啥"), "不该把「忙些啥」当摘要：" + gist);
        assertTrue(gist.startsWith("晨起在河埠码头"), "应取到实质内容：" + gist);
    }

    /** 以语气词开头时同样跳过。 */
    @Test
    void skipsLeadingInterjection() {
        String gist = TextGist.of("哎呀，今儿可没闲着。早起先泼了一勺茶在门槛外。");
        assertFalse(gist.startsWith("哎呀"), "不该把语气词当摘要：" + gist);
    }

    /** 短分句需要继续累积，直到够一个可读的摘要。 */
    @Test
    void accumulatesShortClauses() {
        String gist = TextGist.of("丑时起来泡豆，寅时磨，卯时点卤压板。");
        assertTrue(gist.length() >= TextGist.MIN_CHARS, "短分句应累积：" + gist);
        assertTrue(gist.contains("泡豆"), gist);
    }

    /** 超过上限截断并加省略号。 */
    @Test
    void truncatesToLimit() {
        String longText = "这是一句非常长的台词".repeat(6);
        String gist = TextGist.of(longText, 12);
        assertEquals(13, gist.length(), "12 字 + 省略号：" + gist);
        assertTrue(gist.endsWith("…"));
    }

    /** 段首动作括号先剥掉，不影响取词。 */
    @Test
    void stripsLeadingActionParentheses() {
        String gist = TextGist.of("（把围裙叠好）今儿茶馆人多，灶上没停过。");
        assertFalse(gist.contains("围裙"), "动作旁白不该进摘要：" + gist);
        assertTrue(gist.startsWith("今儿茶馆"), gist);
    }

    /** 空输入/纯空白 → 空串（调用方据此不写事件摘要）。 */
    @Test
    void blankReturnsEmpty() {
        assertEquals("", TextGist.of(null));
        assertEquals("", TextGist.of("   "));
    }
}
