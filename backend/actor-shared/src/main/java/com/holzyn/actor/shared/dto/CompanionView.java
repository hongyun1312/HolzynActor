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

package com.holzyn.actor.shared.dto;

/**
 * 陪伴角色主档视图。
 *
 * <p><b>为什么不带行版本号</b>：主档的编辑者是同一个用户的两三个标签页，冲突窗口以秒计；
 * 把乐观锁版本号冻进契约，会逼每个调用方在读取时就记住它、在写入时原样带回，而一旦某条路径
 * 忘了带，它就成了"永远更新失败"的隐蔽缺陷。这里按「后写覆盖」处理，并靠
 * {@link #updatedAtEpochMilli()} 在界面上提示"刚刚在别处改过"。</p>
 *
 * @param companionId 角色 ID
 *
 * @param projectId 所属项目；{@code null} 表示陪伴空间（不属于任何世界）
 *
 * @param name 她的名字（用户在创建时设定）
 *
 * @param callSign 她怎么称呼用户（如「主人」）；为空表示用默认称呼
 *
 * @param avatarUrl 头像地址（可空）
 *
 * @param templateKey 人设模板键（决定默认人设与默认参数集）
 *
 * @param personaJson 人设档案 JSON（维键与世界侧角色卡同构，解析与校验在提供方）
 *
 * @param systemPrompt 补充设定（附在设定卡末尾）；为空表示不追加
 *
 * @param timeZone 她的本地时区 ID（作息与日记按此时区切日）
 *
 * @param active 是否在读；软删后为 {@code false}，历史消息与记忆仍保留
 *
 * @param createdAtEpochMilli 创建时刻（Unix 毫秒）
 *
 * @param updatedAtEpochMilli 最后修改时刻（Unix 毫秒）
 */
public record CompanionView(
        long companionId,
        Long projectId,
        String name,
        String callSign,
        String avatarUrl,
        String templateKey,
        String personaJson,
        String systemPrompt,
        String timeZone,
        boolean active,
        long createdAtEpochMilli,
        long updatedAtEpochMilli
) {
}
