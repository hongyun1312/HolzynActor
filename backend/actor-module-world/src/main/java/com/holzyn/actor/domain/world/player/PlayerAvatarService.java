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

package com.holzyn.actor.domain.world.player;

import com.holzyn.actor.domain.world.config.PlayerAvatarProperties;
import com.holzyn.actor.domain.world.dialog.service.ConversationTimeCostService;
import com.holzyn.actor.domain.world.entity.PlayerAvatar;
import com.holzyn.actor.domain.world.entity.PlayerItem;
import com.holzyn.actor.domain.world.repository.PlayerAvatarRepository;
import com.holzyn.actor.domain.world.repository.PlayerItemRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.AvatarDraft;
import com.holzyn.actor.shared.dto.AvatarView;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.PlayerItemView;
import com.holzyn.actor.shared.dto.WorldEventCommand;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.LocationQueryPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.shared.util.WorldEventCommands;
import com.holzyn.actor.support.tx.AfterCommit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 玩家化身在世界里的存在与移动（{@code wld.player_avatar} 的唯一写入口）。
 *
 * <p>职责：让他「进来 / 站到某处 / 说一句话 / 离开」，并把这件事写成世界能看见的事实
 * （当前位置、在场时间、他说了什么）。<b>他不参与世界推进</b>：不进 tick、不排日程、
 * 不占 NPC 名额——世界继续按自己的节奏跑，NPC 只是有可能在感知里看到他。</p>
 *
 * <p><b>为什么「在线」由心跳判定而不是由谁调了接口判定</b>：页面关掉、笔记本合盖、网线拔掉，
 * 这些都不会有人来告诉我们。心跳超时是唯一能自动收尾的信号；超时即视为离场，
 * 于是「世界推进」与「谁开着界面」彻底解耦——不需要在世界循环里加任何在线判断。</p>
 *
 * <p><b>为什么离场后仍保留这一行</b>：再次进入要复用自己的同一具身体。若离场即删行，
 * 重进会换一个 {@code id}，NPC 记忆里的「他」就断成了两个人。因此离场只写 {@code leaved_at}，
 * 读侧用「{@code leaved_at} 为空且心跳未超时」回答「在不在场」。</p>
 *
 * <p><b>为什么说话要落世界事件而不是直接写对话表</b>：世界内对话属于会话域（有参与者、轮次、
 * 上下文）。化身的「说一句」是<b>单方面的</b>：他把这句话说给附近的人听，谁听见、怎么反应由
 * NPC 自己的下一次感知与决策决定。写成事件既不伪造一场并不存在的会话，也让「他在广场喊了一声」
 * 真的能进入附近角色的【世界动态】。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerAvatarService {

    /** 化身名字长度上限（与表列同宽，超出截断而不是报错：名字长一点不是错误） */
    private static final int NAME_MAX = 64;

    /** 一次发言的长度上限（字符） */
    private static final int SAY_MAX = 200;

    /** 一次发言最多点名几个「听见的人」（再多就成名单了，界面也放不下） */
    private static final int HEARD_MAX = 5;

    /** 世界事件的类别：玩家在世界里说话 */
    private static final String EVENT_SAY = "player_say";

    /** 世界事件的来源标识 */
    private static final String EVENT_SOURCE = "player";

    /** 背包备注长度上限（与表列同宽） */
    private static final int NOTE_MAX = 255;

    /** 化身行仓库（本表唯一写入口） */
    private final PlayerAvatarRepository avatars;

    /** 背包仓库（本表唯一写入口） */
    private final PlayerItemRepository items;

    /** 地点只读查询（坐标与可达性口径都在世界地点表） */
    private final LocationQueryPort locations;

    /** 角色只读查询（「谁听见了」按同地点匹配，不另建一套空间索引） */
    private final CharacterQueryPort characters;

    /** 项目存在性（世界没建好之前不该有化身） */
    private final ProjectPort projects;

    /** 世界时钟（时间轴与时间成本） */
    private final WorldClockService clock;

    /** 会话语义的时间成本（世界静止时拨钟，运行时跳过） */
    private final ConversationTimeCostService timeCost;

    /** 世界事件总线（「他说了一句」的落库入口） */
    private final WorldEventPublishPort eventBus;

    /** 化身参数（心跳超时） */
    private final PlayerAvatarProperties properties;

    /** 陪伴影子（跟随：你走到哪，跟着你的人也到哪） */
    private final com.holzyn.actor.domain.world.companion.CompanionPresenceService companionPresence;

    /** JSON 序列化（事件载荷；与其它世界服务共用同一份实现口径） */
    private final ObjectMapper json;

    /**
     * 玩家同构角色的写入契约（入场时把档案称呼对齐化身名）。
     *
     * <p>构造器注入：本类构造点只有一个，加参数不会波及别处；端口缺席时入场照常工作，
     * 只是不做称呼对齐——所以调用处仍按可空处理。</p>
     */
    private final CharacterCommandPort characterCommandPort;

    /**
     * 读取当前在场的化身。
     *
     * <p>读路径不写库：心跳超时只影响本次判定，真正的收尾发生在下一次 {@code heartbeat} /
     * {@code enter} / {@code leave}。让读去写库会把「打开页面」变成一次状态变更，
     * 而列表页每几秒就会读一次。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 在场化身；从未进入、已离场、心跳超时都返回空
     */
    @Transactional(readOnly = true)
    public Optional<AvatarView> presentOf(long projectId) {
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        if (!isPresent(row, LocalDateTime.now(), properties.effectiveHeartbeatTimeoutMs())) {
            return Optional.empty();
        }
        return Optional.of(toView(row));
    }

    /**
     * 进入世界（不存在则创建，已离场则复用同一具身体恢复在场）。
     *
     * @param projectId 项目 ID
     *
     * @param draft 初始设定（名字缺省沿用上次的名字；地点为空时落在世界默认出生点）
     *
     * @return 在场化身（非空）
     *
     * @throws BizException 项目不存在（404）
     */
    @Transactional
    public AvatarView enter(long projectId, AvatarDraft draft) {
        requireProject(projectId);
        LocalDateTime now = LocalDateTime.now();
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        boolean created = row == null;
        if (created) {
            row = new PlayerAvatar();
            row.setProjectId(projectId);
            row.setName(nameOf(draft, null));
            row.setPersonaJson(draft == null ? null : blankToNull(draft.personaJson()));
        } else {
            row.setName(nameOf(draft, row.getName()));
            if (draft != null && !isBlank(draft.personaJson())) {
                row.setPersonaJson(draft.personaJson().trim());
            }
        }
        // 位置只在「还没有落过地」时补默认出生点：重进应回到他上次站的地方，
        // 否则每次打开界面他都从广场重新出现，NPC 昨天在磨坊遇到的他等于作废。
        if (isBlank(row.getLocationKey())) {
            Optional<WorldLocationView> spawn = resolveSpawn(projectId);
            if (spawn.isPresent()) {
                WorldLocationView place = spawn.get();
                row.setLocationKey(place.name());
                row.setX(place.centerX());
                row.setY(place.centerZ());
            }
        }
        row.setEnteredAt(now);
        row.setLeavedAt(null);
        row.setLastSeenAt(now);
        row.setGameSecond(gameSecondOf(projectId));
        row.setUpdatedAt(now);
        PlayerAvatar saved = avatars.save(row);
        log.info("[化身] 进入世界：project={} name={} at={} created={}",
                projectId, saved.getName(), saved.getLocationKey(), created);
        // 世界内称呼是关系/记忆/NPC 感知的口径：入场即对齐玩家同构档案，避免「化身叫旅人、
        // 关系表里却记着账号昵称」的双轨身份。放在提交之后执行：别名写失败不得回滚入场本身。
        if (characterCommandPort != null) {
            AfterCommit.runAfterCommit("玩家角色称呼对齐", () -> {
                try {
                    characterCommandPort.syncPlayerName(projectId, saved.getName());
                } catch (Exception e) {
                    log.warn("[化身] 玩家角色称呼对齐失败（不影响入场）：project={} : {}", projectId, e.getMessage());
                }
            });
        }
        return toView(saved);
    }

    /**
     * 离场（幂等：不在场时调用无副作用）。
     *
     * @param projectId 项目 ID
     */
    @Transactional
    public void leave(long projectId) {
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        if (row == null || row.getLeavedAt() != null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        row.setLeavedAt(now);
        row.setUpdatedAt(now);
        avatars.save(row);
        log.info("[化身] 离场：project={} name={} 停留至={}", projectId, row.getName(), row.getLocationKey());
    }

    /**
     * 心跳：刷新在场时间。
     *
     * <p>超时后不再续命：心跳迟到的唯一合理解释是「这段时间他不在」，把 {@code leaved_at} 补上，
     * 让下一次进入是一次显式的重新出现，而不是悄悄复活一个已经算作离场的他。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 仍在场返回 {@code true}；从未进入、已离场、已超时返回 {@code false}
     */
    @Transactional
    public boolean heartbeat(long projectId) {
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        if (row == null || row.getLeavedAt() != null) {
            return false;
        }
        if (!isOnline(row.getLastSeenAt(), now, properties.effectiveHeartbeatTimeoutMs())) {
            row.setLeavedAt(now);
            row.setUpdatedAt(now);
            avatars.save(row);
            log.info("[化身] 心跳超时，按离场收尾：project={} 最后心跳={}", projectId, row.getLastSeenAt());
            return false;
        }
        row.setLastSeenAt(now);
        row.setUpdatedAt(now);
        avatars.save(row);
        return true;
    }

    /**
     * 走到某个地点。
     *
     * <p><b>为什么不在这里做寻路</b>：寻路是沙盘移动的事（{@code MovementService} 按格推进、有在途轨迹），
     * 而化身是「他站在哪」的一行事实。让化身也走一条在途轨迹，等于让世界多出一个需要 tick 的实体，
     * 与他「不参与世界推进」的定位冲突。地点是否可去由地点表回答：解析不到即不可去。</p>
     *
     * @param projectId 项目 ID
     *
     * @param locationKey 目标地点（地点名，或地点 ID 的数字串）
     *
     * @return 移动后的化身视图
     *
     * @throws BizException 当前不在场（409）或地点不存在/不可去（400）
     */
    @Transactional
    public AvatarView move(long projectId, String locationKey) {
        PlayerAvatar row = requirePresent(projectId);
        WorldLocationView target = resolveLocation(projectId, locationKey)
                .orElseThrow(() -> new BizException(400, "去不了那个地方：" + safeKey(locationKey)));
        LocalDateTime now = LocalDateTime.now();
        row.setLocationKey(target.name());
        if (target.centerX() != null && target.centerZ() != null) {
            row.setX(target.centerX());
            row.setY(target.centerZ());
        }
        row.setLastSeenAt(now);
        row.setGameSecond(gameSecondOf(projectId));
        row.setUpdatedAt(now);
        avatars.save(row);
        // 跟随：你走到哪，跟着你的人也到哪。放在同一个事务里，才会出现「你到了，她也在」，
        // 而不是「你到了，她还站在上一站」——两段提交之间闪现的那一帧，感知是会读到的。
        if (companionPresence != null && target.name() != null) {
            companionPresence.followTo(projectId, target.name());
        }
        log.info("[化身] 移动：project={} → {}（{}）", projectId, target.name(), target.id());
        return toView(row);
    }

    /**
     * 在世界里说一句话。
     *
     * <p>他说的话成为一条世界事件（{@code kind=player_say}），落在当前地点的可见范围内；
     * 同一地点的在场角色下一次感知就会读到它。「谁听见了」按同地点匹配算出来一并返回——
     * 界面需要立刻给一个反馈，而不是让人对着一句话猜有没有人理。</p>
     *
     * <p>世界静止时这一步会按会话语义拨动世界钟（默认 2 游戏分钟）；世界在跑时跳过，
     * 因为真实流逝已经在推进时间，再叠加会跳过 NPC 的模拟时段。</p>
     *
     * @param projectId 项目 ID
     *
     * @param text 说的话（必填，≤200 字）
     *
     * @param targetRef 对话对象引用（可空；仅用于事件正文，不改变谁能听见）
     *
     * @return 说话结果（事件 ID / 地点 / 听见的人 / 当时的游戏秒）
     *
     * @throws BizException 不在场（409）或内容为空（400）
     */
    @Transactional
    public SayResult say(long projectId, String text, String targetRef) {
        PlayerAvatar row = requirePresent(projectId);
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            throw new BizException(400, "说点什么吧（不能是空白）");
        }
        if (content.length() > SAY_MAX) {
            content = content.substring(0, SAY_MAX);
        }
        long gameSecond = gameSecondOf(projectId);
        String place = isBlank(row.getLocationKey()) ? null : row.getLocationKey().trim();
        List<String> heard = heardBy(projectId, place, targetRef);
        String title = row.getName() + (place == null ? "说了一句" : "在" + place + "说了一句");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("text", content);
        if (place != null) {
            payload.put("place", place);
        }
        if (targetRef != null && !targetRef.isBlank()) {
            payload.put("targetRef", targetRef.trim());
        }
        if (!heard.isEmpty()) {
            payload.put("heardBy", heard);
        }
        Long eventId = null;
        try {
            var published = eventBus.publish(null, projectId, WorldEventCommands.builder()
                    .kind(EVENT_SAY)
                    .source(EVENT_SOURCE)
                    .visibility("local")
                    .locationName(place)
                    .title(clip(title, 120))
                    .content(clip(content, 300))
                    .payloadJson(toJson(json, payload))
                    .importance(1)
                    .gameHour(Math.floorDiv(gameSecond, 3600L))
                    .sourceKey(EVENT_SAY + ":" + projectId + ":" + gameSecond + ":" + System.nanoTime())
                    .build());
            eventId = published == null ? null : published.id();
        } catch (RuntimeException e) {
            // 事件发布是 fail-open 的：他没被听见不等于这句话不能算说过；
            // 事件总线关闭或写库失败时，时间成本与在场记录仍应生效。
            log.warn("[化身] 说话事件发布失败（不影响在场与时间成本）：project={} : {}", projectId, e.getMessage());
        }
        timeCost.onPlayerRound(projectId);
        LocalDateTime now = LocalDateTime.now();
        row.setLastSeenAt(now);
        row.setGameSecond(gameSecond);
        row.setUpdatedAt(now);
        avatars.save(row);
        log.info("[化身] 说话：project={} place={} 听见={} 事件={}", projectId, place, heard.size(), eventId);
        return new SayResult(eventId == null ? 0L : eventId, place, heard, gameSecond);
    }

    /**
     * 背包增减（唯一写入口：{@code delta>0} 得到，{@code delta<0} 用掉/失去）。
     *
     * <p>归零时删行而不是留一行 {@code qty=0}：「我身上有一件东西，数量是零」这种行只会在
     * 每次读取时逼所有调用方重新过滤，而背包的语义本来就是「有的东西」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param defKey 物品定义键
     *
     * @param delta 变化量（正=得到，负=失去）
     *
     * @param note 备注（可空；只在得到时写入）
     *
     * @return 变化后的化身视图（含最新背包）
     *
     * @throws BizException 不在场（409）或数量不足（400）
     */
    @Transactional
    public AvatarView changeItems(long projectId, String defKey, int delta, String note) {
        PlayerAvatar row = requirePresent(projectId);
        String key = defKey == null ? "" : defKey.trim();
        if (key.isEmpty()) {
            throw new BizException(400, "缺少物品定义键");
        }
        if (key.length() > NAME_MAX) {
            key = key.substring(0, NAME_MAX);
        }
        if (delta == 0) {
            throw new BizException(400, "变化量不能为 0");
        }
        LocalDateTime now = LocalDateTime.now();
        long gameSecond = gameSecondOf(projectId);
        PlayerItem item = items.findByProjectIdAndDefKey(projectId, key).orElse(null);
        int next = (item == null ? 0 : item.getQty()) + delta;
        if (next < 0) {
            throw new BizException(400, "身上没有那么多「" + key + "」（现有 " + (item == null ? 0 : item.getQty()) + "）");
        }
        if (next == 0) {
            if (item != null) {
                items.delete(item);
            }
        } else {
            if (item == null) {
                item = new PlayerItem();
                item.setProjectId(projectId);
                item.setDefKey(key);
            }
            item.setQty(next);
            if (!isBlank(note)) {
                item.setNote(clip(note.trim(), NOTE_MAX));
            }
            item.setGameSecond(gameSecond);
            item.setUpdatedAt(now);
            items.save(item);
        }
        row.setLastSeenAt(now);
        row.setGameSecond(gameSecond);
        row.setUpdatedAt(now);
        avatars.save(row);
        return toView(row);
    }

    /** 背包整包（只读，供视图装配与界面刷新）。 */
    @Transactional(readOnly = true)
    public List<PlayerItemView> itemsOf(long projectId) {
        List<PlayerItemView> out = new ArrayList<>();
        for (PlayerItem item : items.findByProjectIdOrderByDefKeyAsc(projectId)) {
            out.add(new PlayerItemView(item.getDefKey(), item.getQty(), item.getNote()));
        }
        return out;
    }

    /**
     * 同地点能不能看见他（感知注入用：按地点名匹配，不做距离换算）。
     *
     * <p><b>为什么用地点名而不是坐标距离</b>：世界里两套坐标（米制与格制）并存，感知侧的
     * 距离判定已经有自己的口径（{@code SpatialQueryPort} 的半径与格距换算）。在这里再算一次
     * 欧氏距离，就会多出一份「多少米算在身边」的常量，而这个常量一旦与地图不一致，
     * 出现的就是「他明明站在旁边，NPC 却说没看见」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param placeOfNpc NPC 当前所在地点名（可空）
     *
     * @return 同地点且在场时返回化身视图，否则为空
     */
    @Transactional(readOnly = true)
    public Optional<AvatarView> presentAt(long projectId, String placeOfNpc) {
        if (isBlank(placeOfNpc)) {
            return Optional.empty();
        }
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        if (!isPresent(row, LocalDateTime.now(), properties.effectiveHeartbeatTimeoutMs())) {
            return Optional.empty();
        }
        if (isBlank(row.getLocationKey()) || !row.getLocationKey().trim().equals(placeOfNpc.trim())) {
            return Optional.empty();
        }
        return Optional.of(toView(row));
    }

    // ==================== 内部 ====================

    /**
     * 在场判定：{@code leaved_at} 为空且最后心跳未超时。
     *
     * @param row 化身行（可空）
     *
     * @param now 现在（真实时间）
     *
     * @param timeoutMs 心跳超时（毫秒）
     *
     * @return 在场返回 {@code true}
     */
    static boolean isPresent(PlayerAvatar row, LocalDateTime now, long timeoutMs) {
        return row != null && row.getLeavedAt() == null && isOnline(row.getLastSeenAt(), now, timeoutMs);
    }

    /**
     * 心跳是否还在有效期内（{@code lastSeenAt} 为空视为离线：没有心跳的化身不算在场）。
     *
     * @param lastSeenAt 最后心跳（可空）
     *
     * @param now 现在
     *
     * @param timeoutMs 超时（毫秒）
     *
     * @return 有效返回 {@code true}
     */
    static boolean isOnline(LocalDateTime lastSeenAt, LocalDateTime now, long timeoutMs) {
        if (lastSeenAt == null || now == null) {
            return false;
        }
        long gapMs = Duration.between(lastSeenAt, now).toMillis();
        // 未来时间（时钟回拨/时区错乱）按在线处理：判离场只会让用户莫名其妙地"被离线"
        return gapMs < timeoutMs;
    }

    /** 取在场行，不在场时抛 409。 */
    private PlayerAvatar requirePresent(long projectId) {
        PlayerAvatar row = avatars.findByProjectId(projectId).orElse(null);
        if (row == null || row.getLeavedAt() != null) {
            throw new BizException(409, "你还没进入这个世界");
        }
        if (!isOnline(row.getLastSeenAt(), LocalDateTime.now(), properties.effectiveHeartbeatTimeoutMs())) {
            throw new BizException(409, "你已经离线太久了，重新进入一次这个世界");
        }
        return row;
    }

    /** 项目存在性：没有项目就没有世界，也没有可站的地方。 */
    private void requireProject(long projectId) {
        if (!projects.exists(projectId)) {
            throw new BizException(404, "项目不存在或已归档：" + projectId);
        }
    }

    /** 世界当前游戏秒（读不到时钟按 0：世界还没起来时化身也要能落库）。 */
    private long gameSecondOf(long projectId) {
        Long second = clock.currentEngineGameSecond(projectId);
        return second == null ? 0L : second;
    }

    /**
     * 默认出生点：最重要的、有坐标的地点（同等重要时按展示顺序，再按 ID）。
     *
     * <p><b>全都没有坐标时退回「最重要的地点」</b>：坐标不是地点存在的条件——一个还没跑过地图落位的
     * 世界（或地图生成被跳过的世界）里地点是有名字、有重要性的，只是没有米制中心。此时若不落地，
     * 他就「在世界里但不在任何地方」：感知按地点名比对，NPC 永远看不见他，界面也只能显示「不在任何地点」。
     * 落一个只有名字、没有坐标的位置是<b>如实</b>的（地点是真的），地图画不出来由界面自己决定怎么显示。</p>
     */
    private Optional<WorldLocationView> resolveSpawn(long projectId) {
        List<WorldLocationView> all = locations.locationsOf(projectId);
        if (all == null || all.isEmpty()) {
            return Optional.empty();
        }
        Comparator<WorldLocationView> byProminence = Comparator
                .comparingInt((WorldLocationView l) -> l.importance() == null ? 3 : l.importance())
                .thenComparingInt(l -> l.sortOrder() == null ? 0 : l.sortOrder())
                .thenComparingLong(l -> l.id() == null ? Long.MAX_VALUE : l.id());
        List<WorldLocationView> withFix = all.stream()
                .filter(l -> l.centerX() != null && l.centerZ() != null)
                .toList();
        return (withFix.isEmpty() ? all : withFix).stream().min(byProminence);
    }

    /** 地点解析：精确名 → 数字 ID → 唯一包含命中。 */
    private Optional<WorldLocationView> resolveLocation(long projectId, String key) {
        if (isBlank(key)) {
            return Optional.empty();
        }
        String wanted = key.trim();
        List<WorldLocationView> all = locations.locationsOf(projectId);
        if (all == null || all.isEmpty()) {
            return Optional.empty();
        }
        for (WorldLocationView l : all) {
            if (l.name() != null && l.name().trim().equalsIgnoreCase(wanted)) {
                return Optional.of(l);
            }
        }
        if (wanted.matches("\\d+")) {
            long id = Long.parseLong(wanted);
            for (WorldLocationView l : all) {
                if (l.id() != null && l.id() == id) {
                    return Optional.of(l);
                }
            }
        }
        WorldLocationView matched = null;
        for (WorldLocationView l : all) {
            String name = l.name() == null ? "" : l.name().trim();
            if (!name.isEmpty() && (name.contains(wanted) || wanted.contains(name))) {
                if (matched != null) {
                    return Optional.empty();
                }
                matched = l;
            }
        }
        return Optional.ofNullable(matched);
    }

    /** 「谁听见了」：同地点、还活着的角色（点名的对象排最前）。 */
    private List<String> heardBy(long projectId, String place, String targetRef) {
        if (isBlank(place)) {
            return List.of();
        }
        List<CharacterProfileView> profiles;
        try {
            profiles = characters.profilesOfProject(projectId);
        } catch (RuntimeException e) {
            log.debug("[化身] 读取同地点角色失败（跳过「听见的人」）：project={} : {}", projectId, e.getMessage());
            return List.of();
        }
        if (profiles == null || profiles.isEmpty()) {
            return List.of();
        }
        String target = targetRef == null ? "" : targetRef.trim();
        List<String> first = new ArrayList<>();
        List<String> rest = new ArrayList<>();
        for (CharacterProfileView p : profiles) {
            if (p.name() == null || p.name().isBlank() || p.deceased()) {
                continue;
            }
            if (p.location() == null || !p.location().trim().equals(place.trim())) {
                continue;
            }
            boolean named = !target.isEmpty() && (target.equals(p.name()) || target.contains(p.name()));
            (named ? first : rest).add(p.name().trim());
        }
        List<String> out = new ArrayList<>(first);
        for (String name : rest) {
            if (out.size() >= HEARD_MAX) {
                break;
            }
            if (!out.contains(name)) {
                out.add(name);
            }
        }
        return out.size() > HEARD_MAX ? out.subList(0, HEARD_MAX) : out;
    }

    /** 行 → 视图（背包只读当前项目的整包）。 */
    private AvatarView toView(PlayerAvatar row) {
        List<PlayerItemView> bag = itemsOf(row.getProjectId());
        return new AvatarView(row.getProjectId(), row.getName(), row.getPersonaJson(),
                row.getLocationKey(),
                row.getX() == null ? 0d : row.getX(),
                row.getY() == null ? 0d : row.getY(),
                epochOf(row.getEnteredAt()), bag);
    }

    /** 名字：草稿（非空）> 上次的名字 > 「你」。 */
    private static String nameOf(AvatarDraft draft, String previous) {
        if (draft != null && !isBlank(draft.name())) {
            return clip(draft.name().trim(), NAME_MAX);
        }
        if (!isBlank(previous)) {
            return clip(previous.trim(), NAME_MAX);
        }
        return clip("你", NAME_MAX);
    }

    private static String safeKey(String key) {
        return isBlank(key) ? "（空）" : clip(key.trim(), 64);
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static long epochOf(LocalDateTime at) {
        return at == null ? 0L : at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static String toJson(ObjectMapper mapper, Map<String, Object> payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (RuntimeException e) {
            // 载荷只是给人看的补充信息，序列化失败不该让「他说了一句话」失败
            return null;
        }
    }

    /**
     * 一次发言的结果。
     *
     * @param eventId 事件 ID（0=事件总线关闭或写入失败，不代表这句话没说过）
     *
     * @param locationName 说话时所在的地点（可空）
     *
     * @param heardBy 同地点、可能听见的角色名（最多 5 个）
     *
     * @param gameSecond 说话时的游戏秒
     */
    public record SayResult(long eventId, String locationName, List<String> heardBy, long gameSecond) {
    }
}
