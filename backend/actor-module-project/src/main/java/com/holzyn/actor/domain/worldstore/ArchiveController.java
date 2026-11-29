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

package com.holzyn.actor.domain.worldstore;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 归档包的通用导入接口（{@code .holzyn}：世界 / 陪伴档案，按包内清单自动分派）。
 *
 * <p><b>为什么另开一个 {@code /api/archives}</b>：原来的 {@code /api/worlds/import} 语义是
 * "导入一个世界"，返回结构也是世界专用的。容器化之后同一个文件可能是世界，也可能是角色档案，
 * 因此需要一个"结果可能是任意内容"的入口；旧端点保持原语义（只收世界包），避免既有调用方与
 * 存档页行为漂移。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
@RestController
@RequestMapping("/api/archives")
public class ArchiveController {

    private final ArchiveImportService importService;
    private final ObjectProvider<IdentityPort> identityPort;

    public ArchiveController(ArchiveImportService importService, ObjectProvider<IdentityPort> identityPort) {
        this.importService = importService;
        this.identityPort = identityPort;
    }

    /**
     * 导入任意 {@code .holzyn} 包。
     *
     * @param file 归档包（multipart）
     *
     * @return 导入结果：世界包返回 {@code world}；角色档案返回 {@code reports}（冲突项为
     *         {@code status=CONFLICT}，前端应询问用户后带模式重试陪伴导入端点）
     *
     * @throws BizException 400 文件为空/包损坏；422 包里没有本版本认识的内容
     */
    @PostMapping("/import")
    public R<ArchiveImportService.ImportOutcome> importPackage(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请选择要导入的 .holzyn 文件");
        }
        IdentityPort identity = identityPort.getIfAvailable();
        Long userId = identity == null ? 1L : identity.currentUserId();
        return R.ok(importService.importPackage(file::getInputStream, file.getOriginalFilename(), userId));
    }
}
