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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.event.ConversationLiveSseHub;
import com.holzyn.actor.shared.port.ConversationLiveListener;
import com.holzyn.actor.shared.port.ConversationLivePort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 对话实时消息订阅端口的过渡实现（写入；R7 随 agent/对话构件收口）。
 *
 * <p><b>为什么翻译在适配器</b>：{@code ConversationLiveSseHub} 的广播载荷是
 * {@code Map<String,Object>}（messageId/characterId/characterName/role/type/content/gameTimeText），
 * 而契约只暴露消费方真正读的三个值。翻译放在这里，Map 的形状就只属于 agent 模块内部；
 * 上移到契约会踩「禁 Map」红线，下推到 map 侧就等于让沙盘认识广播载荷的全部键。</p>
 *
 * <p><b>过滤口径与迁移前完全一致</b>：{@code characterId == null} 是系统叙述（角色无关），
 * 原来由沙盘 SSE 中心在回调里丢弃；契约注释承诺「提供方已过滤」，所以这段判断搬到本适配器。
 * 文本为空、或 {@code characterId} 不是数字（历史载荷里出现过字符串形式）同样丢弃——
 * 都按「这条消息不进 NPC 对话气泡」处理，不猜测、不补默认值。</p>
 *
 * <p><b>为什么 {@code ObjectProvider} 而不是直接引用</b>：沙盘 SSE 中心是本端口的唯一消费方，
 * 而它的装配链已经很长（{@code WorldSandboxSseHub → … → WorldEngine}）；广播中心本身是叶子 Bean，
 * 但把解析延到 {@link #addListener} 可以保证「订阅这件事」不会成为启动顺序的约束。</p>
 *
 * <p><b>事务语义</b>：不开事务（§5.4 T2）。本适配器只往进程内监听器列表里注册一个回调，
 * 回调发生在消息已落库之后，注册动作本身没有副作用。</p>
 */
public class ConversationLivePortAdapter implements ConversationLivePort {

    /** 会话实时广播中心（agent 模块；可空——裁剪装配下没有它，注册退化为 no-op） */
    private final ObjectProvider<ConversationLiveSseHub> hubProvider;

    /**
     * 构造器。
     *
     * @param hubProvider 会话实时广播中心提供者（装配期不解析）
     */
    public ConversationLivePortAdapter(ObjectProvider<ConversationLiveSseHub> hubProvider) {
        this.hubProvider = hubProvider;
    }

    @Override
    public void addListener(ConversationLiveListener listener) {
        if (listener == null) {
            return;
        }
        ConversationLiveSseHub hub = hubProvider == null ? null : hubProvider.getIfAvailable();
        if (hub == null) {
            return;
        }
        hub.addListener((conversationId, data) -> {
            if (conversationId == null || data == null) {
                return;
            }
            // 系统叙述（角色无关）不进 NPC 对话气泡——迁移前由沙盘侧判断，现归提供方
            Object characterId = data.get("characterId");
            if (characterId == null) {
                return;
            }
            String content = data.get("content") == null ? null : String.valueOf(data.get("content"));
            if (content == null || content.isBlank()) {
                return;
            }
            Long id = toLong(characterId);
            if (id == null) {
                return;
            }
            listener.onMessage(conversationId, id, content);
        });
    }

    /**
     * 把广播载荷里的 {@code characterId} 归一成 long（历史载荷可能是 {@code Integer}、
     * {@code Long} 或字符串）。
     *
     * @param raw 原始值
     *
     * @return 归一结果；无法解析时返回 {@code null}（调用方丢弃该条消息）
     */
    private static Long toLong(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
