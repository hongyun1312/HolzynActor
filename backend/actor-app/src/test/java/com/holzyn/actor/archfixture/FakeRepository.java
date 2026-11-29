package com.holzyn.actor.archfixture;

/**
 * 元测试 fixture：故意违规的仓储类（只存在于测试期，不参与主源码扫描）。
 *
 * <p>它的唯一用途是让 {@code ArchGuardMetaTest} 证明「规则真的会失败」——
 * 只写规则不做元测试，等于给自己发了一张安全证书（设计文档 §8.4）。
 */
public class FakeRepository {

    public String findSomething() {
        return "fixture";
    }
}
