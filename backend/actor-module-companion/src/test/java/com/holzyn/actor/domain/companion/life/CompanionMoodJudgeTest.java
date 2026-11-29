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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.ai.CompanionAiClient;
import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 心情判定的输入侧：判定必须看得到"最近几轮"，而不是只有最后一问一答。
 *
 * <p>只给一轮的后果不是报错，而是心情曲线退化成对单句关键词的反应：一句"嗯"在热聊里是放松、
 * 在冷了三轮之后是情绪，模型看不到前几轮就只能按字面猜。</p>
 */
class CompanionMoodJudgeTest {

    private static final long COMPANION_ID = 9L;
    private static final long NOW = 1_700_000_000_000L;
    private static final LocalDateTime NOW_LOCAL = LocalDateTime.of(2026, 11, 23, 15, 58);

    private CompanionLifeService life;
    private CompanionAiClient ai;
    private CompanionBondService bond;
    private CompanionMoodJudge judge;

    @BeforeEach
    void setUp() {
        life = mock(CompanionLifeService.class);
        ai = mock(CompanionAiClient.class);
        bond = mock(CompanionBondService.class);
        when(ai.available()).thenReturn(true);
        when(life.status(anyLong(), anyLong())).thenReturn(new CompanionStatusView(COMPANION_ID,
                CompanionPhase.AWAKE, false, 70, "挺开心", "🙂", List.of(), "", NOW, 0.7, 0.1, 0, false, NOW));
        judge = new CompanionMoodJudge(life, ai, bond);
    }

    @Test
    @DisplayName("判定带上最近几轮：前几轮的内容与时间戳都在提示词里")
    void promptCarriesRecentTurns() {
        when(ai.complete(any(), anyString(), anyString(), anyString()))
                .thenReturn("{\"delta\":6,\"dims\":{\"happy\":10},\"reason\":\"他夸我了\",\"confidence\":80}");

        judge.judge(profile(), NOW, history(), "你真好", "嘿嘿，那当然啦", null);

        String prompt = capturedPrompt();
        assertTrue(prompt.contains("最近的对话"), prompt);
        assertTrue(prompt.contains("我姐下个月结婚"), "前面几轮必须带上：" + prompt);
        assertTrue(prompt.contains("15:58"), "带上时间才看得出隔了多久：" + prompt);
        assertTrue(prompt.contains("你真好"), prompt);
        assertTrue(prompt.contains("嘿嘿"), prompt);
    }

    @Test
    @DisplayName("条数封顶：长会话只取最近 12 条，不把判定提示词喂成全文")
    void promptKeepsOnlyTail() {
        when(ai.complete(any(), anyString(), anyString(), anyString()))
                .thenReturn("{\"delta\":2,\"dims\":{},\"reason\":\"闲聊\",\"confidence\":70}");
        List<CompanionMessage> many = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            many.add(message(i, i % 2 == 0 ? CompanionMessage.ROLE_USER : CompanionMessage.ROLE_COMPANION, "第" + i + "句"));
        }

        judge.judge(profile(), NOW, many, "第29句", "第29句", null);

        String prompt = capturedPrompt();
        assertTrue(prompt.contains("第29句"), prompt);
        assertTrue(prompt.contains("第18句"), "最近 12 条从第 18 句起：" + prompt);
        assertFalse(prompt.contains("第17句"), "更早的不该进判定：" + prompt);
        assertFalse(prompt.contains("第0句"), prompt);
    }

    @Test
    @DisplayName("历史读不到时退回只给这一轮：一次读库失败不该让心情完全不更新")
    void fallsBackToSingleTurn() {
        when(ai.complete(any(), anyString(), anyString(), anyString()))
                .thenReturn("{\"delta\":3,\"dims\":{},\"reason\":\"他回来了\",\"confidence\":60}");

        judge.judge(profile(), NOW, null, "我刚到家", "回来啦", null);

        String prompt = capturedPrompt();
        assertTrue(prompt.contains("刚才的对话"), prompt);
        assertTrue(prompt.contains("我刚到家"), prompt);
        assertTrue(prompt.contains("回来啦"), prompt);
    }

    @Test
    @DisplayName("模型给的数值超范围时夹取，不把心情打穿")
    void clampsModelValues() {
        when(ai.complete(any(), anyString(), anyString(), anyString()))
                .thenReturn("{\"delta\":99,\"dims\":{\"angry\":90},\"reason\":\"火大\",\"confidence\":90}");

        CompanionMoodRules.Verdict verdict = judge.judge(profile(), NOW, history(), "你真好", "嘿嘿", null);

        assertEquals(CompanionMoodJudge.MODEL_DELTA_LIMIT, verdict.delta());
        assertEquals(CompanionMoodJudge.DIM_GAIN_LIMIT, verdict.dims().get("angry"));
        verify(life).applyMood(anyLong(), anyLong(), anyInt(), any(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("模型说没变化也施加一次（心情会回归，采样点要留）：返回值仍是「无变化」")
    void unchangedStillAppliesForSampling() {
        when(ai.complete(any(), anyString(), anyString(), anyString()))
                .thenReturn("{\"delta\":0,\"dims\":{},\"reason\":\"\",\"confidence\":80}");

        CompanionMoodRules.Verdict verdict = judge.judge(profile(), NOW, history(), "在吗", "在呀", null);

        assertFalse(verdict.changed());
        verify(life).applyMood(anyLong(), anyLong(), eq(0), any(), anyString(), anyString(), any());
    }

    private String capturedPrompt() {
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai).complete(any(), anyString(), anyString(), prompt.capture());
        return prompt.getValue();
    }

    private static CompanionProfile profile() {
        CompanionProfile profile = new CompanionProfile();
        profile.setId(COMPANION_ID);
        profile.setName("鲸鲸");
        profile.setCallSign("主人");
        profile.setTemplateKey("jingjing");
        profile.setTimezone("Asia/Shanghai");
        return profile;
    }

    /** 六条最近对话：最后两条是本轮的。 */
    private static List<CompanionMessage> history() {
        List<CompanionMessage> list = new ArrayList<>();
        list.add(message(1, CompanionMessage.ROLE_USER, "在吗"));
        list.add(message(2, CompanionMessage.ROLE_COMPANION, "在呀"));
        list.add(message(3, CompanionMessage.ROLE_USER, "我姐下个月结婚，我得准备个礼物"));
        list.add(message(4, CompanionMessage.ROLE_COMPANION, "唔，那得好好挑一个"));
        list.add(message(5, CompanionMessage.ROLE_USER, "你真好"));
        list.add(message(6, CompanionMessage.ROLE_COMPANION, "嘿嘿，那当然啦"));
        return list;
    }

    private static CompanionMessage message(long id, String role, String content) {
        CompanionMessage message = new CompanionMessage();
        message.setId(id);
        message.setCompanionId(COMPANION_ID);
        message.setThreadId(11L);
        message.setRole(role);
        message.setContent(content);
        message.setCreatedAt(NOW_LOCAL);
        return message;
    }
}
