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

import com.holzyn.actor.shared.dto.world.WorldLocationView;

import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界地点只读契约（设计文档 §5.1 P10； 落地）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_location} 的唯一读侧入口）。
 * <b>谁消费</b>：agent（上下文地名、自主聊天、引擎）、npc（状态基线、生理）、item（物品所在地名）、
 * map（地图简报、地图画像、目标解析、移动落点）、growth（人格锚定、社交聚会）、project（初始化进度）、
 * ops（全局搜索）—— 实测 37 个文件直接持有 {@code WorldLocationRepository}。</p>
 *
 * <p><b>为什么单独一个读端口，而不是并进 P44 {@code WorldSeedPort}</b>：P44 是<b>写入口</b>
 * （设定/地点/故事规划的版本化落库，供世界生成期使用）。让 NPC 状态服务去注入「世界种子写入口」
 * 只为读一个地名，等于把写权限发给读方——这正是「单一写入口」要防的事。所以按读写拆：
 * <b>写 → P44，读 → 本端口</b>；P44 里原有 {@code locationsOf} 已在同批移出，读侧只此一条路。</p>
 *
 * <p><b>为什么只有 4 个方法</b>：形状是从实测调用点倒推出来的，不是设计出来的。37 个调用点只用到
 * 5 种查询形状（按排序取全部 / 按项目取全部 / 按 ID 取一个 / 数条数 / 关键词搜索），其中「按排序取全部」
 * 与「按项目取全部」的差异只是顺序承诺，合并为 {@link #locationsOf(long)} 一个方法并在注释里写明
 * 顺序口径——两种形状的调用点实测都是「按名/按 ID 查找」，不依赖数据库自然序；统一成展示序反而
 * 让遍历结果可复现。</p>
 *
 * <p><b>为什么 {@link #findById} 返回可空的视图而不是 {@code Optional}</b>：契约层禁受检异常、
 * 也避免让 JDK 的 {@code Optional} 成为跨模块的公共词汇；调用方拿到 {@code null} 自行决定 404 文案
 * 或兜底文案（与 P17 {@code nameOf} 同口径）。</p>
 *
 * <p><b>事务边界</b>：本端口只读，不开事务（§5.4 T2），由仓库的默认只读语义承担。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P10；地点只读侧唯一入口（写侧仍在 P44 WorldSeedPort）")
public interface LocationQueryPort {

    /**
     * 项目全部地点（按 {@code sort_order} 升序，同序按 {@code id} 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 地点视图列表（无地点时为空列表，不为 {@code null}）
     */
    List<WorldLocationView> locationsOf(long projectId);

    /**
     * 按 ID 取一个地点。
     *
     * @param locationId 地点 ID
     *
     * @return 地点视图；不存在时 {@code null}
     */
    WorldLocationView findById(long locationId);

    /**
     * 项目的地点条数（世界初始化进度判定用：{@code >0} 即「地点已生成」）。
     *
     * @param projectId 项目 ID
     *
     * @return 条数（无地点时为 0）
     */
    long countOfProject(long projectId);

    /**
     * 关键词搜索地点（名称/简介命中），跨项目。
     *
     * @param projectId 项目 ID（限定在该项目内搜；{@code <=0} 表示不限定）
     *
     * @param keyword 关键词（非空）
     *
     * @param limit 最多返回条数（{@code <=0} 时取实现默认上限）
     *
     * @return 命中的地点视图列表（无命中时为空列表）
     */
    List<WorldLocationView> search(long projectId, String keyword, int limit);

    /**
     * 自由文本位置 → 地点表 ID（去空格/别名匹配，命中归一名才返回 ID）。
     *
     * <p><b>为什么归一读侧也在地点端口</b>：归一规则（别名表 + 命中既有地点）住在 world 的
     * {@code LocationNormalizationService}，而它的输出就是一个地点 ID 或一个规范名——都是
     * 「地点表的读投影」。调用方（会话落 {@code location_id}、NPC 移动落点）只读不写，
     * 因此归写侧（P44 的 {@code normalizeLocationName}）之后，读侧同样放在本端口。</p>
     *
     * <p><b>为什么返回可空 {@code Long} 而不是 0</b>：{@code 0} 是合法主键之外的哨兵，
     * 一旦被当 ID 写进外键列就会产生「悬挂引用」；{@code null} 在调用方那里语义明确
     * （未命中 → 保留自由文本），与本端口 {@link #findById} 的可空口径一致。</p>
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空/空白时返回 {@code null}）
     *
     * @return 命中的地点 ID；未命中时 {@code null}
     */
    Long locationIdOf(long projectId, String freeText);

    /**
     * 自由文本位置 → 严格归一名（未命中即返回 {@code null}，不做「原样返回」兜底）。
     *
     * <p><b>为什么与 {@code WorldSeedPort.normalizeLocationName} 不同</b>：后者是<b>写入前</b>的
     * 规范化（未命中返回入参修剪值，永不为 {@code null}），用于「把新地点写进表」；本方法是
     * <b>读侧严格归一</b>（未命中返回 {@code null}），用于「这个自由文本到底对不对应表里某个地点」。
     * 两者行为不同是刻意的：写侧要产出一个可落库的名字，读侧要能回答「不知道」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param freeText 自由文本位置（可空/空白时返回 {@code null}）
     *
     * @return 地点表规范名；未命中时 {@code null}
     */
    String canonicalLocationName(long projectId, String freeText);
}
