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

package com.holzyn.actor.shared.dto;

/**
 * 角色需求条的<b>增量写入草稿</b>（入边批次 · growth 段；{@code NpcStatePort#applyNeeds} 的载荷）。
 *
 * <p><b>为什么是 6 列而不是「整行」</b>：这 6 列是需求/健康族，语义同一（0~100 的短周期指标，
 * 由阶段机、婴儿照护、分娩三条路径改写），一次写多列才不会出现「饿了但体力还是满的」这种中间态。
 * 其余列（情绪 PAD、面具快照、妊娠、阶段码）各有独立的写入语义，故意不在这里——
 * 把整行塞进一个 patch 正是本仓明令禁止的「擦除式更新」。</p>
 *
 * <p><b>为什么可空</b>：调用方只写自己负责的那几个指标。婴儿小时级照护只动 {@code hunger}/{@code bladder}；
 * 新生儿初始化要一次写全 6 列。<b>可空=这一列不动</b>，这与「可空=跟随」不同，故此处特意叫 Draft
 * （草稿只描述本次写入的意图），实现方不得用默认值补齐——补默认就是覆盖别人的写入。</p>
 *
 * @param hunger 饥饿度 0~100（{@code null}=不动）
 *
 * @param thirst 口渴度 0~100（{@code null}=不动）
 *
 * @param energy 体力 0~100（{@code null}=不动）
 *
 * @param bladder 内急度 0~100（{@code null}=不动）
 *
 * @param health 健康 0~100（{@code null}=不动）
 *
 * @param mood 心情 0~100（{@code null}=不动）
 */
public record NpcNeedDraft(
        Integer hunger,
        Integer thirst,
        Integer energy,
        Integer bladder,
        Integer health,
        Integer mood
) {
}
