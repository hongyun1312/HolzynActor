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

package com.holzyn.actor.domain.sandbox.api;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.support.web.RequiresModeCapability;
import com.holzyn.actor.domain.sandbox.service.SandboxInterventionService;
import com.holzyn.actor.domain.sandbox.service.SceneAssetService;
import com.holzyn.actor.domain.sandbox.service.ScenePlacementService;
import com.holzyn.actor.domain.sandbox.service.ScenePresetService;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.domain.sandbox.vo.SandboxOverviewVO;
import com.holzyn.actor.domain.sandbox.vo.SandboxSceneVO;
import com.holzyn.actor.domain.sandbox.vo.SandboxStateVO;
import com.holzyn.actor.domain.sandbox.vo.SceneAssetImportVO;
import com.holzyn.actor.domain.sandbox.vo.SceneAssetVO;
import com.holzyn.actor.domain.sandbox.vo.ScenePackVO;
import com.holzyn.actor.domain.sandbox.vo.ScenePlacementVO;
import com.holzyn.actor.domain.sandbox.vo.ScenePresetApplyVO;
import com.holzyn.actor.shared.dto.world.WeatherView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * 世界沙盘控制器（世界沙盘 S1→S4，domain/sandbox/controller）。
 *
 * <p><b>职责边界（债单清偿后）</b>：只做 HTTP 转换与参数校验，编排一律在服务层。
 * 五个干预端点委托 {@link SandboxInterventionService}（插话 / 触发行动 / 手动事件 / 时间控制 /
 * 天气切换， 从本控制器抽出，unity 门面经 {@code SandboxInterventionPort} 复用同一批代码路径）；
 * 场景列表与总览委托 {@link WorldSandboxStateService}；资产摆放 / 数据包 / 预设各司其职。</p>
 *
 * <p><b>为什么本类不再持有任何仓库</b>：ArchUnit R02「控制器不得依赖仓库」此前在本类留有 6 条
 * 违规（2 个构造器参数 + 2 个字段 + 2 处方法调用，全靠冻结库兜着）。项目存在性改走
 * {@link ProjectPort}（契约面，不是仓库），场景查询下沉进
 * {@link WorldSandboxStateService#listScenes}。债单清偿后本类与 {@code *.repository} 零接触，
 * 这是 map/sandbox 整域迁出时唯一不需要返工的部分。</p>
 *
 * <p><b>端点分组</b>：</p>
 * <ul>
 * <li>读：{@code /overview}、{@code /scenes}、{@code /states}；</li>
 * <li>S3 资产摆放：{@code /scenes/{sceneId}/placements} CRUD、{@code /packs}、{@code /assets}、
 * {@code /presets}、{@code /scenes/{sceneId}/preset}；</li>
 * <li>S2 实时通道：{@code /stream}（SSE，订阅即推 connected + sandbox:init 全量快照）；</li>
 * <li>S2 干预：{@code /intervene/*}（talk / action / event / clock）与 S4 {@code /weather}。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/worlds/{projectId}/sandbox")
@RequiredArgsConstructor
public class SandboxController {

    /** 世界沙盘状态服务（总览 / 状态 / 场景读接口） */
    private final WorldSandboxStateService sandboxStateService;

    /** 项目存在性契约（替代直连 {@code ActorProjectRepository}，R02 债单清偿） */
    private final ProjectPort projectPort;

    /** 世界沙盘 SSE 广播中心（S2 实时通道） */
    private final WorldSandboxSseHub worldSandboxSseHub;

    /** 资产摆放服务（S3：actor_scene_placement CRUD + 资产信息解析） */
    private final ScenePlacementService scenePlacementService;

    /** 资产数据包服务（S3 补全：manifest → actor_sandbox_asset 导入登记 + 数据包/资产清单） */
    private final SceneAssetService sceneAssetService;

    /** 场景预设服务（S3 补全：内置预设 JSON → 校验 → 写 layout_json + 重建摆放表） */
    private final ScenePresetService scenePresetService;

    /** 干预编排服务（控制器只做 HTTP 转换，编排在服务里，unity 门面可直接复用） */
    private final SandboxInterventionService sandboxInterventionService;

    /**
     * 沙盘总览：场景（含主场景）+ 全部 NPC 沙盘状态（委托
     * {@link WorldSandboxStateService#overview}——读取前惰性同步 + 名称索引统一在服务层完成）。
     *
     * @param projectId 项目 ID
     */
    @GetMapping("/overview")
    public R<SandboxOverviewVO> overview(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(sandboxStateService.overview(projectId));
    }

    /**
     * 沙盘场景列表（只读；携带解析后的 layout_json 供前端渲染河路/地形）。
     *
     * @param projectId 项目 ID
     *
     * @return 场景 VO 列表
     */
    @GetMapping("/scenes")
    public R<List<SandboxSceneVO>> scenes(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(sandboxStateService.listScenes(projectId));
    }

    /**
     * NPC 沙盘状态列表（只读，读取前惰性同步状态行）。
     *
     * @param projectId 项目 ID
     *
     * @return 状态 VO 列表
     */
    @GetMapping("/states")
    public R<List<SandboxStateVO>> states(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(sandboxStateService.overview(projectId).getStates());
    }

    // ==================== S3：资产摆放（actor_scene_placement CRUD） ====================

    /**
     * 资产摆放-按场景列表（sort_order 升序 + id 升序；校验场景存在且属于项目）。
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID
     *
     * @return 摆放 VO 列表（附资产登记表解析：资产名/分类/GLB 路径）
     */
    @GetMapping("/scenes/{sceneId}/placements")
    public R<List<ScenePlacementVO>> placements(@PathVariable Long projectId, @PathVariable Long sceneId) {
        requireProject(projectId);
        return R.ok(scenePlacementService.list(projectId, sceneId));
    }

    /**
     * 资产摆放-创建（asset_id 必填；位置/缩放/朝向可缺省，默认地面高度/单位缩放/零朝向）。
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID
     *
     * @return 新建摆放 VO
     */
    @PostMapping("/scenes/{sceneId}/placements")
    public R<ScenePlacementVO> createPlacement(@PathVariable Long projectId, @PathVariable Long sceneId,
                                               @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(scenePlacementService.create(projectId, sceneId, body));
    }

    /**
     * 资产摆放-更新（仅覆盖非空字段）。
     *
     * @param projectId 项目 ID
     *
     * @param placementId 摆放记录 ID
     *
     * @param body 入参同创建
     *
     * @return 更新后摆放 VO
     */
    @PutMapping("/placements/{placementId}")
    public R<ScenePlacementVO> updatePlacement(@PathVariable Long projectId, @PathVariable Long placementId,
                                               @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(scenePlacementService.update(projectId, placementId, body));
    }

    /**
     * 资产摆放-删除。
     *
     * @param projectId 项目 ID
     *
     * @param placementId 摆放记录 ID
     */
    @DeleteMapping("/placements/{placementId}")
    public R<Map<String, Object>> deletePlacement(@PathVariable Long projectId, @PathVariable Long placementId) {
        requireProject(projectId);
        scenePlacementService.delete(projectId, placementId);
        return R.ok(Map.of("message", "摆放记录已删除"));
    }

    // ==================== S3 补全：资产数据包 + 场景预设 ====================

    /**
     * 资产数据包列表（扫描 uploads/scene-assets/ 下全部 manifest）。
     *
     * @param projectId 项目 ID（仅归属校验）
     *
     * @return 数据包摘要列表
     */
    @GetMapping("/packs")
    public R<List<ScenePackVO>> packs(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(sceneAssetService.listPacks());
    }

    /**
     * 资产清单（含全局内置包 project_id=0 与项目级；可按 packId 过滤）。
     *
     * @param projectId 项目 ID
     *
     * @param packId 可选：数据包 ID 过滤
     *
     * @return 资产 VO 列表
     */
    @GetMapping("/assets")
    public R<List<SceneAssetVO>> assets(@PathVariable Long projectId,
                                        @RequestParam(required = false) String packId) {
        requireProject(projectId);
        return R.ok(sceneAssetService.listAssets(projectId, packId));
    }

    /**
     * 导入资产数据包（manifest → actor_sandbox_asset 登记，project_id=0 全局；幂等可重跑）。
     *
     * @param projectId 项目 ID（仅归属校验）
     *
     * @param body 入参：{packId 必填}
     *
     * @return 导入统计 VO
     */
    @PostMapping("/assets/import")
    public R<SceneAssetImportVO> importAssets(@PathVariable Long projectId,
                                              @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        String packId = str(body, "packId");
        if (packId == null) {
            throw new BizException(400, "packId 不能为空（数据包目录名，如 sandbox-xianxia-v1）");
        }
        return R.ok(sceneAssetService.importPack(packId));
    }

    /**
     * 内置场景预设列表（classpath:scene-presets/*.json）。
     *
     * @param projectId 项目 ID（仅归属校验）
     */
    @GetMapping("/presets")
    public R<List<Map<String, Object>>> presets(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(scenePresetService.listPresets());
    }

    /**
     * 应用内置场景预设到指定场景（校验 → 写 layout_json + 重建摆放表；幂等可重跑）。
     *
     * @param projectId 项目 ID
     *
     * @param sceneId 场景 ID
     *
     * @param body 入参：{presetName 必填}
     *
     * @return 应用结果 VO
     */
    @PostMapping("/scenes/{sceneId}/preset")
    public R<ScenePresetApplyVO> applyPreset(@PathVariable Long projectId, @PathVariable Long sceneId,
                                             @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        String presetName = str(body, "presetName");
        if (presetName == null) {
            throw new BizException(400, "presetName 不能为空（可用 GET /presets 查看内置预设名）");
        }
        return R.ok(scenePresetService.applyPreset(projectId, sceneId, presetName));
    }

    // ==================== S2：实时通道 ====================

    /**
     * 世界沙盘 SSE 实时订阅（订阅型长连接，不包 R）。
     * <p>订阅即推送 {@code connected} 确认 + {@code sandbox:init} 全量快照（场景 + 全部 NPC 状态 +
     * 时钟），后续 10 事件增量推送（npc:moved/arrived/state/thought/talk/join/leave +
     * scene:event + clock）。心跳 15s，断线由前端 createSubscription 自动重连。</p>
     *
     * @param projectId 项目 ID
     *
     * @return SseEmitter 流
     */
    @GetMapping(value = "/stream", produces = "text/event-stream")
    public SseEmitter stream(@PathVariable Long projectId) {
        requireProject(projectId);
        return worldSandboxSseHub.subscribe(projectId);
    }

    // ==================== S2：干预（统一委托既有能力） ====================

    /**
     * 干预-插话：向指定 NPC 说一句话（自动查找该 NPC 已有的单聊会话，无则创建），
     * 消息落库后由 SSE 通道流式生成回复（角色扮演组件既有链路）。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参：{npcRef: npc:{id}, content 必填}
     */
    @PostMapping("/intervene/talk")
    public R<Map<String, Object>> interveneTalk(@PathVariable Long projectId,
                                                @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(sandboxInterventionService.talk(projectId, body));
    }

    /**
     * 干预-触发行动：手动触发特殊角色一轮思考决策 + 行动（复合行动链路，AI 不可用时程序化兜底）。
     * 普通型（common）不支持手动触发（返回 400）。
     *
     * @param projectId 项目 ID
     */
    @PostMapping("/intervene/action")
    public R<Map<String, Object>> interveneAction(@PathVariable Long projectId,
                                                  @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(sandboxInterventionService.action(projectId, body));
    }

    /**
     * 干预-手动事件：向世界注入一条事件（持久化 + 事件总线广播，沙盘经 scene:event 实时可视化）。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参：{title?, content 必填, kind?}
     *
     * @return 新增的事件视图（同时间线接口）
     */
    @PostMapping("/intervene/event")
    public R<Map<String, Object>> interveneEvent(@PathVariable Long projectId,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(sandboxInterventionService.event(projectId, body));
    }

    /**
     * 干预-时间控制：更新世界时钟（速率/暂停/常驻运行）或手动补推一轮（advance=true）。
     *
     * @param projectId 项目 ID
     *
     * @return advance=false → {clock: 时钟 VO}；advance=true → 推进结果 Map
     */
    @PostMapping("/intervene/clock")
    @RequiresModeCapability(value = ModeCapabilities.WORLD_ADVANCE,
            reason = "聊天模式下世界不推进，沙盘干预时钟需先切回世界模式")
    public R<Map<String, Object>> interveneClock(@PathVariable Long projectId,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(sandboxInterventionService.clock(projectId, body));
    }

    /**
     * 干预-天气切换（S4）：把当前世界帧天气确定性切换为指定条件（晴/雨/雪/阴）。
     * <p>就地更新 active 帧 weather_json（保留温度/风，不新建帧、不依赖 AI）+ 环境刺激挂钩
     * （NPC 感知天气变化做出反应）+ 世界事件（重要度 2 仅可视化）+ 沙盘 SSE {@code weather} 推送。</p>
     *
     * @param projectId 项目 ID
     *
     * @param body 入参：{condition: 晴|雨|雪|阴 必填}
     */
    @PostMapping("/weather")
    public R<WeatherView> switchWeather(@PathVariable Long projectId,
                                      @RequestBody(required = false) Map<String, Object> body) {
        return R.ok(sandboxInterventionService.weather(projectId, body));
    }

    // ==================== 内部工具 ====================

    /**
     * 项目校验（不存在/已删除 → 404）。
     *
     * <p>走 {@link ProjectPort#exists}（与 {@code ActorProjectRepository.findById} + {@code deleted=0}
     * 同口径）。控制器不再持有仓库；契约不抛业务异常，404 文案留在入口这一层。</p>
     *
     * @param projectId 项目 ID
     */
    private void requireProject(Long projectId) {
        if (!projectPort.exists(projectId)) {
            throw new BizException(404, "项目不存在或已删除");
        }
    }

    /**
     * Map 取字符串（null 安全）。
     *
     * @param body 请求体
     *
     * @param key 键
     *
     * @return 去空白后的字符串；缺失或空白时 {@code null}
     */
    private String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        String s = String.valueOf(body.get(key)).trim();
        return s.isEmpty() ? null : s;
    }
}
