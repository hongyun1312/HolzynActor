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

package com.holzyn.actor.domain.companion.plugin;

import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.domain.companion.space.CompanionViewMapper;
import com.holzyn.actor.shared.dto.CompanionBriefView;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.shared.dto.CompanionPatch;
import com.holzyn.actor.shared.dto.CompanionView;
import com.holzyn.actor.shared.port.CompanionPort;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * {@link CompanionPort} 的提供方实现：把主档实体映射成冻结契约里的视图。
 *
 * <p><b>为什么适配层单独一层</b>：契约层只承诺"视图长什么样"，实体是数据面的事。把两者合成一个类，
 * 每次改列都会牵动契约；分开之后，列改名只影响本类的映射方法。</p>
 *
 * <p><b>为什么本类不自己开事务</b>：port 实现开事务会让调用方的编排失去控制权——它以为是"一次自洽的
 * 读"，实际却开启/提交了一个事务边界。事务由提供方的领域服务（{@link CompanionProfileService}）在
 * 真正写库的那一层开启，适配层只做映射。</p>
 *
 * <p><b>列表为什么按"最近说过话"排序</b>：列表的第一屏应该是"刚聊过的她"，而不是按主键排序。
 * 没有消息时退回主档的创建时刻——那是"刚建好、还没聊"的角色应该待的位置。</p>
 */
@Component
public class CompanionPortAdapter implements CompanionPort {

    /** 列表预览的截断长度。 */
    private static final int PREVIEW_LENGTH = 40;

    private final CompanionProfileService profiles;
    private final CompanionMessageService messages;
    private final CompanionStateRepository states;

    public CompanionPortAdapter(CompanionProfileService profiles,
                                CompanionMessageService messages,
                                CompanionStateRepository states) {
        this.profiles = profiles;
        this.messages = messages;
        this.states = states;
    }

    @Override
    public CompanionView create(CompanionDraft draft) {
        return CompanionViewMapper.toView(profiles.create(draft));
    }

    @Override
    public Optional<CompanionView> find(long companionId) {
        return profiles.find(companionId).map(CompanionViewMapper::toView);
    }

    @Override
    public List<CompanionBriefView> list() {
        List<CompanionBriefView> out = new ArrayList<>();
        for (CompanionProfile profile : profiles.listActive()) {
            CompanionMessage last = messages.last(profile.getId()).orElse(null);
            String preview = last == null ? null : preview(last.getContent());
            long lastAt = last == null
                    ? CompanionViewMapper.epochOf(profile, profile.getCreatedAt())
                    : CompanionViewMapper.epochOf(profile, last.getCreatedAt());
            boolean proactive = last != null && last.isProactive();
            String phase = states.findByCompanionId(profile.getId())
                    .map(CompanionState::getPhase)
                    .orElse("awake");
            out.add(new CompanionBriefView(profile.getId(), profile.getProjectId(), profile.getName(),
                    profile.getAvatarUrl(), preview, lastAt, proactive,
                    (int) Math.min(Integer.MAX_VALUE, messages.unread(profile.getId())), phase));
        }
        out.sort(Comparator.comparingLong(CompanionBriefView::lastMessageAtEpochMilli).reversed());
        return out;
    }

    @Override
    public CompanionView update(long companionId, CompanionPatch patch) {
        return CompanionViewMapper.toView(profiles.update(companionId, patch));
    }

    @Override
    public void delete(long companionId) {
        profiles.delete(companionId);
    }

    private static String preview(String content) {
        if (content == null) {
            return null;
        }
        String text = content.replaceAll("\\s+", " ").trim();
        return text.length() > PREVIEW_LENGTH ? text.substring(0, PREVIEW_LENGTH) + "…" : text;
    }
}
