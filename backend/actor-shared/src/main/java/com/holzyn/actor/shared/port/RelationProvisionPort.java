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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.RelationGenerationSummary;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 关系拓扑供给契约（入边批次；P05 的写面扩展）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code CharacterRelationService}：AI 识别关系 → 去重入库）。
 * <b>谁消费</b>：project 的世界初始化第 ④ 步。</p>
 *
 * <p><b>为什么只有一个方法、且没有「草稿」类型</b>：世界初始化对关系草稿<b>零消费</b>——
 * 它拿到草稿只做一件事：原样交回入库。关系草稿（{@code RelationDraftVO}）还会被角色页的
 * 「预览 → 确认 → 入库」两步式界面消费，那套 UI 直接调控制器，不经本端口。
 * 因此这里把「生成 + 入库」合成一次调用：不是为了少写代码，而是因为中间那个列表
 * 在跨模块契约里没有任何读者，暴露它只会让下一个人以为「调用方要挑几条再入库」。</p>
 *
 * <p><b>为什么与 {@link CharacterRelationPort} 分开</b>：那个是效果层的<b>增量</b>写
 * （{@code relation.delta}，一次一对），本端口是<b>批量拟定</b>（AI 识别整个项目，可能一次几百条）。
 * 合成一个端口后，「一次改一点好感和一次重建全项目关系」会共用一个注入点——
 * 谁都能在自己那一行顺手重建关系表，这是最不该被顺手做的事。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 146 次；project 世界初始化第 ④ 步入边收口")
public interface RelationProvisionPort {

    /**
     * AI 识别项目内角色关系并入库。
     *
     * <p>{@code rebuild=true} 先清空项目关系再写入（用户点「全量重建」）；
     * {@code false} 只追加（新建世界的幂等步骤，重复的端点会被去重）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param rebuild true=重建（清空后写入）；false=补充（追加）
     *
     * @return 识别与入库条数
     */
    RelationGenerationSummary generateProjectRelations(long projectId, boolean rebuild);
}
