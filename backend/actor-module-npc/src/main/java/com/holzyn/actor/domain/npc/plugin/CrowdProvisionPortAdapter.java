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

import com.holzyn.actor.domain.crowd.dto.OrdinaryNpcDTO;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import com.holzyn.actor.domain.crowd.vo.FieldDictPreviewVO;
import com.holzyn.actor.domain.crowd.vo.FieldDictVO;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcDraftVO;
import com.holzyn.actor.shared.dto.FieldDictSummary;
import com.holzyn.actor.shared.dto.OrdinaryNpcDraft;
import com.holzyn.actor.shared.port.CrowdProgressListener;
import com.holzyn.actor.shared.port.CrowdProvisionPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@link CrowdProvisionPort} 的过渡实现（入边批次）。
 *
 * <p><b>为什么「生成」要自己收集一遍草稿</b>：提供方的 {@code generateStream} 是流式的
 * （草稿只经回调交付、不返回列表）。适配器在这里套一层转发：既把每条草稿翻成契约 record
 * 转给调用方，也顺手攒成列表返回——两者不重复：调用方要的「逐条」用于打日志，
 * 「整批」用于判「一条都没拟出来就别入库」。</p>
 *
 * <p><b>为什么草稿与入库各一次翻译</b>：{@code OrdinaryNpcDraftVO}（渲染面，带清洗后的字段）
 * 与 {@code OrdinaryNpcDTO}（写面，带校验注解）本来就是两个类型，中间夹一层契约 record
 * 是刻意的——契约不该等于任何一侧，否则换一侧的字段名就会连带改另一侧。</p>
 */
public class CrowdProvisionPortAdapter implements CrowdProvisionPort {

    /** 字段字典键：种族（与 {@code OrdinaryNpcService.FIELD_RACE} 同值）。 */
    private static final String FIELD_RACE = OrdinaryNpcService.FIELD_RACE;

    /** 字段字典键：归属（与 {@code OrdinaryNpcService.FIELD_AFFILIATION} 同值）。 */
    private static final String FIELD_AFFILIATION = OrdinaryNpcService.FIELD_AFFILIATION;

    /** 字段字典键：职业（与 {@code OrdinaryNpcService.FIELD_OCCUPATION} 同值）。 */
    private static final String FIELD_OCCUPATION = OrdinaryNpcService.FIELD_OCCUPATION;

    private final OrdinaryNpcService ordinaryNpcService;

    /**
     * 构造。
     *
     * @param ordinaryNpcService 普通居民服务
     */
    public CrowdProvisionPortAdapter(OrdinaryNpcService ordinaryNpcService) {
        this.ordinaryNpcService = ordinaryNpcService;
    }

    @Override
    public boolean hasFieldDict(long projectId) {
        Map<String, List<FieldDictVO>> dict = ordinaryNpcService.fieldDict(projectId);
        if (dict == null) {
            return false;
        }
        return !dict.getOrDefault(FIELD_RACE, List.of()).isEmpty()
                && !dict.getOrDefault(FIELD_AFFILIATION, List.of()).isEmpty();
    }

    @Override
    public FieldDictSummary generateAndSaveFieldDict(long projectId) {
        FieldDictPreviewVO preview = ordinaryNpcService.generateFieldDict(projectId);
        ordinaryNpcService.saveFieldDict(projectId, preview);
        Map<String, List<FieldDictVO>> fields = preview.fields() == null ? Map.of() : preview.fields();
        return new FieldDictSummary(
                sizeOf(fields, FIELD_RACE),
                sizeOf(fields, FIELD_AFFILIATION),
                sizeOf(fields, FIELD_OCCUPATION),
                preview.primaryField(),
                preview.secondaryField());
    }

    @Override
    public List<OrdinaryNpcDraft> generateDrafts(long projectId, int count, CrowdProgressListener listener) {
        List<OrdinaryNpcDraft> collected = new ArrayList<>();
        ordinaryNpcService.generateStream(projectId, count, new OrdinaryNpcService.GenerateProgress() {
            @Override
            public void onStart(int total, int batchSize) {
                if (listener != null) {
                    listener.onStart(total, batchSize);
                }
            }

            @Override
            public void onNpc(OrdinaryNpcDraftVO draft, int index) {
                OrdinaryNpcDraft d = toDraft(draft);
                collected.add(d);
                if (listener != null) {
                    listener.onDraft(d, index);
                }
            }

            @Override
            public void onDone(int total, int generated, int failedBatches) {
                if (listener != null) {
                    listener.onDone(total, generated, failedBatches);
                }
            }
        });
        return collected;
    }

    @Override
    public int saveDrafts(long projectId, List<OrdinaryNpcDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) {
            return 0;
        }
        List<OrdinaryNpcDTO> dtos = new ArrayList<>(drafts.size());
        for (OrdinaryNpcDraft d : drafts) {
            dtos.add(new OrdinaryNpcDTO(d.name(), d.gender(), d.race(), d.subRace(), d.age(),
                    d.affiliation(), d.location(), d.occupation(), d.detail()));
        }
        return ordinaryNpcService.batchSave(projectId, dtos);
    }

    /**
     * 草稿 VO → 契约草稿。
     *
     * @param d 提供方草稿（非空）
     *
     * @return 契约草稿
     */
    private static OrdinaryNpcDraft toDraft(OrdinaryNpcDraftVO d) {
        return new OrdinaryNpcDraft(d.name(), d.gender(), d.race(), d.subRace(), d.age(),
                d.affiliation(), d.location(), d.occupation(), d.detail());
    }

    /**
     * 字典分组条目数（缺失分组按 0）。
     *
     * @param fields 字段字典分组
     *
     * @param key 分组键
     *
     * @return 条目数
     */
    private static int sizeOf(Map<String, List<FieldDictVO>> fields, String key) {
        List<FieldDictVO> list = fields.get(key);
        return list == null ? 0 : list.size();
    }
}
