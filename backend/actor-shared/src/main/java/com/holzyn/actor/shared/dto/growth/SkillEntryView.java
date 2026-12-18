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

package com.holzyn.actor.shared.dto.growth;

/**
 * 技能熟练度词条（能力簇）。
 *
 * <p><b>它是什么</b>：档案 ⑥ ability 里的 {@code skills}——客观熟练度（键=技能名，值 0-10）。
 * 「会不会种地、多会种」属于角色的客观能力，与 {@link SelfEfficacyEntryView} 的主观自评成对使用。</p>
 *
 * @param skill 技能名
 *
 * @param proficiency 熟练度 0-10
 */
public record SkillEntryView(String skill, double proficiency) {
}
