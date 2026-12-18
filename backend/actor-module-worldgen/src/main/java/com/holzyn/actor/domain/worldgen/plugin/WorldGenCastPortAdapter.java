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

package com.holzyn.actor.domain.worldgen.plugin;

import com.holzyn.actor.domain.worldgen.dto.CreateWorldGenTaskRequest;
import com.holzyn.actor.domain.worldgen.service.WorldGenTaskService;
import com.holzyn.actor.domain.worldgen.service.WorldGenWorkflowSeeder;
import com.holzyn.actor.domain.worldgen.vo.WorldGenNodeVO;
import com.holzyn.actor.domain.worldgen.vo.WorldGenTaskVO;
import com.holzyn.actor.shared.dto.worldgen.CastProgress;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.worldgen.WorldGenCastPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 角色阵容生成端口的实现（SPI 出口， 随 worldgen 构件收口）。
 *
 * <p><b>为什么实现放在 {@code plugin/} 而不是直接让 {@code WorldGenTaskService} 实现接口</b>：
 * 服务本身的方法签名是「http 请求对象进、VO 出」（{@code CreateWorldGenTaskRequest} 带
 * {@code @NotNull} 校验注解、{@code WorldGenTaskVO} 是给前端看的完整视图）。让服务去实现 SPI，
 * 等于把 web 层的形状焊进契约；适配器只做两件事——把 4 个参数压成请求、把 VO 掐成进度快照。</p>
 *
 * <p><b>为什么 {@code projectId} 是 {@code long} 而请求里是 {@code Long}</b>：契约用基本类型表达
 * 「必填」，请求对象为了 Bean Validation 的 {@code @NotNull} 才用包装类型。装箱发生在边界这一行。</p>
 *
 * <p><b>为什么这里吞掉 404 而不吞其他异常</b>：{@code progressOf} 的消费方是轮询循环——
 * 任务行还没提交（或已被清理）时返回 {@code null} 让它继续等，是既定语义；其余异常
 * （库不可读等）必须抛出去，否则轮询会假装一切正常直到超时。</p>
 */
@Component
@RequiredArgsConstructor
public class WorldGenCastPortAdapter implements WorldGenCastPort {

    /** 阵容工作流的「核心角色数量」变量键（与 worldgen_character_v1.json 的 variables 同源） */
    private static final String CAST_COUNT_INPUT = "castCount";

    /** 角色阵容工作流服务 */
    private final WorldGenTaskService taskService;

    @Override
    public Long startCharacterCast(long projectId, boolean worldviewOnly, int castCount) {
        return taskService.createTask(new CreateWorldGenTaskRequest(
                projectId,
                WorldGenWorkflowSeeder.CODE_CHARACTER_V1,
                castCount > 0 ? Map.of(CAST_COUNT_INPUT, String.valueOf(castCount)) : Map.of(),
                worldviewOnly ? CreateWorldGenTaskRequest.MODE_WORLDVIEW_ONLY
                        : CreateWorldGenTaskRequest.MODE_FULL));
    }

    @Override
    public CastProgress progressOf(long taskId) {
        WorldGenTaskVO task;
        try {
            task = taskService.getTask(taskId);
        } catch (BizException e) {
            if (e.getCode() == 404) {
                return null;
            }
            throw e;
        }
        if (task == null) {
            return null;
        }
        List<WorldGenNodeVO> nodes = task.getNodes();
        int succeeded = 0;
        String lastLabel = null;
        if (nodes != null) {
            for (WorldGenNodeVO node : nodes) {
                if ("succeeded".equals(node.getStatus())) {
                    succeeded++;
                    lastLabel = node.getLabel();
                }
            }
        }
        return new CastProgress(task.getStatus(), succeeded, nodes == null ? 0 : nodes.size(), lastLabel);
    }
}
