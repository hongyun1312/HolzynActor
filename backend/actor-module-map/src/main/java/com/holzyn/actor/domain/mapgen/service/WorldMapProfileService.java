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

import com.holzyn.actor.domain.mapgen.algo.TerrainParams;
import com.holzyn.actor.domain.mapgen.config.MapGenProperties;
import com.holzyn.actor.domain.mapgen.model.MapProfile;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.util.WorldProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S0 世界档案：把世界观与地理设定翻译成「一组可解释的地理量 + 地标 + 禁忌清单」。
 *
 * <p><b>为什么这一阶段值得花一次 AI 调用</b>：地形本身是纯数学（噪声 + 侵蚀 + 水系），
 * 但如果「岛多狭长、山脊朝哪、海岸多碎、河有几条」全靠写死，每个世界观生成出来的都是同一座岛，
 * 换题材就穿帮。S0 做的事情是<b>把文字里的地理性格变成数字</b>，让同一套算法能长出
 * 「多雾多风的破碎海岛」也能长出「四周环山的河谷村」。</p>
 *
 * <p><b>兜底纪律（AI 挂掉也得出图）</b>：{@link MapGenProperties#isAiEnabled()} 关闭、AI 调用异常、
 * 输出非法 JSON、世界观缺失，四条路径全部回落到 {@link MapProfile#fallback}——它是确定性的
 * （同 seed 同参数），所以「AI 失败」不会让用户看到一张随机图，而是看到题材档的标准图。
 * 只有<b>真正解析成功</b>的 AI 输出才会进入 {@code aiGenerated=true} 分支。</p>
 *
 * <p><b>事务纪律</b>：本方法含秒级 AI 调用，<b>不得</b>带 {@code @Transactional}
 * （见 {@code AiCallOutsideTransactionTest}）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorldMapProfileService {

    /** AI 场景名（用量统计/调试面板着色用） */
    static final String SCENE = "world_map_profile";


    private final MapGenAiCaller ai;
    private final PromptCatalog promptCatalog;
    private final WorldSeedPort worldSeedPort;
    private final LocationQueryPort locationQueryPort;
    private final MapGenProperties props;

    /**
     * 生成世界档案（S0）。
     *
     * @param projectId 项目 ID
     * @param seed      种子（决定论：同种子同图）
     * @return 世界档案（AI 失败/关闭时为确定性兜底档案）
     */
    public MapProfile build(Long projectId, long seed) {
        int size = props.getSize();
        if (!props.isAiEnabled()) {
            log.info("[mapgen] S0 跳过 AI（mapgen.ai-enabled=false），使用海岛兜底档案");
            return MapProfile.fallback(seed, size);
        }
        String worldSetting = worldSettingText(projectId);
        String locations = locationsText(projectId);
        if (worldSetting.isBlank()) {
            log.info("[mapgen] S0 项目 {} 无世界观设定，使用海岛兜底档案", projectId);
            return MapProfile.fallback(seed, size);
        }
        try {
            long start = System.currentTimeMillis();
            String content = ai.content(projectId, prompt(projectId, worldSetting, locations, size));
            MapProfile parsed = parse(content, seed, size, worldSetting, sacredSites(projectId));
            log.info("[mapgen] S0 世界档案：map={}, genre={}, era={}, 海岸={}, {}ms",
                    parsed.mapName(), parsed.genreProfile(), parsed.eraLevel(), parsed.coastal(),
                    System.currentTimeMillis() - start);
            return parsed;
        } catch (Exception e) {
            log.warn("[mapgen] S0 世界档案生成失败，回落确定性兜底档案：{}", e.getMessage());
            return MapProfile.fallback(seed, size);
        }
    }

    // ==================== AI 调用 ====================

    /**
     * 拼提示词（模板渲染 + 占位符填充），重试与记账交给 {@link MapGenAiCaller}。
     */
    private MapGenAiCaller.Prompt prompt(Long projectId, String worldSetting, String locations, int size) {
        Long userId = ai.currentUserId();
        Map<String, Object> vars = new HashMap<>();
        vars.put("world_setting", worldSetting);
        vars.put("locations", locations.isBlank() ? "(no specific place has been set)" : locations);
        // The genre hint is taken from the world itself. It used to be a fixed "warm-toned healing island
        // town", which steered every world that did not spell out its own genre into one warm rural island.
        vars.put("genre_hint", "read the genre from the world setting, and follow the age and technology it declares");
        vars.put("size_meters", String.valueOf((int) Math.round(size * props.getMetersPerCell())));
        String systemPrompt = promptCatalog.systemMessage(userId, projectId,
                PromptCatalog.CODE_WORLD_MAP_PROFILE, PromptVars.fromMap(vars));
        String prompt = promptCatalog.render(userId, projectId,
                PromptCatalog.CODE_WORLD_MAP_PROFILE, PromptVars.fromMap(vars));
        return new MapGenAiCaller.Prompt(SCENE, systemPrompt, prompt,
                props.getTemperature(), props.getProfileMaxTokens());
    }

    // ==================== JSON → 档案 ====================

    /**
     * 解析 AI 输出为档案；任何字段缺失/越界都按「题材档默认值 + 夹取」处理，绝不抛异常。
     *
     * @param content AI 原文
     * @param seed    种子
     * @param size    边长
     * @return 档案（{@code aiGenerated=true}）
     * @throws Exception JSON 完全不可解析（由调用方回落兜底）
     */
    MapProfile parse(String content, long seed, int size) throws Exception {
        return parse(content, seed, size, "");
    }

    /**
     * 解析 AI 输出为档案；任何字段缺失/越界都按「题材档默认值 + 夹取」处理，绝不抛异常。
     *
     * <p>时代档优先取 AI 回声的 {@code eraLevel}，取不到就退回世界设定文本里声明的
     * {@code tech_level}。两者都没有时按 premodern 处理——宁可少画现代设施，也不让旧世界凭空长电梯楼。</p>
     *
     * @param content   AI 原文
     * @param seed      种子
     * @param size      边长
     * @param worldText 世界设定文本（用于兜底读取时代档，可空）
     *
     * @return 档案（{@code aiGenerated=true}）
     * @throws Exception JSON 完全不可解析（由调用方回落兜底）
     */
    MapProfile parse(String content, long seed, int size, String worldText) throws Exception {
        return parse(content, seed, size, worldText, List.of());
    }

    /**
     * 解析 AI 输出为档案；任何字段缺失/越界都按「题材档默认值 + 夹取」处理，绝不抛异常。
     *
     * <p>时代档优先取 AI 回声的 {@code eraLevel}，取不到就退回世界设定文本里声明的
     * {@code tech_level}。两者都没有时按 premodern 处理——宁可少画现代设施，也不让旧世界凭空长电梯楼。</p>
     *
     * <p>地形基线按 {@code genreProfile} 选：海岛档有湾有滩，其余（河谷/山村/平原城市）从无海的
     * 河谷基线起算。此前一律从海岛基线起算，于是内陆城市也长出码头、渔具棚与灯塔。</p>
     *
     * @param content     AI 原文
     * @param seed        种子
     * @param size        边长
     * @param worldText   世界设定文本（用于兜底读取时代档，可空）
     * @param sacredSites 世界自己写明的宗教场所名（可空）
     *
     * @return 档案（{@code aiGenerated=true}）
     * @throws Exception JSON 完全不可解析（由调用方回落兜底）
     */
    MapProfile parse(String content, long seed, int size, String worldText, List<String> sacredSites)
            throws Exception {
        JsonNode root = MapGenAiJson.read(content, null);
        String json = root.toString();
        String genre = text(root, "genreProfile", "");
        TerrainParams p = terrainBase(genre, seed, size);
        p.metersPerCell = props.getMetersPerCell();
        p.genreProfile = genre.isBlank() ? p.genreProfile : genre;
        // 海陆
        p.islandRadiusRatio = num(root, "islandRadiusRatio", 0.18, 1.05, p.islandRadiusRatio);
        p.elongation = num(root, "elongation", 0.70, 2.0, p.elongation);
        p.rotationDeg = num(root, "rotationDeg", 0, 360, p.rotationDeg);
        p.coastRoughness = num(root, "coastRoughness", 0, 1, p.coastRoughness);
        p.bays = (int) Math.round(num(root, "bays", 0, 5, p.bays));
        p.coastShelf = num(root, "coastShelf", 10, 120, p.coastShelf);
        // 地形
        p.reliefStrength = num(root, "reliefStrength", 0.2, 1.4, p.reliefStrength);
        p.reliefHeight = num(root, "reliefHeight", 0.12, 0.62, p.reliefHeight);
        p.elevationMeters = num(root, "elevationMeters", 30, 900, p.elevationMeters);
        p.peakCount = (int) Math.round(num(root, "peakCount", 0, 5, p.peakCount));
        p.peakHeight = num(root, "peakHeight", 0.05, 0.55, p.peakHeight);
        p.ridgeBearingDeg = num(root, "ridgeBearingDeg", 0, 360, p.ridgeBearingDeg);
        p.plainFraction = num(root, "plainFraction", 0, 0.9, p.plainFraction);
        p.plainRadius = num(root, "plainRadius", 0.10, 0.60, p.plainRadius);
        p.plainCenterX = num(root, "plainCenterX", 0, 1, p.plainCenterX);
        p.plainCenterZ = num(root, "plainCenterZ", 0, 1, p.plainCenterZ);
        // 聚落（S4 用 settleX/settleZ + townRadius；AI 只给「聚落在平原上」）
        p.settlementX = p.plainCenterX;
        p.settlementZ = p.plainCenterZ;
        p.settlementRadius = num(root, "settlementRadius", 0.08, 0.6, p.settlementRadius);
        // 水系
        p.riverCount = (int) Math.round(num(root, "riverCount", 0, 4, p.riverCount));
        p.lakeCount = (int) Math.round(num(root, "lakeCount", 0, 3, p.lakeCount));
        // 气候/植被
        p.temperature = num(root, "temperature", 0, 1, p.temperature);
        p.moisture = num(root, "moisture", 0, 1, p.moisture);
        p.forestBias = num(root, "forestBias", 0.3, 1.4, p.forestBias);
        p.beachWidth = num(root, "beachWidth", 1, 12, p.beachWidth);
        p.erosionStrength = num(root, "erosionStrength", 0, 0.5, p.erosionStrength);

        List<MapProfile.Landmark> marks = new ArrayList<>();
        JsonNode arr = root.path("landmarks");
        if (arr.isArray()) {
            for (JsonNode n : arr) {
                String name = text(n, "name", null);
                if (name == null || name.isBlank()) {
                    continue;
                }
                marks.add(new MapProfile.Landmark(name, text(n, "kind", "landmark"),
                        text(n, "sit", "聚落边缘"), text(n, "note", "")));
            }
        }
        // The era level decides which facility bans apply downstream, so it must never be blank when the
        // world itself declared one: the AI echo wins, the world setting is the fallback.
        String eraLevel = WorldProfile.normaliseLevel(text(root, "eraLevel", ""));
        if (eraLevel.isBlank()) {
            eraLevel = WorldProfile.levelOf(worldText);
        }
        if (eraLevel.isBlank()) {
            eraLevel = WorldProfile.LEVEL_PREMODERN;
        }
        List<String> forbidden = strings(root.path("forbidden"));
        boolean coastal = MapProfile.coastalOf(p.genreProfile);
        if (forbidden.isEmpty()) {
            // Era-aware defaults: a pre-modern world is told not to propose mains power at all, while a
            // modern one is not told to avoid telephones. Listing the wrong ones here is how the prompt
            // and the gate ended up pulling in opposite directions.
            forbidden = com.holzyn.actor.domain.mapgen.model.MapAssetBans.defaultsFor(eraLevel, coastal);
        }
        List<String> categories = new ArrayList<>();
        for (String raw : strings(root.path("allowedCategories"))) {
            // Canonicalise here as well: this list is handed onward to the asset stage, and an English
            // label that never matches the whitelist is worse than no list at all.
            String canonical = com.holzyn.actor.domain.mapgen.model.MapAssetBans.canonicalCategory(raw);
            if (!canonical.isEmpty() && !categories.contains(canonical)) {
                categories.add(canonical);
            }
        }
        if (categories.isEmpty()) {
            categories = MapProfile.DEFAULT_CATEGORIES;
        }
        return new MapProfile(text(root, "mapName", "未命名之地"),
                text(root, "genreProfile", p.genreProfile), text(root, "climate", null),
                text(root, "narrative", null), p, marks, forbidden, categories, json, true, eraLevel,
                sacredSites == null ? List.of() : List.copyOf(sacredSites));
    }

    // ==================== 地形基线与宗教场所 ====================

    /**
     * Terrain baseline for a landform.
     *
     * An island starts from bays and beaches; anything else starts from the river valley, which has
     * no sea at all. The model's own numbers still override relief, water count and climate, so one
     * inland baseline serves a plain city and a mountain hamlet alike.
     */
    private static TerrainParams terrainBase(String genre, long seed, int size) {
        return MapProfile.coastalOf(genre) ? TerrainParams.island(seed, size) : TerrainParams.riverValley(seed, size);
    }

    /**
     * Places of worship the world itself declares.
     *
     * The asset gate bans worship by default, so a world whose own place list names a shrine had it
     * deleted from the map. Reading the names here lets the gate tell "invented cult site" apart from
     * "the temple the setting says stands there".
     */
    private List<String> sacredSites(Long projectId) {
        List<String> out = new ArrayList<>();
        try {
            for (WorldLocationView loc : locationQueryPort.locationsOf(projectId)) {
                if (loc == null) {
                    continue;
                }
                if (isSacred(loc.name()) || isSacred(loc.type())) {
                    out.add(loc.name());
                }
            }
        } catch (RuntimeException e) {
            log.warn("[mapgen] 读取世界地点失败，宗教场所放行名单为空：{}", e.getMessage());
        }
        return out;
    }

    /** Tokens that mark a place as a site of worship, in the names a Chinese setting uses. */
    private static final List<String> SACRED_TOKENS = List.of(
            "庙", "祠", "寺", "庵", "道观", "教堂", "神殿", "神社", "祭坛", "庙宇", "经堂", "礼拜");

    /** Whether a name or type names a site of worship. */
    private static boolean isSacred(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String token : SACRED_TOKENS) {
            if (text.contains(token)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 上下文（世界观 + 地点） ====================

    /**
     * World setting text for the map profile prompt.
     *
     * Delegates to the shared digest instead of picking fields here. The earlier hand-assembled
     * version sent the history as its summary and dropped the rules section, which is where the
     * technology profile lives, so a world that declared mains power and multi-storey buildings
     * still produced a pre-industrial village layout. The digest cannot drop it: the profile sits in
     * the head, ahead of every section, and no budget tier clips the head.
     */
    private String worldSettingText(Long projectId) {
        return com.holzyn.actor.shared.util.WorldSettingDigest.render(
                worldSeedPort.latestSetting(projectId),
                com.holzyn.actor.shared.util.WorldSettingDigest.Budget.FULL);
    }

    /**
     * 已设定的地点清单（地名 + 类型 + 简介；不含坐标——坐标这阶段还没定）。
     */
    private String locationsText(Long projectId) {
        List<WorldLocationView> locations = locationQueryPort.locationsOf(projectId);
        if (locations.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (WorldLocationView loc : locations) {
            sb.append("- ").append(nvl(loc.name()))
                    .append("（类型：").append(nvl(loc.type())).append("）\n");
            String intro = nvl(loc.intro());
            if (!intro.isBlank()) {
                sb.append("  ").append(intro.replace('\n', ' ')).append('\n');
            }
        }
        return sb.toString().trim();
    }

    // ==================== 小工具 ====================

    /** 取字符串（缺失/空白 → 默认值）。 */
    private static String text(JsonNode n, String key, String def) {
        JsonNode v = n.path(key);
        if (v.isMissingNode() || v.isNull()) {
            return def;
        }
        String s = v.asText();
        return s == null || s.isBlank() ? def : s.trim();
    }

    /** 取数值并夹到 [lo,hi]（缺失/非数值 → 默认值）。 */
    private static double num(JsonNode n, String key, double lo, double hi, double def) {
        JsonNode v = n.path(key);
        double d = v.isNumber() ? v.asDouble() : def;
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            d = def;
        }
        return Math.max(lo, Math.min(hi, d));
    }

    /** 取字符串数组。 */
    private static List<String> strings(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr.isArray()) {
            for (JsonNode n : arr) {
                String s = n.asText();
                if (s != null && !s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }

    /** 空值兜底。 */
    private static String nvl(String s) {
        return s == null ? "" : s.trim();
    }
}
