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

import com.holzyn.actor.shared.dto.agent.ActionResolved;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import com.holzyn.actor.shared.port.agent.ActionResolutionPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link ActionResolutionPort} 的角色侧实现（P4：世界裁决结论 → 角色记忆）。
 *
 * <p><b>为什么要这个适配器</b>：世界裁决出「没成」时，行动本体<b>根本不会执行</b>
 * （{@code AgentActionService#execute} 是唯一写经历记忆的地方），于是角色对这件事完全没有记忆——
 * 第二天他会一模一样地再去做一次。「失败回到角色侧」不能只回到计划表的一列，必须回到
 * 记忆里。</p>
 *
 * <p><b>为什么只沉淀「没成」的结论</b>：见 {@link ActionResolutionPort} 的类注释——成功与
 * 普通部分成功都有本体路径的记忆，再写一条只是重复。这里的判据是
 * {@code fail} 或「{@code partial} 且一条效果都没落」。</p>
 *
 * <p><b>为什么记忆端口走 {@link ObjectProvider}</b>：记忆实现由
 * {@code holzyn.actor.plugins.memory.implementation} 二选一（{@code legacy}/{@code ephemeral}），
 * 写错值时两个实现都不装配且启动即失败（{@code MemoryImplementationGuard}）。适配器自身
 * 必须能在「记忆域缺席」的裁剪上下文里被构造出来，否则世界侧的结论回送会把 agent 插件拖垮。</p>
 *
 * <p><b>为什么不在这儿开事务</b>：T2（port 实现禁止开事务）。记忆写入的事务在
 * {@code MemoryPort} 的实现里；本类只做翻译与降级。</p>
 */
@Slf4j
public class ActionResolutionPortAdapter implements ActionResolutionPort {

    /** 记忆正文的列宽（{@code actor_memory.content} 截断口径与 {@code AgentActionService} 一致）。 */
    private static final int FIELD_MAX = 255;

    /** 「没成」的记忆重要度：失败是值得回想的经历（1–5 取 3）。 */
    private static final int IMPORTANCE = 3;

    /** 记忆来源标记（自由文本；提供方可忽略）。 */
    private static final String SOURCE = "adjudication";

    private final ObjectProvider<MemoryPort> memoryProvider;

    /**
     * 构造。
     *
     * @param memoryProvider 记忆写入端口（可能不存在）
     */
    public ActionResolutionPortAdapter(ObjectProvider<MemoryPort> memoryProvider) {
        this.memoryProvider = memoryProvider;
    }

    @Override
    public void onActionResolved(ActionResolved resolved) {
        if (resolved == null || !worthRemembering(resolved)) {
            return;
        }
        MemoryPort memory = memoryProvider.getIfAvailable();
        if (memory == null) {
            log.debug("[结论回送] 记忆端口未装配，跳过沉淀: plan={}", resolved.planId());
            return;
        }
        String content = contentOf(resolved);
        if (content.isBlank()) {
            return;
        }
        memory.recordObservation(new MemoryWrite(resolved.projectId(), resolved.characterRef(),
                truncate(content), IMPORTANCE, SOURCE));
        log.debug("[结论回送] 已沉淀「没成」的经历: plan={} ref={} verdict={}",
                resolved.planId(), resolved.characterRef(), resolved.verdict());
    }

    /**
     * 是否值得沉淀（失败，或「部分成功但一条效果都没落」）。
     *
     * @param resolved 结论
     *
     * @return true=写一条经历记忆
     */
    static boolean worthRemembering(ActionResolved resolved) {
        if (resolved.succeeded()) {
            return false;
        }
        return resolved.failed() || resolved.appliedEffects() == 0;
    }

    /**
     * 记忆正文：把「他想做什么」与「世界说发生了什么」拼成一句人话。
     *
     * @param resolved 结论
     *
     * @return 正文（可能为空串：两项都为空时不写）
     */
    static String contentOf(ActionResolved resolved) {
        String action = resolved.actionText() == null ? "" : resolved.actionText().trim();
        String observed = resolved.observedText() == null ? "" : resolved.observedText().trim();
        if (action.isEmpty() && observed.isEmpty()) {
            return "";
        }
        if (action.isEmpty()) {
            return observed;
        }
        if (observed.isEmpty()) {
            return "想做「" + action + "」，没能做成";
        }
        return "想做「" + action + "」：" + observed;
    }

    private static String truncate(String text) {
        return text.length() <= FIELD_MAX ? text : text.substring(0, FIELD_MAX);
    }
}
