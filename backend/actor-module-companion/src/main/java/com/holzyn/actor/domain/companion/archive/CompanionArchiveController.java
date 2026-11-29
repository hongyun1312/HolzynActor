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

package com.holzyn.actor.domain.companion.archive;

import com.holzyn.actor.domain.companion.plugin.CompanionAvailability;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.support.archive.ArchivePackage;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 陪伴角色档案的导出 / 导入接口（{@code .holzyn} 容器里的 {@code companion} 内容块）。
 *
 * <p><b>为什么导出是流式响应</b>：档案里可能有几十万条消息，先落盘成完整 zip 再返回会让磁盘占用
 * 翻倍、首字节时间也变成"全部导出完成之后"。流式只在导出期间多一个临时目录（结束即删）。</p>
 *
 * <p><b>为什么导入分两次调用（预览 + 导入）</b>："覆盖"会抹掉本机已有的对话，属于不可逆操作。
 * 先预览让用户看清"包里是谁、多少条消息、本机是否已有她"，再决定覆盖还是另存，比事后弹一个
 * 「上次操作已覆盖」要诚实得多。</p>
 *
 * <p><b>为什么与世界存档分属两个端点</b>：陪伴数据住在目录库、世界数据住在世界目录，两者的
 * 落位与身份判定完全不同。容器只负责识别"包里有什么"，具体怎么落库由各自模块决定。</p>
 *
 * <p>所属模块：domain/companion（陪伴域）</p>
 */
@RestController
@RequestMapping("/api/companions")
public class CompanionArchiveController {

    private final CompanionAvailability availability;
    private final CompanionArchiveService archive;

    public CompanionArchiveController(CompanionAvailability availability, CompanionArchiveService archive) {
        this.availability = availability;
        this.archive = archive;
    }

    /**
     * 导出角色档案（{@code Content-Disposition: attachment}，边打边下载）。
     *
     * @param companionId 角色 ID
     *
     * @return 附件下载响应
     *
     * @throws BizException 角色不存在（404）
     */
    @GetMapping("/{companionId}/export")
    public ResponseEntity<StreamingResponseBody> export(@PathVariable Long companionId) {
        availability.requireEnabled();
        String fileName = archive.fileName(companionId);
        String encoded;
        try {
            encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        } catch (RuntimeException e) {
            encoded = "companion-" + companionId + ".holzyn";
        }
        StreamingResponseBody body = out -> archive.export(companionId, out);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }

    /**
     * 导入前预览（不落库）。
     *
     * @param file 档案包（multipart）
     *
     * @return 摘要（名字 / 条目数 / 本机是否已有同一角色）
     *
     * @throws BizException 400 包损坏；422 不是陪伴档案包
     */
    @PostMapping("/import/preview")
    public R<CompanionArchiveService.Preview> preview(@RequestParam("file") MultipartFile file) {
        availability.requireEnabled();
        return withExtracted(file, archive::preview);
    }

    /**
     * 导入角色档案。
     *
     * @param file 档案包（multipart）
     *
     * @param mode 导入语义：{@code AUTO}（默认，冲突时返回 {@code CONFLICT} 不写库）/
     *             {@code OVERWRITE}（覆盖本机同一角色）/ {@code NEW}（另存为新角色）
     *
     * @return 导入结果（{@code status=CONFLICT} 时前端应询问用户后再带模式重试）
     *
     * @throws BizException 400 包损坏；422 不是陪伴档案包
     */
    @PostMapping("/import")
    public R<CompanionArchiveService.ImportResult> importPackage(@RequestParam("file") MultipartFile file,
                                                                 @RequestParam(value = "mode", required = false)
                                                                 String mode) {
        availability.requireEnabled();
        CompanionArchiveService.ImportMode parsed = CompanionArchiveService.ImportMode.parse(mode);
        return withExtracted(file, root -> archive.importFrom(root, parsed));
    }

    /**
     * 解包到临时目录并执行动作（无论成功失败都清理）。
     *
     * @param file   上传的包
     *
     * @param action 读完临时目录后的动作
     *
     * @param <T>    返回值类型
     *
     * @return 包装后的响应
     */
    private <T> R<T> withExtracted(MultipartFile file, java.util.function.Function<Path, T> action) {
        if (file == null || file.isEmpty()) {
            throw new BizException(400, "请选择要导入的 .holzyn 陪伴档案");
        }
        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("holzyn-companion-import-");
            try (InputStream in = file.getInputStream()) {
                ArchivePackage.extract(in, tmp);
            }
            return R.ok(action.apply(tmp));
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(400, "读取档案包失败：" + e.getMessage());
        } finally {
            ArchivePackage.deleteTreeQuietly(tmp);
        }
    }
}
