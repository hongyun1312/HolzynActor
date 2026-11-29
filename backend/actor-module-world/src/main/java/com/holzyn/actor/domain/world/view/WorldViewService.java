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

package com.holzyn.actor.domain.world.view;

import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.MacroContextService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.view.WorldViewSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 世界视图组装服务（P3 / P164）：把「人人相同的那半个世界」一次成型，并按项目缓存。
 *
 * <p><b>为什么要缓存</b>：P3 的验收判据是「同一 tick 两角色同视图」。世界侧的环境/宏观/生计
 * 是确定性计算 + 只读（宏观只在 tick 边界推进），同一 {@code gameSecond} 重复计算只会得到同一结果，
 * 却要在 N 个角色的感知里各跑一遍。缓存把「同 tick 同视图」从「碰巧一致」变成「同一份对象」，
 * 同时把宏观段的渲染从 O(角色数) 降到 O(1)。</p>
 *
 * <p><b>为什么键只有 projectId、命中条件才比 gameSecond</b>：一个项目在一个时刻只该有一份视图。
 * 若同一项目出现两个不同时刻的交替请求（决策在 T、对话在 T+7200），会各建一次——这是正确性优先的
 * 取舍：宁多重算，也不让旧时刻的视图被当成本时刻的结果（跨 tick 不泄漏）。</p>
 *
 * <p><b>为什么版本就是 {@code gameSecond}</b>：它会被写进决策 trace，必须稳定、可比较、重启后
 * 不漂移。进程内计数器满足前两条但不满足第三条；内容指纹能判等却不能比大小。视图的四项内容
 * （时间/环境/宏观/生计）都只随世界时刻变化，所以「基准游戏秒」本身就是它们唯一合法的版本号。
 * 事实层的行级版本另有 {@code WorldFactPort.stateVersion}，两者分工在契约 javadoc 里写明。</p>
 *
 * <p><b>为什么每段独立 try/catch</b>：环境段失败不该让角色连时间和宏观都看不见。降级后的视图
 * 仍然是「同一 tick 同一份」，只是缺了这一段——比整份返回 null（调用方退回 N 次散读）更符合
 * 「单一入口」的初衷。整份取不到（构造异常）才由适配器兜成 null。</p>
 *
 * <p><b>事务</b>：只读，不开事务（AGENTS §8.1.9）。</p>
 */
@Slf4j
@Service
public class WorldViewService {

    /** 感知用环境段长度上限（与 P3 之前 {@code PerceptionService} 的调用口径一致） */
    private static final int ENVIRONMENT_SEGMENT_MAX = 120;

    /** 缓存项目数上限（超出整体清理：视图是纯派生数据，丢了下次重算即可） */
    private static final int MAX_CACHED_PROJECTS = 128;

    /** 世界时钟（时间文本 + 引擎推进位置） */
    private final WorldClockService worldClockService;

    /** 统一环境上下文（环境 VO + 注入段） */
    private final EnvironmentContextService environmentContextService;

    /** 宏观环境/生计压力段 */
    private final MacroContextService macroContextService;

    /** 每项目一份当前视图（值不可变，可被同 tick 的多个角色共享） */
    private final Map<Long, WorldViewSnapshot> cache = new ConcurrentHashMap<>();

    /**
     * 构造组装服务。
     *
     * @param worldClockService 世界时钟服务
     *
     * @param environmentContextService 统一环境上下文服务
     *
     * @param macroContextService 宏观环境段服务
     */
    public WorldViewService(WorldClockService worldClockService,
                            EnvironmentContextService environmentContextService,
                            MacroContextService macroContextService) {
        this.worldClockService = worldClockService;
        this.environmentContextService = environmentContextService;
        this.macroContextService = macroContextService;
    }

    /**
     * 取某一游戏秒的世界视图（同 tick 内重复调用返回同一份快照）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 基准游戏秒（{@code null}/{@code <=0} = 引擎推进位置）
     *
     * @return 视图快照（永不 {@code null}；各段失败按空串/{@code null} 降级）
     */
    public WorldViewSnapshot snapshot(long projectId, Long gameSecond) {
        long gs = resolveGameSecond(projectId, gameSecond);
        WorldViewSnapshot hit = cache.get(projectId);
        if (hit != null && hit.gameSecond() == gs) {
            return hit;
        }
        WorldViewSnapshot built = build(projectId, gs);
        if (cache.size() >= MAX_CACHED_PROJECTS && !cache.containsKey(projectId)) {
            // 极限保护：视图是纯派生数据，整体清空后下一次调用重算即可（不做 LRU 的复杂度不值得）
            cache.clear();
        }
        cache.put(projectId, built);
        log.debug("[世界视图] 成型 project={} v={} env={} macro={} livelihood={}",
                projectId, built.version(),
                isBlank(built.environmentSegment()) ? 0 : built.environmentSegment().length(),
                isBlank(built.macroSegment()) ? 0 : built.macroSegment().length(),
                isBlank(built.livelihoodSegment()) ? 0 : built.livelihoodSegment().length());
        return built;
    }

    /**
     * 清空缓存（测试/世界重建用；生产路径不调用）。
     */
    public void clearCache() {
        cache.clear();
    }

    /**
     * 解析基准游戏秒：显式入参优先，否则按引擎推进位置（不读真实时间，§8.1.10）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 调用方传入的游戏秒（可空）
     *
     * @return 基准游戏秒（读不到时钟时为 0）
     */
    private long resolveGameSecond(long projectId, Long gameSecond) {
        if (gameSecond != null && gameSecond > 0) {
            return gameSecond;
        }
        Long engineSecond = worldClockService == null ? null : worldClockService.currentEngineGameSecond(projectId);
        return engineSecond == null || engineSecond < 0 ? 0L : engineSecond;
    }

    /**
     * 组装一份视图（每段独立降级）。
     *
     * @param projectId 项目 ID
     *
     * @param gs 基准游戏秒
     *
     * @return 视图快照
     */
    private WorldViewSnapshot build(long projectId, long gs) {
        long gameHour = gs / 3600L;
        String gameTimeText = null;
        try {
            gameTimeText = worldClockService == null ? null : worldClockService.gameTimeTextOf(projectId, gameHour);
        } catch (Exception e) {
            log.debug("[世界视图] 世界时间文本渲染失败（省略）: project={} : {}", projectId, e.getMessage());
        }
        EnvironmentContextVO environment = null;
        try {
            environment = environmentContextService == null ? null : environmentContextService.computeContext(projectId, gs);
        } catch (Exception e) {
            log.debug("[世界视图] 环境上下文计算失败（省略字段）: project={} : {}", projectId, e.getMessage());
        }
        String environmentSegment = "";
        try {
            environmentSegment = orEmpty(environmentContextService == null ? null
                    : environmentContextService.injectionSegment(projectId, gs, ENVIRONMENT_SEGMENT_MAX));
        } catch (Exception e) {
            log.debug("[世界视图] 环境段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
        }
        String macroSegment = "";
        try {
            macroSegment = orEmpty(macroContextService == null ? null : macroContextService.macroDynamicsSegment(projectId));
        } catch (Exception e) {
            log.debug("[世界视图] 【宏观环境】段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
        }
        String livelihoodSegment = "";
        try {
            livelihoodSegment = orEmpty(macroContextService == null ? null : macroContextService.livelihoodSegment(projectId));
        } catch (Exception e) {
            log.debug("[世界视图] 【生计压力】段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
        }
        String weather = environment == null ? null : environment.getWeather();
        return new WorldViewSnapshot(projectId, gs, gs, gameHour, gameTimeText, weather,
                environment, environmentSegment, macroSegment, livelihoodSegment);
    }

    /**
     * null 归一为空串。
     *
     * @param text 文本（可空）
     *
     * @return 非 null 文本
     */
    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }

    /**
     * 空白判定。
     *
     * @param text 文本（可空）
     *
     * @return true=空/空白
     */
    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
