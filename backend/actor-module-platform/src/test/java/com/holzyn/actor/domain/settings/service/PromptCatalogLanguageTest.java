package com.holzyn.actor.domain.settings.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Keeps the built-in prompt catalog English (design A3).
 *
 * Chinese in this catalog is a defect, not a style choice: the instruction layer has to be
 * identical across worlds so it can be cached, and a stray Chinese sentence re-forks the prefix at
 * the exact byte where it appears. Two directories are the allowed exception, and both are stored
 * column values rather than instructions: the gender enum of {@code ordinary_npc_gen}, read by the
 * relationship and pregnancy rules, and the map asset category tokens, which the S2 gate compares
 * against its own fixed list - translating either would break parsing instead of helping caching.
 */
class PromptCatalogLanguageTest {

    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");

    /** Prompt directory whose Chinese is stored data rather than instruction text. */
    private static final Set<String> STORED_VALUE_DIRS = Set.of("ordinary_npc_gen", "world_map_assets",
            "world_map_profile");

    /** The only Chinese allowed in those directories: values written to the database verbatim. */
    private static final List<String> STORED_VALUES = List.of("男", "女", "无性",
            "民居", "商铺", "工坊", "公共", "生产", "水工", "自然");

    @Test
    void builtinPromptsContainNoChineseInstructionText() throws IOException, URISyntaxException {
        Path root = promptRoot();
        List<String> offending = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (STORED_VALUE_DIRS.contains(file.getParent().getFileName().toString())) {
                    for (String value : STORED_VALUES) {
                        text = text.replace(value, "");
                    }
                }
                if (CJK.matcher(text).find()) {
                    offending.add(root.relativize(file).toString());
                }
            }
        }
        assertTrue(offending.isEmpty(), () -> "指令层模板仍含中文（应全英文，落库枚举值除外）: " + offending);
    }

    @Test
    void sharedSkeletonIsEnglish() throws IOException, URISyntaxException {
        Path shared = promptRoot().resolve("_shared");
        for (String name : List.of("system.md", "contract.md", "requirements.md")) {
            Path file = shared.resolve(name);
            assertTrue(Files.isRegularFile(file), "缺少共享骨架: " + name);
            assertFalse(CJK.matcher(Files.readString(file, StandardCharsets.UTF_8)).find(),
                    "共享骨架必须全英文: " + name);
        }
    }

    private static Path promptRoot() throws URISyntaxException {
        return Paths.get(Objects.requireNonNull(
                PromptCatalogLanguageTest.class.getClassLoader().getResource("prompts"),
                "prompts 目录不在测试类路径上").toURI());
    }
}
