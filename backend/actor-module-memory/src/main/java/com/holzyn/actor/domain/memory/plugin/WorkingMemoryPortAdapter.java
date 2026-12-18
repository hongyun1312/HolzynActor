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

package com.holzyn.actor.domain.memory.plugin;

import com.holzyn.actor.domain.memory.service.MemoryWorkingService;
import com.holzyn.actor.shared.port.memory.WorkingMemoryPort;

/**
 * {@link WorkingMemoryPort} 的过渡实现（P118， 新增； 随 memory 构件收口）。
 *
 * <p><b>为什么只转一个方法</b>：growth 的两处调用（注意力打分采纳、意外判定采纳）
 * 用的是「写一条感知」这一个动作。工作记忆服务的其余能力（draft/task/context 三类条目、
 * 会话巩固、过期清扫、维护任务）都只服务 memory 自己的管线，转出来只会扩大公共面。</p>
 *
 * <p><b>为什么允许服务缺省</b>：裁剪装配（单测、插件演练）下工作记忆服务可能不存在。
 * 此时返回 {@code false}（=没写成）而不是抛异常——调用方本就把它当「锦上添花」，
 * 抛异常会让一次判定因为记忆层缺失而整条失败。</p>
 *
 * <p><b>事务语义</b>：不在适配器开事务（§5.4 T2）；真正写库的事务边界由服务自身决定。</p>
 */
public class WorkingMemoryPortAdapter implements WorkingMemoryPort {

    /** 工作记忆服务（可空：裁剪装配下写入退化为 no-op） */
    private final MemoryWorkingService workingService;

    /**
     * 构造。
     *
     * @param workingService 工作记忆服务（可空）
     */
    public WorkingMemoryPortAdapter(MemoryWorkingService workingService) {
        this.workingService = workingService;
    }

    @Override
    public boolean writePerception(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (workingService == null || projectId == null || characterRef == null || content == null) {
            return false;
        }
        return workingService.writePerception(projectId, characterRef, content, importanceHint);
    }

    /**
     * 写一条任务槽条目：委托工作记忆服务的 {@code writeTask}。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文
     *
     * @param importanceHint 重要度提示
     *
     * @return true=真的写入了
     */
    @Override
    public boolean writeTask(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (workingService == null || projectId == null || characterRef == null || content == null) {
            return false;
        }
        return workingService.writeTask(projectId, characterRef, content, importanceHint);
    }

    /**
     * 写一条情境上下文条目：委托工作记忆服务的 {@code writeContext}。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param content 正文
     *
     * @param importanceHint 重要度提示
     *
     * @return true=真的写入了
     */
    @Override
    public boolean writeContext(Long projectId, String characterRef, String content, Integer importanceHint) {
        if (workingService == null || projectId == null || characterRef == null || content == null) {
            return false;
        }
        return workingService.writeContext(projectId, characterRef, content, importanceHint);
    }

    /**
     * 取情境热缓冲注入段：委托工作记忆服务的 {@code injectWorkingSegment}。
     *
     * <p>服务缺省或入参不全时返回空串而不是 {@code null}——调用方把它拼进 prompt，
     * {@code null} 会让拼接点抛 NPE。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 注入段文本（空串=无内容）
     */
    @Override
    public String injectWorkingSegment(Long projectId, String characterRef) {
        if (workingService == null || projectId == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        String segment = workingService.injectWorkingSegment(projectId, characterRef);
        return segment == null ? "" : segment;
    }
}
