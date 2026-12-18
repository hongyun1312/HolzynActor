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

package com.holzyn.actor.shared.dto.character;

/**
 * 进入世界时提交的化身设定。
 *
 * <p><b>只提交「身份」，不提交「位置」</b>：落位是世界的空间知识（出生点、可达性、地形可站立性），
 * 由提供方按当前地图决定。调用方指定位置会把「地图换了以后旧坐标还指得上吗」这个问题带到每个客户端。</p>
 *
 * @param name 化身在这个世界的名字（必填，去空白后不得为空）
 *
 * @param personaJson 身份设定 JSON（可空）
 */
public record AvatarDraft(String name, String personaJson) {
}
