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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.domain.dialogue.vo.ReplySuggestionVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reply candidate parser: the filter is the only thing standing between a loose model answer and a
 * button that would make the player say something out of character, so each rejection rule has its
 * own case.
 */
class ReplySuggestionParseTest {

    private static final String THREE = """
            {"options":[
              {"tone":"advance","text":"行，我明天一早把药送来。"},
              {"tone":"probe","text":"你方才说价钱好商量，这话还作数么？"},
              {"tone":"retreat","text":"我再想想，回头给你信儿。"}
            ]}""";

    @Test
    @DisplayName("标准 JSON：三条按 tone 顺序返回")
    void parsesStandardJson() {
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(THREE, List.of());
        assertEquals(3, out.size());
        assertEquals("advance", out.get(0).tone());
        assertEquals("probe", out.get(1).tone());
        assertEquals("retreat", out.get(2).tone());
        assertEquals("行，我明天一早把药送来。", out.get(0).text());
    }

    @Test
    @DisplayName("缺 tone：按出现顺序补 advance/probe/retreat")
    void assignsToneByOrderWhenMissing() {
        String raw = """
                {"options":[{"text":"甲"},{"text":"乙"},{"text":"丙"}]}""";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(List.of("advance", "probe", "retreat"),
                out.stream().map(ReplySuggestionVO.Option::tone).toList());
    }

    @Test
    @DisplayName("超长候选直接丢弃，不截断")
    void dropsOverLongOption() {
        String longLine = "一".repeat(ReplySuggestionParse.MAX_OPTION_CHARS + 1);
        String raw = "{\"options\":[{\"text\":\"" + longLine + "\"},{\"text\":\"短的一句。\"},"
                + "{\"text\":\"另一句。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
        assertTrue(out.stream().allMatch(o -> o.text().length() <= ReplySuggestionParse.MAX_OPTION_CHARS));
    }

    @Test
    @DisplayName("心声标记【】不是玩家台词：整条丢弃")
    void dropsThoughtMarker() {
        String raw = "{\"options\":[{\"text\":\"【他大概不会答应】行吧。\"},{\"text\":\"我试试。\"},"
                + "{\"text\":\"不必了。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("说话人前缀「阿岚：」去掉整条")
    void dropsSpeakerPrefix() {
        String raw = "{\"options\":[{\"text\":\"阿岚：你先坐。\"},{\"text\":\"你先坐。\"},"
                + "{\"text\":\"我站着就行。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
        assertTrue(out.stream().noneMatch(o -> o.text().contains("阿岚：")));
    }

    @Test
    @DisplayName("第三人称旁白「他说…」丢弃")
    void dropsNarration() {
        String raw = "{\"options\":[{\"text\":\"他说他不去。\"},{\"text\":\"我去问问他。\"},"
                + "{\"text\":\"那就算了。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
        assertTrue(out.stream().noneMatch(o -> o.text().startsWith("他说")));
    }

    @Test
    @DisplayName("一条候选可以带动作行；第二条的动作行被剥掉只留台词")
    void keepsOnlyOneActionLine() {
        String raw = """
                {"options":[
                  {"text":"（把茶碗推过去）\\n你先喝。"},
                  {"text":"（起身）\\n我改日再来。"},
                  {"text":"那我走了。"}
                ]}""";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(3, out.size());
        assertEquals("（把茶碗推过去）\n你先喝。", out.get(0).text());
        assertEquals("我改日再来。", out.get(1).text());
        assertEquals("那我走了。", out.get(2).text());
    }

    @Test
    @DisplayName("只有动作没有台词：丢掉（玩家不能「说」一个动作）")
    void dropsActionOnly() {
        String raw = "{\"options\":[{\"text\":\"（点点头）\"},{\"text\":\"好。\"},{\"text\":\"知道了。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("两行台词（不是动作+台词）视为跑偏，丢弃")
    void dropsTwoSpeechLines() {
        String raw = "{\"options\":[{\"text\":\"好。\\n那就这样。\"},{\"text\":\"我记下了。\"},"
                + "{\"text\":\"回头见。\"}]}";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("重复候选与玩家已说过的话都丢弃")
    void dropsDuplicatesAndRepeats() {
        String raw = "{\"options\":[{\"text\":\"你先坐。\"},{\"text\":\"你先坐。\"},"
                + "{\"text\":\"我站着就行。\"},{\"text\":\"那我走了。\"}]}";
        List<ReplySuggestionVO.Option> out =
                ReplySuggestionParse.parse(raw, List.of("你先坐。"));
        assertEquals(2, out.size());
        assertEquals("我站着就行。", out.get(0).text());
        assertEquals("那我走了。", out.get(1).text());
    }

    @Test
    @DisplayName("可用候选少于两条：整批作废")
    void rejectsBatchWithFewerThanTwo() {
        String raw = "{\"options\":[{\"text\":\"好。\"},{\"text\":\"（点点头）\"}]}";
        assertTrue(ReplySuggestionParse.parse(raw, List.of()).isEmpty());
        assertTrue(ReplySuggestionParse.parse("", List.of()).isEmpty());
        assertTrue(ReplySuggestionParse.parse(null, List.of()).isEmpty());
        assertTrue(ReplySuggestionParse.parse("完全不是 JSON 也不是台词", List.of()).isEmpty());
    }

    @Test
    @DisplayName("代码围栏与列表符号：剥掉后照常解析")
    void stripsFenceAndListMarkers() {
        String raw = """
                ```json
                {"options":[
                  {"text":"- 行，我明天来。"},
                  {"text":"1. 你先说说价钱。"},
                  {"text":"\\"再说吧。\\""}
                ]}
                ```""";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(3, out.size());
        assertEquals("行，我明天来。", out.get(0).text());
        assertEquals("你先说说价钱。", out.get(1).text());
        assertEquals("再说吧。", out.get(2).text());
    }

    @Test
    @DisplayName("模型不给 JSON、只给三行：按行兜底解析")
    void fallsBackToPlainLines() {
        String raw = "行，我明天来。\n你先说说价钱。\n再说吧。";
        List<ReplySuggestionVO.Option> out = ReplySuggestionParse.parse(raw, List.of());
        assertEquals(3, out.size());
        assertEquals("行，我明天来。", out.get(0).text());
    }

    @Test
    @DisplayName("存储往返：toJson/fromJson 保持 tone 与文本")
    void roundTripsThroughStorage() {
        List<ReplySuggestionVO.Option> options = List.of(
                new ReplySuggestionVO.Option("advance", "行，我明天来。"),
                new ReplySuggestionVO.Option("retreat", "再说吧。"));
        String json = ReplySuggestionParse.toJson(options);
        List<ReplySuggestionVO.Option> back = ReplySuggestionParse.fromJson(json);
        assertEquals(options, back);
        assertTrue(ReplySuggestionParse.fromJson("").isEmpty());
        assertTrue(ReplySuggestionParse.fromJson("not json").isEmpty());
        assertEquals("", ReplySuggestionParse.toJson(List.of()));
    }
}
