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


/**
 * 世界环境契约（P41）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code ActorWorldFrame} + {@code EnvironmentContextService}）。
 * <b>谁消费</b>：unity（外部环境上报：天气就地覆盖 + 环境描写预生成）。</p>
 *
 * <p><b>要解决什么</b>：unity 通道此前直接持有 {@code ActorWorldFrameRepository} 并就地改写
 * {@code actor_world_frame.weather_json}——这是<b>跨模块写世界表</b>，同时违反 §7.1（表所有权）
 * 与 §8.1.4（单一写入口）。天气帧的写入本就在 world 域内（{@code WeatherSwitchService} 同语义），
 * unity 只该「上报」，不该知道帧长什么样。</p>
 *
 * <p><b>为什么 {@code overrideWeather} 要返回旧值</b>：调用方需要用「旧天气 → 新天气」的 diff
 * 触发环境刺激（NPC 感知天气变化）与事件正文。让调用方先读再写会多一次查询、且在两个调用之间
 * 可能有别的写者（天气切换任务）插入，导致 diff 与实际写入不是同一对值。把「读旧 + 写新」
 * 收进同一次调用，diff 的原子性与口径都归提供方。</p>
 *
 * <p><b>事务边界</b>：实现<b>不开事务</b>（§5.4 T2），必须落在调用方事务里——调用方若是
 * 「上报即生效」的短事务，则由它自己保证「改帧」和「写业务结果」同生共死。</p>
 *
 * <p><b>无帧语义</b>：世界还没推进出每日帧时，{@code activeWeatherJson} 返回 {@code null}，
 * {@code overrideWeather} 抛 {@code IllegalStateException}（现状是「仅记日志不落库」，
 * 由调用方按「无帧」降级，契约不提供静默成功）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P41；把「就地改 weather_json」收回 world 单一写入口")
public interface WorldEnvironmentPort {

    /**
     * 当前生效帧的天气 JSON（区域 → {condition, temperature, wind}）。
     *
     * @param projectId 项目 ID
     *
     * @return 天气 JSON；无生效帧时 {@code null}（不是空串）
     */
    String activeWeatherJson(long projectId);

    /**
     * 就地覆盖生效帧的天气 JSON（不新建帧；实现负责置紧急标记）。
     *
     * @param projectId 项目 ID
     *
     * @param weatherJson 新的天气 JSON（完整对象，调用方已合并未上报字段）
     *
     * @return 覆盖前的天气 JSON（无帧时实现抛 {@code IllegalStateException}）
     */
    String overrideWeather(long projectId, String weatherJson);

    /**
     * 预生成环境描写（体感气温/天气润色），供后续对话与感知直接取用。
     *
     * <p>实现必须<b>异步或快速返回</b>：该方法在环境上报的「提交后联动」里被调用，
     * 每次真实 AI 调用都要等到下一次 tick 才该阻塞。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒（{@code null}=由实现按世界时钟取）
     */
    void warmupContext(long projectId, Long gameSecond);

    /**
     * 失效世界氛围缓存（故事规划落库后调用，下一次注入重新取新氛围）。
     *
     * <p><b>为什么在环境端口</b>：氛围片段（故事规划产出的「世界氛围」）由 world 侧组装并缓存，
     * 与天气/环境描写同属「世界环境叙事」。写方（worldgen）只负责说「这一版变了」，
     * 缓存怎么存、失效粒度多大，都是 world 的实现细节。</p>
     *
     * @param projectId 项目 ID
     */
    void invalidateAtmosphere(long projectId);

    /**
     * 当前世界氛围片段（故事规划产出的「世界氛围」文本）。
     *
     * <p><b>为什么读侧也在这里</b>：{@code invalidateAtmosphere} 与它是同一份缓存的两端——
     * 失效方（worldgen）说「这一版变了」，读取方（事件润色）取「当前这一版」。若读取另开端口，
     * 缓存归属就说不清：谁负责在失效后重建、谁负责在无缓存时回源，两个契约各写一半必然分叉。
     * 读写在同一个 owner 的同一个端口，语义才是完整的。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 氛围片段；未生成/缓存空时为空串（不为 {@code null}）
     */
    String atmosphereOf(long projectId);

    /**
     * 把当前天气确定性切换为指定条件（沙盘干预用）。
     *
     * <p><b>为什么与 {@link #overrideWeather} 并存</b>：{@code overrideWeather} 的入参是<b>完整天气 JSON</b>
     * （外部时钟上报合并后的结果，调用方已经知道全部字段）；本方法的入参只是<b>一个条件词</b>
     * （「雨」「雪」），其余字段（温度/风/季节/日出日落）由 world 按当前帧与气候规则补齐。
     * 两者语义不同：一个是「我把整份天气算好了给你」，一个是「我要它下雨，你负责合理」。</p>
     *
     * <p><b>返回 {@code WeatherView} 而不是 JSON</b>：干预接口要把切换后的天气回显给前端，
     * 而这份视图是 world 自己产出的（季节/体感/日出日落都在 world 算），
     * 让调用方从 JSON 里再抠字段等于把字段位置变成字符串约定。</p>
     *
     * @param projectId 项目 ID
     *
     * @param condition 目标天气条件（{@code clear}/{@code rain}/{@code snow}…；可空=按当前帧推断）
     *
     * @return 切换后的天气视图（永不 {@code null}）
     */
    com.holzyn.actor.shared.dto.world.WeatherView switchWeather(long projectId, String condition);

    /**
     * 允许的天气条件词（{@code clear}/{@code rain}/{@code snow}…）。
     *
     * <p><b>为什么把白名单也放进契约</b>：干预入口要在<b>调用前</b>校验用户输入并给出可选项提示
     * （「不支持「雷暴」，可选：晴 / 雨 / 雪」）。白名单若留在实现类里，调用方只能两种选择：
     * 复制一份（两份必然分叉，用户会看到「提示里有、实际不支持」），或者放弃校验把非法值交给实现
     * （错误信息就变成实现细节的转述）。白名单是接口语义的一部分，理应随接口发布。</p>
     *
     * @return 不可变条件词列表（实现未装配时为空列表）
     */
    java.util.List<String> allowedWeatherConditions();
}
