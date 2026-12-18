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

package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.shared.dto.growth.PersonaBootstrapView;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 居民语言指纹兜底（{@link OrdinaryNpcService#ensureVoiceQuietly}）单元测试。
 *
 * <p>职责：验证兜底只补 voice 一维、按项目+角色定位、且任何异常都不外抛——
 * 居民建档发生在批量入库与人工新增两条路径上，任一处抛异常都会让「居民落库成功但建档失败」
 * 变成「整批失败」。</p>
 */
class OrdinaryNpcVoiceBackfillTest {

    /** 兜底只补 voice 一维（不要顺带重跑整份 11 维档案）。 */
    @Test
    void ensureVoiceRequestsOnlyVoiceDim() {
        PersonaPort port = mock(PersonaPort.class);
        when(port.completeDims(anyLong(), anyLong(), anyList()))
                .thenReturn(new PersonaBootstrapView(true, 2));

        OrdinaryNpcService.ensureVoiceQuietly(port, 100L, 33L, "沈大有", "手动新增");

        verify(port).completeDims(100L, 33L, List.of("voice"));
    }

    /** 项目 ID 为空时按 0 传（端口签名是原始 long，不能塞 null）。 */
    @Test
    void ensureVoiceToleratesNullProject() {
        PersonaPort port = mock(PersonaPort.class);
        when(port.completeDims(anyLong(), anyLong(), anyList()))
                .thenReturn(new PersonaBootstrapView(true, 1));

        OrdinaryNpcService.ensureVoiceQuietly(port, null, 33L, "沈大有", "生成入库");

        verify(port).completeDims(0L, 33L, List.of("voice"));
    }

    /** 端口未装配 / 角色 ID 为空：直接跳过，不去打扰端口。 */
    @Test
    void ensureVoiceSkipsWhenPortOrIdMissing() {
        PersonaPort port = mock(PersonaPort.class);

        OrdinaryNpcService.ensureVoiceQuietly(null, 100L, 33L, "沈大有", "测试");
        OrdinaryNpcService.ensureVoiceQuietly(port, 100L, null, "沈大有", "测试");

        verify(port, never()).completeDims(anyLong(), anyLong(), anyList());
    }

    /** 补建失败（端口抛异常）不外抛：建档兜底绝不允许阻断居民入库。 */
    @Test
    void ensureVoiceSwallowsFailures() {
        PersonaPort port = mock(PersonaPort.class);
        when(port.completeDims(anyLong(), anyLong(), anyList()))
                .thenThrow(new IllegalStateException("上游超时"));

        OrdinaryNpcService.ensureVoiceQuietly(port, 100L, 33L, "沈大有", "生成入库");

        verify(port).completeDims(100L, 33L, List.of("voice"));
    }

    /** 端口返回未产出（例如装配裁剪）：只告警，不重试、不抛。 */
    @Test
    void ensureVoiceToleratesSkippedResult() {
        PersonaPort port = mock(PersonaPort.class);
        when(port.completeDims(anyLong(), anyLong(), anyList()))
                .thenReturn(PersonaBootstrapView.skipped());

        OrdinaryNpcService.ensureVoiceQuietly(port, 100L, 33L, "沈大有", "生成入库");

        verify(port, Mockito.times(1)).completeDims(100L, 33L, List.of("voice"));
    }
}
