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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.StimulusLogService;
import com.holzyn.actor.shared.dto.StimulusLogView;
import com.holzyn.actor.shared.port.StimulusLogPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link StimulusLogPort}（P141）的过渡实现：把进程内环形缓冲的条目投影成只读记录。
 *
 * <p><b>为什么在适配器里做投影而不是把 {@code Entry} 交出去</b>：{@code Entry} 是
 * {@code @Data} 可变类（Lombok 生成 setter），交出去等于把诊断缓冲变成可写共享状态；
 * 投影成 record 之后调用方只能读。</p>
 */
@Component
@RequiredArgsConstructor
public class StimulusLogAdapter implements StimulusLogPort {

    private final StimulusLogService stimulusLogService;

    @Override
    public List<StimulusLogView> recent(long projectId, int limit) {
        List<StimulusLogService.Entry> rows = stimulusLogService.recent(projectId, limit);
        List<StimulusLogView> out = new ArrayList<>(rows == null ? 0 : rows.size());
        if (rows == null) {
            return out;
        }
        for (StimulusLogService.Entry e : rows) {
            out.add(new StimulusLogView(e.getId(), e.getGameSecond(), e.getRealTime(), e.getType(),
                    e.getNpcRef(), e.getStimulusText(), e.getResult(), e.getDetail()));
        }
        return out;
    }
}
