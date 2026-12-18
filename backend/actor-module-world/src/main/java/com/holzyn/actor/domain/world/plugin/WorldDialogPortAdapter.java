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

import com.holzyn.actor.domain.world.dialog.model.DialogRound;
import com.holzyn.actor.domain.world.dialog.service.DialogWorldService;
import com.holzyn.actor.shared.dto.world.WorldDialogRound;
import com.holzyn.actor.shared.port.world.WorldDialogPort;

/**
 * {@link WorldDialogPort} 的过渡实现。
 *
 * <p><b>为什么住在 legacy</b>：{@code DialogWorldService} 与 {@code DialogRound} 仍属 legacy 的
 * {@code domain.world.dialog} 包（尚未迁出的 130 个文件之一）；插件不允许反向依赖 legacy，
 * 所以「契约 record → legacy builder」这段映射只能暂时放这里， 随 {@code transition} 一起清零。</p>
 *
 * <p><b>行为等价性</b>：三个方法都是 1:1 直调，唯一加工是字段搬运：</p>
 * <ul>
 * <li>{@link #enabled()} 直调 {@code DialogWorldService#enabled()}（开关解释权留在 world）；</li>
 * <li>{@link #onPlayerRound} 把不可变 record 逐字段搬进 legacy 的 {@code @Builder}，再直调同名方法——
 * 不补默认值、不重排 {@code hasNewMessage}（record 里必填，调用方显式给 {@code true}）；</li>
 * <li>{@link #onSessionClosed} 直调五参同名方法，参数顺序与签名一致。</li>
 * </ul>
 *
 * <p><b>为什么允许服务缺席</b>：与 legacy 调用方的 {@code if (dialogWorldService != null)} 口径一致——
 * 纯对话单测/未装配 world 的上下文里 {@code enabled()} 返回 {@code false}，两个写方法静默 no-op，
 * 而不是抛 NPE 把「对话回写」这条可选增强变成必需依赖。</p>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2），完全交给 legacy 实现（其内部按既有口径处理）。</p>
 */
public class WorldDialogPortAdapter implements WorldDialogPort {

    /** 世界侧对话回写服务（可空：未装配 world 的上下文） */
    private final DialogWorldService dialogWorldService;

    /** 对话现场缓冲（可空：对话后决策的情境补充） */
    private final com.holzyn.actor.domain.world.dialog.service.DialogSituationBuffer dialogSituationBuffer;

    /**
     * 构造适配器。
     *
     * @param dialogWorldService 世界侧对话回写服务（可空）
     *
     * @param dialogSituationBuffer 对话现场缓冲（可空）
     */
    public WorldDialogPortAdapter(DialogWorldService dialogWorldService,
                                  com.holzyn.actor.domain.world.dialog.service.DialogSituationBuffer dialogSituationBuffer) {
        this.dialogWorldService = dialogWorldService;
        this.dialogSituationBuffer = dialogSituationBuffer;
    }

    @Override
    public boolean enabled() {
        return dialogWorldService != null && dialogWorldService.enabled();
    }

    @Override
    public void onPlayerRound(WorldDialogRound round) {
        if (dialogWorldService == null || round == null) {
            return;
        }
        dialogWorldService.onPlayerRound(toLegacy(round));
    }

    @Override
    public void onSessionClosed(Long projectId, String channel, Long sessionId, Long userId, boolean frozen) {
        if (dialogWorldService == null) {
            return;
        }
        dialogWorldService.onSessionClosed(projectId, channel, sessionId, userId, frozen);
    }

    @Override
    public String situationFor(long projectId, String characterRef, Long conversationId, Long gameSecond) {
        if (dialogSituationBuffer == null || characterRef == null) {
            return null;
        }
        return dialogSituationBuffer.situationFor(projectId, characterRef, conversationId, gameSecond);
    }

    @Override
    public void onAutonomousRound(WorldDialogRound round) {
        if (dialogWorldService == null || round == null) {
            return;
        }
        dialogWorldService.onAutonomousRound(toLegacy(round));
    }

    @Override
    public void onAutonomousEpisodeEnd(WorldDialogRound round) {
        if (dialogWorldService == null || round == null) {
            return;
        }
        dialogWorldService.onAutonomousEpisodeEnd(toLegacy(round));
    }

    /**
     * 契约 record → legacy 可变轮次（逐字段搬运，无换算）。
     *
     * @param round 契约轮次
     *
     * @return legacy 轮次
     */
    private static DialogRound toLegacy(WorldDialogRound round) {
        return DialogRound.builder()
                .channel(round.channel())
                .projectId(round.projectId())
                .userId(round.userId())
                .sessionId(round.sessionId())
                .sessionKey(round.sessionKey())
                .locationId(round.locationId())
                .locationName(round.locationName())
                .participantRefs(round.participantRefs())
                .playerRef(round.playerRef())
                .summary(round.summary())
                .lastMessageId(round.lastMessageId())
                .roundIndex(round.roundIndex())
                .gameSecond(round.gameSecond())
                .gameHour(round.gameHour())
                .frozen(round.frozen())
                .autonomous(round.autonomous())
                .importance(round.importance())
                .hasNewMessage(round.hasNewMessage())
                .build();
    }
}
