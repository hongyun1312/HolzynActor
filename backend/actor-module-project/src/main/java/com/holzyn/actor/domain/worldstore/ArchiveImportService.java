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
import com.holzyn.actor.support.archive.ArchiveContent;
import com.holzyn.actor.support.archive.ArchiveContentImporter;
import com.holzyn.actor.support.archive.ArchiveDescriptor;
import com.holzyn.actor.support.archive.ArchiveImportReport;
import com.holzyn.actor.support.archive.ArchivePackage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code .holzyn} 归档包的统一导入入口（按包内清单把内容分派给认识的模块）。
 *
 * <p><b>为什么需要它</b>：{@code .holzyn} 已经不只装世界——陪伴角色档案同样用它。如果每个内容类型
 * 各占一个上传入口，用户就得先知道"这个文件该在哪个页面导入"；而包的清单（{@code package.json}）
 * 本来就已经写明内容类型，让程序读它来分派是最直接的解法。</p>
 *
 * <p><b>为什么不 import 具体插件</b>：分派靠 {@link ArchiveContentImporter}（技术支撑层定义的
 * 接口），各插件自己声明认识哪种内容；本类只按 {@link ArchiveContent#kind()} 路由。新增一种内容
 * 不需要改这里——这正是"容器通用、内容插件化"的落点。</p>
 *
 * <p><b>世界内容为什么单独走</b>：世界包需要流式解包 + 库文件改写 + uid 冲突处理，且包体可能有
 * 几 GB；把它塞进"解包到临时目录再分派"的通路会让磁盘占用翻倍。没有清单的老包也一律按世界包处理
 * （向后兼容）。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
@Service
public class ArchiveImportService {

    private static final Logger log = LoggerFactory.getLogger(ArchiveImportService.class);

    /** 世界存档包的导入实现（本模块内，直接调用） */
    private final WorldArchiveService worlds;

    /** 各插件注册的内容导入器（没有匹配项时按"不认识"处理） */
    private final ObjectProvider<ArchiveContentImporter> importers;

    public ArchiveImportService(WorldArchiveService worlds, ObjectProvider<ArchiveContentImporter> importers) {
        this.worlds = worlds;
        this.importers = importers;
    }

    /**
     * 可重复打开的输入流来源。
     *
     * <p>为什么要"可重复打开"：先扫清单再决定怎么解包，同一个上传要读两次；multipart 的
     * {@code getInputStream()} 允许重复调用（内存或临时文件承载），因此这里传的是工厂而不是流。</p>
     */
    @FunctionalInterface
    public interface StreamSource {

        /**
         * 打开一个新的输入流（调用方负责关闭）。
         *
         * @return 输入流
         *
         * @throws IOException 打开失败
         */
        InputStream open() throws IOException;
    }

    /**
     * 导入结果。
     *
     * @param kind       包内主要内容类型（{@code world} / {@code companion} / {@code mixed}）
     * @param world      世界导入结果（非世界包时为 null）
     * @param reports    各内容块的导入结果（世界包时为空；冲突项在 {@code status=CONFLICT}）
     * @param elapsedMs  耗时
     */
    public record ImportOutcome(String kind, WorldArchiveService.ImportResult world,
                                List<ArchiveImportReport> reports, long elapsedMs) {
    }

    /**
     * 导入任意 {@code .holzyn} 包。
     *
     * @param source   可重复打开的输入流来源
     * @param fileName 原始文件名（日志与来源记录）
     * @param userId   归属用户
     *
     * @return 导入结果
     *
     * @throws BizException 400 包损坏；422 包里没有本版本认识的内容
     */
    public ImportOutcome importPackage(StreamSource source, String fileName, Long userId) {
        long start = System.currentTimeMillis();
        ArchiveDescriptor descriptor = peek(source);
        if (descriptor == null || descriptor.has(ArchivePackage.KIND_WORLD)) {
            try (InputStream in = source.open()) {
                WorldArchiveService.ImportResult world = worlds.importPackage(in, fileName, userId);
                return new ImportOutcome(ArchivePackage.KIND_WORLD, world, List.of(),
                        System.currentTimeMillis() - start);
            } catch (IOException e) {
                throw new BizException(400, "读取存档包失败：" + e.getMessage());
            }
        }

        Path tmp = null;
        try {
            tmp = Files.createTempDirectory("holzyn-archive-import-");
            try (InputStream in = source.open()) {
                ArchivePackage.extract(in, tmp);
            }
            List<ArchiveImportReport> reports = new ArrayList<>();
            for (ArchiveContent content : ArchiveDescriptor.safeContents(descriptor.contents())) {
                ArchiveContentImporter importer = importerFor(content.normalizedKind());
                if (importer == null) {
                    reports.add(ArchiveImportReport.skipped(content.kind(), content.label(),
                            "本版本不认识这种内容块"));
                    continue;
                }
                reports.add(importer.importContent(content, tmp));
            }
            if (reports.stream().noneMatch(r -> r.status() != ArchiveImportReport.Status.SKIPPED)) {
                throw new BizException(422, "包里没有本版本能导入的内容（内含：" + descriptor.kinds() + "）");
            }
            log.info("[archive-import] 非世界包导入完成 file={} 内容={} 结果={}",
                    fileName, descriptor.kinds(), reports.stream().map(ArchiveImportReport::status).toList());
            return new ImportOutcome(kindOf(descriptor), null, reports, System.currentTimeMillis() - start);
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(400, "读取归档包失败：" + e.getMessage());
        } finally {
            ArchivePackage.deleteTreeQuietly(tmp);
        }
    }

    /** 扫清单（不消费整个包） */
    private ArchiveDescriptor peek(StreamSource source) {
        try (InputStream in = source.open()) {
            return ArchivePackage.peekDescriptor(in);
        } catch (IOException e) {
            throw new BizException(400, "读取归档包失败：" + e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new BizException(400, e.getMessage());
        }
    }

    /** 按类型找导入器（大小写不敏感） */
    private ArchiveContentImporter importerFor(String kind) {
        for (ArchiveContentImporter importer : importers.orderedStream().toList()) {
            if (importer.kind() != null && importer.kind().trim().equalsIgnoreCase(kind)) {
                return importer;
            }
        }
        return null;
    }

    /** 包内主要内容类型 */
    private static String kindOf(ArchiveDescriptor descriptor) {
        List<String> kinds = descriptor.kinds();
        if (kinds.isEmpty()) {
            return "unknown";
        }
        return kinds.size() == 1 ? kinds.get(0) : "mixed";
    }
}
