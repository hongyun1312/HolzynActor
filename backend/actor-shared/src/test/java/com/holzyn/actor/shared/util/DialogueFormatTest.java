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

import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for the reply line format.
 *
 * The samples below are real replies that prompted this change: a stage direction in the middle
 * of a spoken line, and a line opening with a movement. Both used to reach the bubble as one
 * paragraph, which is exactly what the parser must be able to cut apart.
 */
class DialogueFormatTest {

    private static final String MIXED_LINE = "「有呀有呀，急啥。」（往墙根又让了让，等那两个走过去的走远）"
            + "我十点前得去池边描两张引风纹，画完了就要赶集。（把手背贴到唇边舔了一下）你要说什么？";

    private static final String LEADING_MOVEMENT = "（把腰间小布袋口攥紧了一点，脑袋歪过来）印象呀……先说气味。"
            + "（耳尖那撮白毛动了动）反正就是，好奇。";

    @Test
    void readsOneKindPerLine() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse(
                "（放下茶碗）\n我十点前得走。\n【他到底想做什么】");

        assertEquals(3, segments.size());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(0).kind());
        assertEquals("放下茶碗", segments.get(0).text());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(1).kind());
        assertEquals("我十点前得走。", segments.get(1).text());
        assertEquals(DialogueFormat.Kind.THOUGHT, segments.get(2).kind());
        assertEquals("他到底想做什么", segments.get(2).text());
    }

    @Test
    void cutsInlineActionOutOfTheSentence() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse(MIXED_LINE);

        assertEquals(5, segments.size());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(0).kind());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(1).kind());
        assertEquals("往墙根又让了让，等那两个走过去的走远", segments.get(1).text());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(2).kind());
        assertTrue(segments.get(2).text().startsWith("我十点前"), segments.get(2).text());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(3).kind());
        assertEquals("把手背贴到唇边舔了一下", segments.get(3).text());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(4).kind());
        assertEquals("你要说什么？", segments.get(4).text());
    }

    @Test
    void cutsMovementFromTheStartOfAMixedLine() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse(LEADING_MOVEMENT);

        assertEquals(4, segments.size());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(0).kind());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(1).kind());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(2).kind());
        assertEquals("耳尖那撮白毛动了动", segments.get(2).text());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(3).kind());
    }

    @Test
    void keepsLongParentheticalInTheSpokenLine() {
        String longAside = "这一句里塞了远远超过四十个字符的补充说明，它是说话内容的一部分而不是动作描写，所以不该被切成动作";
        String line = "他说（" + longAside + "）然后转身走了。";

        List<DialogueFormat.Segment> segments = DialogueFormat.parse(line);

        assertEquals(1, segments.size());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(0).kind());
        assertTrue(segments.get(0).text().contains(longAside));
    }

    @Test
    void halfArrivedBracketStaysAsCurrentSegment() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse("（往墙根又让");

        assertEquals(1, segments.size());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(0).kind());
        assertEquals("往墙根又让", segments.get(0).text());
    }

    @Test
    void acceptsAsciiBrackets() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse("(sets the bowl down)\nI have to go.");

        assertEquals(2, segments.size());
        assertEquals(DialogueFormat.Kind.ACTION, segments.get(0).kind());
        assertEquals("sets the bowl down", segments.get(0).text());
        assertEquals(DialogueFormat.Kind.SPEECH, segments.get(1).kind());
    }

    @Test
    void quotedSpeechStaysSpeech() {
        List<DialogueFormat.Segment> segments = DialogueFormat.parse("「你来了。」\n坐吧。");

        assertEquals(2, segments.size());
        assertEquals("「你来了。」", segments.get(0).text());
        assertEquals("坐吧。", segments.get(1).text());
    }

    @Test
    void speechOnlyDropsActionAndThought() {
        String text = "（放下茶碗）\n我十点前得走。\n【他到底想做什么】\n改日再说。";

        assertEquals("我十点前得走。\n改日再说。", DialogueFormat.speechOnly(text));
    }

    @Test
    void normaliseGivesOneKindPerLineAndIsStable() {
        String once = DialogueFormat.normalize(MIXED_LINE);

        assertEquals("「有呀有呀，急啥。」\n（往墙根又让了让，等那两个走过去的走远）\n"
                + "我十点前得去池边描两张引风纹，画完了就要赶集。\n（把手背贴到唇边舔了一下）\n"
                + "你要说什么？", once);
        assertEquals(once, DialogueFormat.normalize(once));
    }

    @Test
    void composeBuildsTheCanonicalText() {
        assertEquals("（放下茶碗）\n我十点前得走。\n【他到底想做什么】",
                DialogueFormat.compose("放下茶碗", "我十点前得走。", "他到底想做什么"));
        assertEquals("（放下茶碗）\n我十点前得走。",
                DialogueFormat.compose("（放下茶碗）", "我十点前得走。", ""));
        assertEquals("我十点前得走。", DialogueFormat.compose(null, "我十点前得走。", null));
    }

    @Test
    void blankInputYieldsNothing() {
        assertTrue(DialogueFormat.parse(null).isEmpty());
        assertTrue(DialogueFormat.parse("   ").isEmpty());
        assertEquals("", DialogueFormat.normalize(null));
        assertEquals("", DialogueFormat.speechOnly("  "));
    }

    @Test
    void englishWorldRendersAsciiBrackets() {
        // What the model returned is irrelevant: the save path re-emits the line in the world's own
        // bracket shapes, which is how a full-width aside ends up stored for an English world.
        String stored = DialogueFormat.normalize("（shifts the wax tablet）\nSign here.\n【If the sickness comes】",
                ContentLanguage.EN_US);

        assertEquals("(shifts the wax tablet)\nSign here.\n[If the sickness comes]", stored);
        assertEquals(stored, DialogueFormat.normalize(stored, ContentLanguage.EN_US));
    }

    @Test
    void chineseWorldKeepsFullWidthBrackets() {
        String stored = DialogueFormat.normalize("(放下茶碗)\n我十点前得走。\n[他到底想做什么]",
                ContentLanguage.ZH_CN);

        assertEquals("（放下茶碗）\n我十点前得走。\n【他到底想做什么】", stored);
    }

    @Test
    void englishComposeAndRulesUseAsciiBrackets() {
        assertEquals("(sets the bowl down)\nI have to go.\n[what he is really after]",
                DialogueFormat.compose("（sets the bowl down）", "I have to go.", "what he is really after",
                        ContentLanguage.EN_US));

        String rules = DialogueFormat.rules(ContentLanguage.EN_US);
        assertTrue(rules.contains("(sets the bowl down)"), "English prompt must not ask for full-width asides");
        assertTrue(rules.contains("[what he is really after]"));
        assertFalse(rules.contains("（"));
        assertFalse(rules.contains("【"));
        // The Chinese prompt is unchanged, byte for byte, for every world created before this existed.
        assertTrue(DialogueFormat.rules().contains("（sets the bowl down）"));
        assertEquals(DialogueFormat.rules(), DialogueFormat.rules(ContentLanguage.ZH_CN));
    }
}
