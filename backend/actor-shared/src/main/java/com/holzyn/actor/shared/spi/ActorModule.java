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

package com.holzyn.actor.shared.spi;


import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 插件声明（R4a；设计文档 §4.3、施工图 §5.4/§5.5）。
 *
 * <p><b>它是什么</b>：一个构件对自己「叫什么、装在哪、需要谁」的<b>唯一自述</b>。容器
 * （{@code actor-runtime}）只读这些字段，不反射模块内部、不猜包名——插件化最容易退化成
 * 「把包名硬编码进容器」，那等于把星型拓扑换成「容器认识每一个插件」的新耦合。</p>
 *
 * <p><b>为什么字段全是字符串而不是类型</b>：{@code requires} 若写成 {@code Class<?>[]}，
 * 声明类就必须 import 被依赖模块的类，而插件之间的编译期依赖是明令禁止的（Enforcer
 * {@code bannedDependencies}）。字符串让它退化成运行期可校验的口头承诺，正好符合
 * 「只校验存在性、不建立编译期耦合」的要求。</p>
 *
 * <p><b>为什么没有生命周期方法</b>：15 个模块逐个实现 {@code init/start/stop} 的收益远低于成本
 * （15 个构件都要改 POM、加配置类）。容器自己的阶段由 Spring {@code SmartLifecycle} 管；
 * 某个模块将来真需要钩子，直接实现 Spring 的 {@code SmartLifecycle} 即可被同一容器感知，
 * 不新增第二套生命周期词汇（施工图 §5.4 注）。</p>
 *
 * <p><b>标注在什么类上</b>：一个普通的 Spring 组件即可（{@code @Component} + 本注解）。
 * 容器用 {@code getBeansWithAnnotation} 找它，因此「模块被条件装配排除」与「模块不存在」
 * 在容器眼里是同一件事——这正是想要的语义：没装上的插件不该出现在模块清单里。</p>
 *
 * @see PluginDescriptor
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4a 新增：容器只读这些字段；加字段 = 改契约（老声明类会静默缺省，故新字段必须有默认值）")
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ActorModule {

    /**
     * 模块 ID（短名，端点展示与 {@code requires} 引用都用它）。
     *
     * <p>必须全局唯一且非空；与 Maven artifactId 的对应关系由 {@link #artifact()} 承担，
     * 不要用 artifactId 当 ID（{@code actor-module-} 前缀在端点里是噪声）。</p>
     *
     * @return 模块 ID，如 {@code world}
     */
    String id();

    /**
     * 人类可读名称（端点展示用；留空则回落 {@link #id()}）。
     *
     * @return 中文模块名，如「世界运行时」
     */
    String name() default "";

    /**
     * 启动顺序提示（小在前，仅用于端点展示与诊断排序，<b>不是</b> Bean 初始化顺序）。
     *
     * <p>刻意不做成「启动顺序控制」：真正的装配顺序由 Spring 的依赖图决定，容器若再插一手，
     * 就会出现「两个顺序源」。默认 100 只是让列表有个稳定次序。</p>
     *
     * @return 顺序值（≥ 0）
     */
    int order() default 100;

    /**
     * 依赖的模块 ID 列表（缺一个就 fail-fast，中文诊断列出缺失项）。
     *
     * @return 被依赖的模块 ID
     */
    String[] requires() default {};

    /**
     * 本模块拥有的包前缀（用于「这个 Bean 属于哪个模块」的唯一判定）。
     *
     * <p><b>按最长前缀匹配</b>：R3–R8 过渡期同一个 5 段命名空间曾被两个构件共用
     * （如 {@code com.holzyn.actor.domain.conversation} 归对话、
     * {@code com.holzyn.actor.domain.conversation.controller} 归智体）；R8 收口后
     * 每个命名空间只剩一个主人，这条规则保留为防回归——两个模块声明完全相同的包才算配置错误。</p>
     *
     * @return 包前缀（不带 {@code .*}，如 {@code com.holzyn.actor.domain.world}）
     */
    String[] basePackages() default {};

    /**
     * 过渡适配器包（{@code com.holzyn.actor.app.plugin.<x>}）的认领声明。
     *
     * <p>R3 把 110 个端口适配器留在 {@code transition} 下（它们不能搬进构件，否则会重建刚清掉的
     * 入边）。这些 Bean 的包名里没有模块标识，只能由模块显式认领；同一 transition 包被两个模块
     * 认领是配置错误（容器 fail-fast）。</p>
     *
     * @return 过渡包前缀，如 {@code com.holzyn.actor.app.plugin.npc}
     */
    String[] transitionPackages() default {};

    /**
     * Maven artifactId（端点展示与版本查找用；留空则回落 {@code actor-module-<id>}）。
     *
     * @return 构件名，如 {@code actor-module-world}
     */
    String artifact() default "";
}
