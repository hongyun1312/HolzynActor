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

package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupChatContextTest {

    @Test
    void currentEpisodeStartsAfterLatestClosingSystemMessage() {
        List<ConversationTurnView> turns = List.of(
                turn(1L, "assistant", "done", "旧场次的话"),
                turn(2L, "system", "done", "（话头断了，众人各自忙开。）"),
                turn(3L, "assistant", "done", "新场次第一句"),
                turn(4L, "system", "done", "【甲】离开了现场。"),
                turn(5L, "assistant", "done", "新场次第二句"));

        List<ConversationTurnView> scene = GroupChatContext.currentEpisode(turns);

        assertEquals(3, scene.size());
        assertEquals(3L, scene.get(0).id());
        assertEquals(5L, scene.get(2).id());
        assertFalse(GroupChatContext.isClosingSystem(turns.get(3)));
        assertTrue(GroupChatContext.isClosingSystem(turns.get(1)));
    }

    @Test
    void windowKeepsNewestWithinTurnAndCharBudgets() {
        List<ConversationTurnView> turns = List.of(
                turn(1L, "assistant", "done", "一一一一一"),
                turn(2L, "assistant", "done", "二二二二二"),
                turn(3L, "assistant", "done", "三三三三三"));

        List<ConversationTurnView> byTurns = GroupChatContext.window(turns, 2, 8000);
        assertEquals(List.of(2L, 3L), byTurns.stream().map(ConversationTurnView::id).toList());

        List<ConversationTurnView> byChars = GroupChatContext.window(turns, 60, 60);
        assertEquals(List.of(2L, 3L), byChars.stream().map(ConversationTurnView::id).toList());
        assertEquals(1, GroupChatContext.window(turns, 60, 1).size(), "always keeps the newest turn");
    }

    @Test
    void historyStripsPrivateThoughtsButKeepsSpeechAndAction() {
        String raw = "（搓了搓手）【其实不想去】明天再说吧。\n[hidden plan]（起身）好，我走了。";

        String visible = GroupChatContext.stripThoughts(raw);

        assertFalse(visible.contains("其实不想去"));
        assertFalse(visible.contains("hidden plan"));
        assertTrue(visible.contains("明天再说吧。"));
        assertTrue(visible.contains("(起身)"));
        assertEquals(List.of("其实不想去", "hidden plan"), GroupChatContext.internalThoughts(raw));
    }

    @Test
    void budgetCapsGoalAndTotalMemoryButPreservesGoalFirst() {
        String goal = "【Current goal】\n" + "目标细节。".repeat(500);
        String memory = "【Long-term memory】\n" + "旧事记载。".repeat(600);

        String budgeted = GroupChatContext.budgetContext(goal + "\n" + memory, 800, 1500);

        assertTrue(budgeted.startsWith("【Current goal】"));
        assertTrue(budgeted.length() <= 1500);
        assertTrue(budgeted.contains("【Long-term memory】"));
    }

    @Test
    void watermarkChangesWhenHistoryContentChanges() {
        List<ConversationTurnView> a = List.of(turn(1L, "assistant", "done", "旧话"));
        List<ConversationTurnView> b = List.of(turn(1L, "assistant", "done", "新话"));
        assertFalse(GroupChatContext.historyWatermark(a).equals(GroupChatContext.historyWatermark(b)));
    }

    @Test
    void ownThoughtGuardSpansAnEpisodeClosingNarration() {
        String repeated = "药铺该有今天要送的药材单子，别白跑一趟";
        ConversationTurnView beforeClose = turnWithCharacter(77L, 9L, "assistant", "done",
                "（整了整药箱）【" + repeated + "】我这就去问问。");
        ConversationTurnView closing = new ConversationTurnView(113L, 4L, null, "system", "event",
                "（众人各自忙开，收束了这一场。）", null, "done", null);
        ConversationTurnView afterClose = turnWithCharacter(128L, 9L, "assistant", "done",
                "（望着门外）【这一趟不能再白跑了】慢着。");
        ConversationTurnView otherSpeaker = turnWithCharacter(129L, 10L, "assistant", "done",
                "（低头）【" + repeated + "】。");
        ConversationTurnView failed = turnWithCharacter(130L, 9L, "assistant", "failed",
                "【" + repeated + "】");

        List<String> earlier = GroupChatContext.ownThoughtsInConversation(
                List.of(beforeClose, closing), 9L);

        assertEquals(List.of(repeated), earlier);
        assertTrue(com.holzyn.actor.shared.util.SpeechHabit.repeatsEarlier(repeated, earlier));
        assertEquals(List.of(repeated, "这一趟不能再白跑了"), GroupChatContext.ownThoughtsInConversation(
                List.of(beforeClose, closing, afterClose, otherSpeaker, failed), 9L));
        assertEquals(List.of(), GroupChatContext.ownThoughtsInConversation(List.of(beforeClose), 11L));
    }

    private static ConversationTurnView turnWithCharacter(long id, long characterId, String role,
                                                           String status, String content) {
        return new ConversationTurnView(id, 4L, characterId, role, "text", content, null, status, null);
    }

    private static ConversationTurnView turn(long id, String role, String status, String content) {
        return new ConversationTurnView(id, 9L, 3L, role, "text", content, null, status, null);
    }
}
