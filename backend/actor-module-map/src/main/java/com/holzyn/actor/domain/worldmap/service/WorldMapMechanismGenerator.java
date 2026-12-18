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

package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.view.ContentLanguage;
import com.holzyn.actor.domain.worldmap.config.WorldMapProperties;
import com.holzyn.actor.domain.worldmap.model.MapCharacter;
import com.holzyn.actor.domain.worldmap.model.WorldMapHome;
import com.holzyn.actor.domain.worldmap.model.WorldMapHomeMember;
import com.holzyn.actor.domain.worldmap.model.WorldMapLayout;
import com.holzyn.actor.domain.worldmap.model.WorldMapPlacement;
import com.holzyn.actor.domain.worldmap.model.WorldMapRegion;
import com.holzyn.actor.domain.worldmap.model.WorldMapRoad;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * World map mechanism fallback generator, used when the AI path is off, unassembled or rejected (zero AI).
 *
 * Settlement shape, from the world data rather than from a random layout: a compact cluster with the public
 * core (ancestral hall, market, well, teahouse) in the middle, a residential ring around it, commerce along
 * the main road near the core, production land (fields, terraces, woods) on one outer side, landmarks
 * (archway, ferry, shrine) at the village edge, water features at the water, and a main street with branches
 * reaching each group of homes.
 *
 * One dwelling per person. The world has no household structure to group by: core characters are designed as
 * independent people and their kinship edges are capped by the relation check, so a grouping pass would put
 * siblings or a parent and child under one roof and contradict the design. A person's home is their own, and
 * a dwelling named after them.
 *
 * Determinism: angles and ownership derive from the name hash (same input, same output); jitter uses a fixed
 * seed.
 */
@Slf4j
@Component
public class WorldMapMechanismGenerator {

    /**
 * 确定性随机源（P150）：机制布局的抖动流唯一来源。
     *
     * <p><b>行为零变化</b>：原来方法体里 {@code new Random(seed)}，现在换成
     * {@link com.holzyn.actor.shared.kernel.DeterministicRandom#randomOf(long)}——两者逐位同序列，
     * 同一 seed 的布局与改造前完全一致（{@code WorldMapMechanismGeneratorTest} 的坐标断言即证据）。
     * 收益是「地图随机构造点」在编译期只剩一处，{@code RandomSourceGuardTest} 才可能归零。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
 * 构造器（确定性随机源改为构造注入；全仓构造点 3 处 = Spring + 2 个测试）。
     *
     * @param deterministicRandom 容器随机源
     */
    public WorldMapMechanismGenerator(
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.deterministicRandom = deterministicRandom;
    }

    /** 类型分档（环带比例 0=村心，1=村边） */
    private static final double BAND_CORE = 0.05;
    private static final double BAND_COMMERCIAL = 0.18;
    private static final double BAND_RESIDENTIAL = 0.32;
    private static final double BAND_CULTURAL = 0.62;
    private static final double BAND_PRODUCTION = 0.72;
    private static final double BAND_WATER = 0.80;
    private static final double BAND_GATE = 0.86;
    private static final double BAND_DEFAULT = 0.40;

    /** 各档半径（格=米，按 size/500 缩放后钳制） */
    private static final double R_CORE = 16;
    private static final double R_COMMERCIAL = 12;
    private static final double R_RESIDENTIAL = 20;
    private static final double R_CULTURAL = 13;
    private static final double R_PRODUCTION = 24;
    private static final double R_WATER = 12;
    private static final double R_GATE = 10;
    private static final double R_DEFAULT = 14;

    /** 河流缺省宽度（避让用） */
    private static final double DEFAULT_RIVER_WIDTH = 8.0;

    /** 住所离道路/河流中线的安全间距（格=米） */
    private static final double CLEARANCE = 4.0;

    // ==================== 主入口 ====================

    /**
     * Generates the layout (deterministic, zero AI).
     *
     * @param locations places, in order
     *
     * @param characters cast and residents
     *
     * @param sceneSize scene edge length
     *
     * @param seed random seed, reproducible
     *
     * @param style style copied to the layout
     *
     * @param props configuration
     *
     * @param riverPolylines river polylines to keep clear of, may be empty; each is [[x,z],...]
     *
     * @return layout with source=mechanism, shaped to pass the spatial rules of {@link WorldMapValidator}
     */
    public WorldMapLayout generate(List<WorldLocationView> locations, List<MapCharacter> characters,
                                   int sceneSize, long seed, String style, WorldMapProperties props,
                                   List<List<double[]>> riverPolylines) {
        return generate(locations, characters, sceneSize, seed, style, props, riverPolylines,
                ContentLanguage.DEFAULT);
    }

    /**
     * Generates the layout in a world language (deterministic, zero AI).
     *
     * <p>Every display string this generator writes - map name, street names, region sentences - used to be
     * Chinese, so an English world's map and perception text started with a Chinese prefix. The language is
     * resolved by the caller from the world setting, because the generator itself has no project context.
     *
     * @param locations places, in order
     *
     * @param characters cast and residents
     *
     * @param sceneSize scene edge length
     *
     * @param seed random seed, reproducible
     *
     * @param style style copied to the layout
     *
     * @param props configuration
     *
     * @param riverPolylines river polylines to keep clear of, may be empty; each is [[x,z],...]
     *
     * @param language world content language, null treated as Chinese
     *
     * @return layout with source=mechanism, shaped to pass the spatial rules of {@link WorldMapValidator}
     */
    public WorldMapLayout generate(List<WorldLocationView> locations, List<MapCharacter> characters,
                                   int sceneSize, long seed, String style, WorldMapProperties props,
                                   List<List<double[]>> riverPolylines, ContentLanguage language) {
        WorldMapLayout layout = new WorldMapLayout();
        layout.setSceneSize(sceneSize);
        layout.setStyle(style == null || style.isBlank() ? "village" : style);
        layout.setSeed(seed);
        layout.setSource("mechanism");
        boolean english = language == ContentLanguage.EN_US;
        layout.setMapName(english ? "World map (generated by rules)" : "世界地图（机制生成）");
        if (locations == null || locations.isEmpty()) {
            return layout;
        }

        double margin = props.getMargin();
        double gap = props.getRegionGap();
        double scale = Math.min(1.0, sceneSize / 500.0);
        double cx = sceneSize / 2.0;
        double cz = sceneSize / 2.0;
        Random rnd = deterministicRandom.randomOf(seed);

        // ==================== ① 地点分档 + 定位 ====================
        Map<Long, WorldMapRegion> regionByLoc = new LinkedHashMap<>();
        List<WorldMapRegion> coreRegions = new ArrayList<>();
        List<WorldMapRegion> commercialRegions = new ArrayList<>();
        for (WorldLocationView loc : locations) {
            WorldMapRegion r = new WorldMapRegion();
            r.setLocationId(loc.id());
            r.setName(loc.name());
            Band band = classify(loc);
            r.setBand(band.band);
            r.setRadius(clampRadius(band.radius * scale, props));
            double angle = angleOf(loc.name(), rnd);
            if (band == Band.GATE) {
                boolean south = loc.name() == null || loc.name().contains("牌坊") || loc.name().contains("门");
                double z = south ? sceneSize - margin : margin;
                double x = cx + (rnd.nextDouble() - 0.5) * 30 * scale;
                r.setCenterX(clamp(x, margin, sceneSize - margin));
                r.setCenterZ(clamp(z, margin, sceneSize - margin));
            } else if (band == Band.COMMERCIAL || band == Band.CORE) {
                int axisIdx = ((int) (angle / (Math.PI / 2))) % 4;
                double axis = axisIdx * Math.PI / 2;
                double a = axis + (rnd.nextDouble() - 0.5) * 0.6;
                double dist = (sceneSize / 2.0 - margin) * band.band;
                r.setCenterX(clamp(cx + Math.cos(a) * dist, margin, sceneSize - margin));
                r.setCenterZ(clamp(cz + Math.sin(a) * dist, margin, sceneSize - margin));
            } else {
                double dist = (sceneSize / 2.0 - margin) * band.band;
                r.setCenterX(clamp(cx + Math.cos(angle) * dist, margin, sceneSize - margin));
                r.setCenterZ(clamp(cz + Math.sin(angle) * dist, margin, sceneSize - margin));
            }
            r.setRegionDesc(regionDesc(loc, band, english));
            layout.getRegions().add(r);
            regionByLoc.put(loc.id(), r);
            if (band == Band.CORE) {
                coreRegions.add(r);
            } else if (band == Band.COMMERCIAL) {
                commercialRegions.add(r);
            }
        }

        // ② 重叠消解：往外推 + 半径收缩兜底（保证不重叠）
        resolveOverlaps(layout.getRegions(), margin, sceneSize, cx, cz, gap, props);

        // ==================== ③ 道路（主街贯穿 + 横街 + 支路） ====================
        List<WorldMapRoad> roads = new ArrayList<>();
        WorldMapRoad main = new WorldMapRoad();
        main.setName(english ? "Main street" : "主街");
        main.setWidth(5.0);
        main.getPath().add(new double[]{cx, margin});
        main.getPath().add(new double[]{cx, sceneSize - margin});
        roads.add(main);
        if (!commercialRegions.isEmpty() || !coreRegions.isEmpty()) {
            WorldMapRoad cross = new WorldMapRoad();
            cross.setName(english ? "Cross street" : "横街");
            cross.setWidth(4.0);
            cross.getPath().add(new double[]{margin, cz});
            cross.getPath().add(new double[]{sceneSize - margin, cz});
            roads.add(cross);
        }
        List<WorldMapRegion> branchSources = new ArrayList<>(commercialRegions);
        branchSources.addAll(coreRegions);
        int branchCount = 0;
        for (WorldMapRegion r : branchSources) {
            if (branchCount >= 4) {
                break;
            }
            double dx = r.getCenterX() - cx;
            double dz = r.getCenterZ() - cz;
            if (Math.hypot(dx, dz) < 25 * scale) {
                continue;
            }
            WorldMapRoad branch = new WorldMapRoad();
            branch.setName(r.getName() + (english ? " branch" : "支路"));
            branch.setWidth(2.5);
            if (Math.abs(dx) <= Math.abs(dz)) {
                branch.getPath().add(new double[]{cx, r.getCenterZ()});
                branch.getPath().add(new double[]{r.getCenterX(), r.getCenterZ()});
            } else {
                branch.getPath().add(new double[]{r.getCenterX(), cz});
                branch.getPath().add(new double[]{r.getCenterX(), r.getCenterZ()});
            }
            roads.add(branch);
            branchCount++;
        }
        layout.setRoads(roads);

        // ==================== ④ 建筑摆放 ====================
        for (WorldMapRegion r : layout.getRegions()) {
            layout.getPlacements().add(makePlacement(r, "main", rnd, english));
            if (r.getBand() == BAND_RESIDENTIAL) {
                layout.getPlacements().add(makePlacement(r, "annex", rnd, english));
            }
        }

        // ==================== ⑤ 住所（一人一屋 + 避让河/路） ====================
        buildHomes(layout, characters, regionByLoc, sceneSize, props, roads, riverPolylines, rnd);
        return layout;
    }

    // ==================== 住所生成（一人一屋） ====================

    /**
     * Places one dwelling per character.
     *
     * Dwellings sit on the residential ring around the core rather than inside one residential region, which
     * is how a real settlement grows. Each person takes an anchor angle on the ring, offset by the golden
     * angle so they spread evenly, and the spot avoids roads, rivers, already used positions and the minimum
     * spacing. The dwelling is named after its only resident.
     */
    private void buildHomes(WorldMapLayout layout, List<MapCharacter> characters,
                            Map<Long, WorldMapRegion> regionByLoc, int sceneSize, WorldMapProperties props,
                            List<WorldMapRoad> roads, List<List<double[]>> riverPolylines, Random rnd) {
        if (characters == null || characters.isEmpty()) {
            return;
        }
        List<WorldMapRegion> regions = layout.getRegions();
        if (regions.isEmpty()) {
            return;
        }
        double margin = props.getMargin();
        double cx = sceneSize / 2.0;
        double cz = sceneSize / 2.0;
        double ringR = (sceneSize / 2.0 - margin) * BAND_RESIDENTIAL;
        double homeMin = props.getHomeMinDistance();
        double phase = rnd.nextDouble() * Math.PI * 2;
        List<double[]> used = new ArrayList<>();
        int homeSeq = 0;
        for (MapCharacter owner : characters) {
            // Anchor on the direction of the owner's own place when known, otherwise the shared phase
            double anchorAngle;
            WorldMapRegion ownerRegion = null;
            if (owner.getLocationId() != null) {
                ownerRegion = regionByLoc.get(owner.getLocationId());
            }
            anchorAngle = ownerRegion != null
                    ? Math.atan2(ownerRegion.getCenterZ() - cz, ownerRegion.getCenterX() - cx)
                    : phase;
            double baseAngle = anchorAngle + 2 * Math.PI * homeSeq * 0.6180339887;
            double[] pos = findHomePos(baseAngle, owner.getRef(), used, homeMin, ringR, props, sceneSize,
                    roads, riverPolylines, rnd);
            used.add(pos);
            // Ownership: the region nearest the spot; the location id only has to exist, so reuse is fine
            WorldMapRegion belong = nearestRegion(regions, pos[0], pos[1]);

            WorldMapHome home = new WorldMapHome();
            home.setName(homeName(owner));
            home.setLocationId(belong.getLocationId());
            home.setPosX(pos[0]);
            home.setPosZ(pos[1]);
            home.setRoomLabel("正房");
            home.setRegion(belong.getRegionDesc() == null ? "村中" : belong.getRegionDesc());
            WorldMapHomeMember ownerMember = new WorldMapHomeMember();
            ownerMember.setCharacterRef(owner.getRef());
            ownerMember.setRole("户主");
            ownerMember.setRoomLabel("正房东间");
            ownerMember.setOwner(true);
            home.getMembers().add(ownerMember);
            layout.getHomes().add(home);
            homeSeq++;
        }
    }

    /** 距离 (x,z) 最近的区域（住所归属）。 */
    private WorldMapRegion nearestRegion(List<WorldMapRegion> regions, double x, double z) {
        WorldMapRegion best = regions.get(0);
        double bestD = Double.MAX_VALUE;
        for (WorldMapRegion r : regions) {
            double d = Math.hypot(r.getCenterX() - x, r.getCenterZ() - z);
            if (d < bestD) {
                bestD = d;
                best = r;
            }
        }
        return best;
    }

    /** 家名（居住者姓名 + 宅/家）。 */
    private String homeName(MapCharacter owner) {
        String name = owner.getName();
        if (name == null || name.isBlank()) {
            name = "无名氏";
        }
        String first = name.substring(0, 1);
        if (owner.isOwnerCandidate() && name.length() >= 2) {
            return first + "家大宅";
        }
        return name + "家";
    }

    /** 在民居环带上找住所坐标：角度微扰 + 半径微调扫描，避让已用点/道路/河流 + 间距约束。 */
    private double[] findHomePos(double baseAngle, String ref, List<double[]> used, double homeMin,
                                 double ringR, WorldMapProperties props, int sceneSize,
                                 List<WorldMapRoad> roads, List<List<double[]>> riverPolylines, Random rnd) {
        double margin = props.getMargin();
        double cx = sceneSize / 2.0;
        double cz = sceneSize / 2.0;
        // 确定性 ±0.5 rad 微扰（角色引用哈希派生）
        double jitter = ref == null ? 0 : (double) (ref.hashCode() & 0xFF) / 0xFF - 0.5;
        // 主扫描：角度微扰 + 半径微调，优先满足间距
        for (int attempt = 0; attempt < 24; attempt++) {
            double a = baseAngle + jitter * (attempt + 1);
            double r = ringR * (1.0 + ((attempt / 6) % 3) * 0.10 - 0.10);
            double x = clamp(cx + Math.cos(a) * r, margin, sceneSize - margin);
            double z = clamp(cz + Math.sin(a) * r, margin, sceneSize - margin);
            if (!placeOk(x, z, used, homeMin, roads, riverPolylines)) {
                continue;
            }
            return new double[]{x, z};
        }
        // 兜底：环带均匀扫角（只避路河，间距放宽），保证不落路
        for (int attempt = 0; attempt < 24; attempt++) {
            double a = baseAngle + attempt * (Math.PI * 2 / 24);
            double x = clamp(cx + Math.cos(a) * ringR, margin, sceneSize - margin);
            double z = clamp(cz + Math.sin(a) * ringR, margin, sceneSize - margin);
            boolean onRoad = false;
            for (WorldMapRoad road : roads) {
                if (WorldMapValidator.pointOnPolyline(x, z, road.getPath(), road.getWidth() / 2 + CLEARANCE)) {
                    onRoad = true;
                    break;
                }
            }
            if (onRoad) {
                continue;
            }
            boolean onRiver = false;
            if (riverPolylines != null) {
                for (List<double[]> river : riverPolylines) {
                    if (WorldMapValidator.pointOnPolyline(x, z, river, DEFAULT_RIVER_WIDTH / 2 + CLEARANCE)) {
                        onRiver = true;
                        break;
                    }
                }
            }
            if (onRiver) {
                continue;
            }
            return new double[]{x, z};
        }
        // 终极兜底：村心偏侧（半径减半），保证有返回值
        double x = clamp(cx + Math.cos(baseAngle) * ringR * 0.5, margin, sceneSize - margin);
        double z = clamp(cz + Math.sin(baseAngle) * ringR * 0.5, margin, sceneSize - margin);
        return new double[]{x, z};
    }

    private boolean placeOk(double x, double z, List<double[]> used, double homeMin,
                            List<WorldMapRoad> roads, List<List<double[]>> riverPolylines) {
        for (double[] u : used) {
            if (Math.hypot(u[0] - x, u[1] - z) < homeMin) {
                return false;
            }
        }
        for (WorldMapRoad road : roads) {
            if (WorldMapValidator.pointOnPolyline(x, z, road.getPath(), road.getWidth() / 2 + CLEARANCE)) {
                return false;
            }
        }
        if (riverPolylines != null) {
            for (List<double[]> river : riverPolylines) {
                if (WorldMapValidator.pointOnPolyline(x, z, river, DEFAULT_RIVER_WIDTH / 2 + CLEARANCE)) {
                    return false;
                }
            }
        }
        return true;
    }

    // ==================== 内部工具 ====================

    private WorldMapPlacement makePlacement(WorldMapRegion r, String kind, Random rnd, boolean english) {
        WorldMapPlacement p = new WorldMapPlacement();
        if ("annex".equals(kind)) {
            p.setName(r.getName() + (english ? " houses" : "民居"));
        } else {
            p.setName(r.getName());
        }
        p.setCategory(categoryOf(r.getName()));
        p.setPosX(r.getCenterX() + (rnd.nextDouble() - 0.5) * r.getRadius() * 0.6);
        p.setPosZ(r.getCenterZ() + (rnd.nextDouble() - 0.5) * r.getRadius() * 0.6);
        p.setRotY(rnd.nextDouble() * Math.PI * 2);
        p.setLocationId(r.getLocationId());
        return p;
    }

    /** 地点分档。 */
    private Band classify(WorldLocationView loc) {
        String s = (loc.name() == null ? "" : loc.name()) + (loc.type() == null ? "" : loc.type());
        if (containsAny(s, "渡口", "埠", "码头", "桥", "河")) {
            return Band.WATER;
        }
        if (containsAny(s, "牌坊", "寨门", "村门", "门楼")) {
            return Band.GATE;
        }
        if (containsAny(s, "田", "地", "林", "坡", "塘", "渔", "场", "园", "磨")) {
            return Band.PRODUCTION;
        }
        if (containsAny(s, "庙", "观", "寺", "塔", "书院", "学堂", "塾", "祠")) {
            return Band.CULTURAL;
        }
        if (containsAny(s, "祠堂", "集市", "市集", "广场", "水井", "老井", "亭", "茶馆", "酒馆", "酒楼")) {
            return Band.CORE;
        }
        if (containsAny(s, "医", "药", "铁匠", "铺", "店", "摊", "粮", "布", "当", "客栈")) {
            return Band.COMMERCIAL;
        }
        if (containsAny(s, "居", "宅", "家", "屋", "院", "巷", "坊", "街")) {
            return Band.RESIDENTIAL;
        }
        return Band.DEFAULT;
    }

    /** Region sentence for perception and dialogue material, in the world language. */
    private String regionDesc(WorldLocationView loc, Band band, boolean english) {
        String name = loc.name() == null ? "" : loc.name();
        String intro = loc.intro() == null ? "" : loc.intro().trim();
        String base = intro.isEmpty() ? name + (english ? " area" : "一带") : intro;
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }
        // Neutral words: this generator runs for every world when the AI structure map fails, and a
        // town of forty thousand should not come back as "inside the village, on the village edge".
        if (english) {
            String region = switch (band) {
                case CORE -> "the centre of town";
                case COMMERCIAL -> "along the high street";
                case RESIDENTIAL -> "the residential lanes";
                case CULTURAL -> "the high ground";
                case PRODUCTION -> "the outskirts";
                case WATER -> "the riverside";
                case GATE -> "the entrance";
                default -> "the town";
            };
            return region + ", " + base;
        }
        String region = switch (band) {
            case CORE -> "中心区";
            case COMMERCIAL -> "沿街";
            case RESIDENTIAL -> "民居区";
            case CULTURAL -> "高地";
            case PRODUCTION -> "外围";
            case WATER -> "河畔";
            case GATE -> "入口";
            default -> "区内";
        };
        return region + "，" + base;
    }

    /** 摆放类别（渲染分类）。 */
    private String categoryOf(String name) {
        String s = name == null ? "" : name;
        if (containsAny(s, "医", "药")) {
            return "clinic";
        }
        if (containsAny(s, "铺", "店", "摊", "粮", "布", "当")) {
            return "store";
        }
        if (containsAny(s, "祠", "庙", "观", "寺", "塔")) {
            return "temple";
        }
        if (containsAny(s, "田", "地", "林", "坡", "塘", "园")) {
            return "field";
        }
        if (containsAny(s, "牌坊", "门", "渡", "桥")) {
            return "landmark";
        }
        if (containsAny(s, "居", "宅", "家", "屋", "院", "巷", "坊", "街")) {
            return "residence";
        }
        return "building";
    }

    /** 角度（名称哈希确定性派生）。 */
    private double angleOf(String name, Random rnd) {
        if (name == null || name.isBlank()) {
            return rnd.nextDouble() * Math.PI * 2;
        }
        return (double) (name.hashCode() & Integer.MAX_VALUE) / Integer.MAX_VALUE * Math.PI * 2;
    }

    /** 重叠消解：往外推 + 半径收缩兜底（保证最终不重叠）。 */
    private void resolveOverlaps(List<WorldMapRegion> regions, double margin, int sceneSize,
                                 double cx, double cz, double gap, WorldMapProperties props) {
        boolean changed = true;
        int rounds = 0;
        while (changed && rounds++ < 24) {
            changed = false;
            for (int i = 0; i < regions.size(); i++) {
                for (int j = i + 1; j < regions.size(); j++) {
                    WorldMapRegion a = regions.get(i);
                    WorldMapRegion b = regions.get(j);
                    if (!WorldMapValidator.regionsOverlap(a, b, gap)) {
                        continue;
                    }
                    double dx = b.getCenterX() - cx;
                    double dz = b.getCenterZ() - cz;
                    double len = Math.hypot(dx, dz);
                    if (len < 1) {
                        len = 1;
                        dx = 1;
                        dz = 0;
                    }
                    double cur = Math.hypot(a.getCenterX() - b.getCenterX(), a.getCenterZ() - b.getCenterZ());
                    double push = (a.getRadius() + b.getRadius() + gap) - cur + 2;
                    double nx = b.getCenterX() + dx / len * push;
                    double nz = b.getCenterZ() + dz / len * push;
                    if (nx > margin && nx < sceneSize - margin && nz > margin && nz < sceneSize - margin) {
                        b.setCenterX(nx);
                        b.setCenterZ(nz);
                        changed = true;
                    }
                }
            }
        }
        // 半径收缩兜底：仍重叠 → 收缩 b 半径（≥ 最小半径）
        for (int i = 0; i < regions.size(); i++) {
            for (int j = i + 1; j < regions.size(); j++) {
                WorldMapRegion a = regions.get(i);
                WorldMapRegion b = regions.get(j);
                if (!WorldMapValidator.regionsOverlap(a, b, gap)) {
                    continue;
                }
                double d = Math.hypot(a.getCenterX() - b.getCenterX(), a.getCenterZ() - b.getCenterZ());
                double maxB = d - gap - a.getRadius();
                b.setRadius(Math.max(props.getMinRegionRadius(), Math.min(b.getRadius(), maxB)));
            }
        }
    }

    private boolean containsAny(String s, String... keywords) {
        for (String kw : keywords) {
            if (s.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private double clampRadius(double r, WorldMapProperties props) {
        return Math.max(props.getMinRegionRadius(), Math.min(props.getMaxRegionRadius(), r));
    }

    /** 地点分档枚举。 */
    private enum Band {
        CORE(BAND_CORE, R_CORE),
        COMMERCIAL(BAND_COMMERCIAL, R_COMMERCIAL),
        RESIDENTIAL(BAND_RESIDENTIAL, R_RESIDENTIAL),
        CULTURAL(BAND_CULTURAL, R_CULTURAL),
        PRODUCTION(BAND_PRODUCTION, R_PRODUCTION),
        WATER(BAND_WATER, R_WATER),
        GATE(BAND_GATE, R_GATE),
        DEFAULT(BAND_DEFAULT, R_DEFAULT);

        final double band;
        final double radius;

        Band(double band, double radius) {
            this.band = band;
            this.radius = radius;
        }
    }
}
