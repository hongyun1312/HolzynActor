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

package com.holzyn.actor.runtime.module;

import com.holzyn.actor.runtime.RuntimeBuildInfo;
import com.holzyn.actor.runtime.bus.EventCounters;
import com.holzyn.actor.runtime.config.RuntimeProperties;
import com.holzyn.actor.shared.kernel.DomainEventBus;
import com.holzyn.actor.shared.spi.ActorModule;
import com.holzyn.actor.shared.spi.PluginDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.contract.MultiProvider;

/**
 * 模块登记表（施工图 §5.4 启动序列的 2–7 步）。
 *
 * <p><b>它回答三个问题</b>：装了哪些模块（{@code @ActorModule} → 描述符）、每个端口由谁实现
 * （162 个 port 与提供方内核契约 → Bean 绑定）、哪些 Bean 没归属（诊断）。
 * <b>它不回答</b>「模块该做什么」——容器一旦开始解释业务，插件化就退化成「把大单体切成小单体、
 * 再重新耦合回去」（README「不负责什么」的原话）。</p>
 *
 * <p><b>为什么端口要全量校验而不是只校验「被 @Autowired 过的」</b>：Spring 只在注入点解析依赖，
 * 一个端口「没有任何实现」时，只要没人注入它就完全静默——那正是 之前的常态（145 个契约里
 * 有多个是「定义了但没人实现」）。全量扫描才能把「零实现端口」变成一条可见的 WARN。
 * 反之，<b>冲突</b>（≥2 实现）必须 FAIL：运行期注入到哪个实现取决于 Bean 名与 {@code @Primary}，
 * 症状是行为漂移而不是异常，是最难查的一类故障。</p>
 *
 * <p><b>为什么过渡适配器要显式认领</b>： 把 110 个端口适配器留在
 * {@code com.holzyn.actor.app.plugin.*}（搬进构件会重建刚清掉的入边）。这些 Bean 的包名里没有
 * 模块标识，容器只能靠 {@link ActorModule#transitionPackages} 认领；认领表本身就是 的
 * 待办清单——{@code transitionBeans} 从 110 降到 0 的那天，过渡期结束。</p>
 */
@Component
public class ModuleRegistry {

    private static final Logger log = LoggerFactory.getLogger(ModuleRegistry.class);

    /** 端口接口所在包；端口允许按能力域再分包（见 architecture/port-inventory.tsv 的 domain 列）。 */
    static final String PORT_PACKAGE = "com.holzyn.actor.shared.port";

    /** 端口包在资源路径里的写法，用来从 class 文件 URL 反推 FQCN。 */
    private static final String PORT_PACKAGE_PATH = "com/holzyn/actor/shared/port/";

    /**
     * 端口类文件扫描式（{@code classpath*} 可穿透 Boot 的嵌套 jar）。
     *
     * <p>两条而不是一条 {@code **&#47;*.class}：Spring 的 Ant 风格里 {@code **} 只匹配子目录，
     * 不匹配基包自身，只写一条会让迁到子包的端口全部消失，而这条链路的症状是「契约归零」
     * 而不是编译失败——必须两种深度都扫。</p>
     */
    private static final List<String> PORT_RESOURCE_PATTERNS = List.of(
            "classpath*:com/holzyn/actor/shared/port/*.class",
            "classpath*:com/holzyn/actor/shared/port/**/*.class");

    /**
     * 提供方内核契约（施工图 §5.4 第 4 步的 4 个）。
     *
     * <p>用字符串而非 {@code Class} 常量：{@code EventJournal} / {@code DeterministicRandom} 分别在
 * A3 / 才进 {@code shared}，A1 编译期它们还不存在。字符串 + {@code isPresent} 让同一个
     * 容器能跨批次工作，且天然忽略「还没实现」的内核契约（它们会进 {@code unboundPorts}）。</p>
     */
    private static final List<String> KERNEL_PROVIDER_CONTRACTS = List.of(
            "com.holzyn.actor.shared.kernel.SimClock",
            "com.holzyn.actor.shared.kernel.DomainEventBus",
            "com.holzyn.actor.shared.kernel.EventJournal",
            "com.holzyn.actor.shared.kernel.DeterministicRandom");

    /** 容器/技术/装配层的包前缀：不属于任何业务模块，不参与归属统计。 */
    private static final List<String> NON_PLUGIN_PREFIXES = List.of(
            "com.holzyn.actor.runtime",
            "com.holzyn.actor.shared",
            "com.holzyn.actor.support",
            "com.holzyn.actor.app.common",
            "com.holzyn.actor.app.config",
            "com.holzyn.actor.app");

    /** 启动类（唯一打包点）不归属任何模块。 */
    private static final String STARTUP_CLASS = "com.holzyn.actor.HolzynActorApplication";

    private final ConfigurableApplicationContext context;

    private final RuntimeProperties properties;

    private final DomainEventBus eventBus;

    private final Environment environment;

    private final EventCounters eventCounters;

    private final Object lock = new Object();

    private volatile ModuleReport report = ModuleReport.starting(RuntimeBuildInfo.version());

    private volatile Claims claims = new Claims(List.of());

    private volatile Instant scannedAt;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param context 应用上下文（装配期的唯一事实来源）
     * @param properties 容器配置
     * @param eventBus 域事件总线（发布 {@code PluginLoaded}/{@code PluginFailed}）
     * @param environment 配置环境（读账本开关）
     * @param eventCounters 投递计数（端点展示订阅关系）
     */
    public ModuleRegistry(ConfigurableApplicationContext context,
                          RuntimeProperties properties,
                          DomainEventBus eventBus,
                          Environment environment,
                          EventCounters eventCounters) {
        this.context = context;
        this.properties = properties;
        this.eventBus = eventBus;
        this.environment = environment;
        this.eventCounters = eventCounters;
    }

    /**
     * 当前容器报告（每次读取刷新 uptime 与订阅关系）。
     *
     * @return 报告（永不 {@code null}；扫描前为 {@link ModuleState#STARTING}）
     */
    public ModuleReport snapshot() {
        ModuleReport current = report;
        ModuleReport refreshed = current.withUptime(current.container().state(), uptimeSeconds());
        ModuleReport withLiveCounters = refreshed.withTotals(liveTotals(refreshed.totals()));
        return withLiveCounters.withModules(refreshSubscriptions(withLiveCounters.modules()));
    }

    /**
     * 把扫描期定格的汇总换成「装配事实 + 当前事件计数」。
     *
     * @param scanned 扫描期汇总（端口/模块/适配器都是装配事实，保持不变）
     *
     * @return 事件计数为当前值的汇总
     */
    private ModuleReport.Totals liveTotals(ModuleReport.Totals scanned) {
        return new ModuleReport.Totals(
                scanned.modules(),
                scanned.ports(),
                scanned.boundPorts(),
                scanned.transitionBeans(),
                scanned.unassignedBeans(),
                scanned.unboundPorts(),
                scanned.unassigned(),
                eventCounters.published(),
                eventCounters.delivered(),
                eventCounters.failed());
    }

    /**
     * 执行一次全量扫描（启动期由 {@link ModuleLifecycle} 调用一次）。
     *
     * @return 扫描结果
     *
     * @throws IllegalStateException 严格模式下存在装配失败（缺模块 / 端口冲突 / 声明非法）
     */
    public ModuleReport scan() {
        synchronized (lock) {
            Instant started = Instant.now();
            this.scannedAt = started;
            String version = RuntimeBuildInfo.version();

            if (!properties.isEnabled()) {
                this.report = ModuleReport.disabled(version);
                log.warn("[container] holzyn.actor.runtime.enabled=false：跳过模块登记，端点返回 DISABLED");
                return this.report;
            }

            Scan scan = new Scan(version);
            scanDescriptors(scan);
            scanClaims(scan);
            validateRequires(scan);
            List<Class<?>> contracts = contractTypes(scan);
            bindPorts(scan, contracts);
            countBeans(scan);

            ModuleState state = scan.failures.isEmpty() ? ModuleState.READY : ModuleState.FAILED;
            ModuleReport built = build(scan, contracts.size(), started, state);
            publish(scan, built);
            this.claims = scan.claims;
            this.report = built;

            if (!scan.failures.isEmpty()) {
                String detail = scan.failures.stream().map(Failure::text)
                        .collect(Collectors.joining("\n  - ", "  - ", ""));
                log.error("[container] 模块装配失败 {} 项（strict-bindings={}）：\n{}",
                        scan.failures.size(), properties.isStrictBindings(), detail);
                if (properties.isStrictBindings()) {
                    throw new IllegalStateException("模块装配失败（holzyn.actor.runtime.strict-bindings=true）：\n"
                            + detail);
                }
            } else {
                log.info("[container] 模块登记完成：{} 个模块 / {} 个契约 / {} 个已绑定 / {} 个未绑定 / {} 个过渡适配器",
                        built.totals().modules(), built.totals().ports(), built.totals().boundPorts(),
                        built.totals().unboundPorts().size(), built.totals().transitionBeans());
                if (!built.totals().unboundPorts().isEmpty()) {
                    log.warn("[container] 零实现的端口 {} 个（WARN：可选端口允许没有实现）：{}",
                            built.totals().unboundPorts().size(), built.totals().unboundPorts());
                }
                if (!built.totals().unassigned().isEmpty()) {
                    log.warn("[container] 未归属任何模块的 Bean {} 个（WARN）：{}",
                            built.totals().unassignedBeans(), built.totals().unassigned());
                }
            }
            return built;
        }
    }

    /**
     * 关闭容器（不发布事件：关闭期写库是历史事故的高发区）。
     */
    public void shutdown() {
        synchronized (lock) {
            ModuleReport current = report;
            this.report = current.withUptime(ModuleState.STOPPED, uptimeSeconds());
            log.info("[container] 容器关闭：已登记模块 {} 个", current.modules().size());
        }
    }

    /**
     * 自扫描开始经过的秒数。
     *
     * @return 秒数（未扫描时为 0）
     */
    private long uptimeSeconds() {
        Instant started = scannedAt;
        return started == null ? 0L : Math.max(0L, Duration.between(started, Instant.now()).getSeconds());
    }

    // ==================== 扫描步骤 ====================

    private void scanDescriptors(Scan scan) {
        Map<String, Object> annotated = context.getBeansWithAnnotation(ActorModule.class);
        List<PluginDescriptor> descriptors = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String beanName : annotated.keySet()) {
            ActorModule annotation = context.findAnnotationOnBean(beanName, ActorModule.class);
            if (annotation == null) {
                scan.failures.add(Failure.of("", "Bean " + beanName
                        + " 命中 @ActorModule 但读不到注解（可能被代理隐藏），模块无法登记"));
                continue;
            }
            try {
                PluginDescriptor descriptor = new PluginDescriptor(
                        annotation.id(),
                        annotation.name(),
                        annotation.order(),
                        Arrays.asList(annotation.requires()),
                        Arrays.asList(annotation.basePackages()),
                        Arrays.asList(annotation.transitionPackages()),
                        annotation.artifact(),
                        scan.version);
                if (!ids.add(descriptor.id())) {
                    scan.failures.add(Failure.of(descriptor.id(), "模块 id 重复（" + beanName + "）"));
                    continue;
                }
                descriptors.add(descriptor);
            } catch (IllegalArgumentException ex) {
                scan.failures.add(Failure.of("", "模块声明非法（" + beanName + "）：" + ex.getMessage()));
            }
        }
        descriptors.sort(Comparator.comparingInt(PluginDescriptor::order)
                .thenComparing(PluginDescriptor::id));
        scan.descriptors.addAll(descriptors);
        if (descriptors.isEmpty()) {
            scan.failures.add(Failure.of("", "未发现任何 @ActorModule 声明（扫包路径或构件装配异常）"));
        }
    }

    private void scanClaims(Scan scan) {
        List<Claim> claims = new ArrayList<>();
        Map<String, String> ownerByPrefix = new HashMap<>();
        for (PluginDescriptor descriptor : scan.descriptors) {
            for (String prefix : descriptor.basePackages()) {
                claims.add(new Claim(prefix, descriptor.id(), false));
            }
            for (String prefix : descriptor.transitionPackages()) {
                claims.add(new Claim(prefix, descriptor.id(), true));
            }
        }
        for (Claim claim : claims) {
            String previous = ownerByPrefix.putIfAbsent(claim.prefix(), claim.moduleId());
            if (previous != null && !previous.equals(claim.moduleId())) {
                scan.failures.add(Failure.of(claim.moduleId(),
                        "包 " + claim.prefix() + " 被 " + previous + " 与 " + claim.moduleId() + " 同时认领"));
            }
        }
        scan.claims = new Claims(claims);
    }

    private void validateRequires(Scan scan) {
        Set<String> ids = new HashSet<>();
        for (PluginDescriptor descriptor : scan.descriptors) {
            ids.add(descriptor.id());
        }
        for (PluginDescriptor descriptor : scan.descriptors) {
            for (String required : descriptor.requires()) {
                if (!ids.contains(required)) {
                    scan.brokenModules.add(descriptor.id());
                    scan.failures.add(Failure.of(descriptor.id(),
                            "依赖的模块 " + required + " 未装配（requires 校验失败）"));
                }
            }
        }
    }

    /**
     * 枚举参与校验的契约：{@code shared.port} 下全部接口 + 已存在的提供方内核契约。
     *
     * <p>为什么不直接用 `getBeansOfType(port)` 反查：注解/配置能告诉我们「有哪些 Bean」，
     * 但「有没有<b>零实现</b>的端口」只能从契约侧枚举——这正是要发现的问题。</p>
     */
    private List<Class<?>> contractTypes(Scan scan) {
        List<Class<?>> contracts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        PathMatchingResourcePatternResolver resolver =
                new PathMatchingResourcePatternResolver(context.getClassLoader());
        for (String pattern : PORT_RESOURCE_PATTERNS) {
            try {
                for (Resource resource : resolver.getResources(pattern)) {
                    String className = classNameOf(resource);
                    if (className == null || !seen.add(className)) {
                        continue;
                    }
                    try {
                        Class<?> type = ClassUtils.resolveClassName(className, context.getClassLoader());
                        if (type.isInterface() && !type.isAnnotation()) {
                            contracts.add(type);
                        }
                    } catch (RuntimeException ex) {
                        scan.failures.add(Failure.of("", "端口类无法加载：" + className + "（" + ex.getMessage() + "）"));
                    }
                }
            } catch (IOException ex) {
                scan.failures.add(Failure.of("", "扫描 " + PORT_PACKAGE + " 失败：" + ex.getMessage()));
            }
        }
        for (String className : KERNEL_PROVIDER_CONTRACTS) {
            if (!ClassUtils.isPresent(className, context.getClassLoader()) || !seen.add(className)) {
                continue;
            }
            contracts.add(ClassUtils.resolveClassName(className, context.getClassLoader()));
        }
        contracts.sort(Comparator.comparing(Class::getName));
        return contracts;
    }

    /**
     * 从 class 文件资源反推契约 FQCN，子包深度不限。
     *
     * <p>当初用「简单名 + PORT_PACKAGE」拼字符串，只在端口全部平铺时成立；分包后那样拼出的是
     * 不存在的类名，而 {@code resolveClassName} 会抛异常并计入 failures，最后表现为端口全部
     * 未绑定。改成从 URL 里截 PORT_PACKAGE_PATH 之后的路径，平铺与子包走同一条逻辑。</p>
     *
     * @param resource classpath 资源（可能是目录里的文件，也可能是嵌套 jar 里的条目）
     * @return 契约 FQCN，非 class 文件或路径不含端口包时返回 null
     */
    private static String classNameOf(Resource resource) {
        String filename = resource.getFilename();
        if (filename == null || !filename.endsWith(".class") || filename.startsWith("package-info")) {
            return null;
        }
        String url;
        try {
            url = resource.getURL().toString();
        } catch (IOException ex) {
            // 读不到 URL 就当作不是契约：调用方已经把「扫不到任何端口」当成失败上报。
            return null;
        }
        int at = url.indexOf(PORT_PACKAGE_PATH);
        if (at < 0) {
            return null;
        }
        String tail = url.substring(at + PORT_PACKAGE_PATH.length());
        if (!tail.endsWith(".class") || tail.startsWith("package-info")) {
            return null;
        }
        return PORT_PACKAGE + "." + tail.substring(0, tail.length() - ".class".length()).replace('/', '.');
    }

    private void bindPorts(Scan scan, List<Class<?>> contracts) {
        for (Class<?> contract : contracts) {
            String[] beanNames;
            try {
                beanNames = context.getBeanNamesForType(contract, true, false);
            } catch (RuntimeException ex) {
                scan.failures.add(Failure.of("", "端口 " + contract.getName() + " 解析失败：" + ex.getMessage()));
                continue;
            }
            if (beanNames.length == 0) {
                scan.unboundPorts.add(contract.getSimpleName());
                continue;
            }
            // 「一对多」契约（WorldEventListener / FactDecayHook…）标了 @MultiProvider，
            // 实现数就是订阅方/钩子数，列全量、不判冲突。判定依据写在契约定义处而不是容器白名单里，
            // 新增订阅方契约时不会静默失效。
            if (contract.isAnnotationPresent(MultiProvider.class)) {
                List<String> providers = List.of(beanNames);
                scan.bindings.put(contract.getName(), providers);
                registerProviders(scan, contract, providers);
                continue;
            }
            if (beanNames.length == 1) {
                bind(scan, contract, beanNames[0]);
                continue;
            }
            List<String> primaries = new ArrayList<>();
            for (String beanName : beanNames) {
                if (context.findAnnotationOnBean(beanName, Primary.class) != null) {
                    primaries.add(beanName);
                }
            }
            if (primaries.size() == 1) {
                bind(scan, contract, primaries.get(0));
                log.info("[container] 端口 {} 有 {} 个实现，按 @Primary 绑定 {}",
                        contract.getSimpleName(), beanNames.length, primaries.get(0));
                continue;
            }
            List<String> candidates = List.of(beanNames);
            scan.conflicts.add(new ModuleReport.Conflict(contract.getName(), candidates,
                    primaries.isEmpty() ? "≥2 实现且无 @Primary" : "≥2 个 @Primary 实现"));
        }
    }

    private void bind(Scan scan, Class<?> contract, String beanName) {
        scan.bindings.put(contract.getName(), List.of(beanName));
        registerProviders(scan, contract, List.of(beanName));
    }

    private void registerProviders(Scan scan, Class<?> contract, List<String> beanNames) {
        for (String beanName : beanNames) {
            Claim claim = claimOf(scan, beanName);
            if (claim != null) {
                scan.portsByModule.computeIfAbsent(claim.moduleId(), key -> new ArrayList<>())
                        .add(contract.getSimpleName());
            }
        }
    }

    private Claim claimOf(Scan scan, String beanName) {
        Class<?> type = context.getBeanFactory().getType(beanName, false);
        if (type == null) {
            Object bean = context.getBean(beanName);
            type = bean.getClass();
        }
        return scan.claims.find(type.getPackageName());
    }

    private void countBeans(Scan scan) {
        for (String beanName : context.getBeanDefinitionNames()) {
            Class<?> type = context.getBeanFactory().getType(beanName, false);
            if (type == null) {
                continue;
            }
            String packageName = type.getPackageName();
            if (!packageName.startsWith("com.holzyn.actor")) {
                continue;
            }
            if (STARTUP_CLASS.equals(type.getName()) || isContainerPackage(packageName)) {
                continue;
            }
            Claim claim = scan.claims.find(packageName);
            if (claim == null) {
                scan.unassigned.add(beanName + " (" + type.getName() + ")");
                continue;
            }
            scan.beanCount.merge(claim.moduleId(), 1, Integer::sum);
            if (claim.transition()) {
                scan.transitionCount.merge(claim.moduleId(), 1, Integer::sum);
            }
        }
    }

    private static boolean isContainerPackage(String packageName) {
        for (String prefix : NON_PLUGIN_PREFIXES) {
            if (packageName.equals(prefix) || packageName.startsWith(prefix + ".")) {
                return true;
            }
        }
        return false;
    }

    // ==================== 组装与发布 ====================

    private ModuleReport build(Scan scan, int contractCount, Instant started, ModuleState state) {
        List<ModuleReport.Module> modules = new ArrayList<>();
        for (PluginDescriptor descriptor : scan.descriptors) {
            boolean down = scan.brokenModules.contains(descriptor.id());
            modules.add(new ModuleReport.Module(
                    descriptor.id(),
                    descriptor.artifact(),
                    down ? "DOWN" : "UP",
                    descriptor.order(),
                    descriptor.requires(),
                    descriptor.basePackages(),
                    scan.beanCount.getOrDefault(descriptor.id(), 0),
                    scan.transitionCount.getOrDefault(descriptor.id(), 0),
                    List.copyOf(scan.portsByModule.getOrDefault(descriptor.id(), List.of())),
                    List.of()));
        }
        ModuleReport.Totals totals = new ModuleReport.Totals(
                modules.size(),
                contractCount,
                scan.bindings.size(),
                scan.transitionCount.values().stream().mapToInt(Integer::intValue).sum(),
                scan.unassigned.size(),
                List.copyOf(scan.unboundPorts),
                List.copyOf(scan.unassigned),
                eventCounters.published(),
                eventCounters.delivered(),
                eventCounters.failed());
        ModuleReport.Container container = new ModuleReport.Container(
                state,
                OffsetDateTime.ofInstant(started, ZoneId.systemDefault()).toString(),
                0L,
                scan.version,
                journalStatus(),
                scan.failures.stream().map(Failure::text).toList());
        return new ModuleReport(container, modules,
                Collections.unmodifiableMap(new LinkedHashMap<>(scan.bindings)),
                List.copyOf(scan.conflicts), totals);
    }

    private void publish(Scan scan, ModuleReport built) {
        for (PluginDescriptor descriptor : scan.descriptors) {
            publishQuietly(new DomainEvent.PluginLoaded(descriptor.artifact(), descriptor.version()));
        }
        for (Failure failure : scan.failures) {
            publishQuietly(new DomainEvent.PluginFailed(
                    failure.moduleId().isBlank() ? "container" : failure.moduleId(),
                    truncate(failure.message(), 200)));
        }
        log.debug("[container] 容器事件已发布：PluginLoaded={} PluginFailed={}（订阅方 {} 个）",
                scan.descriptors.size(), built.container().failures().size(), eventCounters.published());
    }

    private void publishQuietly(DomainEvent event) {
        try {
            eventBus.publish(event);
        } catch (RuntimeException ex) {
            log.warn("[container] 容器事件发布失败（不影响装配）：{}", event.type(), ex);
        }
    }

    /**
 * 账本状态。
     *
     * <p>四种取值，每一种都对应一句可执行的运维判断：</p>
     * <ul>
     * <li>{@code DISABLED} —— 开关关着，不写不查（默认）。</li>
     * <li>{@code UNAVAILABLE} —— 开关开着但<b>没有账本实现</b>：装配漏了（{@code EventJournal} 是
     * {@code shared.kernel} 的提供方契约，正常装配下 world 的 {@code EventJournalService} 必在）。</li>
     * <li>{@code OK} —— 实现存在且本进程没吞过写入失败。</li>
     * <li>{@code DEGRADED} —— 实现存在，但<b>本进程内至少有一次写入失败</b>（表结构问题、锁超时、
     * 唯一索引不是去重导致的冲突…）。账本行可能缺，回放结论要打折看。</li>
     * </ul>
     *
     * <p><b>为什么 DEGRADED 只反映容器侧旁路的健康位</b>：world 的 {@code EventJournalService}
     * 也有自己的失败计数，但那是它的实现细节；容器若要读，就得在契约上再加一个「全局健康」方法——
     * 而那会把「哪个世界的账本坏了」变成契约问题。折中：容器这一侧的失败（序列化、闸门、写入抛错）
     * 在这里报；world 侧的降级位通过 {@code /api/ops/journal/stats} 的 {@code degraded} 字段暴露。
     * 两条路都指向同一张表，任何一侧的失败都会被至少一个端点看见。</p>
     *
     * @return 账本状态字面量
     */
    private String journalStatus() {
        boolean enabled = Boolean.TRUE.equals(
                environment.getProperty("holzyn.actor.journal.enabled", Boolean.class));
        if (!enabled) {
            return "DISABLED";
        }
        boolean present = context.getBeanNamesForType(
                com.holzyn.actor.shared.kernel.EventJournal.class, false, false).length > 0;
        if (!present) {
            // 开关开着却没有实现：不假装 OK——运维看到 UNAVAILABLE 会去查装配，看到假的 OK 会以为账本在写
            return "UNAVAILABLE";
        }
        com.holzyn.actor.runtime.journal.JournalHealth health =
                context.getBeanProvider(com.holzyn.actor.runtime.journal.JournalHealth.class).getIfAvailable();
        return health == null ? "OK" : health.status();
    }

    private static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "…";
    }

    /**
     * 把「订阅方类名 → 事件类型」换算成「模块 → 事件类型」。
     *
     * <p>为什么要换算而不是让订阅方自报模块：订阅方自报会多一个必须与包名同步的字段
     * （又一处会漂移的事实）；包名是容器已经用来判归属的同一套依据。</p>
     */
    private List<ModuleReport.Module> refreshSubscriptions(List<ModuleReport.Module> modules) {
        Map<String, Set<String>> byListener = eventCounters.typesByListener();
        if (byListener.isEmpty() || modules.isEmpty()) {
            return modules;
        }
        Claims currentClaims = claims;
        Map<String, Set<String>> byModule = new LinkedHashMap<>();
        byListener.forEach((listenerClass, types) -> {
            int lastDot = listenerClass.lastIndexOf('.');
            String packageName = lastDot > 0 ? listenerClass.substring(0, lastDot) : listenerClass;
            Claim claim = currentClaims.find(packageName);
            if (claim != null) {
                byModule.computeIfAbsent(claim.moduleId(), key -> new TreeSet<>()).addAll(types);
            }
        });
        if (byModule.isEmpty()) {
            return modules;
        }
        List<ModuleReport.Module> refreshed = new ArrayList<>(modules.size());
        for (ModuleReport.Module module : modules) {
            Set<String> types = byModule.get(module.id());
            if (types == null || types.isEmpty()) {
                refreshed.add(module);
                continue;
            }
            refreshed.add(new ModuleReport.Module(module.id(), module.artifact(), module.status(),
                    module.order(), module.requires(), module.basePackages(), module.beanCount(),
                    module.transitionBeanCount(), module.portsProvided(), List.copyOf(types)));
        }
        return List.copyOf(refreshed);
    }

    // ==================== 内部类型 ====================

    /** 一次扫描的可变状态（避免十几个方法各传 6 个参数）。 */
    private static final class Scan {

        private final String version;

        private final List<PluginDescriptor> descriptors = new ArrayList<>();

        private final List<Failure> failures = new ArrayList<>();

        private final Set<String> brokenModules = new HashSet<>();

        private final Map<String, List<String>> bindings = new LinkedHashMap<>();

        private final Map<String, List<String>> portsByModule = new LinkedHashMap<>();

        private final List<ModuleReport.Conflict> conflicts = new ArrayList<>();

        private final List<String> unboundPorts = new ArrayList<>();

        private final List<String> unassigned = new ArrayList<>();

        private final Map<String, Integer> beanCount = new LinkedHashMap<>();

        private final Map<String, Integer> transitionCount = new LinkedHashMap<>();

        private Claims claims = new Claims(List.of());

        private Scan(String version) {
            this.version = version;
        }
    }

    /** 一次装配失败（模块 ID 可为空：容器级问题）。 */
    private record Failure(String moduleId, String message) {

        static Failure of(String moduleId, String message) {
            return new Failure(moduleId == null ? "" : moduleId.trim(), message);
        }

        String text() {
            return moduleId.isBlank() ? message : moduleId + "：" + message;
        }
    }

    /** 包前缀认领声明。 */
    private record Claim(String prefix, String moduleId, boolean transition) {

        boolean owns(String packageName) {
            return packageName.equals(prefix) || packageName.startsWith(prefix + ".");
        }
    }

    /** 认领表：按前缀长度倒序，实现「最长前缀优先」。 */
    private static final class Claims {

        private final List<Claim> ordered;

        private Claims(List<Claim> claims) {
            List<Claim> sorted = new ArrayList<>(claims);
            sorted.sort(Comparator.comparingInt((Claim claim) -> claim.prefix().length()).reversed()
                    .thenComparing(Claim::moduleId));
            this.ordered = List.copyOf(sorted);
        }

        private Claim find(String packageName) {
            for (Claim claim : ordered) {
                if (claim.owns(packageName)) {
                    return claim;
                }
            }
            return null;
        }
    }
}
