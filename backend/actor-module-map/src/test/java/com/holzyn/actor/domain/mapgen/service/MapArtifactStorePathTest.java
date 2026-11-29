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

package com.holzyn.actor.domain.mapgen.service;

import com.holzyn.actor.domain.mapgen.config.MapGenProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 产物目录解析与读图回归测试。
 *
 * <p><b>为什么专门盯相对数据目录</b>：{@code holzyn.actor.data-dir} 的默认值就是 {@code ./data}，
 * 用 IDE 或 {@code java -jar} 直接起应用时它是相对的。{@link Path#toAbsolutePath()} 只补前缀、
 * 不消 {@code "."} 段，而读取时的越界校验会先 {@link Path#normalize()} 解析结果再与根目录比对——
 * 两者元素序列对不上，越界校验把每一次读图都判成「非法路径」，表现就是「图生成成功、接口恒 404」。
 * 这条用例把「相对路径也必须能读回自己写出的图」钉死。</p>
 */
class MapArtifactStorePathTest {

    /** 相对数据目录（故意带 {@code .} 段，与默认配置 ./data 同形） */
    private static final String REL_DATA_DIR = "./target/tmp-mapstore-test";

    private MapArtifactStore store;

    @BeforeEach
    void setUp() {
        MapGenProperties props = new MapGenProperties();
        props.setOutputDir("");
        store = new MapArtifactStore(REL_DATA_DIR, props);
    }

    @AfterEach
    void tearDown() throws IOException {
        Path root = store.root();
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 清理失败不影响断言结论
                }
            });
        }
    }

    /**
     * 根目录必须是规范化后的绝对路径（不含 {@code .} 段）。
     */
    @Test
    void rootIsNormalizedAbsolutePath() {
        Path root = store.root();
        assertTrue(root.isAbsolute(), "产物根应为绝对路径");
        assertEquals(root, root.normalize(), "产物根应已 normalize（不得残留 . 段）");
        assertTrue(root.endsWith("worldmap"), "产物根应以 worldmap 结尾：" + root);
    }

    /**
     * 相对数据目录下：写出的地形图必须能按库里的相对路径读回。
     */
    @Test
    void writesAndReadsTerrainUnderRelativeDataDir() throws IOException {
        String stored = store.writeTerrain(7L, image());
        assertEquals("7/terrain.png", stored, "库里存的应是相对产物根的路径");

        byte[] bytes = store.readTerrain(stored);
        assertNotNull(bytes, "相对数据目录下读地形图不应为空（路径：" + store.root().resolve(stored) + "）");
        assertTrue(bytes.length > 0, "读回的地形图不应是空文件");
    }

    /**
     * 写实底图（LOD）同样按相对路径读回。
     */
    @Test
    void readsCompositeLodUnderRelativeDataDir() throws IOException {
        Path dir = store.root().resolve("9");
        Files.createDirectories(dir);
        Files.write(dir.resolve("composite-1024.png"), new byte[]{1, 2, 3, 4});

        byte[] bytes = store.readPng(MapArtifactStore.lodPath(9L, false, 1024));

        assertNotNull(bytes, "相对数据目录下读写实底图不应为空");
        assertEquals(4, bytes.length);
    }

    /**
     * 历史数据里多带一层 {@code worldmap/} 前缀的路径仍要能读回（只改写入侧会让存量地图永远 404）。
     */
    @Test
    void stripsLegacyWorldmapPrefix() throws IOException {
        store.writeTerrain(11L, image());

        byte[] bytes = store.readTerrain("worldmap/11/terrain.png");

        assertNotNull(bytes, "带历史前缀的路径应被剥离后读回");
    }

    /**
     * 空路径与越界路径都返回 null（调用方据此报 404，而不是抛异常打穿请求）。
     */
    @Test
    void rejectsBlankAndEscapingPaths() {
        assertNull(store.readTerrain(null), "空路径应返回 null");
        assertNull(store.readTerrain("  "), "空白路径应返回 null");
        assertNull(store.readTerrain("../../etc/passwd"), "越界路径应被拒绝");
        assertNull(store.readPng("../../../secret.png"), "越界路径应被拒绝");
    }

    /** 4×4 纯色图（PNG 编码器可用即可，内容不重要） */
    private static BufferedImage image() {
        BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        img.setRGB(1, 1, 0x336699);
        return img;
    }
}
