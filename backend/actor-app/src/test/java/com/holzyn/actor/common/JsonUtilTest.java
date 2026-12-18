package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.util.JsonUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit test of the JSON extraction helper used for structured model output.
 * It covers stripping a code fence, cutting out the braces, and handling empty input.
 */
class JsonUtilTest {

    /**
     * Pure JSON passes through unchanged.
     */
    @Test
    void extractPlainJson() {
        assertEquals("{\"a\":1}", JsonUtil.extractJson("{\"a\":1}"));
    }

    /**
     * JSON wrapped in a Markdown code block is unwrapped.
     */
    @Test
    void extractFromCodeBlock() {
        String input = "```json\n{\"a\":1}\n```";
        assertEquals("{\"a\":1}", JsonUtil.extractJson(input));
    }

    /**
     * When explanatory text surrounds the payload, the JSON between the braces is cut out.
     */
    @Test
    void extractFromSurroundingText() {
        String input = "好的，这是结果：{\"a\":1} 以上。";
        assertEquals("{\"a\":1}", JsonUtil.extractJson(input));
    }

    /**
     * A JSON array, as produced when several characters are parsed, is extracted whole, including from a code block.
     */
    @Test
    void extractJsonArray() {
        assertEquals("[1,2]", JsonUtil.extractJson("前置说明 [1,2] 后置"));
        assertEquals("[{\"a\":1},{\"b\":2}]", JsonUtil.extractJson("```json\n[{\"a\":1},{\"b\":2}]\n```"));
    }
    /**
     * Empty input yields null.
     */
    @Test
    void extractBlankReturnsNull() {
        assertNull(JsonUtil.extractJson(null));
        assertNull(JsonUtil.extractJson("  "));
    }
}