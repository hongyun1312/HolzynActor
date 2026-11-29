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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.FamilyGenesisService;
import com.holzyn.actor.shared.dto.FamilyGenesisView;
import com.holzyn.actor.shared.dto.LineageEdgeView;
import com.holzyn.actor.shared.port.GrowthLineagePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * 谱系边读面的过渡实现（R7 随 growth 构件收口）。
 *
 * <p><b>为什么异常吞成空列表</b>：调用方（关系拓扑的家族维）已经把「谱系读失败」定义为
 * 「家族维降级为空」——一张人物关系图不该因为谱系表查询失败整页 500。这与 legacy 里
 * {@code try { ... } catch { return Map.of(); }} 同口径。</p>
 */
public class GrowthLineagePortAdapter implements GrowthLineagePort {

    private final ObjectProvider<ActorGrowthLineageRepository> repositoryProvider;

    /** 家族建档服务（可空：裁剪装配下建档退化为空结果） */
    private final ObjectProvider<FamilyGenesisService> familyGenesisProvider;

    /**
     * 构造器。
     *
     * @param repositoryProvider 谱系仓储（可能不存在）
     *
     * @param familyGenesisProvider 家族建档服务（可能不存在）
     */
    public GrowthLineagePortAdapter(ObjectProvider<ActorGrowthLineageRepository> repositoryProvider,
                                    ObjectProvider<FamilyGenesisService> familyGenesisProvider) {
        this.repositoryProvider = repositoryProvider;
        this.familyGenesisProvider = familyGenesisProvider;
    }

    @Override
    public List<LineageEdgeView> edgesOfProject(long projectId) {
        ActorGrowthLineageRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null) {
            return List.of();
        }
        List<ActorGrowthLineage> rows;
        try {
            rows = repository.findByProjectIdOrderByIdAsc(projectId);
        } catch (Exception e) {
            return List.of();
        }
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<LineageEdgeView> out = new ArrayList<>(rows.size());
        for (ActorGrowthLineage row : rows) {
            if (row == null) {
                continue;
            }
            out.add(new LineageEdgeView(row.getFromRef(), row.getToRef(), row.getActive()));
        }
        return out;
    }

    @Override
    public FamilyGenesisView ensureFamily(Long userId, long projectId, Long gameSecond) {
        FamilyGenesisService service = familyGenesisProvider.getIfAvailable();
        if (service == null) {
            return FamilyGenesisView.EMPTY;
        }
        try {
            FamilyGenesisService.Result r = service.ensure(userId, projectId, gameSecond);
            if (r == null) {
                return FamilyGenesisView.EMPTY;
            }
            return new FamilyGenesisView(r.profilesFixed(), r.families(), r.marriages(),
                    r.parentEdges(), r.genomes());
        } catch (Exception e) {
            // 初始化流程把「建档失败」定义为「该步骤降级继续」，不是整轮失败
            return FamilyGenesisView.EMPTY;
        }
    }
}
