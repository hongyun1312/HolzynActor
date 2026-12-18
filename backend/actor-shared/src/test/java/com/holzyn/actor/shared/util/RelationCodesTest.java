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

import com.holzyn.actor.shared.i18n.RequestLanguage;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract of the shared relationship vocabulary.
 *
 * <p>The cases are the ones that decide whether a model output survives normalisation: casing,
 * blanks, unknown codes, and the fallback type that ends up in a display column.</p>
 */
class RelationCodesTest {

    @Test
    @DisplayName("归一化：大小写与空白可容忍，未知值返回 null 而不是猜一个")
    void normalizeToleratesCaseAndBlank() {
        assertEquals(RelationCodes.SIBLING, RelationCodes.normalize(" sibling "));
        assertEquals(RelationCodes.KIN_COLLATERAL, RelationCodes.normalize("kin_collateral"));
        assertNull(RelationCodes.normalize("兄弟"), "未知词不得被猜成某个码");
        assertNull(RelationCodes.normalize(""));
        assertNull(RelationCodes.normalize(null));
        assertFalse(RelationCodes.isKnown("GRANDUNCLE"));
        assertTrue(RelationCodes.isKnown("mentor"));
    }

    @Test
    @DisplayName("目录：九个码，顺序固定，没有重复")
    void catalogIsTheDesignSet() {
        assertEquals(9, RelationCodes.ALL.size());
        assertEquals(9, RelationCodes.ALL.stream().distinct().count());
        assertEquals(RelationCodes.PARENT, RelationCodes.ALL.get(0));
        assertEquals(RelationCodes.KIN_COLLATERAL, RelationCodes.ALL.get(RelationCodes.ALL.size() - 1));
    }

    @Test
    @DisplayName("对称与血缘：五个双向码、四个血缘码，方向码不算对称")
    void symmetricAndBloodFlags() {
        for (String code : new String[]{RelationCodes.SIBLING, RelationCodes.SPOUSE, RelationCodes.FRIEND,
                RelationCodes.RIVAL, RelationCodes.KIN_COLLATERAL}) {
            assertTrue(RelationCodes.isSymmetric(code), code + " 应双向落边");
        }
        for (String code : new String[]{RelationCodes.PARENT, RelationCodes.CHILD}) {
            assertFalse(RelationCodes.isSymmetric(code), code + " 是方向码，不应反向再写一条");
        }
        assertTrue(RelationCodes.isBloodKin(RelationCodes.PARENT));
        assertTrue(RelationCodes.isBloodKin(RelationCodes.CHILD));
        assertTrue(RelationCodes.isBloodKin(RelationCodes.SIBLING));
        assertTrue(RelationCodes.isBloodKin(RelationCodes.KIN_COLLATERAL));
        assertFalse(RelationCodes.isBloodKin(RelationCodes.SPOUSE), "婚姻不是血缘");
        assertFalse(RelationCodes.isBloodKin(RelationCodes.MENTOR));
    }

    @Test
    @DisplayName("落库类型：给了世界语言文案就用文案，没给回退到该语言的关系称呼而不是裸码")
    void edgeTypePrefersWorldLanguageLabel() {
        assertEquals("母亲", RelationCodes.edgeType(RelationCodes.PARENT, "母亲"));
        assertEquals("父母", RelationCodes.edgeType(RelationCodes.PARENT, "  "));
        assertEquals("子女", RelationCodes.edgeType(RelationCodes.CHILD, null),
                "没给称呼时回退到本语言的称呼，裸码不许进展示列");
        assertEquals("兄妹", RelationCodes.edgeType(RelationCodes.SIBLING, null));
        assertEquals("配偶", RelationCodes.edgeType(RelationCodes.SPOUSE, null));
        assertEquals("朋友", RelationCodes.edgeType(RelationCodes.FRIEND, null));
        assertNull(RelationCodes.edgeType("cousin", "表亲"), "未知码不落边");
    }

    @Test
    @DisplayName("关系称呼随语言：英文世界拿到英文词，且与中文词不混用")
    void labelsFollowTheLanguage() {
        assertEquals("parent", RelationLabels.label(RelationCodes.PARENT, ContentLanguage.EN_US));
        assertEquals("父母", RelationLabels.label(RelationCodes.PARENT, ContentLanguage.ZH_CN));
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(ContentLanguage.EN_US)) {
            assertEquals("friend", RelationLabels.label(RelationCodes.FRIEND),
                    "无参形式读当前作用域语言");
        }
        assertEquals("朋友", RelationLabels.label(RelationCodes.FRIEND), "默认中文");
    }

    @Test
    @DisplayName("每人上限：父母/子女/兄妹/弟子/挚友/旁系 2，配偶/师父/对手 1，未知码 0")
    void perPersonCapsFollowTheCatalog() {
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.PARENT));
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.CHILD));
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.SIBLING));
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.DISCIPLE));
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.FRIEND));
        assertEquals(2, RelationCodes.maxPerPerson(RelationCodes.KIN_COLLATERAL));
        assertEquals(1, RelationCodes.maxPerPerson(RelationCodes.SPOUSE));
        assertEquals(1, RelationCodes.maxPerPerson(RelationCodes.MENTOR));
        assertEquals(1, RelationCodes.maxPerPerson(RelationCodes.RIVAL));
        assertEquals(0, RelationCodes.maxPerPerson("granduncle"), "未知码不能当 1 个席位放行");
        assertEquals(0, RelationCodes.maxPerPerson(null));
    }

    @Test
    @DisplayName("核心角色之间禁列：父母/子女/配偶不得出现在阵容内部")
    void castNeverHoldsParentChildOrSpouse() {
        assertTrue(RelationCodes.isForbiddenAmongCast(RelationCodes.PARENT));
        assertTrue(RelationCodes.isForbiddenAmongCast(RelationCodes.CHILD));
        assertTrue(RelationCodes.isForbiddenAmongCast(RelationCodes.SPOUSE));
        assertTrue(RelationCodes.isForbiddenAmongCast("parent"), "大小写不敏感");
        assertFalse(RelationCodes.isForbiddenAmongCast(RelationCodes.SIBLING));
        assertFalse(RelationCodes.isForbiddenAmongCast(RelationCodes.KIN_COLLATERAL));
        assertFalse(RelationCodes.isForbiddenAmongCast(RelationCodes.MENTOR));
        assertFalse(RelationCodes.isForbiddenAmongCast(null));
    }

    @Test
    @DisplayName("边方向：子女/弟子由锚点出发，父母/师父由对方出发，对称关系不看方向")
    void edgeDirectionFollowsTheSeniorEnd() {
        assertTrue(RelationCodes.anchorIsSource(RelationCodes.CHILD));
        assertTrue(RelationCodes.anchorIsSource(RelationCodes.DISCIPLE));
        assertTrue(RelationCodes.anchorIsSource("child"), "大小写不敏感");
        assertFalse(RelationCodes.anchorIsSource(RelationCodes.PARENT));
        assertFalse(RelationCodes.anchorIsSource(RelationCodes.MENTOR));
        assertFalse(RelationCodes.anchorIsSource(RelationCodes.SIBLING), "对称关系双向各写一行");
        assertFalse(RelationCodes.anchorIsSource(null));
    }

    @Test
    @DisplayName("对端：父母与子女、师父与弟子互为对端，对称关系回到自己，未知码返回 null")
    void inverseIsTheOtherEndOfTheSameFact() {
        assertEquals(RelationCodes.CHILD, RelationCodes.inverse(RelationCodes.PARENT));
        assertEquals(RelationCodes.PARENT, RelationCodes.inverse(RelationCodes.CHILD));
        assertEquals(RelationCodes.DISCIPLE, RelationCodes.inverse(RelationCodes.MENTOR));
        assertEquals(RelationCodes.MENTOR, RelationCodes.inverse(RelationCodes.DISCIPLE));
        assertEquals(RelationCodes.SIBLING, RelationCodes.inverse(RelationCodes.SIBLING));
        assertEquals(RelationCodes.FRIEND, RelationCodes.inverse("friend"), "大小写不敏感");
        assertNull(RelationCodes.inverse("granduncle"));
        assertNull(RelationCodes.inverse(null));
    }
}
