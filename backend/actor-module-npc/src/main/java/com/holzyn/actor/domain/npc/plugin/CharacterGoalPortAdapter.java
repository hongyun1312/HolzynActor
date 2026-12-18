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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.goal.entity.ActorCharacterGoal;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * {@link CharacterGoalPort} 的过渡实现（growth 档案 ⑤ 维 → 目标表）。
 *
 * <p><b>为什么把「同步」的两半写在一个方法里</b>：插入与软删必须看到同一份「现有行」快照——
 * 分两次读会让「刚插进去的行」在第二次读里出现，或让「该删的行」在两次读之间被别的写入方改掉。
 * 一个方法、一次读、两次写，语义最清楚。</p>
 *
 * <p><b>为什么不加 {@code @Transactional}</b>：与其余端口一致（§5.4 T2）。目标是「档案落库后同步」，
 * 调用方本身可能有事务；端口再包一层只会让边界更模糊。仓储的每次 save 自带短事务。</p>
 */
@Slf4j
public class CharacterGoalPortAdapter implements CharacterGoalPort {

    /** 人生目标落库优先级（档案 ⑤ 维 lifeGoals 的种子标记） */
    private static final int PRIORITY_LIFE = 2;

    /** 当前目标落库优先级（档案 ⑤ 维 currentGoals 的种子标记） */
    private static final int PRIORITY_CURRENT = 4;

    private final ActorCharacterGoalRepository goalRepository;

    /**
     * 构造。
     *
     * @param goalRepository 目标行仓储
     */
    public CharacterGoalPortAdapter(ActorCharacterGoalRepository goalRepository) {
        this.goalRepository = goalRepository;
    }

    @Override
    public void syncSeedGoals(long projectId, String agentRef, List<String> lifeGoals, List<String> currentGoals) {
        if (agentRef == null || agentRef.isBlank()) {
            return;
        }
        List<ActorCharacterGoal> existing =
                goalRepository.findByProjectIdAndAgentRefAndDeleted(projectId, agentRef, 0);
        Set<String> kept = new HashSet<>();
        collect(kept, lifeGoals);
        collect(kept, currentGoals);
        upsert(projectId, agentRef, existing, lifeGoals, PRIORITY_LIFE);
        upsert(projectId, agentRef, existing, currentGoals, PRIORITY_CURRENT);
        softDeleteRemoved(agentRef, existing, kept);
    }

    /** 同标题已存在则跳过（任意优先级都算占用，避免与运行期目标重名）。 */
    private void upsert(long projectId, String agentRef, List<ActorCharacterGoal> existing,
                        List<String> titles, int priority) {
        if (titles == null || titles.isEmpty()) {
            return;
        }
        for (String title : titles) {
            if (title == null || title.isBlank()) {
                continue;
            }
            String trimmed = title.trim();
            boolean dup = existing.stream().anyMatch(g -> g != null && trimmed.equals(g.getTitle()));
            if (dup) {
                continue;
            }
            ActorCharacterGoal g = new ActorCharacterGoal();
            g.setProjectId(projectId);
            g.setAgentRef(agentRef);
            g.setTitle(trimmed);
            // 种子特征：description==title（运行期目标为 AI/用户描述，天然不匹配）
            g.setDescription(trimmed);
            g.setPriority(priority);
            g.setStatus("active");
            goalRepository.save(g);
        }
    }

    /** 软删「档案已移除的种子行」：只碰 priority∈{2,4} 且 description==title 的行。 */
    private void softDeleteRemoved(String agentRef, List<ActorCharacterGoal> existing, Set<String> kept) {
        for (ActorCharacterGoal g : existing) {
            if (g == null || g.getTitle() == null) {
                continue;
            }
            String title = g.getTitle().trim();
            boolean seed = g.getPriority() != null
                    && (g.getPriority() == PRIORITY_LIFE || g.getPriority() == PRIORITY_CURRENT)
                    && g.getDescription() != null && g.getDescription().trim().equals(title);
            if (!seed || kept.contains(title)) {
                continue;
            }
            g.setDeleted(1);
            goalRepository.save(g);
            log.info("[目标] 种子目标软删（档案已移除）：ref={} title={}", agentRef, title);
        }
    }

    /** 收集非空目标标题（去空白）。 */
    private static void collect(Set<String> into, List<String> titles) {
        if (titles == null) {
            return;
        }
        for (String t : titles) {
            if (t != null && !t.isBlank()) {
                into.add(t.trim());
            }
        }
    }

    // ==================== 读面 ====================

    @Override
    public CharacterGoalView goalOf(long goalId) {
        return goalRepository.findById(goalId).map(CharacterGoalPortAdapter::toView).orElse(null);
    }

    @Override
    public List<CharacterGoalView> goalsOfAgent(long projectId, String agentRef) {
        if (agentRef == null || agentRef.isBlank()) {
            return List.of();
        }
        return views(goalRepository.findByProjectIdAndAgentRefAndDeleted(projectId, agentRef.trim(), 0));
    }

    @Override
    public List<CharacterGoalView> goalsOfAgentInStatus(long projectId, String agentRef, String status) {
        if (agentRef == null || agentRef.isBlank() || status == null || status.isBlank()) {
            return List.of();
        }
        return views(goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                projectId, agentRef.trim(), status, 0));
    }

    @Override
    public List<CharacterGoalView> goalsOfProject(long projectId) {
        return views(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0));
    }

    // ==================== 写面 ====================

    @Override
    public Long createGoal(long projectId, String agentRef, String title, String description,
                           Integer priority, String status) {
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setProjectId(projectId);
        g.setAgentRef(agentRef == null ? null : agentRef.trim());
        g.setTitle(truncate(title == null ? null : title.trim(), 200));
        g.setDescription(description == null || description.isBlank() ? null : description.trim());
        g.setPriority(clampPriority(priority));
        g.setStatus(status == null || status.isBlank() ? "active" : status);
        return goalRepository.save(g).getId();
    }

    @Override
    public void updateGoal(long goalId, String status, String title, Integer priority) {
        ActorCharacterGoal g = goalRepository.findById(goalId)
                .orElseThrow(() -> new BizException(404, "目标不存在：" + goalId));
        if (status != null && !status.isBlank()) {
            g.setStatus(status);
            if (STATUS_ACTIVE.equals(status)) {
                g.setFinishedAt(null);
                g.setBlockedReason(null);
            } else if (STATUS_BLOCKED.equals(status)) {
                g.setFinishedAt(null);
                if (g.getBlockedReason() == null || g.getBlockedReason().isBlank()) {
                    g.setBlockedReason("手动标记为卡住");
                }
            }
        }
        if (title != null && !title.isBlank()) {
            g.setTitle(title.trim());
        }
        if (priority != null) {
            g.setPriority(clampPriority(priority));
        }
        goalRepository.save(g);
    }

    @Override
    public void softDeleteGoal(long goalId) {
        ActorCharacterGoal g = goalRepository.findById(goalId)
                .orElseThrow(() -> new BizException(404, "目标不存在：" + goalId));
        g.setDeleted(1);
        goalRepository.save(g);
    }

    @Override
    public void markGoalProgress(long goalId, long progressGameDay) {
        ActorCharacterGoal g = goalRepository.findById(goalId).orElse(null);
        if (g == null) {
            return;
        }
        g.setProgressGameDay(progressGameDay);
        if (STATUS_BLOCKED.equals(g.getStatus())) {
            g.setStatus(STATUS_ACTIVE);
            g.setBlockedReason(null);
        }
        goalRepository.save(g);
    }

    @Override
    public void markGoalBlocked(long goalId, String blockedReason) {
        ActorCharacterGoal g = goalRepository.findById(goalId).orElse(null);
        if (g == null) {
            return;
        }
        g.setStatus(STATUS_BLOCKED);
        g.setFinishedAt(null);
        if (blockedReason != null && !blockedReason.isBlank()) {
            g.setBlockedReason(truncate(blockedReason.trim(), 200));
        }
        goalRepository.save(g);
    }

    @Override
    public void markGoalAbandoned(long goalId, String blockedReason) {
        ActorCharacterGoal g = goalRepository.findById(goalId).orElse(null);
        if (g == null) {
            return;
        }
        g.setStatus(STATUS_ABANDONED);
        g.setFinishedAt(LocalDateTime.now());
        if (blockedReason != null && !blockedReason.isBlank()) {
            g.setBlockedReason(truncate(blockedReason.trim(), 200));
        }
        goalRepository.save(g);
    }

    /** 目标状态：进行中。 */
    private static final String STATUS_ACTIVE = "active";

    /** 目标状态：卡住。 */
    private static final String STATUS_BLOCKED = "blocked";

    /** 目标状态：放弃。 */
    private static final String STATUS_ABANDONED = "abandoned";

    /** 优先级钳制到 1~5（{@code null}=3）。 */
    private static int clampPriority(Integer priority) {
        if (priority == null) {
            return 3;
        }
        return Math.max(1, Math.min(5, priority));
    }

    /** 截断到列宽（{@code null} 原样返回）。 */
    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 实体列表 → 视图列表。 */
    private static List<CharacterGoalView> views(List<ActorCharacterGoal> rows) {
        List<CharacterGoalView> out = new ArrayList<>();
        for (ActorCharacterGoal g : rows) {
            out.add(toView(g));
        }
        return out;
    }

    /** 实体 → 视图（只搬契约声明的列；实体本身不出这层）。 */
    private static CharacterGoalView toView(ActorCharacterGoal g) {
        return new CharacterGoalView(g.getTitle(), g.getDescription(), g.getPriority(),
                g.getId(), g.getProjectId(), g.getAgentRef(), g.getStatus(),
                g.getFinishedAt(), g.getProgressGameDay(), g.getBlockedReason(), g.getCreatedAt());
    }
}
