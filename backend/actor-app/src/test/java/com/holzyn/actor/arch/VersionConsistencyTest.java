package com.holzyn.actor.arch;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 版本号唯一性：R0 的统一口径（设计文档 §14.2 Q10 / 风险 R13）。
 *
 * <p>重构前实测四处不一致：{@code VERSION}=1.1.3-beta.1、{@code backend/pom.xml}=1.1.3-beta.1、
 * 根 {@code package.json}=1.1.2-beta.1、{@code build.bat}=1.1.2-beta.1、桌面端 {@code extraResources}
 * 里的 jar 名还是 1.1.3。产物名对不上时，打包脚本会静默取到旧 jar（「改了代码但发出去的是旧包」）。
 *
 * <p>本测试把「版本号」变成单一事实：改版本必须一次改全，少一处就红。
 *
 * <p>重构 R1（2026-11-10）：{@code backend/pom.xml} 由可执行构件变成聚合父 POM
 * （{@code holzyn-actor-parent}），版本事实仍取自它；可执行 jar 名由 {@code actor-app} 的
 * {@code finalName} 继承同一个 {@code ${project.version}}，并额外断言每个子构件的
 * {@code <parent><version>} 与父 POM 一致——否则拆构件后会出现「N 份版本号各写各的」。
 */
public class VersionConsistencyTest {

    private static final Path ROOT = Paths.get("..");
    private static final Path POM = Paths.get("pom.xml");
    private static final Path APP_POM = Paths.get("actor-app", "pom.xml");

    @Test
    void 版本号在所有产物入口必须一致() throws IOException {
        String pomVersion = projectVersion();
        assertTrue(pomVersion.matches("\\d+\\.\\d+\\.\\d+(-[A-Za-z0-9.]+)?"), "pom 版本号格式异常：" + pomVersion);

        Map<String, String> found = new LinkedHashMap<>();
        found.put("backend/pom.xml", pomVersion);
        found.put("VERSION", read(ROOT.resolve("VERSION")).trim().replaceFirst("^v", ""));
        found.put("package.json", jsonVersion(ROOT.resolve("package.json")));
        found.put("desktop/package.json", jsonVersion(ROOT.resolve("desktop/package.json")));
        found.put("frontend/package.json", jsonVersion(ROOT.resolve("frontend/package.json")));
        found.put("build.bat", jarNameVersion(ROOT.resolve("build.bat")));
        found.put("build.sh", jarNameVersion(ROOT.resolve("build.sh")));
        found.put("desktop/package.json(extraResources)", desktopJarVersion());

        StringBuilder diff = new StringBuilder("版本号不一致（以 backend/pom.xml 为唯一事实：" + pomVersion + "）\n");
        found.forEach((where, value) -> {
            if (!pomVersion.equals(value)) {
                diff.append("  ").append(where).append(" = ").append(value).append('\n');
            }
        });
        assertEquals(found.size(), found.values().stream().filter(pomVersion::equals).count(), diff.toString());
    }

    /** 版本唯一事实：聚合父 POM 的 <version>。 */
    @Test
    void 所有子构件的父版本必须与父POM一致() throws IOException {
        String pomVersion = projectVersion();
        Path backend = Paths.get("");
        List<String> drift = new ArrayList<>();
        int checked = 0;
        try (var dirs = Files.list(backend)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path childPom = dir.resolve("pom.xml");
                if (!Files.exists(childPom)) {
                    continue;
                }
                Matcher m = Pattern.compile("<parent>[\\s\\S]*?<version>([^<]+)</version>[\\s\\S]*?</parent>")
                        .matcher(read(childPom));
                if (!m.find()) {
                    continue;
                }
                checked++;
                String childVersion = m.group(1).trim();
                if (!pomVersion.equals(childVersion)) {
                    drift.add(dir.getFileName() + " = " + childVersion);
                }
            }
        }
        // 子 POM 数量 = 反应堆里的子构件数（当前 21：actor-shared / actor-support / actor-runtime /
        // actor-infra-ai / 16 个 actor-module-* / actor-app）。加构件必须同步改这里——数量变了而没改，
        // 说明有人只加了目录没接进反应堆，那种构件既不会被编译也不会被守卫看见。
        assertEquals(21, checked, "子构件 POM 数量异常（期望 21 个：16 个 actor-module-* + shared/support/runtime/infra-ai/app）");
        assertTrue(drift.isEmpty(), "子构件父版本与 backend/pom.xml（" + pomVersion + "）不一致：" + drift);
    }

    /** 可执行 jar 名必须继承父版本（app 的 finalName 不得写死版本号）。 */
    @Test
    void 唯一打包点的jar名必须继承父版本() throws IOException {
        String appPom = read(APP_POM);
        assertTrue(appPom.contains("<finalName>${app.jar.finalName}</finalName>"),
                "actor-app 的 finalName 必须走父 POM 的 ${app.jar.finalName}（否则版本升级会漏改）");
        String parentPom = read(POM);
        assertTrue(parentPom.contains("<app.jar.finalName>holzyn-actor-${project.version}</app.jar.finalName>"),
                "父 POM 的 app.jar.finalName 必须保持 holzyn-actor-<version>，"
                        + "否则 build.bat/build.sh、desktop extraResources、run 脚本会取不到 jar");
    }

    private String projectVersion() throws IOException {
        String pom = read(POM);
        Matcher m = Pattern.compile("<artifactId>holzyn-actor-parent</artifactId>\\s*<version>([^<]+)</version>").matcher(pom);
        assertTrue(m.find(), "backend/pom.xml 未找到 holzyn-actor-parent 的 <version>");
        return m.group(1).trim();
    }

    private String jsonVersion(Path file) throws IOException {
        Matcher m = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(read(file));
        assertTrue(m.find(), file + " 未找到 version 字段");
        return m.group(1);
    }

    private String jarNameVersion(Path file) throws IOException {
        Matcher m = Pattern.compile("holzyn-actor-([0-9][0-9A-Za-z.\\-]*)\\.jar").matcher(read(file));
        assertTrue(m.find(), file + " 未找到 holzyn-actor-<version>.jar");
        return m.group(1);
    }

    private String desktopJarVersion() throws IOException {
        String pkg = read(ROOT.resolve("desktop/package.json"));
        Matcher m = Pattern.compile("holzyn-actor-([0-9][0-9A-Za-z.\\-]*)\\.jar").matcher(pkg);
        assertTrue(m.find(), "desktop/package.json 的 extraResources 未指向 holzyn-actor-<version>.jar");
        return m.group(1);
    }

    private String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "文件不存在：" + path.toAbsolutePath());
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
