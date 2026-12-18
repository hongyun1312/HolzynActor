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

package com.holzyn.actor.shared.port.item;

import com.holzyn.actor.shared.dto.item.CraftFacilityView;
import com.holzyn.actor.shared.dto.item.CraftJobResult;
import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.shared.dto.item.CraftStartRequest;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 制作契约（P36）。
 *
 * <p><b>为什么是「一次裁决 + 一次开工」而不是 CRUD</b>：world 侧只有两个真实场景——
 * 裁决时问「这道活在这儿做得成吗」（配方 / 设施 / 在制作业 / 份数四问答一起给），
 * 结算时提交「开工」请求。把它拆成 {@code findRecipe} + {@code findFacility} + {@code isBusy}
 * 三个服务方法，等于让 world 自己把四步串成一次判定，口径会在调用方长出第二份。</p>
 *
 * <p><b>为什么不返回作业实体</b>：裁决层只用得上一个字符串（「手上还压着什么活」）。
 * 原实现返回 {@code Optional<ActorCraftJob>} 再取 {@code getRecipeKey()}，
 * 实体在契约里过一手就会把 {@code actor_craft_job} 的列变成公共 API。</p>
 *
 * <p><b>设施匹配为什么也走端口</b>：{@code CraftFacilities} 的别名表（铁匠炉/铁匠铺/forge…）
 * 是物品域的语义，且它的另一半（从 {@code attributesJson} 认类型）需要 Jackson——
 * 那是 {@code shared} 装不下的依赖。所以「别名表 + JSON 解析」整体留在提供方，
 * 契约只暴露「这两个类型算不算同一类设施」这个判断。</p>
 *
 * <p><b>为什么 {@code enabled()} 在端口上</b>：制作默认关闭（{@code holzyn.actor.craft.enabled=false}），
 * 关闭时裁决层必须「保持未知」而不是「判定做不成」——开关状态是提供方的运行期事实，
 * 不能让每个调用方自己去读配置类。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；world 侧 CRAFT 裁决上下文与 craft.make 结算的唯一入口")
public interface CraftPort {

    /**
     * 制作域是否启用。
     *
     * @return true=可查配方/可开工
     */
    boolean enabled();

    /**
     * 本项目的全部可做配方（感知段【能做的活】的数据源）。
     *
 * <p><b> 加宽</b>：agent 的感知要列出「这儿能做什么」，原来直接调
     * {@code CraftService.catalogOf}——一条 {@code agent -> item} 边。目录属于制作域，
     * 只把结果借出去，设施过滤仍由调用方用 {@link #facilityMatches} 判。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 配方视图列表（无配方时为空列表，永不 {@code null}）
     */
    List<CraftRecipeView> catalogOf(Long projectId);

    /**
     * 按配方键 / 产物键 / 动作文本解析出唯一配方。
     *
     * <p>三个入参的优先级由提供方决定（键优先、其次产物、最后按人话匹配），
     * 调用方不要自己再挑一遍。</p>
     *
     * @param projectId 项目 ID
     *
     * @param recipeKey 配方键（可空）
     *
     * @param itemKey 产物物品键（可空）
     *
     * @param actionText 动作原文（可空）
     *
     * @return 配方视图；解析不到返回 {@code null}
     */
    CraftRecipeView findRecipe(Long projectId, String recipeKey, String itemKey, String actionText);

    /**
     * 某地点上的制作设施。
     *
     * @param projectId 项目 ID
     *
     * @param locationRef 地点引用（{@code loc:{id}}；可空=按地点名找）
     *
     * @param locationName 地点名（可空）
     *
     * @return 设施视图；没有设施返回 {@code null}
     */
    CraftFacilityView resolveFacility(Long projectId, String locationRef, String locationName);

    /**
     * 类型判定：这处设施能不能做这类活。
     *
     * @param requiredType 配方要求的设施类型（可空=不挑设施）
     *
     * @param facilityType 设施自身类型（可空）
     *
     * @param facilityName 设施名（可空，用于别名兜底）
     *
     * @return true=匹配
     */
    boolean facilityMatches(String requiredType, String facilityType, String facilityName);

    /**
     * 把「一次做几份」钳进配置上限。
     *
     * @param requested 请求份数
     *
     * @return 实际允许的份数（{@code >=1}）
     */
    int clampBatches(int requested);

    /**
     * 某角色手上还没做完的配方键。
     *
     * @param projectId 项目 ID
     *
     * @param actorRef 角色引用
     *
     * @return 配方键；手上没活返回 {@code null}
     */
    String activeRecipeKeyOf(Long projectId, String actorRef);

    /**
     * 设施当前被谁占着。
     *
     * @param projectId 项目 ID
     *
     * @param facilityRef 设施事实键
     *
     * @param selfRef 查询者自己（自己占着不算冲突，返回 {@code null}）
     *
     * @return 占用者 ref；空着返回 {@code null}
     */
    String occupantOf(Long projectId, String facilityRef, String selfRef);

    /**
     * 开工（扣料 + 建作业）。
     *
     * @param request 开工请求
     *
     * @return 作业结果（幂等重放时 {@code replay=true}，不再扣一次料）
     */
    CraftJobResult start(CraftStartRequest request);
}
