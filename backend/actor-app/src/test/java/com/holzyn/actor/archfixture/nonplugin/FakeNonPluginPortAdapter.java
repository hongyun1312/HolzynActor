package com.holzyn.actor.archfixture.nonplugin;

import com.holzyn.actor.shared.port.TestGatePort;

/**
 * 元测试 fixture：在非 {@code plugin} 包里实现 {@code shared.port}（违反 R12）。
 *
 * <p>只被 {@code ArchGuardMetaTest} 使用，证明「只有 plugin 包可以实现 port」不是一条永远绿的假规则。
 */
public class FakeNonPluginPortAdapter implements TestGatePort {

    @Override
    public void requireTestEnabled() {
        // fixture 不做任何事，只需要让 implements 进入字节码
    }
}
