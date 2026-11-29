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

package com.holzyn.actor.domain.companion.rhythm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 回复解析：一行一条、独白不发出、可以不回、超出条数合并。
 *
 * <p>这些行为直接决定"她像不像在用聊天软件"：整段发出像公告，把独白发出去像自言自语，
 * 把「（不回）」当成正文发出去则是一句莫名其妙的话。</p>
 */
class CompanionReplyParserTest {

    @Test
    @DisplayName("一行一条：两行就是两条消息")
    void eachLineBecomesOneSegment() {
        CompanionReply reply = CompanionReplyParser.parse("在呢\n刚吃完饭", 3, true);
        assertEquals(List.of("在呢", "刚吃完饭"), reply.segments());
        assertFalse(reply.silent());
        assertFalse(reply.isEmpty());
    }

    @Test
    @DisplayName("「（不回）」= 这次不回复，不产生任何可见消息")
    void silentMarkerMeansNoMessage() {
        CompanionReply reply = CompanionReplyParser.parse("（不回）", 3, true);
        assertTrue(reply.silent());
        assertTrue(reply.segments().isEmpty());
    }

    @Test
    @DisplayName("（独白：…）只记在心里，不发给对方")
    void thoughtsAreNotSent() {
        CompanionReply reply = CompanionReplyParser.parse("（独白：今天有点累）\n在呢，怎么啦", 3, true);
        assertEquals(List.of("今天有点累"), reply.thoughts());
        assertEquals(List.of("在呢，怎么啦"), reply.segments());
    }

    @Test
    @DisplayName("只有独白没有正文：按不回处理（界面显示已读，不显示半句话）")
    void thoughtsOnlyIsSilent() {
        CompanionReply reply = CompanionReplyParser.parse("（独白：不想说话）", 3, true);
        assertTrue(reply.silent());
        assertTrue(reply.segments().isEmpty());
    }

    @Test
    @DisplayName("Markdown 记号被去掉（站内是纯文本，星号会原样显示）")
    void markdownIsStripped() {
        CompanionReply reply = CompanionReplyParser.parse("**好呀**\n- 那就这样", 3, true);
        assertEquals(List.of("好呀", "那就这样"), reply.segments());
    }

    @Test
    @DisplayName("整行被引号包着时去掉引号（模型爱给台词加引号）")
    void quotesAreRemoved() {
        CompanionReply reply = CompanionReplyParser.parse("「你今天回来得好晚」", 3, true);
        assertEquals(List.of("你今天回来得好晚"), reply.segments());
    }

    @Test
    @DisplayName("超出条数：多出来的合并到最后一条，不丢内容")
    void overflowIsMergedNotDropped() {
        CompanionReply reply = CompanionReplyParser.parse("一\n二\n三\n四", 2, true);
        assertEquals(2, reply.segments().size());
        assertEquals("一", reply.segments().get(0));
        assertEquals("二 三 四", reply.segments().get(1));
    }

    @Test
    @DisplayName("关掉「不回」策略时该标记按普通文本处理（不静默吞掉用户可见内容）")
    void silentMarkerIsPlainTextWhenDisabled() {
        CompanionReply reply = CompanionReplyParser.parse("（不回）", 3, false);
        assertFalse(reply.silent());
        assertEquals(List.of("（不回）"), reply.segments());
    }

    @Test
    @DisplayName("空输出不是「选择不回」：解析器无法区分，交给调用方按失败处理")
    void blankInputIsNotSilent() {
        CompanionReply reply = CompanionReplyParser.parse("   ", 3, true);
        assertFalse(reply.silent());
        assertTrue(reply.isEmpty());
    }
}
