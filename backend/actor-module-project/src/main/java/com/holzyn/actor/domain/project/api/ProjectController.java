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

package com.holzyn.actor.domain.project.api;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.domain.project.dto.WorldSettingRequest;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.domain.project.service.ProjectService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 世界观设定控制器（A-；V1.1.2-beta.1 起挂在 {@code /api/worlds} 下）。
 *
 * <p>职责收窄：只保留"世界内"的世界观设定读写。
 * 存档列表/详情/新建/改名/删除已全部迁到 {@link com.holzyn.actor.domain.worldstore.WorldLifecycleController}
 * （那是目录库语义，与当前挂载哪个世界无关，混在本类里会被路由到世界库）。
 * 一键生成角色卡（{@code POST /{id}/generate-cards}）在入边批次迁到
 * {@code CharacterController}——它写的是 npc 的 {@code actor_profile.persona_json}，不是世界观设定。</p>
 */
@RestController
@RequestMapping("/api/worlds")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    /**
     * 读取项目最新版本世界观设定。
     *
     * @param id 项目主键
     *
     * @return 世界观（无则 data=null）
     */
    @GetMapping("/{id}/world-setting")
    public R<WorldSettingView> worldSetting(@PathVariable("id") Long id) {
        return R.ok(projectService.getWorldSetting(id));
    }

    /**
     * 保存世界观设定（覆盖更新保存，直接修改最新记录不产生新版本）。
     *
     * @param id 项目主键
     *
     * @param dto 世界观入参
     *
     * @return 保存后的世界观（当前版本）
     */
    @PostMapping("/{id}/world-setting")
    public R<WorldSettingView> saveWorldSetting(@PathVariable("id") Long id,
                                                @Valid @RequestBody WorldSettingRequest dto) {
        return R.ok(projectService.saveWorldSetting(id, dto));
    }

    /**
     * Change the world's output language ({@code zh-CN} / {@code en-US}).
     *
     * <p>Kept separate from the full setting save so the settings page can switch language without
     * echoing the whole world setting back (a stale form would otherwise overwrite newer text).</p>
     *
     * @param id   project id
     * @param body {@code {"language": "zh-CN"|"en-US"}}
     *
     * @return the saved setting with the new language
     */
    @PutMapping("/{id}/content-language")
    public R<WorldSettingView> updateContentLanguage(@PathVariable("id") Long id,
                                                     @RequestBody(required = false) java.util.Map<String, Object> body) {
        Object raw = body == null ? null : body.get("language");
        String language = raw == null ? null : String.valueOf(raw);
        return R.ok(projectService.updateContentLanguage(id, language));
    }
}