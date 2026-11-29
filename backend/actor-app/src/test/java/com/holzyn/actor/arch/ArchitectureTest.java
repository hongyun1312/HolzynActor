package com.holzyn.actor.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;
import org.springframework.beans.factory.annotation.Autowired;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

/**
 * 架构守卫：R0 阶段（单体未拆分）的「预置护栏」。
 *
 * <p>本轮不改包结构（2026-11-10 决策：护栏先行、结构不动），因此规则分两类：
 * <ul>
 *   <li><b>冻结规则</b>（{@link FreezingArchRule}）：存量已违规，先记账到 {@code backend/archunit_store}，
 *       之后<b>只减不增</b>。R1 拆构件、R3 逐模块迁移时，靠这些数字证明耦合真的在下降。</li>
 *   <li><b>硬规则</b>：当前 0 违规，直接失败。它们是「今天就有效」的护栏。</li>
 * </ul>
 *
 * <p>域包之间的耦合规模（113 条模块级有向边）不用 {@link FreezingArchRule} 记：类级依赖会生成 4.6 MB 的
 * 快照文件，既不可读、也会让每次搬包产生巨型 diff。改用 {@link ModuleCouplingBudgetTest} 的
 * 「边集合预算」，基线是 {@code backend/architecture/module-coupling-baseline.txt}（一行一条边，可评审）。
 *
 * <p>规则以 {@code 方法} 定义、以 {@code 字段} 冻结：{@link ArchGuardMetaTest} 需要拿<b>未冻结</b>的原规则
 * 去验证 fixture——直接对冻结规则跑 fixture 会把冻结库写成 fixture 的违规集，反过来让真规则失效。
 *
 * <p>对应设计文档 §8.2 / §8.3。R1 之后「构件之间不许互相 import」由两条互补的守卫承担：
 * Maven Enforcer 在 validate 阶段拦 POM 依赖（物理约束），{@link ModuleCouplingBudgetTest}
 * 按 {@code module-dependencies.yaml} 的包归属统计编译期有向边（逻辑约束，基线只减不增）。
 * 不另写 {@code com.holzyn.actor.module.(*)} 切片规则：R3 的实际做法是「文件进构件、包名保持原样」，
 * 包名里没有 {@code module} 段，切片规则匹配不到任何类，只会变成一条永远绿的假护栏。
 */
@AnalyzeClasses(packages = "com.holzyn.actor", importOptions = ImportOption.DoNotIncludeTests.class)
public class ArchitectureTest {

    // ===== 规则定义（未冻结，供元测试复用） =====

    static ArchRule 规则_shared不得依赖domain与ai() {
        return noClasses()
                .that().resideInAPackage("com.holzyn.actor.shared..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("com.holzyn.actor.domain..", "com.holzyn.actor.ai..")
                .as("R01 shared 不得依赖 domain / ai（契约层必须纯净）");
    }

    static ArchRule 规则_控制器不得直连仓库() {
        return noClasses()
                .that().haveSimpleNameEndingWith("Controller")
                .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
                .as("R02 Controller 不得依赖 Repository");
    }

    static ArchRule 规则_禁止字段注入() {
        return noFields()
                .should().beAnnotatedWith(Autowired.class)
                .as("R03 禁止 @Autowired 字段注入（构造器注入优先）");
    }

    static ArchRule 规则_实体必须住在entity包() {
        return classes()
                .that().areAnnotatedWith(jakarta.persistence.Entity.class)
                .should().resideInAPackage("..entity..")
                .as("R04 @Entity 必须位于 ..entity.. 包");
    }

    static ArchRule 规则_实体不得依赖Web层() {
        return noClasses()
                .that().resideInAPackage("..entity..")
                .should().dependOnClassesThat().resideInAPackage("org.springframework.web..")
                .as("H01 entity 包不得依赖 org.springframework.web");
    }

    static ArchRule 规则_仓库不得依赖Web层() {
        return noClasses()
                .that().resideInAPackage("..repository..")
                .should().dependOnClassesThat().resideInAPackage("org.springframework.web..")
                .as("H02 repository 包不得依赖 org.springframework.web");
    }

    static ArchRule 规则_实体不得依赖服务() {
        return noClasses()
                .that().resideInAPackage("..entity..")
                .should().dependOnClassesThat().haveSimpleNameEndingWith("Service")
                .as("H03 entity 包不得依赖 *Service");
    }

    static ArchRule 规则_控制器不得标注事务() {
        return noClasses()
                .that().haveSimpleNameEndingWith("Controller")
                .should().beAnnotatedWith(org.springframework.transaction.annotation.Transactional.class)
                .as("H05 Controller 不得标注 @Transactional");
    }

    /**
     * T2：port 实现禁止自己开事务（设计文档 §5.4）。
     *
     * <p>R2 定了这条铁律，但直到 R3 收口都没有可执行规则——只有 {@code gate.mjs} 的增量体检
     * 能拦「本次新写的」文件，历史遗留与后续改动都能绕过去。R3 最终验证实测到 1 处：
     * {@code domain.world.plugin.WorldChroniclePortAdapter#append} 用 {@code REQUIRES_NEW}
     * 隔离「编年史旁路记录」，让写失败不把调用方事务标记成 rollback-only。那是有意的语义
     * （见该类 Javadoc），所以用**显式白名单**保留，而不是删注解改行为；白名单之外，
     * plugin/transition 里再出现 {@code @Transactional} 一律红。
     */
    static ArchRule 规则_port实现不得开事务() {
        return noMethods()
                .that().areDeclaredInClassesThat(resideInAnyPackage("..plugin..", "..transition..")
                        .and(not(simpleNameEndingWith("WorldChroniclePortAdapter"))))
                .should().beAnnotatedWith(org.springframework.transaction.annotation.Transactional.class)
                .as("T2 port 实现禁止开事务（设计文档 §5.4；白名单仅 WorldChroniclePortAdapter）");
    }

    /** T2 的类级版本：适配器整体也不许标事务（方法级规则只拦得到方法）。 */
    static ArchRule 规则_port实现类不得标注事务() {
        return noClasses()
                .that().resideInAnyPackage("..plugin..", "..transition..")
                .and().haveSimpleNameNotEndingWith("WorldChroniclePortAdapter")
                .should().beAnnotatedWith(org.springframework.transaction.annotation.Transactional.class)
                .as("T2 port 实现类禁止标注 @Transactional（设计文档 §5.4）");
    }

    /**
     * C01：陪伴域不得读世界时钟。
     *
     * <p><b>为什么不是口头纪律</b>：陪伴角色的作息、心情回归、主动间隔、日记跨日全部建立在
     * <b>真实流逝</b>上，而 {@code SimClock} 读的是世界秒——会被倍率放大、被暂停冻住、被重定基
     * 跳变。混用两种时间的后果不是抛异常，而是两个荒谬但不会报错的结论：世界冻结 8 小时，
     * 她的心情一点没变；世界快进 3 天，她写了 3 篇日记。</p>
     *
     * <p>这条规则与「陪伴域必须有 {@code PresenceClockPort} 的绑定」是一正一反：正面的绑定由
     * {@code RuntimeModulesWiringTest} 守，反面的禁令由本规则守。只做前者时，代码仍然可以
     * 两处都读；只做后者时，代码可以两个都不读、自己 {@code System.currentTimeMillis()}。</p>
     */
    static ArchRule 规则_陪伴域不得读世界时钟() {
        return noClasses()
                .that().resideInAPackage("..companion..")
                .should().dependOnClassesThat()
                .haveFullyQualifiedName("com.holzyn.actor.shared.kernel.SimClock")
                .as("C01 陪伴域不得读 SimClock（世界秒会被暂停/倍率/重定基影响，陪伴域只认真实时间口径）");
    }

    /**
     * C02：陪伴域不得直连 AI 接入层实现。
     *
     * <p><b>为什么陪伴域要单独一条</b>：陪伴对话是「一句话一条消息」的高频场景，最容易出现
     * 「顺手 import 一下网关实现，取个内部状态/并发闸」的动机。一旦发生，AI 接入层就再也没法
     * 整体替换——而那正是插件化的第一条验收判据（换实现，其他模块零改动）。</p>
     *
     * <p>规则写法与 的收口口径一致：网关实现是 {@code actor-infra-ai} 的
     * {@code ai.spring} 包，业务侧只能注入 {@code shared.port.AiGateway}。请求/结果/用量/异常
     * 四类类型本来就在 {@code shared.dto} / {@code shared.error}，不构成例外。</p>
     */
    static ArchRule 规则_陪伴域不得直连AI实现() {
        return noClasses()
                .that().resideInAPackage("..companion..")
                .should().dependOnClassesThat().resideInAPackage("com.holzyn.actor.ai.spring..")
                .as("C02 陪伴域不得 import ai.spring.*（AI 调用一律走 shared.port.AiGateway）");
    }

    // ===== 冻结规则：存量记账，只减不增（基线见 backend/archunit_store） =====

    /**
     * R01：契约层必须保持纯净。
     *
     * <p>R7 起 {@code common} 包已随 legacy 删除：原住在 {@code common} 的
     * {@code SpringAiStartupReporter} / {@code DatabaseStructureValidator} 等是<b>组装层</b>组件
     * （依赖 AI 实现与领域表清单是它们的职责），已随 R7 归位到 {@code com.holzyn.actor.app}；
     * 契约层本体只剩 {@code actor-shared}。因此规则目标改为 {@code shared..} 并转为硬规则
     * （当前 0 违规），与 {@code ContractGuardTest} 的依赖纯净性断言同向。
     */
    @ArchTest
    static final ArchRule R01_shared不得依赖domain与ai = 规则_shared不得依赖domain与ai();

    /**
     * R02：控制器不得直连仓库。
     *
     * <p>控制器直连 {@code *Repository} 会绕过用例层与事务边界，是「AI 调用跑进事务里」的温床。
     * 迁移后目标 0 违规（设计文档 §4.4：api 层只调 app 用例）。现测 188 条。
     */
    @ArchTest
    static final ArchRule R02_控制器不得直连仓库 = FreezingArchRule.freeze(规则_控制器不得直连仓库());

    /**
     * R03：禁止字段注入。
     *
     * <p>现测 915 个字段带 {@code @Autowired}（其中 149 个是 {@code required=false}）。这是「禁止改构造器」
     * 纪律的产物，是资产也是债务。冻结后新增字段注入立即失败。
     */
    @ArchTest
    static final ArchRule R03_禁止字段注入 = FreezingArchRule.freeze(规则_禁止字段注入());

    /**
     * R04：JPA 实体的包归位。
     *
     * <p>「实体不出模块」是 §5.3 的第一步前提：实体必须集中住在 {@code ..entity..}，否则 ArchUnit 无法
     * 用一条规则圈住它们。R0 实测 11 个实体散在成长域的 {@code stage/genetic/lineage/mask/milestone/
     * persona/space/evolution} 与 agent 运行时包内——已登记为 R3 债（B8 批次清偿）。
     */
    @ArchTest
    static final ArchRule R04_实体必须住在entity包 = FreezingArchRule.freeze(规则_实体必须住在entity包());

    // ===== 硬规则：当前必须 0 违规 =====

    @ArchTest
    static final ArchRule H01_实体不得依赖Web层 = 规则_实体不得依赖Web层();

    @ArchTest
    static final ArchRule H02_仓库不得依赖Web层 = 规则_仓库不得依赖Web层();

    @ArchTest
    static final ArchRule H03_实体不得依赖服务 = 规则_实体不得依赖服务();

    @ArchTest
    static final ArchRule H05_控制器不得标注事务 = 规则_控制器不得标注事务();

    /** T2（R3 最终验证补齐，2026-11-17）：port 实现禁止自己开事务。 */
    @ArchTest
    static final ArchRule T2_port实现不得开事务 = 规则_port实现不得开事务();

    @ArchTest
    static final ArchRule T2_port实现类不得标注事务 = 规则_port实现类不得标注事务();

    /** C01：陪伴域只认真实时间口径，不读世界秒。 */
    @ArchTest
    static final ArchRule C01_陪伴域不得读世界时钟 = 规则_陪伴域不得读世界时钟();

    /** C02：陪伴域的 AI 调用只走契约。 */
    @ArchTest
    static final ArchRule C02_陪伴域不得直连AI实现 = 规则_陪伴域不得直连AI实现();
}
