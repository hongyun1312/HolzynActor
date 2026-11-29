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

package com.holzyn.actor.life.memory.plugin;

import com.holzyn.actor.life.memory.service.LifeMemoryWriter;
import com.holzyn.actor.shared.dto.WorldEventView;
import com.holzyn.actor.shared.port.WorldEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 对话事件订阅：把一轮对话的双方台词写进生活记忆。
 *
 * <p><b>为什么非要单独订阅</b>：旧记忆通道收到的对话观察是"事件首行"——那永远是玩家那句，
 * 角色自己的回答进不了记忆。于是"答应过什么"只能从玩家的请求倒推，角色会把别人的请求记成
 * 自己的承诺；被问到细节时又没有任何"我当时是怎么回的"可依。这里直接拿事件正文
 * （{@code 玩家：…\n角色：…}），按说话人落时刻，承诺与印象都只认本人台词。</p>
 *
 * <p><b>为什么只接 dialog</b>：其他世界事件（密谈、冲突、演化）已经由旧通道以
 * {@code MemoryWrite} 送进来，再订阅一遍会写双份。对话事件则相反——旧通道只送首行，
 * 所以由本监听器接管，写入侧按 {@code 【事件经历】对话 ·} 前缀跳过同一事件。</p>
 *
 * <p><b>为什么异常要吞</b>：事件总线对订阅方的约定是"旁路消费，失败不阻断主广播"；这里
 * 一条对话写不进记忆，不该让玩家的这一轮对话失败。</p>
 */
public class LifeDialogueListener implements WorldEventListener {

    private static final Logger log = LoggerFactory.getLogger(LifeDialogueListener.class);

    /** 本监听器负责的事件类型。 */
    private static final String DIALOG_KIND = "dialog";

    private final LifeMemoryWriter writer;

    public LifeDialogueListener(LifeMemoryWriter writer) {
        this.writer = writer;
    }

    @Override
    public void onEvent(WorldEventView event) {
        if (event == null || event.getProjectId() == null || !DIALOG_KIND.equals(event.getKind())) {
            return;
        }
        if (event.getContent() == null || event.getContent().isBlank()
                || event.characterRefs() == null || event.characterRefs().isEmpty()) {
            return;
        }
        for (String characterRef : event.characterRefs()) {
            if (characterRef == null || characterRef.isBlank()) {
                continue;
            }
            try {
                writer.recordDialogue(event.getProjectId(), characterRef, event.getContent(),
                        event.getLocationName(), event.getImportance());
            } catch (RuntimeException ex) {
                log.warn("[life-memory] 对话记忆写入失败（不影响本轮对话）：project={} ref={} : {}",
                        event.getProjectId(), characterRef, ex.getMessage());
            }
        }
    }
}
