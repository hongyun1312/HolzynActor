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

package com.holzyn.actor.domain.character.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 亲属标签校验单测（D38）。
 *
 * <p>主用例直接取自实测数据：42 岁林秀娘被标成 50 岁周先生的「父女关联」。</p>
 */
class KinshipLabelGuardTest {

    @Test
    @DisplayName("实测反例：42 岁 → 50 岁的「父女关联」被降级为同乡，理由带原标签")
    void impossibleParentChildDowngraded() {
        KinshipLabelGuard.Verdict v = KinshipLabelGuard.check("父女关联", "林秀娘", 42, "周先生", 50);
        assertTrue(v.downgraded());
        assertEquals(KinshipLabelGuard.FALLBACK_LABEL, v.label());
        assertNotNull(v.note());
        assertTrue(v.note().contains("父女关联"), "理由里要保留原标签，便于事后核对");
    }

    @Test
    @DisplayName("成立的长辈关系：58 岁 → 19 岁的「父女」原样保留")
    void realParentChildKept() {
        KinshipLabelGuard.Verdict v = KinshipLabelGuard.check("父女", "沈伯年", 58, "周小翠", 19);
        assertFalse(v.downgraded());
        assertEquals("父女", v.label());
    }

    @Test
    @DisplayName("反向行不判方向：周小翠 19 → 周先生 50 的「父女」保留（关系行双向各存一条）")
    void reversedRowKeptBecauseRowsAreBidirectional() {
        KinshipLabelGuard.Verdict v = KinshipLabelGuard.check("父女", "周小翠", 19, "沈伯年", 58);
        assertFalse(v.downgraded(), "反向行只是同一段关系的另一条记录，年龄差成立就不能降级");
    }

    @Test
    @DisplayName("兄弟姐妹：年龄差超 15 岁降级")
    void siblingGapTooLarge() {
        assertFalse(KinshipLabelGuard.check("兄妹", "沈伯年", 58, "周小翠", 52).downgraded(),
                "差 6 岁成立");
        assertTrue(KinshipLabelGuard.check("兄妹", "沈伯年", 58, "周小翠", 34).downgraded(),
                "差 24 岁不成立");
    }

    @Test
    @DisplayName("夫妻：年龄差不设限，但双方必须成年")
    void spouseNeedsAdultsOnly() {
        assertFalse(KinshipLabelGuard.check("夫妻", "陈阿福", 45, "林秀娘", 42).downgraded());
        assertTrue(KinshipLabelGuard.check("夫妻", "陈阿福", 45, "周小翠", 12).downgraded());
    }

    @Test
    @DisplayName("非亲属标签不动；年龄缺失时一律不动（判不了就不判）")
    void nonKinshipAndUnknownAgeUntouched() {
        assertFalse(KinshipLabelGuard.check("邻里", "沈伯年", 58, "周小翠", 19).downgraded());
        assertFalse(KinshipLabelGuard.check("父女", "甲", null, "乙", 50).downgraded());
        assertFalse(KinshipLabelGuard.check("父女", "甲", 42, "乙", null).downgraded());
        assertFalse(KinshipLabelGuard.check("", "甲", 42, "乙", 50).downgraded());
        assertFalse(KinshipLabelGuard.check(null, null, null, null, null).downgraded());
    }
}
