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

package com.holzyn.actor.domain.mapgen.service;

import com.holzyn.actor.domain.mapgen.algo.MapPlacer;
import com.holzyn.actor.domain.mapgen.config.MapGenProperties;
import com.holzyn.actor.domain.mapgen.entity.ActorWorldMap;
import com.holzyn.actor.domain.mapgen.model.WorldMapBrief;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.mapgen.service.MapBundleQueryService;
import com.holzyn.actor.domain.mapgen.service.MapPersistService;

/**
 * 地图布局<b>确定性</b>回归（交付判据：同一颗种子 → 同一个布局哈希）。
 *
 * <p><b>为什么这条断言必须存在</b>： 把地图模块从「靠 Spring 上下文 + 数据库 + AI 才能跑」
 * 变成了一个<b>可以单独验证</b>的插件。插件化的第一验收不是「能启动」，而是
 * <b>「同样的输入给同样的输出」</b>——否则任何一次重构都无法证明「我只改了结构，没改行为」：
 * AI 有温度、数据库有自增 ID、上下文有装配顺序，三者都会掩盖真实差异。所以这里把
 * {@code mapgen.ai-enabled=false} 的离线管线跑两遍，对落位结果取哈希：</p>
 * <ul>
 *   <li><b>零 AI</b>：{@code ai-enabled=false} 时 S0/S2/S3 直接走确定性兜底；</li>
 *   <li><b>零 Spring</b>：所有协作者都是 mock，构造器直连；</li>
 *   <li><b>零 DB</b>：落库走 {@code MapPersistService} 的 mock，哈希取自落库参数而不是数据库。</li>
 * </ul>
 *
 * <p><b>哈希覆盖什么</b>：要素（code/x/z/rot/尺寸/楼层/门位/分类/住户数）+ 道路（code/等级/宽度/
 * 中心线折线）+ 田块分组。这些正是「玩家肉眼看到的布局」的全部组成；只要其中任何一项
 * 受随机源污染，两遍哈希就会分叉。</p>
 */
class MapLayoutDeterminismTest {

    /** 与 {@code MapgenConnectivityTest} / {@code MapGenPipelineOfflineTest} 同一颗种子（可横向对照）。 */
    private static final long SEED = 20261016L;

    /** 测试边长必须与线上一致（1024）：算法内部尺度常量按「1 公里见方的镇子」标定。 */
    private static final int SIZE = 1024;

    /**
     * 主断言：同种子跑两遍，布局哈希必须逐字符相同。
     */
    @Test
    @DisplayName("同种子两次离线生成：布局哈希完全一致")
    void sameSeedProducesSameLayoutHash() {
        String first = layoutHash(runOfflinePipeline());
        String second = layoutHash(runOfflinePipeline());

        assertEquals(first, second, "同一颗种子两次生成的布局哈希必须一致（否则管线里藏了非确定性随机源）");
        assertFalse(first.isBlank(), "哈希不能为空串（空布局不是「确定性」，是管线没跑）");
    }

    /**
     * 反向对照：换一颗种子必须换一个哈希。
     *
     * <p>没有这条，上面那条可以被「两遍都返回同一个空布局」蒙混过关——确定性断言必须配一个
     * 「确实会变」的反例，否则它只是在测常量。</p>
     */
    @Test
    @DisplayName("换种子：布局哈希必须变化（反例，防止「确定性」退化成常量）")
    void differentSeedChangesLayoutHash() {
        String base = layoutHash(runOfflinePipeline());
        String other = layoutHash(runOfflinePipeline(SEED + 1));

        assertNotEquals(base, other, "换种子后哈希仍相同，说明种子没有真正参与生成");
    }

    // ==================== 离线管线 ====================

    /**
     * 跑一遍离线管线（S0→S5，AI 关闭）并取回落位结果。
     *
     * @return 落位结果
     */
    private MapPlacer.Result runOfflinePipeline() {
        return runOfflinePipeline(SEED);
    }

    /**
     * 跑一遍离线管线并捕获 {@code savePlacement} 的参数。
     *
     * @param seed 种子
     *
     * @return 落位结果
     */
    private MapPlacer.Result runOfflinePipeline(long seed) {
        MapGenProperties props = new MapGenProperties();
        props.setAiEnabled(false);
        props.setSize(SIZE);
        props.setMetersPerCell(1.0);

        MapPersistService persist = mock(MapPersistService.class);
        MapArtifactStore artifacts = mock(MapArtifactStore.class);
        MapGenProgressHub hub = mock(MapGenProgressHub.class);
        MapBundleQueryService query = mock(MapBundleQueryService.class);

        // 三个阶段服务共用同一份「AI 关闭」配置：build() 第一时间返回确定性兜底，
        // 因此它们身上的 AI 依赖可以是 mock（永不被调用）。
        MapGenAiCaller aiCaller = new MapGenAiCaller(mock(AiGateway.class), mock(UsageMeter.class),
                mock(IdentityPort.class), mock(TraceContextPort.class), props);
        WorldMapProfileService profileSvc = new WorldMapProfileService(aiCaller,
                mock(PromptCatalog.class), mock(WorldSeedPort.class), mock(LocationQueryPort.class), props);
        MapAssetPolicyService assetSvc = new MapAssetPolicyService(aiCaller, mock(PromptCatalog.class), props);
        MapRoadPlanService roadSvc = new MapRoadPlanService(aiCaller, mock(PromptCatalog.class), props);

        // S0b 契约：离线跑直接给「通用兜底契约」（只含户数，不含任何世界观内容）
        MapBriefService briefSvc = mock(MapBriefService.class);
        when(briefSvc.build(any(), anyLong())).thenReturn(WorldMapBrief.genericFallback(12));

        Long projectId = 1L;
        Long mapId = 7L;
        ActorWorldMap row = new ActorWorldMap();
        row.setId(mapId);
        row.setProjectId(projectId);
        row.setSeed(seed);
        row.setSize(SIZE);
        row.setMetersPerCell(1.0);
        row.setStatus(ActorWorldMap.STATUS_RUNNING);
        when(persist.findMap(mapId)).thenReturn(row);
        try {
            when(artifacts.writeTerrain(any(), any())).thenReturn(mapId + "/terrain.png");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        when(persist.loadProfile(mapId)).thenReturn(null);
        when(persist.loadAssetTypes(mapId)).thenReturn(null);

        MapGenOrchestrator orchestrator = new MapGenOrchestrator(props, profileSvc, briefSvc, assetSvc, roadSvc,                persist, artifacts, hub, query,
                mock(MapRoutineService.class),
                mock(WorldRuntimePort.class));
        orchestrator.run(mapId, projectId, 0);

        ArgumentCaptor<MapPlacer.Result> cap = ArgumentCaptor.forClass(MapPlacer.Result.class);
        verify(persist).savePlacement(any(), cap.capture());
        // 防御：管线若在落库前就失败，退化为「空布局」会让上面的哈希断言变得没有意义
        assertFalse(cap.getValue().features().isEmpty(), "离线管线必须产出要素");
        return cap.getValue();
    }

    // ==================== 哈希 ====================

    /**
     * 布局哈希：对「看得见的布局」取 SHA-256。
     *
     * <p>所有浮点都按固定小数位格式化（{@link Locale#ROOT}），避免「同一数值不同字符串」造成的假分叉。</p>
     *
     * @param result 落位结果
     *
     * @return 十六进制摘要
     */
    private static String layoutHash(MapPlacer.Result result) {
        StringBuilder sb = new StringBuilder();
        for (MapPlacer.PlacedFeature f : result.features()) {
            sb.append("F|").append(f.code()).append('|').append(f.category()).append('|').append(f.assetCode())
                    .append('|').append(fmt(f.x())).append(',').append(fmt(f.z()))
                    .append('|').append(fmt(f.w())).append('x').append(fmt(f.d()))
                    .append('|').append(fmt(f.rot())).append('|').append(f.floors())
                    .append('|').append(fmt(f.doorX())).append(',').append(fmt(f.doorZ()))
                    .append('|').append(f.residency()).append('\n');
        }
        for (MapPlacer.RoadSpec r : result.roads()) {
            sb.append("R|").append(r.code()).append('|').append(r.grade()).append('|').append(fmt(r.width()))
                    .append('|').append(r.surface()).append('|');
            for (double[] p : r.pathMeters()) {
                sb.append(fmt(p[0])).append(',').append(fmt(p[1])).append(' ');
            }
            sb.append('\n');
        }
        for (MapPlacer.PlacedGroup g : result.groups()) {
            sb.append("G|").append(g.code()).append('|').append(g.kind())
                    .append('|').append(fmt(g.cx())).append(',').append(fmt(g.cz()))
                    .append('|').append(fmt(g.radius())).append('\n');
        }
        return sha256(sb.toString());
    }

    /** 固定 4 位小数的根 Locale 格式化（哈希必须与运行环境的默认 Locale 无关）。 */
    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.4f", v);
    }

    /** SHA-256 十六进制摘要。 */
    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
