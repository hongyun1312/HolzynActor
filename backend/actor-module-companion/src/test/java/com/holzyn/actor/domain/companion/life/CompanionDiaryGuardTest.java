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

import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 日记的人称闸门：她说的是自己的一天，不是他的一天。
 *
 * <p>实测 7 篇日记全部以「我」写成了他的经历（「今天加班到九点，领导还在群里@我」），
 * 而那一整天他明明说了好几句。这类错在词法上没有破绽，但有一个稳定特征：通篇一个「他」都没有。
 * 用例守的就是这条特征——当天他说得够多、她却一次都没提到他，就退回规则化摘要。</p>
 */
class CompanionDiaryGuardTest {

    private static final CompanionProfile PROFILE = profile("鲸鲸", "主人");

    @Test
    @DisplayName("写成他的一天（通篇无「他」）判为不合格")
    void rejectsHisDay() {
        assertFalse(CompanionDiaryService.personOk("今天加班到九点，领导还在群里@我。回家只想躺着。",
                PROFILE, hisMessages(4)));
    }

    @Test
    @DisplayName("提到他的日记判为合格")
    void acceptsHerDay() {
        assertTrue(CompanionDiaryService.personOk("他说今天加班到九点，我听着有点心疼，又帮不上什么。",
                PROFILE, hisMessages(4)));
        assertTrue(CompanionDiaryService.personOk("主人今天很晚才回来，我等到快睡着。",
                PROFILE, hisMessages(4)));
    }

    @Test
    @DisplayName("没有「我」的日记判为不合格")
    void rejectsWithoutFirstPerson() {
        assertFalse(CompanionDiaryService.personOk("他说今天很累。然后就睡了。", PROFILE, hisMessages(4)));
    }

    @Test
    @DisplayName("他当天没说几句时不套这条规则（一个人待着的一天也成立）")
    void skipsWhenHeBarelySpoke() {
        assertTrue(CompanionDiaryService.personOk("我今天在家待着，翻了会儿书，没什么事。",
                PROFILE, hisMessages(1)));
    }

    private static CompanionProfile profile(String name, String callSign) {
        CompanionProfile profile = new CompanionProfile();
        profile.setId(1L);
        profile.setName(name);
        profile.setCallSign(callSign);
        profile.setTimezone("Asia/Shanghai");
        return profile;
    }

    private static List<CompanionMessage> hisMessages(int count) {
        List<CompanionMessage> messages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            CompanionMessage message = new CompanionMessage();
            message.setRole(CompanionMessage.ROLE_USER);
            message.setContent("第 " + (i + 1) + " 句");
            messages.add(message);
        }
        return messages;
    }
}
