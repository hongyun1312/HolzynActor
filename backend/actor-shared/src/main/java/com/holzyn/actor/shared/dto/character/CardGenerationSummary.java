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

package com.holzyn.actor.shared.dto.character;

/**
 * 角色卡批量生成结果（入边批次；P04 的 {@code generateCards} 返回值）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code CharacterCardService}）。
 * <b>谁消费</b>：project 的世界初始化第 ② 步（控制台那一行「新生成 3 张（已存在跳过 12 张）」）。</p>
 *
 * <p><b>为什么要把 {@code skipped} 单独给出来</b>：初始化是幂等的，重跑时「新生成 0 张」是常态。
 * 若只给生成数，用户看到「新生成 0 张」会以为这一步坏了；带上跳过数才能读成
 * 「12 位角色都已有档案，没什么要做」。这两个数回答的是不同问题，不能合并成一个「成功数」。</p>
 *
 * @param generated 本次新生成的角色卡数
 *
 * @param skipped 因已有档案而跳过的角色数（全量重生成模式下恒为 0）
 */
public record CardGenerationSummary(
        int generated,
        int skipped
) {
}
