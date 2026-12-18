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
 * The three architecture rules R15, R16, and R18 of the container round, documented in section 5.6 of the
 * design document.
 *
 * They live in actor-app rather than in the legacy ArchitectureTest because the subject and the object of
 * R15 and R16 belong to two different artifacts, the plugin package and the runtime package, and the legacy
 * artifact does not depend on runtime under the star topology. Running those two rules there would leave at
 * least one side off the classpath and degrade the rule into scanning nothing. actor-app is the only artifact
 * that sees all plugins and the container at once, so the container boundary rules belong here.
 *
 * R17, which forbids unseeded randomness, and R19, which requires AiCallContext to be the single entry point,
 * are not here because they guard deliverables of later batches. At the time of this round they were bound to
 * fail broadly, with 31 unseeded random calls and a dozen modules still reaching AiCallContext directly, and
 * adding them then would have turned a rule into a long-term red light. They join the legacy ArchitectureTest
 * when their own batch lands, under the same conventions as this class.
 *
 * DoNotIncludeJars is deliberately not used, which a real run proved necessary. In the full reactor, upstream
 * artifacts are already packaged before this artifact runs its tests, so they appear on the test classpath of
 * actor-app as jars rather than as target/classes directories. With that import option ArchUnit then finds no
 * classes at all and the rule degrades into an empty should clause that fails outright. Only a standalone
 * mvn test of this artifact sees directories, which is exactly the green-alone, red-in-full pattern that is
 * hardest to trace. Only test classes are excluded here, never jars.
 */
@AnalyzeClasses(
        packages = "com.holzyn.actor",
        importOptions = {ImportOption.DoNotIncludeTests.class})
class ArchitectureR4aTest {

    /**
     * R15: a plugin must not depend on the container, as section 5.2 of the design document requires.
     *
     * The Enforcer dependency ban already blocks this at compile time, since the POM of a plugin artifact
     * carries no dependency on actor-runtime, and this rule backs it up: even if runtime is one day added to
     * a plugin, an import fails immediately. The reverse direction matters more, because it proves that the
     * star topology is not a slogan and that every plugin compiles independently of the container.
     */
    @ArchTest
    static final ArchRule modules_must_not_touch_runtime = noClasses()
            .that().resideInAnyPackage("com.holzyn.actor.domain..", "com.holzyn.actor.ai..")
            .should().dependOnClassesThat().resideInAPackage("com.holzyn.actor.runtime..")
            .because("插件不认识容器：容器换掉，插件应当照常编译、照常单测");

    /**
     * R16: the container must not depend on any business domain package, the second of the three boundary
     * principles in section 4.1 of the design document.
     *
     * This is the mechanical criterion for the rule that plugin architecture degrades into splitting a
     * monolith into smaller monoliths and coupling them back together as soon as the container starts to
     * understand business logic. The rule also excludes transition, because a container that knows the
     * transitional adapters would be forced to change along with them when they are cleaned out.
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
     * R18: the journal implementation may live only in the journal package of the world, as section 5.6 of
     * the design document requires.
     *
     * The journal writes the world database, one .mv.db per world, and only the world owns that DataSource. A
     * second implementation appearing elsewhere would usually mean that someone started keeping another copy
     * of the journal in another database, which turns one fact per row into two rows per fact that no longer
     * agree with each other.
     */
    @ArchTest
    static final ArchRule journal_impl_stays_in_world = classes()
            .that().implement(EventJournal.class)
            .should().resideInAPackage("com.holzyn.actor.domain.world.journal..")
            .because("账本与业务同库同事务，只有 world 拥有世界库的连接");
}
