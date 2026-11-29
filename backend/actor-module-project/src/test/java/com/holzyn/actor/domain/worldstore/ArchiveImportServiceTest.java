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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 归档导入分派单测：世界包走世界导入、陪伴包走插件导入、陌生内容拒绝。
 */
class ArchiveImportServiceTest {

    @TempDir
    Path temp;

    private WorldArchiveService worlds;
    private ObjectProvider<ArchiveContentImporter> importers;
    private ArchiveImportService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        worlds = mock(WorldArchiveService.class);
        importers = mock(ObjectProvider.class);
        service = new ArchiveImportService(worlds, importers);
    }

    @Test
    @DisplayName("没有 package.json 的老包 → 按世界包导入（向后兼容）")
    void legacyPackageGoesToWorldImport() throws Exception {
        when(worlds.importPackage(any(InputStream.class), eq("old.holzyn"), eq(1L)))
                .thenReturn(new WorldArchiveService.ImportResult(9L, "uid-9", "旧世界", false,
                        1024L, 3, 500L, 20L, 12L));

        ArchiveImportService.ImportOutcome outcome = service.importPackage(streamsOf(legacyZip()), "old.holzyn", 1L);

        assertEquals(ArchivePackage.KIND_WORLD, outcome.kind());
        assertEquals(9L, outcome.world().worldId());
        assertTrue(outcome.reports().isEmpty());
    }

    @Test
    @DisplayName("陪伴档案包 → 分派给声明 companion 的导入器，世界导入不参与")
    void companionPackageGoesToImporter() throws Exception {
        ArchiveContentImporter companionImporter = mock(ArchiveContentImporter.class);
        when(companionImporter.kind()).thenReturn("companion");
        when(companionImporter.importContent(any(ArchiveContent.class), any(Path.class)))
                .thenReturn(ArchiveImportReport.imported("companion", "小鲸", 77L, "已导入",
                        Map.of("messages", 12L)));
        when(importers.orderedStream()).thenReturn(Stream.of(companionImporter));

        ArchiveImportService.ImportOutcome outcome = service.importPackage(
                streamsOf(companionZip()), "小鲸.holzyn", 1L);

        assertEquals("companion", outcome.kind());
        assertNull(outcome.world());
        assertEquals(1, outcome.reports().size());
        assertEquals(77L, outcome.reports().get(0).targetId());
        verify(worlds, never()).importPackage(any(), any(), anyLong());
    }

    @Test
    @DisplayName("包里只有本版本不认识的内容 → 422，且不静默当成功")
    void unknownContentRejected() throws Exception {
        when(importers.orderedStream()).thenReturn(Stream.empty());
        byte[] zip = zipOf(Map.of(
                ArchivePackage.DESCRIPTOR_ENTRY,
                ArchivePackage.toJson(new ArchiveDescriptor(ArchivePackage.FORMAT,
                        ArchivePackage.FORMAT_VERSION, null, null,
                        List.of(new ArchiveContent("future-mod", "1.0", "future", "未来内容", Map.of(), null)))),
                "future/a.json", "{}"));

        BizException e = assertThrows(BizException.class,
                () -> service.importPackage(streamsOf(zip), "future.holzyn", 1L));
        assertEquals(422, e.getCode());
        assertTrue(e.getMessage().contains("future-mod"), e.getMessage());
    }

    // ------------------------------------------------------------------ 构造包

    private static ArchiveImportService.StreamSource streamsOf(byte[] zip) {
        return () -> new ByteArrayInputStream(zip);
    }

    /** 老世界包：只有 world.mv.db（无清单） */
    private static byte[] legacyZip() throws Exception {
        return zipOf(Map.of("world.mv.db", "not-a-real-db"));
    }

    /** 陪伴档案包：清单 + 主档 */
    private static byte[] companionZip() throws Exception {
        return zipOf(Map.of(
                ArchivePackage.DESCRIPTOR_ENTRY,
                ArchivePackage.toJson(new ArchiveDescriptor(ArchivePackage.FORMAT,
                        ArchivePackage.FORMAT_VERSION, null, null,
                        List.of(new ArchiveContent("companion", "1.0", "companion", "小鲸",
                                Map.of("messages", 12L), null)))),
                "companion/profile.json", "{\"name\":\"小鲸\",\"companionUid\":\"uid-1\"}"));
    }

    private static byte[] zipOf(Map<String, String> entries) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
}
