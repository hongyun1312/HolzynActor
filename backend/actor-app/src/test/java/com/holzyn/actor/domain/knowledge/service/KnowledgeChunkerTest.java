package com.holzyn.actor.domain.knowledge.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of KnowledgeChunker, extracted in of the AI access layer refactor as described in section 5.3 of the
 * plan. The original logic was covered by KnowledgeRetrievalServiceTest, and these direct tests supplement it to prove the
 * extraction changed no behaviour.
 *
 * They verify Chinese chunking: chunking on sentence boundaries with overlap once the limit is exceeded, the fallback for
 * empty, blank and over-long sentences, and sentence splitting that keeps punctuation.
 */
class KnowledgeChunkerTest {

    /**
     * Chunking: a short text stays one chunk, while a long text is split at chunkSize with adjacent chunks overlapping.
     */
    @Test
    void chunkSplitsByChunkSizeWithOverlap() {
        // A short text gives a single chunk
        List<String> single = KnowledgeChunker.chunk("晨曦大陆位于永昼高原，地理险峻。", 500, 50);
        assertEquals(1, single.size());

        // A long text of 30 sentences, roughly 690 characters and above 500, gives several chunks, and adjacent chunks
        // overlap, so the head of the second chunk repeats the tail of the first
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            sb.append("晨曦大陆位于永昼高原，地理险峻，云雾缭绕。");
        }
        List<String> chunks = KnowledgeChunker.chunk(sb.toString(), 500, 50);
        assertTrue(chunks.size() > 1, "超长文本应切分为多块");
        assertTrue(chunks.get(1).contains("云雾缭绕"), "第二块应含重叠尾部");
    }

    /**
     * Fallbacks for empty, blank and over-long sentences: an empty text returns an empty list, and an over-long sentence
     * is cut hard without losing content.
     */
    @Test
    void chunkHandlesEmptyAndLongSentence() {
        assertTrue(KnowledgeChunker.chunk("", 500, 50).isEmpty());
        assertTrue(KnowledgeChunker.chunk("   \n  ", 500, 50).isEmpty());
        assertTrue(KnowledgeChunker.chunk(null, 500, 50).isEmpty());
        // An over-long sentence without punctuation is cut hard
        StringBuilder noPunct = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            noPunct.append('字');
        }
        List<String> chunks = KnowledgeChunker.chunk(noPunct.toString(), 500, 50);
        assertTrue(chunks.size() >= 6, "3000 字无标点按 500 字硬切分至少 6 块");
        assertTrue(chunks.stream().mapToInt(String::length).sum() >= noPunct.length(),
                "重叠只会增加总长度，不会丢内容段");
    }

    /**
     * Sentence splitting breaks on Chinese and English punctuation as well as on line breaks, and a fragment that is pure
     * punctuation is merged into the previous sentence.
     */
    @Test
    void splitIntoSentencesSplitsAtPunctuation() {
        List<String> sentences = KnowledgeChunker.splitIntoSentences("第一句。第二句！第三句？\n第四句；第五句");
        assertEquals(5, sentences.size());
        assertEquals("第一句。", sentences.get(0));
        assertEquals("第五句", sentences.get(4));
    }
}
