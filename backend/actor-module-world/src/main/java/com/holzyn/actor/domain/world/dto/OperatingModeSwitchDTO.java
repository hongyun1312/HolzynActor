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

package com.holzyn.actor.domain.world.dto;

/**
 * 切换运行模式的请求体。
 *
 * <p><b>为什么 {@code confirmThaw} 可空而不是原始 {@code boolean}</b>：缺省与「明确说不」在语义上
 * 都是「没确认」，但可空让服务端能区分「客户端没带这个字段」——旧版前端（不带该字段）发来的
 * 切换请求应该按未确认处理并给出可读的 409，而不是被反序列化成 {@code false} 后同样报 409
 * 却没人知道为什么。</p>
 *
 * @param mode        目标模式取值：{@code world} / {@code chat} / {@code companion}
 *
 * @param confirmThaw 是否确认解冻（仅从聊天模式切回世界模式时需要）
 *
 * @param source      触发来源：{@code manual} / {@code page} / {@code system}；空按 manual
 */
public record OperatingModeSwitchDTO(
        String mode,
        Boolean confirmThaw,
        String source
) {
}
