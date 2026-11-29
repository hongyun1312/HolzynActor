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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * {@code .holzyn} 归档包的容器读写（{@code package.json} + zip 工具）。
 *
 * <p><b>为什么容器能力在 actor-support 而不是某个业务模块</b>：{@code .holzyn} 同时被世界存档
 * （{@code actor-module-project}）与陪伴档案（{@code actor-module-companion}）使用，而插件之间
 * 不允许互相依赖。放在 {@code actor-shared} 也不行——那里是纯契约层，只允许 JDK 与 record；
 * zip/Jackson 是技术手段，正是本构件的定位。</p>
 *
 * <p><b>兼容口径</b>：老包没有 {@code package.json}，读取方得到 {@code null} 后按"只含世界"处理；
 * 新包一定带它，且 {@code contents} 至少一项。写包时先写内容再写清单，读取时先读清单再按需取内容
 * ——清单缺失或损坏不会让整个包解析失败，只让"这个包装了什么"变成未知。</p>
 *
 * <p><b>路径安全</b>：解包时对每个条目做规范化并校验仍在目标目录内（zip-slip）。包内条目名统一用
 * {@code /}，Windows 上解出来也能被普遍工具读。</p>
 *
 * <p>所属构件：actor-support（技术支撑，无业务语义）</p>
 */
public final class ArchivePackage {

    /** 容器清单文件名（包根） */
    public static final String DESCRIPTOR_ENTRY = "package.json";

    /** 容器格式标识 */
    public static final String FORMAT = "holzyn";

    /** 容器格式版本（升级时必须提供读取兼容或明确拒绝） */
    public static final String FORMAT_VERSION = "1.0";

    /** 世界内容块类型（与 {@code WorldManifest} 的世界包对应） */
    public static final String KIND_WORLD = "world";

    /** 陪伴角色档案内容块类型 */
    public static final String KIND_COMPANION = "companion";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ArchivePackage() {
    }

    // ------------------------------------------------------------------ 清单读写

    /**
     * 写容器清单（覆盖写）。
     *
     * @param root       包根目录
     *
     * @param descriptor 清单
     *
     * @throws UncheckedIOException 写失败
     */
    public static void writeDescriptor(Path root, ArchiveDescriptor descriptor) {
        try {
            Files.createDirectories(root);
            Files.writeString(root.resolve(DESCRIPTOR_ENTRY), toJson(descriptor), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("写入归档包清单失败：" + root, e);
        }
    }

    /**
     * 读包根目录里的容器清单。
     *
     * @param root 包根目录
     *
     * @return 清单；文件不存在时返回 {@code null}（老包 / 非容器包）
     *
     * @throws IllegalArgumentException 文件存在但不可解析
     */
    public static ArchiveDescriptor readDescriptor(Path root) {
        Path file = root.resolve(DESCRIPTOR_ENTRY);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8), file.toString());
        } catch (IOException e) {
            throw new IllegalArgumentException("读取归档包清单失败：" + file + "（" + e.getMessage() + "）", e);
        }
    }

    /**
     * 不解包、只从 zip 流里读清单（用于"这是世界包还是角色包"的分流）。
     *
     * <p>只顺序扫描条目直到命中 {@link #DESCRIPTOR_ENTRY}，因此对大包也很快；找不到即返回
     * {@code null}（老世界包）。传入的流由调用方管理：本方法不关闭它。</p>
     *
     * @param in zip 输入流（不关闭）
     *
     * @return 清单；包里没有清单条目时返回 {@code null}
     *
     * @throws IllegalArgumentException 清单存在但不可解析
     */
    public static ArchiveDescriptor peekDescriptor(InputStream in) {
        ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8);
        try {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && DESCRIPTOR_ENTRY.equals(entry.getName().replace('\\', '/'))) {
                    byte[] bytes = zip.readAllBytes();
                    return parse(new String(bytes, StandardCharsets.UTF_8), DESCRIPTOR_ENTRY);
                }
            }
            return null;
        } catch (IOException e) {
            throw new IllegalArgumentException("扫描归档包清单失败（文件可能不是 zip）：" + e.getMessage(), e);
        }
    }

    /**
     * 序列化清单（字段顺序固定，便于 diff 与人工核对）。
     *
     * @param descriptor 清单
     *
     * @return JSON 文本
     */
    public static String toJson(ArchiveDescriptor descriptor) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("format", descriptor.format() == null ? FORMAT : descriptor.format());
        root.put("formatVersion", descriptor.formatVersion() == null ? FORMAT_VERSION : descriptor.formatVersion());
        putIfPresent(root, "createdAt", descriptor.createdAt());
        putIfPresent(root, "producer", descriptor.producer());
        ArrayNode contents = root.putArray("contents");
        for (ArchiveContent content : ArchiveDescriptor.safeContents(descriptor.contents())) {
            ObjectNode node = contents.addObject();
            putIfPresent(node, "kind", content.kind());
            putIfPresent(node, "version", content.version());
            putIfPresent(node, "path", content.normalizedPath());
            putIfPresent(node, "label", content.label());
            putIfPresent(node, "sha256", content.sha256());
            ObjectNode counts = node.putObject("counts");
            if (content.counts() != null) {
                content.counts().forEach((key, value) -> {
                    if (key != null && value != null) {
                        counts.put(key, value.longValue());
                    }
                });
            }
        }
        return MAPPER.writeValueAsString(root);
    }

    /**
     * 解析清单文本。
     *
     * @param text  JSON 文本
     *
     * @param where 出错时的定位信息（文件路径 / 条目名）
     *
     * @return 清单（非空）
     *
     * @throws IllegalArgumentException 不是合法 JSON 或形状不对
     */
    public static ArchiveDescriptor parse(String text, String where) {
        JsonNode root;
        try {
            root = MAPPER.readTree(text == null ? "" : text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("归档包清单不是合法 JSON：" + where, e);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("归档包清单根节点必须是对象：" + where);
        }
        Map<String, JsonNode> byName = new LinkedHashMap<>();
        root.properties().forEach(e -> byName.put(e.getKey(), e.getValue()));

        String format = optText(byName.get("format"));
        if (format != null && !FORMAT.equalsIgnoreCase(format)) {
            throw new IllegalArgumentException("不是 HolzynActor 归档包（format=" + format + "）：" + where);
        }
        String version = optText(byName.get("formatVersion"));
        if (version != null && !supportedFormat(version)) {
            throw new IllegalArgumentException("归档包格式不兼容：需要 " + FORMAT_VERSION + "，实际 " + version
                    + "（" + where + "）");
        }
        List<ArchiveContent> contents = new ArrayList<>();
        JsonNode contentsNode = byName.get("contents");
        if (contentsNode != null && contentsNode.isArray()) {
            for (JsonNode item : contentsNode) {
                if (item == null || !item.isObject()) {
                    continue;
                }
                Map<String, Long> counts = new LinkedHashMap<>();
                JsonNode countsNode = item.get("counts");
                if (countsNode != null && countsNode.isObject()) {
                    countsNode.properties().forEach(e -> {
                        if (e.getValue() != null && e.getValue().isNumber()) {
                            counts.put(e.getKey(), e.getValue().asLong());
                        }
                    });
                }
                contents.add(new ArchiveContent(
                        optText(item.get("kind")), optText(item.get("version")), optText(item.get("path")),
                        optText(item.get("label")), counts, optText(item.get("sha256"))));
            }
        }
        return new ArchiveDescriptor(format == null ? FORMAT : format,
                version == null ? FORMAT_VERSION : version,
                optText(byName.get("createdAt")), optText(byName.get("producer")), contents);
    }

    // ------------------------------------------------------------------ zip 工具

    /**
     * 把目录打成 zip 写到给定流（不关闭调用方流之外的东西：内部 {@link ZipOutputStream} 会 finish
     * 但不 close 外部流）。
     *
     * @param root 目录（其下的相对路径即条目名）
     *
     * @param out  输出流
     *
     * @return 写入的文件条目数
     *
     * @throws IOException 读/写失败
     */
    public static int zipDirectory(Path root, OutputStream out) throws IOException {
        int entries = 0;
        ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8);
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(rel));
                Files.copy(file, zip);
                zip.closeEntry();
                entries++;
            }
        }
        zip.finish();
        zip.flush();
        return entries;
    }

    /**
     * 解包到目标目录（防 zip-slip）。
     *
     * @param in        zip 输入流（不关闭；调用方负责）
     *
     * @param destDir   目标目录（不存在则建）
     *
     * @return 解出的文件条目数
     *
     * @throws IOException 条目非法或读写失败
     */
    public static int extract(InputStream in, Path destDir) throws IOException {
        Files.createDirectories(destDir);
        Path root = destDir.toAbsolutePath().normalize();
        int entries = 0;
        ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8);
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            String name = entry.getName().replace('\\', '/');
            if (name.isBlank() || name.startsWith("/") || name.contains("..")) {
                throw new IOException("归档包含非法路径条目：" + name);
            }
            Path target = root.resolve(name).normalize();
            if (!target.startsWith(root)) {
                throw new IOException("归档包含越权路径条目：" + name);
            }
            if (entry.isDirectory()) {
                Files.createDirectories(target);
                continue;
            }
            Files.createDirectories(target.getParent());
            Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
            entries++;
        }
        return entries;
    }

    /**
     * 目录下全部条目名（相对路径、{@code /} 分隔、已排序；诊断与测试用）。
     *
     * @param root 目录
     *
     * @return 条目名列表（目录不存在时为空）
     */
    public static List<String> listEntries(Path root) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** 目录总字节数（不跟随符号链接） */
    public static long dirSize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0L;
                }
            }).sum();
        } catch (IOException e) {
            return 0L;
        }
    }

    /** 文件 sha256（十六进制小写） */
    public static String sha256(Path file) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder(64);
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new UncheckedIOException("计算 sha256 失败：" + file, new IOException(e));
        }
    }

    /** 静默删目录（清理临时目录用；失败只忽略） */
    public static void deleteTreeQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException ignored) {
            // 临时目录清理失败不影响结果；操作系统重启后可回收
        }
    }

    // ------------------------------------------------------------------ 内部

    /** 主版本号必须一致（{@code 1.x} 读 {@code 1.y}），次版本只作诊断 */
    private static boolean supportedFormat(String version) {
        String[] a = FORMAT_VERSION.split("\\.");
        String[] b = version.split("\\.");
        return a[0].equals(b[0]);
    }

    private static void putIfPresent(ObjectNode node, String key, String value) {
        if (value != null && !value.isBlank()) {
            node.put(key, value);
        }
    }

    private static String optText(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text;
    }
}
