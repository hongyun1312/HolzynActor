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

package com.holzyn.actor.shared;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.event.DomainEvent;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 契约守卫：把「shared 是纯的」从纪律变成构建事实。
 *
 * <p>为什么这段守卫必须住在 {@code actor-shared} 自己的测试里，而不是 legacy 的 ArchUnit 套件里：
 * 契约的消费者是 18 个构件，任何一个人 {@code mvn -pl actor-shared test} 都该得到同一个答案；
 * 放在 legacy 里， 删掉 legacy 的那一天守卫会跟着消失。</p>
 *
 * <p>为什么用字节码而不是读源码文本：源码文本能骗过正则（换行、别名、全限定名），
 * 字节码里的依赖是编译器写下的，没有第二种写法。</p>
 */
class ContractGuardTest {

    private static final String BASE = "com.holzyn.actor.shared";

    /** 引导：只导入本构件的生产类（不导入测试类，否则守卫会把自己的测试依赖当成违规）。 */
    private static JavaClasses sharedClasses() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(BASE);
    }

    private static boolean isPackageInfo(JavaClass javaClass) {
        return "package-info".equals(javaClass.getSimpleName());
    }

    /**
     * 把 ArchUnit 的数组类型名归一成组件类型名。
     *
     * <p>枚举/record 的编译器合成成员（{@code values()}、{@code $VALUES}、数组的 {@code clone()}）
     * 在字节码里引用的是 {@code [Lcom.holzyn...Status;} 这种数组描述符。它既不是第三方依赖，
     * 也不是「自己」——归一后才能按组件类型判断，否则每个枚举都会误报。</p>
     */
    private static String normalizeTypeName(String name) {
        String normalized = name;
        while (normalized.startsWith("[")) {
            normalized = normalized.substring(1);
        }
        if (normalized.length() > 2 && normalized.startsWith("L") && normalized.endsWith(";")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Lombok 写在字节码里的标记注解（{@code @Data}/{@code @Getter} 等生成方法上的 {@code lombok.Generated}）。
     *
     * <p>为什么单独放行：它是<b>编译期注解处理器</b>留下的标记（retention=CLASS），不产生任何运行期依赖；
     * 且 lombok 在 {@code actor-shared} 的 POM 里是 {@code optional}，不会进消费者的类路径。
     * 而契约层确实需要 {@code R} / {@code PageResult} / {@code ErrorResponse} 三个响应信封
     * （否则插件里的 Controller 无法返回统一结构）——把 {@code @Data} 改写成手写 getter/setter
     * 会把「搬包」变成「改行为」（equals/hashCode/toString 语义会变）。放行面仅此一个类名，
     * 对 Spring / JPA / Jackson / 其它第三方依赖仍然照旧拦截。</p>
     */
    private static final String LOMBOK_GENERATED = "lombok.Generated";

    private static boolean isJdkOrSelf(String rawName) {
        String name = normalizeTypeName(rawName);
        if (name.length() == 1) {
            // 原始类型描述符（Z/B/C/S/I/J/F/D）
            return true;
        }
        return name.startsWith("java.") || name.startsWith(BASE + ".") || LOMBOK_GENERATED.equals(name);
    }

    private static List<JavaClass> inPackage(JavaClasses classes, String suffix) {
        String root = BASE + "." + suffix;
        List<JavaClass> out = new ArrayList<>();
        for (JavaClass javaClass : classes) {
            if (isPackageInfo(javaClass)) {
                continue;
            }
            // 子包也算：契约按能力域再分包之后，只按 equals 判会把整个守卫静默变成空集。
            String packageName = javaClass.getPackageName();
            if (packageName.equals(root) || packageName.startsWith(root + ".")) {
                out.add(javaClass);
            }
        }
        return out;
    }

    @Test
    @DisplayName("S3：shared 只依赖 JDK 与自己（零内部依赖 · 零第三方运行期依赖）")
    void sharedDependsOnNothingButJdkAndItself() {
        List<String> violations = new ArrayList<>();
        for (JavaClass javaClass : sharedClasses()) {
            if (isPackageInfo(javaClass)) {
                continue;
            }
            for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
                String target = dependency.getTargetClass().getName();
                if (!isJdkOrSelf(target)) {
                    violations.add(dependency.getDescription());
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "actor-shared 出现了非 JDK 依赖（设计文档 §4.5 S3 要求为 0）：\n  " + String.join("\n  ", violations));
    }

    @Test
    @DisplayName("形状：port 全是接口，dto 全是 record，kernel 只有接口/record/异常，spi 只有注解/record")
    void contractShapesAreUniform() {
        JavaClasses classes = sharedClasses();

        List<JavaClass> ports = inPackage(classes, "port");
        assertFalse(ports.isEmpty(), "port 包为空——R2 至少应有 MemoryPort / MapQueryPort");
        for (JavaClass port : ports) {
            assertTrue(port.isInterface(), "port 必须是接口：" + port.getName());
            assertTrue(port.getModifiers().contains(JavaModifier.PUBLIC), "port 必须 public：" + port.getName());
        }

        List<JavaClass> dtos = inPackage(classes, "dto");
        assertFalse(dtos.isEmpty(), "dto 包为空");
        for (JavaClass dto : dtos) {
            assertTrue(dto.isRecord(), "dto 必须是 record（V1.2.0 §5.2）：" + dto.getName());
        }

        for (JavaClass kernel : inPackage(classes, "kernel")) {
            boolean allowed = kernel.isInterface() || kernel.isRecord() || kernel.isAssignableTo(Throwable.class);
            assertTrue(allowed, "kernel 只允许接口 / record / 异常：" + kernel.getName());
        }

        // （施工图 §5.5）：spi 是「插件自述」的形状层，只允许注解与 record。
        // 为什么单独定形状：spi 里一旦出现普通类/枚举，就说明有人把实现塞进了契约层
        // （例如给描述符加个静态工厂缓存），而 shared 的零第三方依赖规则拦不住这种「自研工具类」。
        List<JavaClass> spiTypes = inPackage(classes, "spi");
        assertFalse(spiTypes.isEmpty(), "spi 包为空——R4a 至少应有 ActorModule / PluginDescriptor");
        for (JavaClass spi : spiTypes) {
            assertTrue(spi.isAnnotation() || spi.isRecord(),
                    "spi 只允许注解 / record（施工图 §5.5）：" + spi.getName());
        }
    }

    @Test
    @DisplayName("冻结状态机：port / kernel / spi 每个类型都标 @FrozenApi 且 owner 非空、状态为 DRAFT")
    void everyContractCarriesFrozenApi() {
        JavaClasses classes = sharedClasses();
        List<JavaClass> contracts = new ArrayList<>();
        for (JavaClass javaClass : inPackage(classes, "port")) {
            contracts.add(javaClass);
        }
        // （施工图 §5.5）：kernel 从「只扫接口」扩到「接口 + record」——DomainEventBus
        // 之外还有 JournalEntry / JournalStats 这类数据契约，漏扫等于给它们开了不冻结的后门。
        for (JavaClass javaClass : inPackage(classes, "kernel")) {
            if (javaClass.isInterface() || javaClass.isRecord()) {
                contracts.add(javaClass);
            }
        }
        // （施工图 §5.5）：spi 全量（注解 + record）也必须带 @FrozenApi，
        // 否则新的插件契约可以绕过冻结状态机直接进 shared。
        contracts.addAll(inPackage(classes, "spi"));
        assertFalse(contracts.isEmpty(), "没有找到任何契约接口");
        for (JavaClass contract : contracts) {
            Optional<FrozenApi> annotation = contract.tryGetAnnotationOfType(FrozenApi.class);
            assertTrue(annotation.isPresent(),
                    "契约缺 @FrozenApi（V1.2.0 §4.3 / E2）：" + contract.getName());
            FrozenApi frozen = annotation.get();
            assertFalse(frozen.owner().isBlank(), "契约 @FrozenApi.owner 为空：" + contract.getName());
            assertFalse(frozen.since().isBlank(), "契约 @FrozenApi.since 为空：" + contract.getName());
            assertEquals(FrozenApi.Status.DRAFT, frozen.status(),
                    "V1.1 期间契约状态一律 DRAFT，翻状态只能在 F1 关闭时批量做：" + contract.getName());
        }
    }

    @Test
    @DisplayName("签名禁则：不许 Object / Map / 声明受检异常（实体与 Spring 类型由依赖纯净性兜住）")
    void contractSignaturesStayNarrow() {
        JavaClasses classes = sharedClasses();
        List<String> violations = new ArrayList<>();
        for (String packageSuffix : List.of("port", "kernel")) {
            for (JavaClass contract : inPackage(classes, packageSuffix)) {
                if (!contract.isInterface()) {
                    continue;
                }
                for (JavaMethod method : contract.getMethods()) {
                    if (method.getOwner().getName().contains("$")) {
                        continue;
                    }
                    List<JavaClass> signature = new ArrayList<>(method.getRawParameterTypes());
                    signature.add(method.getRawReturnType());
                    for (JavaClass type : signature) {
                        if ("java.lang.Object".equals(type.getName())) {
                            violations.add(contract.getSimpleName() + "#" + method.getName() + " 出现 Object");
                        }
                        if (type.getName().startsWith("java.util.Map")) {
                            violations.add(contract.getSimpleName() + "#" + method.getName() + " 出现 Map");
                        }
                    }
                    if (!method.getThrowsClause().isEmpty()) {
                        violations.add(contract.getSimpleName() + "#" + method.getName()
                                + " 声明了受检异常 " + method.getThrowsClause().getTypes());
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "契约签名过宽（V1.2.0 §5.2 R2）：\n  " + String.join("\n  ", violations));
    }

    @Test
    @DisplayName("事件：DomainEvent 是 sealed，全部子类型都是 event 包内的 record")
    void domainEventsAreASealedRecordSet() {
        assertTrue(DomainEvent.class.isSealed(), "DomainEvent 必须是 sealed（穷尽 switch 的前提）");
        Class<?>[] permitted = DomainEvent.class.getPermittedSubclasses();
        assertTrue(permitted != null && permitted.length > 0, "DomainEvent 没有任何允许的子类型");
        List<String> problems = new ArrayList<>();
        for (Class<?> type : permitted) {
            if (!type.isRecord()) {
                problems.add(type.getName() + " 不是 record");
            }
            String expected = DomainEvent.class.getPackageName() + ".";
            if (!type.getName().startsWith(expected)) {
                problems.add(type.getName() + " 不在 " + expected);
            }
            boolean declaresEnvelope = Arrays.stream(type.getDeclaredMethods())
                    .anyMatch(m -> "projectId".equals(m.getName()) && m.getReturnType() == long.class)
                    && Arrays.stream(type.getDeclaredMethods())
                    .anyMatch(m -> "gameSecond".equals(m.getName()) && m.getReturnType() == long.class);
            if (!declaresEnvelope) {
                problems.add(type.getName() + " 没有实现 projectId()/gameSecond() 信封");
            }
        }
        assertTrue(problems.isEmpty(), "事件集合形状不合格：\n  " + String.join("\n  ", problems));
        assertEquals(13, permitted.length,
                "域事件数量应为 13（E01–E12，其中 E11 拆成 PluginLoaded + PluginFailed）："
                        + Arrays.toString(permitted));
    }

    @Test
    @DisplayName("注解纯净性：契约上不出现 Spring / JPA 注解")
    void noFrameworkAnnotationsOnContracts() {
        List<String> violations = new ArrayList<>();
        for (JavaClass javaClass : sharedClasses()) {
            if (isPackageInfo(javaClass)) {
                continue;
            }
            javaClass.getAnnotations().forEach(annotation -> {
                String type = annotation.getRawType().getName();
                if (type.startsWith("org.springframework") || type.startsWith("jakarta.")) {
                    violations.add(javaClass.getName() + " 标注了 " + type);
                }
            });
        }
        if (!violations.isEmpty()) {
            fail("契约层出现框架注解：\n  " + String.join("\n  ", violations));
        }
    }
}
