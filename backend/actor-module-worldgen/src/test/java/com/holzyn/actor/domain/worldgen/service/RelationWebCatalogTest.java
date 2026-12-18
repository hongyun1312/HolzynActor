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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract of the relation catalog handed to the prompt.
 *
 * Two things are checked, both about drift: every code in the vocabulary must appear with its cap,
 * and the block must stay free of culture specific words, because the words a player reads are
 * written by the model in the world language.
 */
class RelationWebCatalogTest {

    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");

    @Test
    @DisplayName("目录覆盖全部关系码，并带上每人上限")
    void listsEveryCodeWithItsCap() {
        String block = RelationWebCatalog.promptBlock();
        for (String code : RelationCodes.ALL) {
            assertTrue(block.contains(code), "目录缺少关系码：" + code);
        }
        assertTrue(block.contains("SPOUSE (at most 1)"), block);
        assertTrue(block.contains("PARENT (at most 2)"), block);
        assertTrue(block.contains("KIN_COLLATERAL (at most 2)"), block);
    }

    @Test
    @DisplayName("目录写明模型不得自行填年龄，并给出分散与条数规则")
    void statesTheRulesTheParserEnforces() {
        String block = RelationWebCatalog.promptBlock();
        assertTrue(block.contains("never write an age"), block);
        assertTrue(block.contains("Two to four entries per core character"), block);
        assertTrue(block.contains("SIBLING") && block.contains("KIN_COLLATERAL"), block);
        assertTrue(block.contains("cohabit"), block);
    }

    @Test
    @DisplayName("目录不含中文：称呼与称呼语由模型按世界语言产出")
    void staysFreeOfOneLanguage() {
        assertFalse(CJK.matcher(RelationWebCatalog.promptBlock()).find(),
                "关系目录是代码注入的英文规则，不能混入中文称呼：" + RelationWebCatalog.promptBlock());
    }
}
