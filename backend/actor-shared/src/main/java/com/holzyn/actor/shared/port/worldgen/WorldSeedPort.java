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

package com.holzyn.actor.shared.port.worldgen;

import com.holzyn.actor.shared.dto.world.RegionGeometry;
import com.holzyn.actor.shared.dto.world.StoryPlanCommand;
import com.holzyn.actor.shared.dto.world.StoryPlanView;
import com.holzyn.actor.shared.dto.world.WorldLocationCommand;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;

import com.holzyn.actor.shared.port.world.WorldMemoryPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界种子数据写入口（P44 + P45）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_setting} / {@code actor_world_location} /
 * {@code actor_story_plan} 三张表的唯一写入口）。<b>谁消费</b>：worldgen
 * （6 维产物落库、地点合并、故事规划落库）、unity（初始化地点清单只读）。</p>
 *
 * <p><b>为什么三张表合成一个端口</b>：它们同属「世界生成期写入的种子数据」，且写入节奏是
 * <b>同一批事务</b>（一次生成 = 设定一版 + 地点若干 + 故事规划一版）。拆成三个端口，调用方要注入
 * 三个、实现方要写三个适配器，收益只是「表名与端口一一对应」的形式感；而它们共享同一套归一规则
 * （地点名归一）、同一条版本语义（设定按内容变更新增版本）、同一个 owner（world）。
 * <b>判定口径</b>：同一 owner + 同一写入节奏 + 共享规则 → 一个端口；否则拆。</p>
 *
 * <p><b>为什么不把 {@code WorldMemoryPort} 也并进来</b>：世界记忆的写入发生在<b>运行期</b>
 * （编年史、实体动态），与生成期的种子数据不是同一节奏，且它的读侧被 memory 消费。
 * 节奏不同就是两个契约。</p>
 *
 * <p><b>事务边界</b>：写方法<b>不开事务</b>（§5.4 T2），落在调用方事务里——worldgen 的
 * 「确认落库」是一次事务（设定 + 地点必须同生共死）；「故事规划落库」是另一次（脚本节点）。
 * 实现若需要提交后动作（常识向量化），由实现自己挂 after-commit，契约不暴露钩子。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P44+P45；三张世界种子表的唯一写入口（设定 / 地点 / 故事规划）")
public interface WorldSeedPort {

    /**
     * 项目最新的世界观设定（按版本倒序取第一条）。
     *
     * @param projectId 项目 ID
     *
     * @return 设定视图；从未保存过时 {@code null}
     */
    WorldSettingView latestSetting(long projectId);

    /**
     * 保存一版世界观设定（版本化覆盖：内容有变化才新增版本，保留历史）。
     *
 * <p><b> 剩余次批：返回保存后的视图</b>。写入口原本只回 {@code void}，调用方（项目模块）
     * 为了把「题材 · 程度」同步进目录库、并立刻失效档位缓存，需要保存后的归一值
     * （{@code genre}/{@code tone} 由 world 归一，调用方拿不到就还得自己再读一次库）。
     * 返回视图让「写一次、读一次」变成一次调用。</p>
     *
     * <p><b>校验归位</b>：题材必须能归一成固定八类之一、程度缺省 {@code standard}——这两条规则
     * 属于世界设定的语义，随实现一起进 world；非法题材仍抛 {@code BizException}（HTTP 400）。</p>
     *
     * @param command 设定内容
     *
     * @return 保存后的最新版本视图（非空）
     */
    WorldSettingView saveSetting(WorldSettingCommand command);

    /**
     * 只更新世界名（新建世界向导「世界名与简介」步的落库入口）。
     *
     * <p><b>为什么不复用 {@link #saveSetting}</b>：那是一次<b>整行覆盖</b>——用当前视图回填
     * 一条命令会把 {@code worldgenTaskId} 静默清空（向导保存不带来源），并且强制重写
     * {@code status=1}。只改名字就是只改名字，写入口可以窄，但不能有隐藏副作用。</p>
     *
     * @param projectId 项目 ID
     *
     * @param name 新世界名（非空；调用方负责校验长度）
     *
     * @return 更新后的视图；该项目从未保存过设定时返回 {@code null}（调用方静默跳过）
     */
    WorldSettingView renameSetting(long projectId, String name);

    /**
     * 题材宽松归一（不认识的题材收敛为 {@code null}，不抛异常）。
     *
     * <p><b>为什么归一规则不能留在调用方</b>：固定八类的标签表在 world（{@code WorldCategory}），
     * 导入包里的题材是自由文本。把「中文标签 → 八类之一」的映射抄到 project 模块，就会出现
     * 第二份标签表——新增一类时必然只改一处。宽松与严格（{@link #saveSetting} 用严格）是两种
     * 使用场景，但查表必须同一份。</p>
     *
     * @param raw 原始题材文本（可空）
     *
     * @return 归一后的中文标签；无法归一返回 {@code null}
     */
    String normalizeGenre(String raw);

    /**
     * 固定八类的全部中文标签（提示词选项清单与前端下拉共用）。
     *
     * @return 标签列表（不可变，长度 8）
     */
    List<String> genreLabels();

    /**
     * 项目的全部地点（按排序升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 地点列表（无地点时为空列表，不为 {@code null}）
     */
    List<WorldLocationView> locationsOf(long projectId);

    /**
     * 地点名归一（去空格/别名/命中既有地点时返回规范名）。
     *
     * <p>写入地点前必须先过这一步：{@code actor_world_location.name} 是「归一名」，
     * 未归一的名字会让同一个地点在表里出现两行（历史 bug：棕湖 / 棕 湖）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param rawName 自由文本地点名
     *
     * @return 规范名（无法归一返回入参修剪后的值，永不为 {@code null}）
     */
    String normalizeLocationName(long projectId, String rawName);

    /**
     * 追加一个地点（按名去重由调用方保证；本方法只负责写一行）。
     *
     * @param command 地点内容
     *
     * @return 新地点 ID
     */
    long appendLocation(WorldLocationCommand command);

    /**
 * 回填地点区域几何（补；地图生成落库时把 S4 求出的区域圆盘写回地点表）。
     *
     * <p><b>为什么这条写必须在 world 侧</b>：{@code center_x/center_z/radius/region_desc} 是
     * {@code actor_world_location} 的列，那张表只有一个写入口（§8.1.4）。地图管线需要的是
     * 「把这几个数写进去」这个动作——契约传回填载荷（{@link RegionGeometry}），world 自己加载行、
     * 写列、提交。让 map 直接 {@code save} 这张表，等于把「谁能改地点」变成两个答案。</p>
     *
     * <p><b>事务语义</b>：不开新事务（§5.4 T2），参与调用方（地图落库）的事务——一次地图生成的
     * 场景布局、区域圆盘、住所必须同生共死，中途提交会留下「区域有中心但没有场景」的半张图。</p>
     *
     * <p><b>未知 ID 静默跳过</b>：地图落库与地点创建在同一条流水线上，理论上 ID 都在；
     * 但重生成可能引用了已被删掉的旧区域，此时抛异常会让整次重生成失败。</p>
     *
     * @param projectId 项目 ID（用于归属校验；不匹配的行不改）
     *
     * @param regions 回填项列表（空/null 直接返回）
     */
    void applyRegionGeometry(long projectId, java.util.List<RegionGeometry> regions);

    /**
     * 指定任务的故事规划（同一任务重跑覆盖同一行）。
     *
     * @param projectId 项目 ID
     *
     * @param taskId 生成任务 ID
     *
     * @return 故事规划视图；该任务尚未落库时 {@code null}
     */
    StoryPlanView storyPlanOf(long projectId, long taskId);

    /**
     * 保存（覆盖）一次故事规划。
     *
     * <p>返回保存后的视图而不是 {@code void}：调用方要回填 {@code version} 到任务结果
     * （前端按版本号展示历史链），而版本号是提供方分配的——不返回就只能再查一次，
     * 且在并发保存下可能读到别人的版本。</p>
     *
     * @param command 故事规划内容
     *
     * @return 保存后的视图（含分配到的版本号）
     */
    StoryPlanView saveStoryPlan(StoryPlanCommand command);

    /**
     * 项目的全部故事规划版本（升序=历史）。
     *
     * @param projectId 项目 ID
     *
     * @return 版本列表（无记录时为空列表，不为 {@code null}）
     */
    List<StoryPlanView> storyPlansOf(long projectId);

    // ==================== 地点种子（剩余次批：世界初始化/导入不再直连 WorldLocationService） ====================

    /**
     * 从世界观文本 AI 提取地点（<b>不落库</b>，供初始化/导入的预览与合并）。
     *
     * <p><b>为什么提取在 world 侧</b>：提取提示词、去重口径、重要度归一、截断长度都是地点表的
     * 写入语义；放在调用方，第二个调用方（初始化 / 文件导入）就得各写一套清洗规则。</p>
     *
     * <p><b>入参不限于地理分节</b>：调用方应传入完整的世界观文本（地理在前，势力/历史/常识在后），
     * 因为字号命名的店铺、作坊常只出现在这些分节里；只喂地理会漏掉角色赖以生存的场所。</p>
     *
     * @param userId 归属用户 ID（AI 用量归属）
     *
     * @param geography 用于提取地点的世界观文本（空/空白返回空列表）
     *
     * @return 地点视图列表（未落库，{@code id} 为 {@code null}）
     */
    List<WorldLocationView> extractLocationsFromGeography(long userId, String geography);

    /**
     * 全量替换项目地点（编辑模式保存：先删后插，按入参顺序分配 {@code sort_order}）。
     *
     * @param projectId 项目 ID
     *
     * @param items 地点命令列表（空名称行由实现跳过）
     *
     * @return 落库后的地点视图列表（按写入顺序）
     */
    List<WorldLocationView> replaceLocations(long projectId, List<WorldLocationCommand> items);

    /**
     * 从地图骨架回填地点中心坐标（世界打开/地图重建后的一致性补齐）。
     *
     * <p><b>为什么在种子端口而不是另开端口</b>：地点坐标的写入权威与
     * {@link #replaceLocations} 是同一处（{@code WorldLocationService}）。回填本质是
     * 「用地图算出来的中心把地点表补齐」，属于地点写侧；另开端口会让「谁写地点坐标」
     * 出现两个答案。</p>
     *
     * @param projectId 项目 ID
     */
    void backfillLocationCenters(long projectId);
}
