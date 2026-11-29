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

package com.holzyn.actor.domain.companion.presence;

import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionPresenceRecord;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.repository.CompanionPresenceRecordRepository;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.CompanionPresenceView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CompanionPresencePort;
import com.holzyn.actor.shared.port.PlayerAvatarPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.WorldContextPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * 陪伴角色「走进世界」的用例编排（世界侧影子 + 目录库入场关系 + 她的记忆分域）。
 *
 * <p><b>为什么要一个编排层</b>：入场落在两个库上——世界里的一副身体（位置、跟随、可见性，
 * 世界库）与「她此刻在哪个世界」（目录库）。跨库没有事务，谁也不能替对方写。这一层就是那条
 * 显式的两段提交：先在世界侧落地，再用 {@link WorldContextPort} 切到目录库记账、写一条带
 * {@code scope} 的记忆。把这三步塞进任何一侧的服务里，都会让那一侧开始认识另一个库的表。</p>
 *
 * <p><b>为什么本类没有 {@code @Transactional}</b>：一个事务只能绑一个连接。这里刻意不标事务，
 * 让世界侧与目录库侧各开各的事务——包在一起只会让第二段悄悄落在第一个连接上，那是最难查的一类
 * 数据错乱。跨库的代价是「第一段成功、第二段失败」的窗口，所以顺序固定为先世界后目录库：
 * 反过来的顺序会造出「索引说她在，世界里没有她」。</p>
 *
 * <p><b>为什么入场要求玩家已在场</b>：她是跟随者，落点就是玩家站的地方。玩家不在时把她放进去，
 * 等于替玩家决定「你先站这儿」——世界里从此多了一个没人带过来的人。这条判定放在这里而不是世界侧，
 * 因为「跟随」是她的产品语义，不是世界的物理约束。</p>
 *
 * <p><b>为什么入场写一条记忆</b>：那是她真实经历过的事——跟着你进了某个世界、先站在哪儿。
 * 记忆只有一份，靠 {@code scope=world:{projectId}} 说明它发生在哪儿；离场不改写这条记忆，
 * 因为「她去过」不会因为她离开而变成没去过。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanionWorldPresenceService {

    /** 世界里发生的事的来源标记（与对话/日记区分开，便于回看「她的世界经历」） */
    public static final String SOURCE_WORLD = "world";

    /** 分域标签前缀 */
    public static final String SCOPE_PREFIX = "world:";

    /** 记忆正文上限（与表列同宽） */
    private static final int MEMORY_MAX = 500;

    /** 入场关系仓库（目录库侧唯一写入口） */
    private final CompanionPresenceRecordRepository records;

    /** 主档（名字与存在性） */
    private final CompanionProfileService profiles;

    /** 记忆（分域标签写在这里） */
    private final CompanionMemoryService memories;

    /** 世界侧的影子（位置、跟随、可见性） */
    private final CompanionPresencePort worldPresence;

    /** 玩家化身（入场要求他在场） */
    private final PlayerAvatarPort playerAvatar;

    /** 项目名（记忆里写「进了哪个世界」，而不是一个 ID） */
    private final ProjectPort projects;

    /** 显式换库（世界库请求里写目录库的唯一入口） */
    private final WorldContextPort worldContext;

    /**
     * 带她进世界。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 入场后的影子（含位置）
     *
     * @throws BizException 角色不存在（404）、玩家不在场（409）
     */
    public CompanionPresenceView enter(long projectId, long companionId) {
        // ① 目录库：她是谁（名字要带进世界里的那副身体）。
        //    换库只切上下文、不带返回值（契约签名禁 Object），所以用持有者承接。
        CompanionProfile[] holder = new CompanionProfile[1];
        worldContext.runAsGlobal(() -> holder[0] = profiles.require(companionId));
        CompanionProfile profile = holder[0];
        // ② 世界库：你得先在里面，她才跟得进来
        if (playerAvatar.presentOf(projectId).isEmpty()) {
            throw new BizException(409, "你还没进入这个世界，她没法跟过来");
        }
        // ③ 世界库：落地（副本身、位置、入场事件都在世界侧的一笔事务里）
        CompanionPresenceView view = worldPresence.enter(projectId, companionId, profile.getName());
        // ④ 目录库：入场关系 + 她自己的记忆（各自开事务；失败不回滚世界侧，见类注释）
        worldContext.runAsGlobal(() -> {
            markPresent(projectId, companionId);
            rememberArrival(profile, projectId, view);
        });
        log.info("[陪伴入场] companion={} project={} at={}", companionId, projectId, view.locationKey());
        return view;
    }

    /**
     * 让她回去（幂等）。
     *
     * @param projectId 项目 ID
     *
     * @param companionId 陪伴角色 ID
     */
    public void leave(long projectId, long companionId) {
        worldContext.runAsGlobal(() -> profiles.require(companionId));
        worldPresence.leave(projectId, companionId);
        worldContext.runAsGlobal(() -> markLeft(projectId, companionId));
        log.info("[陪伴入场] 离场 companion={} project={}", companionId, projectId);
    }

    /**
     * 某个世界里在场的人（位置只存在于世界库，所以这里按世界库读）。
     *
     * @param projectId 项目 ID
     *
     * @return 在场影子（含位置；无人在场时为空列表）
     */
    public List<CompanionPresenceView> presentAt(long projectId) {
        return worldPresence.presentAt(projectId);
    }

    /**
     * 跨世界的入场索引（「她现在在哪个世界」）。
     *
     * <p>只在目录库上下文里调用（{@code /api/companions/present} 就是全局路径）。</p>
     *
     * @return 索引条目（按最近更新倒序；无人在世界里时为空列表）
     */
    public List<CompanionPresenceViews.IndexEntry> presentIndex() {
        List<CompanionPresenceViews.IndexEntry> out = new ArrayList<>();
        for (CompanionPresenceRecord record
                : records.findByStatusOrderByUpdatedAtDesc(CompanionPresenceRecord.STATUS_PRESENT)) {
            String name = profiles.find(record.getCompanionId())
                    .map(CompanionProfile::getName)
                    .orElse(null);
            out.add(new CompanionPresenceViews.IndexEntry(record.getCompanionId(), name,
                    record.getProjectId(), epochOf(record.getEnteredAt()), record.getStatus()));
        }
        return out;
    }

    /** 目录库：入场关系置为在场（复用同一行，历史不随入场次数增长）。 */
    private void markPresent(long projectId, long companionId) {
        LocalDateTime now = LocalDateTime.now();
        CompanionPresenceRecord record = records
                .findByCompanionIdAndProjectId(companionId, projectId)
                .orElseGet(() -> {
                    CompanionPresenceRecord created = new CompanionPresenceRecord();
                    created.setCompanionId(companionId);
                    created.setProjectId(projectId);
                    return created;
                });
        record.setStatus(CompanionPresenceRecord.STATUS_PRESENT);
        record.setEnteredAt(now);
        record.setLeftAt(null);
        record.setUpdatedAt(now);
        records.save(record);
    }

    /** 目录库：入场关系置为已离场（没有行时什么都不做——离场不该凭空造一条历史）。 */
    private void markLeft(long projectId, long companionId) {
        LocalDateTime now = LocalDateTime.now();
        records.findByCompanionIdAndProjectId(companionId, projectId).ifPresent(record -> {
            record.setStatus(CompanionPresenceRecord.STATUS_LEFT);
            record.setLeftAt(now);
            record.setUpdatedAt(now);
            records.save(record);
        });
    }

    /** 写一条「跟着你进了某个世界」的记忆（失败不阻断入场：她已在世界里站着这件事已经成立）。 */
    private void rememberArrival(CompanionProfile profile, long projectId, CompanionPresenceView view) {
        try {
            String world = projects.nameOf(projectId);
            String place = view == null ? null : view.locationKey();
            StringBuilder text = new StringBuilder("跟着你进了");
            text.append(world == null || world.isBlank() ? "你的世界" : "「" + world.trim() + "」");
            if (place != null && !place.isBlank()) {
                text.append("，先站在「").append(place.trim()).append('」');
            }
            text.append('。');
            memories.rememberScoped(profile.getId(), CompanionMemory.KIND_ABOUT_SELF,
                    clip(text.toString(), MEMORY_MAX), 4, SOURCE_WORLD, SCOPE_PREFIX + projectId);
        } catch (RuntimeException e) {
            log.warn("[陪伴入场] 记忆写入失败（不阻断入场）：companion={} : {}", profile.getId(), e.getMessage());
        }
    }

    private static long epochOf(LocalDateTime time) {
        return time == null ? 0L : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
