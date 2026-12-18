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
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over table ownership.
 *
 * Two criteria: every {@code @Table} must be registered in {@code architecture/table-owners.yaml}, and the
 * registered owner must be the module that owns the package of the entity. "Two modules writing the same
 * table" is the hardest class of data corruption to find by code review alone.
 *
 * Since the artifacts were split, the scan surface follows the artifact topology: scanning only the working
 * directory silently shrinks the scanned set as entities move into module artifacts, which is exactly how a
 * mismatched owner went unnoticed before.
 */
public class TableOwnershipTest {

    private static final Path ARCH = Paths.get("architecture");
    private static final Path OWNERS = ARCH.resolve("table-owners.yaml");
    private static final Path MAPPING = ARCH.resolve("module-dependencies.yaml");
    private static final Path MAIN_JAVA = Paths.get("src", "main", "java");

    private static final Pattern NAME_IN_ANNOTATION = Pattern.compile("name\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern SCHEMA_IN_ANNOTATION = Pattern.compile("schema\\s*=\\s*\"([^\"]+)\"");

    @Test
    void 每张表的表主必须与实体所在模块一致() throws IOException {
        Map<String, List<Map.Entry<String, String>>> prefixes = loadPrefixes();
        Map<String, String> registered = loadRegisteredOwners();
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
            // Table names are schema qualified since the split, and the registry mirrors the same name, so the
            // entity annotation is compared directly with no old-to-new lookup in between.
            String owner = registered.get(table);
            if (owner == null) {
                unregistered.add(table + " (" + file.getFileName() + ")");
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

    // ===== parsing =====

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

    /** Every top-level key of table-owners.yaml is a module, each entry is {@code - table: schema.table}. */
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

    /** Resolves the table name of an entity: {@code @Table(name, schema)} when present, otherwise the class name. */
    private String tableName(String source) {
        Matcher ann = Pattern.compile("@Table\\s*\\(([^)]*)\\)").matcher(source);
        if (ann.find()) {
            String spec = ann.group(1);
            String name = firstGroup(spec, NAME_IN_ANNOTATION.pattern());
            if (name != null) {
                String schema = firstGroup(spec, SCHEMA_IN_ANNOTATION.pattern());
                String qualified = schema == null ? name : schema + "." + name;
                return qualified.toLowerCase(Locale.ROOT);
            }
        }
        Matcher cls = Pattern.compile("(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)").matcher(source);
        if (!cls.find()) {
            return null;
        }
        return cls.group(1).replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private String firstGroup(String source, String regex) {
        Matcher m = Pattern.compile(regex).matcher(source);
        return m.find() ? m.group(1) : null;
    }

    private List<Path> javaFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        // Entities live in sibling actor-*/src/main/java artifacts, so the scan surface has to follow the artifact
        // topology: an entity that moves out of the scanned tree does not fail, it silently disappears from the
        // guard.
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
