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

package com.holzyn.actor;

import com.holzyn.actor.shared.kernel.EventJournal;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * R4a 的三条架构规则（施工图 §5.6 的 R15 / R16 / R18）。
 *
 * <p><b>为什么这三条住在 `actor-app` 而不是 legacy 的 `ArchitectureTest`</b>：R15 与 R16 的
 * 主语和宾语分属两个构件（插件包 / `runtime` 包），而 legacy 不依赖 `runtime`（星型拓扑）——
 * 在 legacy 里跑这两条，两侧至少有一侧根本不在类路径上，规则会退化成「扫了个寂寞」。
 * `actor-app` 是唯一同时看得见全部插件与容器的构件，所以 R4a 的边界规则放这里。</p>
 *
 * <p><b>为什么 R17 / R19 不在这里</b>：R17（无种子随机）与 R19（`AiCallContext` 唯一入口）
 * 守的是 R4b-B1 / B3 的交付物。A5 时点上它们必然大面积红（31 处无种子随机、十几个模块仍直连
 * `AiCallContext`），现在加进去只会把「规则」变成「长期红」。它们在各自批次落地时加入
 * legacy 的 `ArchitectureTest`，与本类同一套口径。</p>
 *
 * <p><b>为什么不要 {@code DoNotIncludeJars}</b>（A5 实测踩到）：在完整反应堆里（{@code clean verify}），
 * 上游构件在本构件跑测试前**已经打过包**，于是 {@code actor-app} 的测试类路径上它们是
 * <b>jar</b> 而不是 {@code target/classes} 目录；加上这条导入选项后 ArchUnit 会一个类都扫不到，
 * 规则退化成「空 should」而直接报错。只在本构件单独跑 {@code mvn test} 时才是目录形态——
 * 也就是「单跑绿、全量红」这种最难查的假绿。所以这里只排除测试类，不排除 jar。</p>
 */
@AnalyzeClasses(
        packages = "com.holzyn.actor",
        importOptions = {ImportOption.DoNotIncludeTests.class})
class ArchitectureR4aTest {

    /**
     * R15：插件不得依赖容器（施工图 §5.2）。
     *
     * <p>编译期已由 Enforcer 的依赖禁令拦一道（插件构件的 pom 里没有 `actor-runtime`），
     * 这里再兜一道：即使哪天有人把 runtime 加进某个插件的依赖，import 也会立刻红。
     * 反向的意义更大——它证明「星型拓扑」不是口号，而是每个插件都能独立于容器编译。</p>
     */
    @ArchTest
    static final ArchRule modules_must_not_touch_runtime = noClasses()
            .that().resideInAnyPackage("com.holzyn.actor.domain..", "com.holzyn.actor.ai..")
            .should().dependOnClassesThat().resideInAPackage("com.holzyn.actor.runtime..")
            .because("插件不认识容器：容器换掉，插件应当照常编译、照常单测");

    /**
     * R16：容器不得依赖任何业务域包（施工图 §4.1 边界三原则之二）。
     *
     * <p>这是「容器一旦开始懂业务，插件化就退化成把大单体切成小单体再耦合回去」的机器判据。
     * 它同时排除了 `transition`——容器若认识过渡适配器，R7 清 transition 时容器会被迫一起改。</p>
     */
    @ArchTest
    static final ArchRule runtime_must_not_touch_business = noClasses()
            .that().resideInAPackage("com.holzyn.actor.runtime..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.holzyn.actor.domain..",
                    "com.holzyn.actor.ai..",
                    "com.holzyn.actor.app.plugin..")
            .because("容器只认契约：它需要的每一项能力都应该已经是一个 port");

    /**
     * R18：账本实现只能在 world 的 `journal` 包里（施工图 §5.6）。
     *
     * <p>账本写的是世界库（一世界一个 `.mv.db`），只有 world 拥有那个 DataSource。
     * 有一天第二个实现出现在别处，通常意味着「有人在另一个库里又记了一份账」——
     * 那会让「一次事实一行」变成「一次事实两行，还互相对不上」。</p>
     */
    @ArchTest
    static final ArchRule journal_impl_stays_in_world = classes()
            .that().implement(EventJournal.class)
            .should().resideInAPackage("com.holzyn.actor.domain.world.journal..")
            .because("账本与业务同库同事务，只有 world 拥有世界库的连接");
}
