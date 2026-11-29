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

package com.holzyn.actor.support.archive;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 归档容器读写单测：清单往返、zip 往返、老包兼容、路径穿越拒绝。
 */
class ArchivePackageTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("清单：写入后再读回，字段与内容块一致")
    void descriptorRoundTrip() throws IOException {
        ArchiveContent content = new ArchiveContent(ArchivePackage.KIND_COMPANION, "1.0", "companion/",
                "小鲸", Map.of("messages", 12L, "threads", 3L), null);
        ArchiveDescriptor descriptor = new ArchiveDescriptor(ArchivePackage.FORMAT, ArchivePackage.FORMAT_VERSION,
                "2026-11-24T14:00:00", "1.1.4-beta.1", List.of(content));

        ArchivePackage.writeDescriptor(temp, descriptor);
        ArchiveDescriptor read = ArchivePackage.readDescriptor(temp);

        assertNotNull(read);
        assertEquals(ArchivePackage.FORMAT, read.format());
        assertEquals("2026-11-24T14:00:00", read.createdAt());
        assertEquals(1, read.contents().size());
        assertEquals("companion", read.contents().get(0).normalizedKind());
        assertEquals("companion", read.contents().get(0).normalizedPath());
        assertEquals(12L, read.contents().get(0).counts().get("messages"));
        assertTrue(read.has("COMPANION"), "内容类型匹配必须大小写不敏感");
        assertFalse(read.has("world"));
    }

    @Test
    @DisplayName("老包：没有 package.json 时读清单返回 null（调用方按旧世界包处理）")
    void oldPackageHasNoDescriptor() {
        assertNull(ArchivePackage.readDescriptor(temp));
    }

    @Test
    @DisplayName("zip：目录打包后可重新解出同样内容，且能被 peek 读到清单")
    void zipRoundTripAndPeek() throws IOException {
        Files.createDirectories(temp.resolve("companion"));
        Files.writeString(temp.resolve("companion/profile.json"), "{\"name\":\"小鲸\"}", StandardCharsets.UTF_8);
        ArchivePackage.writeDescriptor(temp, new ArchiveDescriptor(ArchivePackage.FORMAT,
                ArchivePackage.FORMAT_VERSION, null, null,
                List.of(new ArchiveContent(ArchivePackage.KIND_COMPANION, "1.0", "companion", "小鲸",
                        Map.of(), null))));

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int entries = ArchivePackage.zipDirectory(temp, buffer);
        assertEquals(2, entries);

        ArchiveDescriptor peeked = ArchivePackage.peekDescriptor(new ByteArrayInputStream(buffer.toByteArray()));
        assertNotNull(peeked);
        assertTrue(peeked.has(ArchivePackage.KIND_COMPANION));

        Path out = temp.resolveSibling("unpacked");
        int extracted = ArchivePackage.extract(new ByteArrayInputStream(buffer.toByteArray()), out);
        assertEquals(2, extracted);
        assertEquals("{\"name\":\"小鲸\"}",
                Files.readString(out.resolve("companion/profile.json"), StandardCharsets.UTF_8).trim());
    }

    @Test
    @DisplayName("zip-slip：含 .. 或绝对路径的条目一律拒绝")
    void rejectsTraversalEntries() throws IOException {
        for (String name : List.of("../evil.txt", "/abs.txt", "a/../../evil.txt")) {
            byte[] zip = zipWithEntry(name, "x");
            IOException e = assertThrows(IOException.class,
                    () -> ArchivePackage.extract(new ByteArrayInputStream(zip), temp.resolve("out")));
            assertTrue(e.getMessage().contains("非法路径") || e.getMessage().contains("越权路径"), e.getMessage());
        }
    }

    @Test
    @DisplayName("清单：格式主版本不一致时拒绝解析")
    void rejectsIncompatibleFormatVersion() {
        String json = "{\"format\":\"holzyn\",\"formatVersion\":\"9.0\",\"contents\":[]}";
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ArchivePackage.parse(json, "package.json"));
        assertTrue(e.getMessage().contains("格式不兼容"), e.getMessage());
    }

    @Test
    @DisplayName("清单：不是 holzyn 容器时拒绝解析")
    void rejectsForeignFormat() {
        String json = "{\"format\":\"something-else\",\"formatVersion\":\"1.0\"}";
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ArchivePackage.parse(json, "package.json"));
        assertTrue(e.getMessage().contains("不是 HolzynActor 归档包"), e.getMessage());
    }

    private static byte[] zipWithEntry(String name, String content) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return buffer.toByteArray();
    }
}
