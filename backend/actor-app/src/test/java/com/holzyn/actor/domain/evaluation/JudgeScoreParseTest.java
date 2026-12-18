package com.holzyn.actor.domain.evaluation;

import com.holzyn.actor.ai.judge.JudgeScoreParse;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of JudgeScoreParse, the O2.5 P2-1 parser of the LLM-as-Judge scoring output.
 *
 * They verify whole-JSON parsing, score clamping, the refusal to invent a missing dimension, the regex fallback for
 * illegal input, the total score rule and tolerance of truncation.
 */
class JudgeScoreParseTest {

    /** Legal five-dimension JSON parses correctly and the total score is the mean times ten. */
    @Test
    void parseValidJson() {
        String raw = """
                {"scores":{"consistency":5,"reasonability":4,"context_usage":3,"foresight":4,"naturalness":5},
                 "reasons":{"consistency":"性格相符","reasonability":"权衡得当"},
                 "summary":"整体自然可信"}
                """;
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(5, r.scores().get("consistency"));
        assertEquals(4, r.scores().get("reasonability"));
        assertEquals(3, r.scores().get("context_usage"));
        assertEquals(4, r.scores().get("foresight"));
        assertEquals(5, r.scores().get("naturalness"));
        assertEquals("性格相符", r.reasons().get("consistency"));
        assertEquals("整体自然可信", r.summary());
        // (5+4+3+4+5)/5 = 4.2 → 42
        assertEquals(42, r.total());
    }

    /** Out-of-range scores are clamped to the 1 to 5 band, covering illegal values such as 0, 6 or 9 from the judge. */
    @Test
    void parseClampsScores() {
        String raw = "{\"scores\":{\"consistency\":0,\"reasonability\":6,\"context_usage\":9,\"foresight\":-1,\"naturalness\":3}}";
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(1, r.scores().get("consistency"));
        assertEquals(5, r.scores().get("reasonability"));
        assertEquals(5, r.scores().get("context_usage"));
        assertEquals(1, r.scores().get("foresight"));
        assertEquals(3, r.scores().get("naturalness"));
    }

    /** A missing dimension is not filled in, so if the judge omits one it takes no part and the total uses the mean of those present. */
    @Test
    void parseMissingDimensionSkipped() {
        String raw = "{\"scores\":{\"consistency\":5,\"reasonability\":5}}";
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(2, r.scores().size());
        assertTrue(!r.scores().containsKey("naturalness"));
        assertEquals(50, r.total(), "仅两维 5/5 → 50");
    }

    /** Illegal JSON that still contains scores text falls back to regex parsing. */
    @Test
    void parseRegexFallbackOnBrokenJson() {
        String raw = "评分结果如下：\nscores: {\"consistency\": 4, \"reasonability\": 3} 结束";
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(4, r.scores().get("consistency"));
        assertEquals(3, r.scores().get("reasonability"));
    }

    /** A code-block wrapper or extra text around the payload still yields all five dimensions. */
    @Test
    void parseHandlesMarkdownWrap() {
        String raw = "```json\n{\"scores\":{\"consistency\":4,\"reasonability\":4,\"context_usage\":3,\"foresight\":3,\"naturalness\":4}}\n```";
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(4, r.scores().size() == 0 ? 0 : r.scores().get("consistency"));
        assertTrue(r.scores().containsKey("consistency"));
        assertTrue(r.scores().containsKey("naturalness"));
    }

    /** Unknown dimension keys are ignored, so extra keys from the judge do not pollute the result. */
    @Test
    void parseIgnoresUnknownKeys() {
        String raw = "{\"scores\":{\"consistency\":4,\"creativity\":5,\"fluency\":3}}";
        JudgeScoreParse.JudgeResult r = JudgeScoreParse.parse(raw);
        assertEquals(1, r.scores().size());
        assertTrue(r.scores().containsKey("consistency"));
    }

    /** Empty or illegal input yields an empty result and blocks nothing. */
    @Test
    void parseHandlesBlankAndGarbage() {
        assertEquals(0, JudgeScoreParse.parse(null).scores().size());
        assertEquals(0, JudgeScoreParse.parse("").scores().size());
        assertEquals(0, JudgeScoreParse.parse("完全不是 JSON").scores().size());
        assertEquals(0, JudgeScoreParse.parse("{\"foo\":1}").scores().size());
        assertEquals(0, JudgeScoreParse.parse("{\"scores\":\"not-object\"}").scores().size());
    }

    /** The total score rule: no scores give 0, and a single dimension gives that dimension times ten. */
    @Test
    void totalRules() {
        assertEquals(0, JudgeScoreParse.parse("{\"scores\":{}}").total());
        assertEquals(30, JudgeScoreParse.parse("{\"scores\":{\"consistency\":3}}").total());
        Map<String, Integer> m = Map.of("consistency", 3, "reasonability", 3);
        JudgeScoreParse.JudgeResult r = new JudgeScoreParse.JudgeResult(m, Map.of(), null, "raw");
        assertEquals(30, r.total());
    }
}
