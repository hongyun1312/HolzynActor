package com.holzyn.actor.arch;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 表所有权守卫（设计文档 §7.1 / §8.6 TableOwnershipTest）。
 *
 * <p>两条判据：
 * <ol>
 *   <li>每个 {@code @Table} 都必须在 {@code architecture/table-owners.yaml} 登记；</li>
 *   <li>登记的表主（owner）必须等于该实体所在包归属的模块——「同一张表两个模块都写」是最难查的一类
 *       数据错乱，纯代码评审看不出来。</li>
 * </ol>
 *
 * <p>R0 阶段单体未拆，本测试只验证「登记表与代码不漂移」；R1 起构件化，扫描面已扩到
 * {@code backend/actor-*}{@code /src/main/java} 全量—— 首批把世界 17 张表的实体迁进
 * {@code actor-module-world} 之后，只扫 legacy 会让扫描量静默下降（108 → 91），
 * 表主不一致这类问题因此无人发现。</p>
 */
public class TableOwnershipTest {

    private static final Path ARCH = Paths.get("architecture");
    private static final Path OWNERS = ARCH.resolve("table-owners.yaml");
    private static final Path MAPPING = ARCH.resolve("module-dependencies.yaml");
    /** R5 旧名 → 新名映射：实体已改新名，登记表仍是旧名（目录库 A4 才迁） */
    private static final Path R5_TABLE_MAP = ARCH.resolve("r5/table-map.yaml");
    private static final Path MAIN_JAVA = Paths.get("src", "main", "java");

    @Test
    void 每张表的表主必须与实体所在模块一致() throws IOException {
        Map<String, List<Map.Entry<String, String>>> prefixes = loadPrefixes();
        Map<String, String> registered = loadRegisteredOwners();
        Map<String, String> newToOld = loadR5NewToOld();
        assertTrue(registered.size() > 100, "table-owners.yaml 解析出的表数异常：" + registered.size());

        Map<String, String> problems = new TreeMap<>();
        List<String> unregistered = new ArrayList<>();
        int scanned = 0;

        for (Path file : javaFiles()) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            if (!source.contains("@Entity")) {
                continue;
            }
            String pkg = firstGroup(source, "(?m)^\\s*package\\s+([\\w.]+)\\s*;");
            if (pkg == null) {
                continue;
            }
            String table = tableName(source);
            if (table == null) {
                continue;
            }
            scanned++;
            // R5：实体 @Table 已是新名（去前缀），登记表仍是旧名（actor_*）——回查一次映射，
            // 否则 130 张表会全部报"未登记"，把这个守卫变成噪声。
            String registeredName = newToOld.getOrDefault(table, table);
            String owner = registered.get(registeredName);
            if (owner == null) {
                unregistered.add(table + (registeredName.equals(table) ? "" : " ← " + registeredName)
                        + " (" + file.getFileName() + ")");
                continue;
            }
            String module = moduleOf(prefixes, pkg);
            if (module == null) {
                problems.put(table, "实体所在包未在 module-dependencies.yaml 登记：" + pkg);
            } else if (!module.equals(owner)) {
                problems.put(table, "实体归属 " + module + "，登记表主是 " + owner);
            }
        }

        assertTrue(scanned > 100, "扫描到的 @Table 数量异常：" + scanned);
        assertTrue(unregistered.isEmpty(), "以下表未在 table-owners.yaml 登记：" + unregistered);
        assertTrue(problems.isEmpty(), "表主不一致：" + problems);
    }

    /** 读 R5 表映射的 {@code 新名 → 旧名}（table-map.yaml 每行 {@code old/new} 成对） */
    private static Map<String, String> loadR5NewToOld() throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        if (!Files.isRegularFile(R5_TABLE_MAP)) {
            return out;
        }
        for (String line : Files.readAllLines(R5_TABLE_MAP, StandardCharsets.UTF_8)) {
            Matcher m = Pattern.compile("\\{ schema: \\w+, old: (\\w+), new: (\\w+)").matcher(line);
            if (m.find()) {
                out.put(m.group(2).toLowerCase(), m.group(1).toLowerCase());
            }
        }
        return out;
    }

    // ===== 解析 =====

    @SuppressWarnings("unchecked")
    private Map<String, List<Map.Entry<String, String>>> loadPrefixes() throws IOException {
        Map<String, Object> root;
        try (Reader reader = Files.newBufferedReader(MAPPING, StandardCharsets.UTF_8)) {
            root = new Yaml().load(reader);
        }
        Map<String, Object> packages = (Map<String, Object>) root.get("packages");
        List<Map.Entry<String, String>> list = new ArrayList<>();
        packages.forEach((prefix, module) -> list.add(Map.entry(prefix, String.valueOf(module))));
        list.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed());
        Map<String, List<Map.Entry<String, String>>> wrapper = new LinkedHashMap<>();
        wrapper.put("packages", list);
        return wrapper;
    }

    /** table-owners.yaml 的段落就是模块名，段内每项是 {@code - table: xxx # 实体}。 */
    @SuppressWarnings("unchecked")
    private Map<String, String> loadRegisteredOwners() throws IOException {
        Map<String, Object> root;
        try (Reader reader = Files.newBufferedReader(OWNERS, StandardCharsets.UTF_8)) {
            root = new Yaml().load(reader);
        }
        Map<String, String> owners = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : root.entrySet()) {
            if (!(entry.getValue() instanceof List<?> list)) {
                continue;
            }
            for (Object item : list) {
                if (item instanceof Map<?, ?> row && row.get("table") != null) {
                    owners.put(String.valueOf(row.get("table")).trim(), entry.getKey());
                }
            }
        }
        return owners;
    }

    private String moduleOf(Map<String, List<Map.Entry<String, String>>> prefixes, String pkg) {
        String relative = pkg.replaceFirst("^com\\.holzyn\\.actor\\.?", "");
        if (relative.isEmpty()) {
            return "app";
        }
        for (Map.Entry<String, String> entry : prefixes.get("packages")) {
            String prefix = entry.getKey();
            if (relative.equals(prefix) || relative.startsWith(prefix + ".")) {
                return entry.getValue();
            }
        }
        return null;
    }

    private String tableName(String source) {
        Matcher ann = Pattern.compile("@Table\\s*\\(([^)]*)\\)").matcher(source);
        if (ann.find()) {
            Matcher name = Pattern.compile("name\\s*=\\s*\"([^\"]+)\"").matcher(ann.group(1));
            if (name.find()) {
                return name.group(1).toLowerCase();
            }
        }
        Matcher cls = Pattern.compile("(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)").matcher(source);
        if (!cls.find()) {
            return null;
        }
        return cls.group(1).replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }

    private String firstGroup(String source, String regex) {
        Matcher m = Pattern.compile(regex).matcher(source);
        return m.find() ? m.group(1) : null;
    }

    private List<Path> javaFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        // R7 起 legacy 已删除：全部源码都在同级 actor-*/src/main/java 构件里，不再有 backend/src。
        // 首批起，实体不再都住在 legacy：世界 17 张表的实体已随 B5 迁入 actor-module-world。
        // 只扫 src/main/java 的后果不是「报错」而是「校验静默失效」——实体搬走一个，扫描面就少一张表，
        // 表主不一致这类最难查的问题因此无人发现（本次实测：扫描量 108 → 91，跌破 >100 的门槛才暴露）。
        // 所以扫描面必须跟构件拓扑一起长：cwd 是 backend/（actor-legacy 的 surefire 显式设置），
        // 同级 actor-*/src/main/java 全部纳入。
        try (Stream<Path> modules = Files.list(Paths.get("."))) {
            for (Path module : modules.filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith("actor-"))
                    .toList()) {
                Path root = module.resolve(MAIN_JAVA);
                if (!Files.isDirectory(root)) {
                    continue;
                }
                try (Stream<Path> walk = Files.walk(root)) {
                    files.addAll(walk.filter(p -> p.toString().endsWith(".java")).toList());
                }
            }
        }
        return files;
    }
}
