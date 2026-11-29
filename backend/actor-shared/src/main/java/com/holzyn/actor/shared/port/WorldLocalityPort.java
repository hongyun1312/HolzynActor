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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 「所处之地」段渲染端口（P53）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code WorldLocalityService}：实体状态表 + 宏观事件表
 * → 一段人话）。<b>谁消费</b>：agent（上下文注入段 2F、决策快判的单行情境）。</p>
 *
 * <p><b>为什么返回「已排版的一段文本」而不是实体列表</b>：这一段的价值全在<b>去重与取舍</b>——
 * 同一条事件同时刷了地点行和人物行时要只说一遍（按 {@code provenance:provenanceRef} 与变化文本
 * 双重去重）、「四下里的动静」最多两条、超过一日的变化不再注入（更旧的已在编年史里）、
 * 预算装不下就整行丢掉而不是截半句。这些规则都是世界状态表的语义，只有 world 能解释。
 * 把实体列表交给调用方自己排版，等于把同一套规则复制到 agent——两份规则必然分叉。</p>
 *
 * <p><b>为什么角色事实由调用方传入，而不是传 {@code characterRef} 让实现自己去查</b>：
 * 角色档案表（{@code actor_profile}）属于 npc 域，world 不该为了渲染一段文本去读它。
 * 调用方（{@code AiContextInjector}）本来就持有角色行，顺手把「脚下地点名 / 角色 ID / 角色名」
 * 三个事实传进来，比让 world 反向依赖 npc 干净得多。</p>
 *
 * <p><b>为什么 {@code gameSecond} 可空</b>：段 2F 有「静态行」形态（只给「这里眼下」，
 * 不按日筛宏观事件）。{@code null}/非正数表示调用方没有可信时刻，不是「忘了传」。</p>
 *
 * <p><b>fail-open</b>：实现内部兜住异常并返回空串——这两段是上下文增强，
 * 读失败绝不能阻断决策主流程（迁移前的 {@code catch → ""} 语义原样保留）。</p>
 *
 * <p><b>事务边界</b>：只读，实现不开事务（§5.4 T2）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P53；所处之地段渲染（实体状态 + 宏观事件的去重排版）")
public interface WorldLocalityPort {

    /**
     * 段 2F 段头（调用方据此判断「情境里是否已经带了所处之地」，避免重复注入）。
     *
     * <p><b>为什么段头在契约里</b>：调用方的去重判断是
     * {@code situation.contains(段头)}——段头一旦由两处各自维护，改一处就会让去重静默失效。</p>
     */
    String SEGMENT_HEADER = "【所处之地】";

    /**
     * 「所处之地」段（多行：这里眼下 / 刚刚的变化 / 四下里的动静 / 镇上的大动静）。
     *
     * @param projectId 项目 ID
     *
     * @param locationName 角色脚下的地点名（可空=无地点视角）
     *
     * @param selfCharacterId 角色表主键（可空=不排除「本人」实体）
     *
     * @param selfName 角色姓名（可空=不按姓名排除同名人物实体）
     *
     * @param gameSecond 游戏时刻（秒；可空/非正=只给静态行，不按日筛宏观事件）
     *
     * @param budgetChars 段落字符预算（{@code <=0} 时取实现默认值）
     *
     * @return 段文本；无数据/未装配/读取失败返回空串（永不 {@code null}）
     */
    String localitySegment(long projectId, String locationName, Long selfCharacterId,
                           String selfName, Long gameSecond, int budgetChars);

    /**
     * 「所处之地」单行版（决策快判路径用，≤80 字）。
     *
     * <p>取值顺序：地点 {@code recent_change} → 最近一次重要度 ≥3 的宏观事件标题；
     * 都没有返回空串（快判情境零变化）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param locationName 角色脚下的地点名（可空）
     *
     * @param selfCharacterId 角色表主键（可空）
     *
     * @param selfName 角色姓名（可空）
     *
     * @param gameSecond 游戏时刻（秒；可空/非正=不按日筛宏观事件）
     *
     * @return 单行提示；无变化/未装配/读取失败返回空串（永不 {@code null}）
     */
    String localityHint(long projectId, String locationName, Long selfCharacterId,
                        String selfName, Long gameSecond);
}
