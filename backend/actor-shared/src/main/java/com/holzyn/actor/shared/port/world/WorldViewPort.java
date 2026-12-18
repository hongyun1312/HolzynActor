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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.view.WorldViewSnapshot;

/**
 * 世界视图只读端口（P3；P164）：CE 看世界的<b>唯一</b>入口。
 *
 * <p><b>要解决什么</b>：P3 之前，{@code PerceptionService} 一次感知要向世界侧发 4~6 次独立读取
 * （时钟 / 环境段 / 宏观段 / 生计段），宏观与生计两条不带时刻参数，永远读「现在」。引擎补算时
 * 角色会看到未来的粮价；同一 tick 的 N 个角色还会各算一遍，理论上允许算出不同文本。
 * 本端口把这几项合成<b>一份带版本的快照</b>：同 tick 同版本、跨 tick 必变。</p>
 *
 * <p><b>为什么是「新增端口」而不是继续用 {@link WorldPerceptionPort}</b>：那个端口的语义是
 * 「按角色渲染某一段文本」（世界动态/组织处境随角色可见性与组织身份变化），本端口的语义是
 * 「所有人共享的那半个世界」。两者粒度不同——把快照塞进 {@code WorldPerceptionPort} 会让
 * 「哪几个方法是共享的、哪几个是逐角色的」只能靠注释区分，而 P3 的验收判据正是这条区分。</p>
 *
 * <p><b>与 {@link WorldPerceptionPort} 的边界</b>：本端口只出「人人相同」的四项（时间/环境/
 * 宏观/生计）；随角色不同的部分（世界动态、组织处境）仍走 {@code WorldPerceptionPort}；
 * 未来一天世界走向（{@code WorldOutlookService}）是 AI 预测，只在决策路径取，不进本快照。</p>
 *
 * <p><b>失败语义</b>：实现内部任何一段失败都按空串/{@code null} 降级；整份快照取不到时返回
 * {@code null}。调用方必须保留「端口缺席/返回 null 时走旧路径」的能力——这条不是可选的礼貌，
 * 而是 P3 的回归边界：去掉 bean 就该退回 P2b 的行为。</p>
 *
 * <p><b>事务</b>：纯只读，实现不开事务（AGENTS §8.1.9）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P164；世界视图单一入口（同 tick 同版本），替代 CE 侧对时钟/环境/宏观/生计的分散读取")
public interface WorldViewPort {

    /**
     * 取某一游戏秒的世界视图（同一 tick 内可重复取，返回同一版本）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 基准游戏秒（{@code null} 或 {@code <=0} = 由实现按引擎推进位置取当前时刻；
     *                   「null 取当前」是 world 的既有口径，不让调用方各自补时钟）
     *
     * @return 世界视图快照；实现缺席/组装失败返回 {@code null}（调用方退回逐端口旧路径）
     */
    WorldViewSnapshot snapshot(long projectId, Long gameSecond);
}
