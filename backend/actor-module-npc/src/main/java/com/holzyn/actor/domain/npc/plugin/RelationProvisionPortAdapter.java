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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.character.dto.RelationBatchDTO;
import com.holzyn.actor.domain.character.dto.RelationGenerateDTO;
import com.holzyn.actor.domain.character.service.CharacterRelationService;
import com.holzyn.actor.domain.character.vo.RelationDraftVO;
import com.holzyn.actor.shared.dto.RelationGenerationSummary;
import com.holzyn.actor.shared.port.RelationProvisionPort;

import java.util.List;
import java.util.Map;

/**
 * {@link RelationProvisionPort} 的过渡实现（入边批次）。
 *
 * <p><b>为什么把两个既有方法串在适配器里</b>：{@code generate}（AI 识别草稿）与
 * {@code batchSave}（去重入库）在提供方是两步、供角色页的「预览 → 确认」使用；
 * 世界初始化对中间那份草稿零消费，只想要「识别几条、入库几条」。串在这里而不是串在
 * {@code WorldInitService} 里，是为了让 project 侧看不到 {@code RelationDraftVO}——
 * 那个类型一旦跨模块，下一步就会有人「顺手挑几条再入库」。</p>
 *
 * <p><b>为什么空草稿直接返回 (0,0) 而不继续 batchSave</b>：与既有实现同口径——
 * 「AI 没识别到任何关系」时清空模式也不该清表（rebuild 的清空发生在 batchSave 内部，
 * 传空列表会真的把关系清光）。这条短路是安全语义，不是优化。</p>
 */
public class RelationProvisionPortAdapter implements RelationProvisionPort {

    /** 重建模式（{@code RelationGenerateDTO/RelationBatchDTO.mode}）。 */
    private static final String MODE_REBUILD = "rebuild";

    /** 补充模式（只追加）。 */
    private static final String MODE_SUPPLEMENT = "supplement";

    /** 项目级关系范围。 */
    private static final String SCOPE_PROJECT = "project";

    private final CharacterRelationService relationService;

    /**
     * 构造。
     *
     * @param relationService 角色关系服务
     */
    public RelationProvisionPortAdapter(CharacterRelationService relationService) {
        this.relationService = relationService;
    }

    @Override
    public RelationGenerationSummary generateProjectRelations(long projectId, boolean rebuild) {
        String mode = rebuild ? MODE_REBUILD : MODE_SUPPLEMENT;
        List<RelationDraftVO> drafts = relationService.generate(projectId,
                new RelationGenerateDTO(SCOPE_PROJECT, null, null, mode));
        if (drafts == null || drafts.isEmpty()) {
            return new RelationGenerationSummary(0, 0);
        }
        Map<String, Object> saved = relationService.batchSave(projectId,
                new RelationBatchDTO(mode, null, null, drafts));
        int added = 0;
        if (saved != null) {
            Object v = saved.get("added");
            if (v instanceof Number n) {
                added = n.intValue();
            }
        }
        return new RelationGenerationSummary(drafts.size(), added);
    }
}
