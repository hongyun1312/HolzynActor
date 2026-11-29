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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.recall.LifeOpenLoopDraft;
import com.holzyn.actor.life.memory.recall.LifeOpenLoopExtractor;
import com.holzyn.actor.life.memory.recall.LifeTexts;
import com.holzyn.actor.life.memory.repository.LifeOpenLoopRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 未完成结构：开一条、闭一条、按人取。
 *
 * <p><b>单一写入口</b>：{@code life_open_loop} 只由本类写。写入方（记忆写入服务）只说
 * "这段话里可能有没完的事"，由本类决定开不开、开哪类、跟谁有关。</p>
 *
 * <p><b>为什么不重复开</b>：同一句"我答应你明天来"在一次对话里可能被反复提到；按
 * （类型 + 描述前缀）判重，避免角色一天攒出十条一样的承诺，反而显得失忆。</p>
 */
@Service
public class LifeOpenLoopService {

    /** 判重时比较的描述长度。 */
    private static final int DEDUPE_PREFIX = 12;

    private final LifeOpenLoopRepository repository;

    private final LifeEntityIndexer entityIndexer;

    public LifeOpenLoopService(LifeOpenLoopRepository repository, LifeEntityIndexer entityIndexer) {
        this.repository = repository;
        this.entityIndexer = entityIndexer;
    }

    /**
     * 从一段文本里抽取并开启未完成事项（幂等：已有同类同描述的 open 项不再新增）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 记忆持有者
     *
     * @param text         文本
     *
     * @param episodeId    证据情节 ID（可空）
     *
     * @param gameSecond   当前游戏秒
     *
     * @return 本次新开的条目（无则空列表）
     */
    public List<LifeOpenLoop> openFromText(long projectId, String characterRef, String text,
                                           Long episodeId, long gameSecond) {
        List<String> knownNames = entityIndexer.namesOf(projectId);
        List<LifeOpenLoopDraft> drafts = LifeOpenLoopExtractor.extract(text, knownNames, gameSecond);
        if (drafts.isEmpty()) {
            return List.of();
        }
        List<LifeOpenLoop> existing = repository
                .findByProjectIdAndCharacterRefAndStatusOrderBySalienceDesc(projectId, characterRef, "open");
        String ownerName = entityIndexer.nameOf(projectId, characterRef);
        List<LifeOpenLoop> created = new ArrayList<>();
        for (LifeOpenLoopDraft draft : drafts) {
            if (draft.withName() != null && draft.withName().equals(ownerName)) {
                // "我沈砚秋答应的…"只是自称，不是跟别人承诺：把本人当成对方会开出自己欠自己的条目。
                continue;
            }
            String withRef = resolveRef(projectId, draft);
            if (characterRef != null && characterRef.equals(withRef)) {
                continue;
            }
            if (isDuplicate(existing, draft)) {
                continue;
            }
            LifeOpenLoop loop = new LifeOpenLoop();
            loop.setProjectId(projectId);
            loop.setCharacterRef(characterRef);
            loop.setKind(draft.kind());
            loop.setWithName(resolveDisplayName(projectId, draft));
            loop.setWithRef(withRef);
            loop.setWhat(draft.what());
            loop.setDueGameSecond(draft.dueGameSecond());
            loop.setStatus("open");
            loop.setOpenedGameSecond(gameSecond);
            loop.setGameSecond(gameSecond);
            loop.setEvidenceEpisodeId(episodeId);
            loop.setSalience(draft.salience());
            created.add(repository.save(loop));
        }
        return List.copyOf(created);
    }

    /**
     * 关掉一条未完成事项。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 记忆持有者
     *
     * @param loopId       条目 ID
     *
     * @param status       结果：kept（兑现）/ broken（食言）/ voided（作废）
     *
     * @param closedBy     关闭人引用（可空=本人）
     *
     * @param gameSecond   当前游戏秒
     *
     * @return true=确实关闭了
     */
    public boolean close(long projectId, String characterRef, long loopId, String status,
                         String closedBy, long gameSecond) {
        return repository.findById(loopId)
                .filter(loop -> loop.getProjectId() != null && loop.getProjectId() == projectId)
                .filter(loop -> characterRef == null || characterRef.equals(loop.getCharacterRef()))
                .filter(loop -> "open".equals(loop.getStatus()))
                .map(loop -> {
                    loop.setStatus(status == null ? "kept" : status);
                    loop.setClosedGameSecond(gameSecond);
                    loop.setGameSecond(gameSecond);
                    loop.setClosedBy(closedBy);
                    repository.save(loop);
                    return true;
                })
                .orElse(false);
    }

    /**
     * 该角色当前开着的条目（按显著度倒序）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 条目列表（无则空列表）
     */
    public List<LifeOpenLoop> openOf(long projectId, String characterRef) {
        return repository.findByProjectIdAndCharacterRefAndStatusOrderBySalienceDesc(
                projectId, characterRef, "open");
    }

    /**
     * 该角色与某人之间开着的条目。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param withRef      对方引用
     *
     * @return 条目列表（无则空列表）
     */
    public List<LifeOpenLoop> openWith(long projectId, String characterRef, String withRef) {
        if (withRef == null) {
            return List.of();
        }
        return repository.findByProjectIdAndCharacterRefAndWithRefAndStatusOrderBySalienceDesc(
                projectId, characterRef, withRef, "open");
    }

    /**
     * 到期未兑现的条目（显著度上调，供"心里装着事"的渲染）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameSecond   当前游戏秒
     *
     * @return 已到期仍 open 的条目
     */
    public List<LifeOpenLoop> overdue(long projectId, String characterRef, long gameSecond) {
        List<LifeOpenLoop> overdue = new ArrayList<>();
        for (LifeOpenLoop loop : openOf(projectId, characterRef)) {
            if (loop.getDueGameSecond() != null && loop.getDueGameSecond() <= gameSecond) {
                overdue.add(loop);
            }
        }
        return List.copyOf(overdue);
    }

    /**
     * 该角色开着的条目数。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 条数
     */
    public long countOpen(long projectId, String characterRef) {
        return repository.countByProjectIdAndCharacterRefAndStatus(projectId, characterRef, "open");
    }

    private boolean isDuplicate(List<LifeOpenLoop> existing, LifeOpenLoopDraft draft) {
        String prefix = prefixOf(draft.what());
        for (LifeOpenLoop loop : existing) {
            if (!draft.kind().equals(loop.getKind())) {
                continue;
            }
            String other = prefixOf(loop.getWhat());
            if (!prefix.isEmpty() && (prefix.equals(other) || other.startsWith(prefix) || prefix.startsWith(other))) {
                return true;
            }
        }
        return false;
    }

    private String prefixOf(String what) {
        String normalized = what == null ? "" : what.toLowerCase(Locale.ROOT).trim();
        return LifeTexts.truncate(normalized, DEDUPE_PREFIX);
    }

    private String resolveRef(long projectId, LifeOpenLoopDraft draft) {
        if (draft.withName() != null) {
            return entityIndexer.findByName(projectId, draft.withName())
                    .map(entity -> {
                        String ref = LifeEntityIndexer.NPC_PREFIX + entity.getId();
                        return entityIndexer.isPlayerCharacter(projectId, ref)
                                ? LifeEntityIndexer.PLAYER_REF : ref;
                    })
                    .orElse(null);
        }
        return LifeTexts.mentionsSecondPerson(draft.what()) ? LifeEntityIndexer.PLAYER_REF : null;
    }

    private String resolveDisplayName(long projectId, LifeOpenLoopDraft draft) {
        if (draft.withName() != null) {
            boolean player = entityIndexer.findByName(projectId, draft.withName())
                    .map(entity -> entityIndexer.isPlayerCharacter(projectId,
                            LifeEntityIndexer.NPC_PREFIX + entity.getId()))
                    .orElse(false);
            return player ? "你" : draft.withName();
        }
        return LifeTexts.mentionsSecondPerson(draft.what()) ? "你" : null;
    }
}
