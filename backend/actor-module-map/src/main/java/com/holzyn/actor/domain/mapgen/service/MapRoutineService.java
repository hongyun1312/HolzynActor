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

import com.holzyn.actor.domain.mapgen.algo.MapEraNaming;
import com.holzyn.actor.domain.mapgen.algo.MapPlacer;
import com.holzyn.actor.domain.mapgen.entity.ActorNpcRoutine;
import com.holzyn.actor.domain.worldmap.entity.ActorHomeMember;
import com.holzyn.actor.domain.worldmap.entity.ActorNpcHome;
import com.holzyn.actor.domain.worldmap.repository.ActorHomeMemberRepository;
import com.holzyn.actor.domain.worldmap.repository.ActorNpcHomeRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.WorldProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色日程生成：把「世界数据里的角色」排进「地图上的落点」，得到一天的行程锦点。
 *
 * <p><b>为什么这是「让角色像真人」的关键一步</b>：地图落位完成时，角色只知道自己家在哪
 * （{@code actor_npc_home.pos}）。但真人不是一直待在家里——他天亮出门、去码头/田里/铺子干活、
 * 中午回家吃饭、傍晚去集市或井台、天黑回家睡觉。没有这张时间表，地图上就只有一个不动的点；
 * 有了它，前端按世界时钟插值，就能看到角色真的在村子里走来走去。</p>
 *
 * <p><b>为什么不用 AI 生成行程</b>：一天的结构（睡眠 8 小时、两餐、上午下午各一段劳作）
 * 是跨文化高度稳定的常量，用程序排既稳定又可复现；AI 的用处是「今天为什么提前收工」
 * 这类运行期事件，那是事件层的事。另外 12 个角色 × 10 段 = 120 段，AI 生成反而容易漏段/撞时间。</p>
 *
 * <p><b>落点从哪来</b>：全部来自 S4 落位结果——{@code homeRef} 找主屋、{@code key=pier/well/shop/…}
 * 找设施、{@code kind=field} 找条田。角色职业来自 {@code actor_profile.occupation}，
 * 家庭角色（户主/配偶/子女/老人）来自 {@code actor_home_member.role}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MapRoutineService {

    /** JSON 读语义字段用。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final CharacterQueryPort characterQueryPort;
    private final ActorNpcHomeRepository homeRepository;
    private final ActorHomeMemberRepository homeMemberRepository;

    /** 一个落点（米）。 */
    private record Spot(String kind, String name, String featureCode, double x, double z) {
    }

    /**
     * 生成某张图上全部角色的日程。
     *
     * @param projectId 项目 ID
     * @param mapId     地图 ID
     * @param features  S4 落位结果（带语义 JSON）
     * @param eraLevel  世界声明的时代档（决定日程用词与「没有职业的人该去哪儿」）
     * @return 日程段（已按角色、时间排序）
     */
    public List<ActorNpcRoutine> build(Long projectId, Long mapId,
                                       List<MapPlacer.PlacedFeature> features, String eraLevel) {
        List<ActorNpcRoutine> out = new ArrayList<>();
        if (features == null || features.isEmpty()) {
            return out;
        }
        Map<String, Spot> homes = new LinkedHashMap<>();
        List<Spot> fields = new ArrayList<>();
        Map<String, Spot> facilities = new HashMap<>();
        Spot plaza = null;
        Spot pier = null;
        for (MapPlacer.PlacedFeature f : features) {
            String kind = f.kind();
            if ("pier".equals(kind)) {
                pier = new Spot("shore", f.name(), f.code(), f.x(), f.z());
                continue;
            }
            if ("plaza".equals(kind)) {
                if (plaza == null) {
                    plaza = new Spot("market", f.name(), f.code(), f.x(), f.z());
                }
                continue;
            }
            if ("field".equals(kind)) {
                JsonNode fsem = semantic(f.semanticJson());
                // 宅边菜园算「某户人家的地」，不是可以随便下地的田；把它当工作地会让别人家的菜园
                // 变成全村的田（「林宝治在陈家老宅·小菜园干活」）。
                if (fsem == null || !fsem.path("garden").asBoolean(false)) {
                    fields.add(new Spot("field", f.name(), f.code(), f.x(), f.z()));
                }
                continue;
            }
            if (!"building".equals(kind)) {
                continue;
            }
            JsonNode sem = semantic(f.semanticJson());
            if (sem == null) {
                continue;
            }
            String homeRef = sem.path("homeRef").asText("");
            if (!homeRef.isBlank()) {
                homes.putIfAbsent(homeRef, new Spot("home", f.name(), f.code(), f.x(), f.z()));
            }
            String key = sem.path("key").asText("");
            if (!key.isBlank()) {
                facilities.putIfAbsent(key, new Spot("work", f.name(), f.code(), f.x(), f.z()));
            }
        }
        if (plaza == null) {
            plaza = facilities.getOrDefault("well", homes.isEmpty() ? null
                    : homes.values().iterator().next());
        }
        if (pier == null) {
            pier = facilities.get("boathouse");
        }
        List<Spot> publics = publicSpots(facilities, plaza, pier);

        List<ActorNpcHome> homeRows;
        List<ActorHomeMember> members;
        Map<Long, CharacterProfileView> chars = new HashMap<>();
        try {
            homeRows = homeRepository.findByProjectIdOrderByIdAsc(projectId);
            members = homeMemberRepository.findByProjectIdOrderByHomeIdAscIdAsc(projectId);
            for (CharacterProfileView c : characterQueryPort.profilesOfProject(projectId)) {
                chars.put(c.characterId(), c);
            }
        } catch (Exception e) {
            log.warn("[mapgen] 生成日程时读取角色/住所失败：{}", e.getMessage());
            return out;
        }
        Map<Long, List<ActorHomeMember>> byHome = new HashMap<>();
        for (ActorHomeMember m : members) {
            byHome.computeIfAbsent(m.getHomeId(), k -> new ArrayList<>()).add(m);
        }
        int built = 0;
        for (ActorNpcHome home : homeRows) {
            Spot homeSpot = homes.get(String.valueOf(home.getId()));
            if (homeSpot == null) {
                // 这户没有落成主屋（地形放不下/契约缺口）——没法给「家」这个落点，跳过
                continue;
            }
            List<ActorHomeMember> hs = byHome.getOrDefault(home.getId(), List.of());
            for (ActorHomeMember m : hs) {
                CharacterProfileView ch = parseRef(m.getCharacterRef(), chars);
                String name = ch != null && ch.name() != null && !ch.name().isBlank()
                        ? ch.name() : home.getName() + "的家人";
                String ref = m.getCharacterRef();
                if (ref == null || ref.isBlank()) {
                    continue;
                }
                Spot work = workplace(ch, m, facilities, fields, pier, plaza, homeSpot, eraLevel);
                out.addAll(dayOf(mapId, projectId, ref, name, homeSpot, work, plaza, pier, m,
                        fields, homeSpot, hashOf(ref), publics, eraLevel));
                built++;
            }
        }
        log.info("[mapgen] 日程生成：{} 户 / {} 个角色 / {} 段（map={}）",
                homeRows.size(), built, out.size(), mapId);
        return out;
    }

    /**
     * 排一个角色的一天。
     *
     * <p>时刻不是硬编码整齐划一：每个人按 ref 哈希抖动 ±20 分钟，早上「谁先起」、晚上
     * 「谁最后睡」都不一样——真实村落的早晨从来不是全村同时开门的。</p>
     */
    private List<ActorNpcRoutine> dayOf(Long mapId, Long projectId, String ref, String name,
                                        Spot home, Spot work, Spot plaza, Spot pier,
                                        ActorHomeMember member, List<Spot> fields,
                                        Spot homeSpot, int seed, List<Spot> publics,
                                        String eraLevel) {
        // 个体相位：同一聚落的人不能同一刻起床、上工、收工、就寝。
        // 每人按稳定种子取一个 ±90 分钟的相位，铺在「可自由支配」的段落上；三餐与晌午办事属于
        // 村落的共同节奏，只做 ±20 分钟错峰——把「全村同一分钟」摊成「前后一两个钟头」。
        // 段落之间用「相对锚点」串起来（起床→上工→…→就寝），相位再大也不会出现时序倒挂。
        int phase = Math.floorMod(seed * 37, 181) - 90;
        int mealPhase = Math.floorMod(seed * 11, 41) - 20;
        int wake = clampMinute(330 + phase + spread(seed, 1, 8));
        int workStart = clampMinute(wake + 120 + spread(seed, 2, 10));
        int noon = clampMinute(720 + mealPhase);
        int workAgain = clampMinute(noon + 80 + spread(seed, 3, 10));
        int errand = clampMinute(990 + phase / 2 + spread(seed, 4, 8));
        int dinner = clampMinute(1110 + mealPhase);
        int social = clampMinute(dinner + 60 + spread(seed, 5, 10));
        int sleep = clampMinute(social + 90 + Math.floorMod(seed * 29, 81));

        // 1.1.3-beta.1 · T8：一天里真正去过的地方不能只有「家 + 干活地 + 广场」三处。
        // 真机实测 3.38 个游戏日里，NPC 只在 2~3 个地点之间往复——不是日程段数不够，
        // 是每个段的落点都取自同一小撮固定对象。这里给三个公共时段各派一个
        // 按 seed 轮转的独立落点：上午打水/买东西去 A、下午办事去 B、傍晚串门去 C，
        // 不同角色 A/B/C 不同，于是同一个村子里的人在不同时间出现在不同地方。
        Spot midday = pick(publics, seed, 1);
        Spot afternoon = pick(publics, seed, 5);
        Spot evening = pick(publics, seed, 9);

        List<ActorNpcRoutine> out = new ArrayList<>();
        add(out, mapId, projectId, ref, name, 0, wake, home, "sleep", "睡觉", true);
        add(out, mapId, projectId, ref, name, wake, workStart, home, "chores",
                pickVariant(seed, 11, MapEraNaming.routineVariants("morning", eraLevel)), false);
        add(out, mapId, projectId, ref, name, workStart, noon, work, activity(work),
                label(work, plaza, name, eraLevel), false);
        // 晌午头上去办一趟事（顺路，不是所有人都在同一刻）
        add(out, mapId, projectId, ref, name, noon, noon + 25, midday == null ? home : midday,
                "errand", pickVariant(seed, 12, MapEraNaming.routineVariants("noon", eraLevel)), false);
        add(out, mapId, projectId, ref, name, noon + 25, workAgain, home, "meal",
                pickVariant(seed, 13, "回家吃午饭", "回去吃口热的", "回家扒两口饭"), true);
        add(out, mapId, projectId, ref, name, workAgain, errand, work, activity(work),
                label(work, plaza, name, eraLevel), false);
        if (sleep - social > 120) {
            Spot market = plaza == null ? home : plaza;
            // 下午的「办事」与傍晚的「串门」刻意用两个不同落点：同一天里走过的地方更多，
            // 重访判据（坐标 + 地点 + 可达候选清单）也才有真正的往返可测。
            add(out, mapId, projectId, ref, name, errand, errand + 45,
                    afternoon == null ? market : afternoon, "errand",
                    pickVariant(seed, 14, MapEraNaming.routineVariants("afternoon", eraLevel)), false);
            add(out, mapId, projectId, ref, name, errand + 45, dinner, market, "errand",
                    pickVariant(seed, 15, MapEraNaming.routineVariants("evening", eraLevel)), false);
            add(out, mapId, projectId, ref, name, dinner, social, home, "meal",
                    pickVariant(seed, 16, "吃晚饭", "回家吃晚饭"), true);
            add(out, mapId, projectId, ref, name, social, social + 40,
                    evening == null ? socialSpot(plaza, home) : evening, "chat",
                    pickVariant(seed, 17, MapEraNaming.routineVariants("chat", eraLevel)), false);
            add(out, mapId, projectId, ref, name, social + 40, sleep, socialSpot(plaza, home),
                    "chat", pickVariant(seed, 18, MapEraNaming.routineVariants("chat", eraLevel)), false);
        } else {
            add(out, mapId, projectId, ref, name, workAgain, social, work, activity(work),
                    label(work, plaza, name, eraLevel), false);
            add(out, mapId, projectId, ref, name, social, sleep, home, "meal",
                    pickVariant(seed, 16, "吃晚饭", "回家吃晚饭"), true);
        }
        add(out, mapId, projectId, ref, name, sleep, 1440, home, "sleep",
                pickVariant(seed, 19, "回家歇下", "收拾停当，睡下", "回家睡下"), true);
        // 排序 + 编号（前端按 seq 顺序插值）
        out.sort((a, b) -> Integer.compare(a.getStartMinute(), b.getStartMinute()));
        for (int i = 0; i < out.size(); i++) {
            out.get(i).setSeq(i);
        }
        return out;
    }

    private Spot socialSpot(Spot plaza, Spot home) {
        return plaza == null ? home : plaza;
    }

    /**
     * 公共落点池：广场、码头与各类设施（铺子、学堂、工坊、公所…）。
     *
     * <p>田不进这个池子：池子喂的是「去便利店一趟」「去广场遛个弯」这类办事/闲逛文案，
     * 一旦把田抽进来，文案写着便利店、落点却在一片田中间，地图上就成了数据打架。
     * 田只作为「工作地」出现（{@link #workplace}），那里本来就按职业分流。</p>
     *
     * <p>按 {@code featureCode} 去重，顺序稳定——同一个人每天的 A/B/C 落点因此可复现，
     * 「重访同一地点」这类验收才可重复。池子为空时退回 null，调用方自行兜底到 home/plaza。</p>
     */
    private List<Spot> publicSpots(Map<String, Spot> facilities, Spot plaza, Spot pier) {
        List<Spot> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (plaza != null) {
            out.add(plaza);
            seen.add(keyOf(plaza));
        }
        if (pier != null && seen.add(keyOf(pier))) {
            out.add(pier);
        }
        for (Spot s : facilities.values()) {
            if (s != null && seen.add(keyOf(s))) {
                out.add(s);
            }
        }
        return out;
    }

    private String keyOf(Spot s) {
        return s.featureCode() == null ? (s.kind() + "@" + s.x() + "," + s.z()) : s.featureCode();
    }

    /** 从公共落点池里按 seed 轮转取一个（池子为空返回 null）。 */
    private Spot pick(List<Spot> pool, int seed, int salt) {
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        int idx = Math.floorMod(seed * 31 + salt * 17, pool.size());
        return pool.get(idx);
    }

    private String activity(Spot work) {
        return "work";
    }

    private String label(Spot work, Spot plaza, String name, String eraLevel) {
        if (work == null) {
            return "在家附近忙活";
        }
        return switch (work.kind()) {
            case "field" -> MapEraNaming.routineVariants("work_field", eraLevel)[0];
            case "shore" -> MapEraNaming.routineVariants("work_shore", eraLevel)[0];
            case "market" -> marketLabel(work, plaza, eraLevel);
            default -> "在" + (work.name() == null ? "做工的地方" : work.name()) + "干活";
        };
    }

    /**
     * A counter and a public square read differently even though both host market work.
     *
     * A courier told to spend the morning 在店里张罗 stands on the town square and does nothing of the
     * kind; the square has its own wording, which is only used when the workplace really is the square.
     */
    private String marketLabel(Spot work, Spot plaza, String eraLevel) {
        String[] variants = MapEraNaming.routineVariants("work_market", eraLevel);
        boolean onSquare = plaza != null && work.name() != null && work.name().equals(plaza.name());
        return onSquare && variants.length > 1 ? variants[1] : variants[0];
    }

    /** 推一个日程段（start/end 相同则跳过）。 */
    private void add(List<ActorNpcRoutine> out, Long mapId, Long projectId, String ref, String name,
                     int start, int end, Spot spot, String activity, String label, boolean indoor) {
        if (end <= start) {
            return;
        }
        ActorNpcRoutine r = new ActorNpcRoutine();
        r.setProjectId(projectId);
        r.setMapId(mapId);
        r.setNpcRef(ref);
        r.setNpcName(name);
        r.setStartMinute(start);
        r.setEndMinute(Math.min(1440, end));
        r.setPlaceKind(spot == null ? "home" : spot.kind());
        r.setPlaceRef(spot == null ? "" : spot.name());
        r.setFeatureCode(spot == null ? null : spot.featureCode());
        r.setPosX(spot == null ? null : spot.x());
        r.setPosZ(spot == null ? null : spot.z());
        r.setActivity(activity);
        r.setLabel(label);
        r.setIndoor(indoor ? 1 : 0);
        r.setSeq(out.size());
        out.add(r);
    }

    /**
     * 定这个人的工作地：先看职业关键词，再看家庭角色（子女上学、老人守家）。
     */
    private Spot workplace(CharacterProfileView ch, ActorHomeMember member,
                           Map<String, Spot> facilities, List<Spot> fields, Spot pier,
                           Spot plaza, Spot home, String eraLevel) {
        String role = member.getRole() == null ? "" : member.getRole();
        if (role.contains("子") || role.contains("女") || role.contains("孩")) {
            Spot school = facilities.get("school");
            return school == null ? home : school;
        }
        if (role.contains("老") || role.contains("祖")) {
            return home;
        }
        String occ = ch == null || ch.occupation() == null ? "" : ch.occupation();
        // 职业关键词 → 设施语义键（都是通用词，不含任何具体世界观名字）
        if (occ.contains("渔") || occ.contains("船") || occ.contains("网") || occ.contains("海")
                || occ.contains("引航") || occ.contains("船员")) {
            return pier != null ? pier : facilities.getOrDefault("boathouse", plaza);
        }
        if (occ.contains("农") || occ.contains("田") || occ.contains("耕") || occ.contains("牧")
                || occ.contains("养殖") || occ.contains("种植")) {
            return nearest(fields, home);
        }
        // Couriers work the street, not a counter: checked before the shop keywords, because a delivery
        // rider's title contains 卖 and would otherwise resolve to a shop.
        if (occ.contains("外卖") || occ.contains("骑手") || occ.contains("配送") || occ.contains("司机")) {
            return plaza;
        }
        if (occ.contains("商") || occ.contains("铺") || occ.contains("卖") || occ.contains("掌柜")
                || occ.contains("店主") || occ.contains("店长") || occ.contains("老板")
                || occ.contains("经营") || occ.contains("销售") || occ.contains("摊")) {
            return facilities.getOrDefault("shop", plaza);
        }
        if (occ.contains("医") || occ.contains("药") || occ.contains("草") || occ.contains("护")) {
            return facilities.getOrDefault("shop", facilities.getOrDefault("herb", plaza));
        }
        if (occ.contains("教") || occ.contains("塾") || occ.contains("先生") || occ.contains("老师")) {
            return facilities.getOrDefault("school", plaza);
        }
        if (occ.contains("铁") || occ.contains("匠") || occ.contains("织") || occ.contains("染")
                || occ.contains("工") || occ.contains("技") || occ.contains("机修")
                || occ.contains("工程") || occ.contains("维修")) {
            return facilities.getOrDefault("workshop", plaza);
        }
        if (occ.contains("灯") || occ.contains("守塔")) {
            return facilities.getOrDefault("lighthouse", plaza);
        }
        if (occ.contains("盐")) {
            return facilities.getOrDefault("salt", facilities.getOrDefault("workshop", plaza));
        }
        if (occ.contains("管") || occ.contains("议事") || occ.contains("吏") || occ.contains("仓")
                || occ.contains("干部") || occ.contains("文员") || occ.contains("会计")
                || occ.contains("行政") || occ.contains("库")) {
            return facilities.getOrDefault("hall", facilities.getOrDefault("granary", plaza));
        }
        if (occ.contains("磨") || occ.contains("面")) {
            return facilities.getOrDefault("mill", plaza);
        }
        // 职业认不出来时按时代兜底：有市镇设施的世界去设施，纯农业世界才下田。
        // 把「认不出来的职业」一律打发去田里，正是现代小镇里仓库管理员天天下地的成因。
        if (WorldProfile.hasModernUtilities(eraLevel) || WorldProfile.hasIndustry(eraLevel)) {
            Spot facility = facilities.getOrDefault("shop",
                    facilities.getOrDefault("workshop", facilities.getOrDefault("hall", plaza)));
            if (facility != null) {
                return facility;
            }
        }
        Spot f = nearest(fields, home);
        return f != null ? f : plaza != null ? plaza : home;
    }

    /** 找离某点最近的落点。 */
    private Spot nearest(List<Spot> spots, Spot from) {
        Spot best = null;
        double bestD = Double.MAX_VALUE;
        for (Spot s : spots) {
            double d = Math.hypot(s.x() - from.x(), s.z() - from.z());
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    /** {@code npc:12} → actor_profile id 12 对应的角色。 */
    private CharacterProfileView parseRef(String ref, Map<Long, CharacterProfileView> chars) {
        if (ref == null) {
            return null;
        }
        int idx = ref.indexOf(':');
        String idPart = idx >= 0 ? ref.substring(idx + 1) : ref;
        try {
            return chars.get(Long.parseLong(idPart.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private JsonNode semantic(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private int hashOf(String ref) {
        int h = ref == null ? 0 : ref.hashCode();
        return Math.abs(h == Integer.MIN_VALUE ? 7 : h);
    }

    /**
     * ±span 分钟的个体抖动（同一 seed+salt 恒定）。
     *
     * <p>为什么要按 salt 分档：一个共同抖动会把整天的段落整体平移，人与人的相对时序仍然一致；
     * 每段各取一份抖动，才会出现「甲先起、乙后起，甲早收工、乙还在地里」的错落。</p>
     *
     * @param seed 个体稳定种子
     *
     * @param salt 段落盐值（不同段落用不同盐，避免同步平移）
     *
     * @param span 抖动半径（分钟）
     *
     * @return [-span, span] 的整数
     */
    private static int spread(int seed, int salt, int span) {
        return Math.floorMod(seed * 31 + salt * 17, span * 2 + 1) - span;
    }

    /**
     * 按个体种子取一个固定变体：同一个人每天同一说法（不会天天换词），不同人自然不同。
     *
     * <p>日程标签过去对所有人是同一串字（连集市摊主与盐田工都写「起床、挑水、喂鸡」），
     * 一个聚落看下来像同一份模板复印了十几份。文案分化与时刻分化是两件事，这里只管文案。</p>
     *
     * @param seed 个体稳定种子
     *
     * @param salt 段落盐值
     *
     * @param variants 候选文案（非空）
     *
     * @return 选中的文案
     */
    private static String pickVariant(int seed, int salt, String... variants) {
        if (variants == null || variants.length == 0) {
            return "";
        }
        return variants[Math.floorMod(seed * 53 + salt * 19, variants.length)];
    }

    private int clampMinute(int m) {
        return Math.max(0, Math.min(1439, m));
    }
}
