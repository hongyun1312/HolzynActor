package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatchphrasePromptSanitizerTest {

    @Test
    void removesCatchphraseMetadataAcrossSentenceAndSemicolonClauses() {
        String raw = "人物知识卡：语气基调：利落。 口头禅：先验货再付灵石,童叟无欺、这价爱买不买。"
                + " 用词习惯：叫熟客直接喊名字; 从不用文言词,偶尔冒一句父亲的口头禅'药如金,信如水'; 不说脏话。";

        String cleaned = CatchphrasePromptSanitizer.sanitize(raw);

        assertFalse(cleaned.contains("口头禅"));
        assertFalse(cleaned.contains("先验货再付灵石"));
        assertFalse(cleaned.contains("药如金"));
        assertTrue(cleaned.contains("语气基调：利落"));
        assertTrue(cleaned.contains("不说脏话"));
        assertEquals(cleaned, CatchphrasePromptSanitizer.sanitize(cleaned));
    }

    @Test
    void removesWholeMetadataLineAndLeavesNullUnchanged() {
        String cleaned = CatchphrasePromptSanitizer.sanitize("【Voice print】\n句长：短句\n口头禅：「扛得动」\n用词：白话");

        assertFalse(cleaned.contains("口头禅"));
        assertFalse(cleaned.contains("扛得动"));
        assertTrue(cleaned.contains("句长：短句"));
        assertTrue(cleaned.contains("用词：白话"));
        assertNull(CatchphrasePromptSanitizer.sanitize(null));
    }

    @Test
    void sanitizesAssembledMessagesWithoutTouchingRolesOrQuotaMarker() {
        List<AiChatRequest.ChatMessage> raw = List.of(
                new AiChatRequest.ChatMessage("user", "【档案】口头禅：旧话\n[Catchphrase] Occasional catchphrase: \"新话\""),
                new AiChatRequest.ChatMessage("assistant", "自己的台词"));

        List<AiChatRequest.ChatMessage> cleaned = CatchphrasePromptSanitizer.sanitizeMessages(raw);

        assertEquals("user", cleaned.get(0).role());
        assertFalse(cleaned.get(0).content().contains("口头禅"));
        assertTrue(cleaned.get(0).content().contains("[Catchphrase] Occasional catchphrase: \"新话\""));
        assertEquals("assistant", cleaned.get(1).role());
        assertEquals("自己的台词", cleaned.get(1).content());
    }
}
