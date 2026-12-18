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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.entity.ActorWorldFrame;
import com.holzyn.actor.domain.world.repository.ActorWorldFrameRepository;
import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.StoryAtmosphereService;
import com.holzyn.actor.domain.world.service.WeatherSwitchService;
import com.holzyn.actor.shared.dto.world.WeatherView;
import com.holzyn.actor.shared.port.world.WorldEnvironmentPort;

/**
 * 世界环境端口的过渡实现（随 world 构件收口）。
 *
 * <p><b>为什么「读旧值」在适配器里返回而不是让调用方先读</b>：见端口 Javadoc——读与写必须落在
 * 同一次调用里，否则「旧天气 → 新天气」的 diff 可能跨过另一个写者（天气切换任务）。
 * 适配器把 {@code getWeatherJson()} 的旧值在 {@code save} 之前取好，保证这对值属于同一次写入。</p>
 *
 * <p><b>为什么没帧时抛而不是返回 null</b>：{@code overrideWeather} 的语义是「就地覆盖一条既有帧」，
 * 无帧时覆盖无处可落。静默成功会让调用方以为天气已生效（而世界还没推进出帧），
 * 客户端看到的却是旧天气——这是最难排查的「假成功」。调用方按异常降级为「仅记日志」。</p>
 *
 * <p><b>为什么 {@code warmupContext} 允许服务缺席</b>：环境描写预生成是可选增强（未配置 AI 时
 * 整条链路关闭）。缺席时静默跳过，与 legacy 的 {@code if (environmentContextService != null)} 一致。</p>
 */
public class WorldEnvironmentPortAdapter implements WorldEnvironmentPort {

    /** 世界帧仓储（天气 JSON 的宿主） */
    private final ActorWorldFrameRepository frameRepository;

    /** 环境上下文服务（体感气温/润色预生成；可空） */
    private final EnvironmentContextService environmentContextService;

    /** 故事氛围缓存（可空） */
    private final StoryAtmosphereService storyAtmosphereService;

    /** 天气切换服务（可空：未装配天气子系统时切换按「无能力」拒绝） */
    private final WeatherSwitchService weatherSwitchService;

    /**
     * 构造器。
     *
     * @param frameRepository 世界帧仓储
     *
     * @param environmentContextService 环境上下文服务（可空）
     *
     * @param storyAtmosphereService 故事氛围服务（可空）
     *
     * @param weatherSwitchService 天气切换服务（可空）
     */
    public WorldEnvironmentPortAdapter(ActorWorldFrameRepository frameRepository,
                                       EnvironmentContextService environmentContextService,
                                       StoryAtmosphereService storyAtmosphereService,
                                       WeatherSwitchService weatherSwitchService) {
        this.frameRepository = frameRepository;
        this.environmentContextService = environmentContextService;
        this.storyAtmosphereService = storyAtmosphereService;
        this.weatherSwitchService = weatherSwitchService;
    }

    @Override
    public String activeWeatherJson(long projectId) {
        ActorWorldFrame frame = activeFrame(projectId);
        return frame == null ? null : frame.getWeatherJson();
    }

    @Override
    public String overrideWeather(long projectId, String weatherJson) {
        ActorWorldFrame frame = activeFrame(projectId);
        if (frame == null) {
            throw new IllegalStateException("尚无生效世界帧，无法覆盖天气（请先推进世界）");
        }
        String old = frame.getWeatherJson();
        frame.setWeatherJson(weatherJson);
        // 就地改写标记：对齐紧急更新语义，不新建帧（与 WeatherSwitchService 同口径）
        frame.setEmergency(1);
        frameRepository.save(frame);
        return old;
    }

    @Override
    public void warmupContext(long projectId, Long gameSecond) {
        if (environmentContextService == null) {
            return;
        }
        environmentContextService.warmupAsync(projectId, gameSecond);
    }

    @Override
    public void invalidateAtmosphere(long projectId) {
        if (storyAtmosphereService == null) {
            return;
        }
        storyAtmosphereService.invalidate(projectId);
    }

    @Override
    public String atmosphereOf(long projectId) {
        if (storyAtmosphereService == null) {
            return "";
        }
        String atmosphere = storyAtmosphereService.atmosphereOf(projectId);
        return atmosphere == null ? "" : atmosphere;
    }

    @Override
    public WeatherView switchWeather(long projectId, String condition) {
        if (weatherSwitchService == null) {
            throw new IllegalStateException("天气切换不可用（未装配 WeatherSwitchService）");
        }
        return weatherSwitchService.switchWeather(projectId, condition);
    }

    @Override
    public java.util.List<String> allowedWeatherConditions() {
        return java.util.List.copyOf(WeatherSwitchService.ALLOWED_CONDITIONS);
    }

    /**
     * 当前生效帧（{@code status=active} 的第一条；无则 {@code null}）。
     *
     * @param projectId 项目 ID
     *
     * @return 生效帧或 {@code null}
     */
    private ActorWorldFrame activeFrame(long projectId) {
        return frameRepository.findByProjectIdAndStatus(projectId, "active")
                .stream().findFirst().orElse(null);
    }
}
